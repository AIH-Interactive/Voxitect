// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import imgui.ImDrawData;
import imgui.ImFontAtlas;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.ImVec4;
import imgui.callback.ImStrConsumer;
import imgui.callback.ImStrSupplier;
import imgui.flag.ImGuiBackendFlags;
import imgui.internal.ImGuiContext;
import imgui.type.ImInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Uses Minecraft's active OpenGL device and GUI pass. */
public final class ImGuiRenderer implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger(ImGuiRenderer.class);
    private final Minecraft client;
    private final ImGuiContext context;
    private final ImGuiIO io;
    private record Model(BlueprintMesh.Projection projection, float zoom) {}

    private static final int MODEL_BASE = 1 << 28;
    private static final int ITEM_BASE = 1 << 29;
    private final List<Model> models = new ArrayList<>();
    private final List<ItemStack> items = new ArrayList<>();
    final BlockCatalog blocks = new BlockCatalog();
    private final List<DynamicTexture> textures = new ArrayList<>();
    private final Map<String, Long> icons = new HashMap<>();
    record Picture(long id, int width, int height, String error) {}
    private final Map<String, Picture> pictures = new HashMap<>();
    private long lastFrame;
    private boolean closed;

    public ImGuiRenderer(Minecraft client, Path font) {
        this.client = client;
        ImGuiContext previous = ImGui.getCurrentContext();
        context = ImGui.createContext();
        ImGui.setCurrentContext(context);
        try {
            // The binding reuses the object returned by getIO() across contexts.
            io = new ImGuiIO(ImGui.getIO().ptr);
            io.setIniFilename(null);
            io.addBackendFlags(ImGuiBackendFlags.RendererHasVtxOffset);
            io.setGetClipboardTextFn(new ImStrSupplier() {
                @Override
                public String get() {
                    return client.keyboardHandler.getClipboard();
                }
            });
            io.setSetClipboardTextFn(new ImStrConsumer() {
                @Override
                public void accept(String text) {
                    client.keyboardHandler.setClipboard(text);
                }
            });
            loadFont(io.getFonts(), font);
            LOGGER.info("Voxitect ImGui {} on {}", ImGui.getVersion(), backend());
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        } finally {
            ImGui.setCurrentContext(previous);
        }
    }

    String backend() {
        return "OpenGL";
    }

    private void loadFont(ImFontAtlas atlas, Path font) {
        atlas.addFontFromFileTTF(font.toString(), 18, atlas.getGlyphRangesChineseFull());
        ImInt width = new ImInt();
        ImInt height = new ImInt();
        ByteBuffer pixels = atlas.getTexDataAsRGBA32(width, height);
        NativeImage image = new NativeImage(width.get(), height.get(), false);
        var rgba = pixels.order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        for (int y = 0; y < height.get(); y++) {
            for (int x = 0; x < width.get(); x++) {
                image.setPixelRGBA(x, y, rgba.get());
            }
        }
        atlas.setTexID(upload(image));
        atlas.clearTexData();
    }

    long icon(String name) {
        return icons.computeIfAbsent(name, key -> {
            ResourceLocation id = new ResourceLocation("voxitect", "textures/gui/icons/" + key + "_48.png");
            try (InputStream stream = client.getResourceManager().open(id)) {
                return upload(NativeImage.read(stream));
            } catch (IOException error) {
                throw new UncheckedIOException("Cannot read " + id, error);
            }
        });
    }

    Picture picture(AnnotationImages images, String name) {
        var existing = pictures.get(name);
        if (existing != null) {
            return existing;
        }
        if (pictures.size() >= 16) {
            return new Picture(0, 0, 0, "标注图片缓存已满（16 张）");
        }
        Picture result;
        try {
            var image = NativeImage.read(images.read(name));
            result = new Picture(upload(image), image.getWidth(), image.getHeight(), "");
        } catch (IOException invalid) {
            result = new Picture(0, 0, 0, invalid.getMessage());
        }
        pictures.put(name, result);
        return result;
    }

    void retryPictures() {
        pictures.values().removeIf(p -> p.id() == 0);
    }

    private long upload(NativeImage image) {
        var texture = new DynamicTexture(image);
        texture.setFilter(true, false);
        textures.add(texture);
        // ImTextureID is an opaque one-based handle, never a GL texture name.
        return textures.size();
    }

    ImGuiIO io() {
        return io;
    }

    long model(BlueprintMesh mesh, float yaw, float pitch, float zoom) {
        models.add(new Model(mesh.project(yaw, pitch), zoom));
        return MODEL_BASE + models.size() - 1L;
    }

    long item(BlockCatalog.Entry block) {
        if (!block.hasIcon()) {
            throw new IllegalArgumentException("No inventory representation for " + block.id());
        }
        items.add(block.icon());
        return ITEM_BASE + items.size() - 1L;
    }

    void frame(GuiGraphics graphics, int width, int height, int scale, Runnable draw) {
        ImGuiContext previous = ImGui.getCurrentContext();
        ImGui.setCurrentContext(context);
        try {
            long now = System.nanoTime();
            io.setDeltaTime(lastFrame == 0 ? 1f / 60 : Mth.clamp((now - lastFrame) / 1e9f, 0.001f, 0.1f));
            lastFrame = now;
            io.setDisplaySize(width * scale, height * scale);
            float density = (float) client.getWindow().getGuiScale() / scale;
            io.setDisplayFramebufferScale(density, density);
            items.clear();
            models.clear();
            ImGui.newFrame();
            draw.run();
            ImGui.render();
            submit(ImGui.getDrawData(), graphics, width, height, scale);
        } finally {
            ImGui.setCurrentContext(previous);
        }
    }

    private void submit(ImDrawData data, GuiGraphics graphics, int width, int height, int scale) {
        graphics.flush();
        int texture = RenderSystem.getShaderTexture(0);
        var shader = RenderSystem.getShader();
        var color = RenderSystem.getShaderColor().clone();
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        try {
            drawLists(data, graphics, width, height, scale);
        } finally {
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            if (depth) RenderSystem.enableDepthTest();
            else RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend();
            else RenderSystem.disableBlend();
        }
    }

    private void drawLists(ImDrawData data, GuiGraphics graphics, int width, int height, int scale) {
        for (int list = 0; list < data.getCmdListsCount(); list++) {
            ImGuiMesh mesh = ImGuiMesh.snapshot(data, list);
            for (int cmd = 0; cmd < data.getCmdListCmdBufferSize(list); cmd++) {
                int count = data.getCmdListCmdBufferElemCount(list, cmd);
                ImVec4 scissor = data.getCmdListCmdBufferClipRect(list, cmd);
                ScreenRectangle clip = ImGuiMesh.clip(scissor.x, scissor.y, scissor.z, scissor.w, scale, width, height);
                if (count == 0 || clip == null) {
                    continue;
                }
                int handle = Math.toIntExact(data.getCmdListCmdBufferTextureId(list, cmd));
                if (handle >= ITEM_BASE) {
                    int first = data.getCmdListCmdBufferIdxOffset(list, cmd);
                    int base = data.getCmdListCmdBufferVtxOffset(list, cmd);
                    for (int i = first; i < first + count; i += 6) {
                        inventoryItem(graphics, items.get(handle - ITEM_BASE), mesh.quad(i, base, scale), clip);
                    }
                    continue;
                }
                if (handle >= MODEL_BASE) {
                    var model = models.get(handle - MODEL_BASE);
                    int first = data.getCmdListCmdBufferIdxOffset(list, cmd);
                    int base = data.getCmdListCmdBufferVtxOffset(list, cmd);
                    for (int i = first; i < first + count; i += 6) {
                        var rect = mesh.quad(i, base, scale);
                        var area = ImGuiMesh.clip(rect.x(), rect.y(), rect.x() + rect.width(),
                                rect.y() + rect.height(), 1, width, height);
                        var visible = area == null ? null : area.intersection(clip);
                        if (visible != null) {
                            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
                            draw(graphics, visible, buffer -> model.projection.emit(buffer, rect, model.zoom));
                        }
                    }
                    continue;
                }
                DynamicTexture texture = textures.get(handle - 1);
                RenderSystem.setShaderTexture(0, texture.getId());
                int first = data.getCmdListCmdBufferIdxOffset(list, cmd);
                int base = data.getCmdListCmdBufferVtxOffset(list, cmd);
                draw(graphics, clip, buffer -> mesh.emit(buffer, first, count, base, scale));
            }
        }
    }

    private static void draw(GuiGraphics graphics, ScreenRectangle clip, java.util.function.Consumer<BufferBuilder> emit) {
        graphics.enableScissor(clip.left(), clip.top(), clip.right(), clip.bottom());
        try {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            var buffer = Tesselator.getInstance().getBuilder();
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            emit.accept(buffer);
            var mesh = buffer.endOrDiscardIfEmpty();
            if (mesh != null) BufferUploader.drawWithShader(mesh);
        } finally {
            graphics.disableScissor();
        }
    }

    private static void inventoryItem(GuiGraphics graphics, ItemStack item, ImGuiMesh.Quad rect,
                                      ScreenRectangle clip) {
        graphics.enableScissor(clip.left(), clip.top(), clip.right(), clip.bottom());
        var pose = graphics.pose();
        pose.pushPose();
        try {
            pose.translate(rect.x(), rect.y(), 0);
            pose.scale(rect.width() / 16f, rect.height() / 16f, 1);
            RenderSystem.enableDepthTest();
            graphics.renderItem(item, 0, 0);
            graphics.flush();
        } finally {
            pose.popPose();
            graphics.disableScissor();
        }
    }

    void releaseInput() {
        // A loader shutdown event can precede the final screen removal.
        if (!closed) {
            io.clearEventsQueue();
            io.clearInputKeys();
            io.clearInputMouse();
            io.addFocusEvent(false);
        }
    }

    @Override
    public void close() {
        closed = true;
        textures.forEach(DynamicTexture::close);
        ImGui.destroyContext(context);
    }
}
