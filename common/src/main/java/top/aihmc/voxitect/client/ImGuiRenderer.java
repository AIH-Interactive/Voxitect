package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.textures.FilterMode;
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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Uses Minecraft's active device and GUI pass on both OpenGL and Vulkan. */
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
    private final List<TextureResources> textures = new ArrayList<>();
    private final Map<String, Long> icons = new HashMap<>();
    record Picture(long id, int width, int height, String error) {}
    private final Map<String, Picture> pictures = new HashMap<>();
    private long lastFrame;
    private boolean closed;

    public ImGuiRenderer(Minecraft client) {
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
            loadFont(io.getFonts());
            LOGGER.info("Voxitect ImGui {} on {}", ImGui.getVersion(), backend());
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        } finally {
            ImGui.setCurrentContext(previous);
        }
    }

    String backend() {
        return RenderSystem.getDevice().getDeviceInfo().backendName();
    }

    private void loadFont(ImFontAtlas atlas) {
        Path font = Path.of(System.getenv("WINDIR"), "Fonts", "msyh.ttc");
        if (!Files.isRegularFile(font)) {
            throw new IllegalStateException("未找到中文字体 " + font);
        }
        atlas.addFontFromFileTTF(font.toString(), 18, atlas.getGlyphRangesChineseFull());
        ImInt width = new ImInt();
        ImInt height = new ImInt();
        ByteBuffer pixels = atlas.getTexDataAsRGBA32(width, height);
        try (NativeImage image = new NativeImage(width.get(), height.get(), false)) {
            image.getPixelBytes().put(pixels);
            atlas.setTexID(upload("font", image));
        }
        atlas.clearTexData();
    }

    long icon(String name) {
        return icons.computeIfAbsent(name, key -> {
            Identifier id = Identifier.fromNamespaceAndPath("voxitect", "textures/gui/icons/" + key + "_48.png");
            try (InputStream stream = client.getResourceManager().open(id);
                 NativeImage image = NativeImage.read(stream)) {
                return upload(key, image);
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
        try (var image = NativeImage.read(images.read(name))) {
            result = new Picture(upload("note/" + pictures.size(), image), image.getWidth(), image.getHeight(), "");
        } catch (IOException invalid) {
            result = new Picture(0, 0, 0, invalid.getMessage());
        }
        pictures.put(name, result);
        return result;
    }

    void retryPictures() {
        pictures.values().removeIf(p -> p.id() == 0);
    }

    private long upload(String name, NativeImage image) {
        textures.add(TextureResources.from2dImage(() -> "voxitect/" + name, image,
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)));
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

    void frame(GuiGraphicsExtractor graphics, int width, int height, int scale, Runnable draw) {
        ImGuiContext previous = ImGui.getCurrentContext();
        ImGui.setCurrentContext(context);
        try {
            long now = System.nanoTime();
            io.setDeltaTime(lastFrame == 0 ? 1f / 60 : Math.clamp((now - lastFrame) / 1e9f, 0.001f, 0.1f));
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

    private void submit(ImDrawData data, GuiGraphicsExtractor graphics, int width, int height, int scale) {
        GuiRenderState gui = client.gameRenderer.gameRenderState().guiRenderState;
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
                            gui.addGuiElement(new BlueprintMesh.Draw(model.projection, model.zoom, rect,
                                    BlueprintMesh.texture(client), visible));
                        }
                    }
                    continue;
                }
                TextureResources texture = textures.get(handle - 1);
                TextureSetup setup = TextureSetup.singleTexture(texture.textureView(), texture.sampler());
                gui.addGuiElement(new Draw(mesh, data.getCmdListCmdBufferIdxOffset(list, cmd), count,
                        data.getCmdListCmdBufferVtxOffset(list, cmd), scale, setup, clip));
            }
        }
    }

    private static void inventoryItem(GuiGraphicsExtractor graphics, ItemStack item, ImGuiMesh.Quad rect,
                                      ScreenRectangle clip) {
        graphics.enableScissor(clip.left(), clip.top(), clip.right(), clip.bottom());
        var pose = graphics.pose();
        pose.pushMatrix();
        try {
            pose.translate(rect.x(), rect.y()).scale(rect.width() / 16f, rect.height() / 16f);
            graphics.item(item, 0, 0);
        } finally {
            pose.popMatrix();
            graphics.disableScissor();
        }
    }

    private record Draw(ImGuiMesh mesh, int first, int count, int base, int scale,
                        TextureSetup textureSetup, ScreenRectangle scissorArea) implements GuiElementRenderState {
        @Override
        public GuiPipeline pipeline() {
            return GuiPipeline.TEXTURED;
        }

        @Override
        public ScreenRectangle bounds() {
            return scissorArea;
        }

        @Override
        public void buildVertices(VertexConsumer target) {
            mesh.emit(target, first, count, base, scale);
        }
    }

    void releaseInput() {
        // Fabric can fire CLIENT_STOPPING before Minecraft disconnects and removes the screen.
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
        textures.forEach(TextureResources::close);
        ImGui.destroyContext(context);
    }
}
