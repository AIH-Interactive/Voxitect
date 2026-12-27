// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.AtlasIds;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import top.aihmc.voxitect.protocol.Cell;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

/** Static baked faces from the current resource pack, shared between the tile and inspector. */
final class BlueprintMesh {
    static final int MAX_FACES = 16384;
    record Voxel(Cell point, String state) {}
    record Face(Cell point, BakedQuad quad, int color) {}
    final List<Face> faces = new ArrayList<>();
    final int missing;
    private Projection tile;
    private Projection detail;

    BlueprintMesh(Minecraft client, List<Voxel> voxels) {
        var models = client.getModelManager().getBlockStateModelSet();
        var registry = client.level.registryAccess().lookupOrThrow(Registries.BLOCK);
        var palette = new HashMap<String, BlockState>();
        var states = new HashMap<Cell, BlockState>();
        int skipped = 0;
        for (var voxel : voxels) {
            var state = palette.get(voxel.state());
            if (state == null) {
                try {
                    state = BlockStateParser.parseForBlock(registry, voxel.state(), false).blockState();
                } catch (CommandSyntaxException invalid) {
                    skipped++;
                    continue;
                }
                palette.put(voxel.state(), state);
            }
            states.put(voxel.point(), state);
        }
        var parts = new ArrayList<BlockStateModelPart>();
        var random = RandomSource.create(0);
        for (var voxel : voxels) {
            var point = voxel.point();
            var state = states.get(point);
            if (state == null) {
                continue;
            }
            var model = models.get(state);
            if (model == models.missingModel()) {
                skipped++;
                continue;
            }
            parts.clear();
            random.setSeed(point.hashCode());
            model.collectParts(random, parts);
            if (parts.isEmpty()) {
                skipped++;
            }
            for (var part : parts) {
                append(client, state, point, part.getQuads(null));
                for (var side : Direction.values()) {
                    var neighbor = states.get(point.offset(side.getStepX(), side.getStepY(), side.getStepZ()));
                    if (neighbor == null || !neighbor.isSolidRender() && !state.skipRendering(neighbor, side)) {
                        append(client, state, point, part.getQuads(side));
                    }
                }
            }
        }
        missing = skipped;
    }

    private void append(Minecraft client, BlockState state, Cell point, List<BakedQuad> quads) {
        for (var quad : quads) {
            var material = quad.materialInfo();
            if (!material.sprite().atlasLocation().equals(TextureAtlas.LOCATION_BLOCKS)) {
                continue;
            }
            if (faces.size() >= MAX_FACES) {
                throw new IllegalArgumentException("超出模型面数上限 " + MAX_FACES);
            }
            var tint = material.isTinted() ? client.getBlockColors().getTintSource(state, material.tintIndex()) : null;
            int color = tint == null ? 0xffffff : tint.color(state);
            float shade = switch (quad.direction()) {
                case UP -> 1f;
                case DOWN -> 0.55f;
                case NORTH, SOUTH -> 0.83f;
                case EAST, WEST -> 0.68f;
            };
            int r = (int) (((color >> 16) & 255) * shade);
            int g = (int) (((color >> 8) & 255) * shade);
            int b = (int) ((color & 255) * shade);
            faces.add(new Face(point, quad, (r << 16) | (g << 8) | b));
        }
    }

    Projection project(float yaw, float pitch) {
        if (yaw == 35 && pitch == 28) {
            if (tile == null) {
                tile = new Projection(faces, yaw, pitch);
            }
            return tile;
        }
        if (detail == null || detail.yaw != yaw || detail.pitch != pitch) {
            detail = new Projection(faces, yaw, pitch);
        }
        return detail;
    }

    private record Surface(Face face, Vector3f[] corners, float depth) {}

    static final class Projection {
        private final float yaw;
        private final float pitch;
        private final List<Surface> surfaces = new ArrayList<>();
        private final Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
        private final Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);

        Projection(List<Face> faces, float yaw, float pitch) {
            this.yaw = yaw;
            this.pitch = pitch;
            var rotate = new Matrix3f().rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw));
            var base = faces.getFirst().point;
            for (var face : faces) {
                int dx = face.point.x() - base.x();
                int dy = face.point.y() - base.y();
                int dz = face.point.z() - base.z();
                Vector3f[] corners = new Vector3f[4];
                float depth = 0;
                for (int i = 0; i < 4; i++) {
                    var v = new Vector3f(face.quad.position(i)).add(dx, dy, dz);
                    rotate.transform(v);
                    min.min(v);
                    max.max(v);
                    corners[i] = v;
                    depth += v.z;
                }
                var a = corners[0];
                var b = corners[1];
                var c = corners[2];
                if ((b.x - a.x) * (c.y - a.y) > (b.y - a.y) * (c.x - a.x)) {
                    surfaces.add(new Surface(face, corners, depth));
                }
            }
            surfaces.sort(Comparator.comparingDouble(Surface::depth));
        }

        void emit(VertexConsumer target, ImGuiMesh.Quad rect, float zoom) {
            float scale = zoom * 0.86f * Math.min(rect.width() / Math.max(max.x - min.x, 0.01f),
                    rect.height() / Math.max(max.y - min.y, 0.01f));
            float x = rect.x() + (rect.width() - scale * (min.x + max.x)) * 0.5f;
            float y = rect.y() + (rect.height() + scale * (min.y + max.y)) * 0.5f;
            for (var surface : surfaces) {
                for (int i = 0; i < 4; i++) {
                    var p = surface.corners[i];
                    long uv = surface.face.quad.packedUV(i);
                    target.addVertex(x + p.x * scale, y - p.y * scale, 0)
                            .setUv(UVPair.unpackU(uv), UVPair.unpackV(uv)).setColor(surface.face.color | 0xff000000);
                }
            }
        }
    }

    static TextureSetup texture(Minecraft client) {
        var atlas = client.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        return TextureSetup.singleTexture(atlas.getTextureView(), atlas.getSampler());
    }

    record Draw(Projection projection, float zoom, ImGuiMesh.Quad rect, TextureSetup textureSetup,
                ScreenRectangle scissorArea) implements GuiElementRenderState {
        @Override
        public RenderPipeline pipeline() {
            return RenderPipelines.GUI_TEXTURED;
        }

        @Override
        public ScreenRectangle bounds() {
            return scissorArea;
        }

        @Override
        public void buildVertices(VertexConsumer target) {
            projection.emit(target, rect, zoom);
        }
    }
}
