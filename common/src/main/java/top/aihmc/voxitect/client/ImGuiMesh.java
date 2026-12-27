// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import imgui.ImDrawData;
import net.minecraft.client.gui.navigation.ScreenRectangle;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Snapshot ImGui's shared scratch buffers before reading the next draw command. */
record ImGuiMesh(ByteBuffer vertices, int[] indices) {
    private static final int STRIDE = 20; // float2 position, float2 UV, RGBA8

    static ImGuiMesh snapshot(ImDrawData data, int list) {
        if (ImDrawData.sizeOfImDrawVert() != STRIDE) {
            throw new IllegalStateException("Unsupported ImDrawVert layout");
        }
        // Both accessors use the same scratch buffer, even within a single draw list.
        ByteBuffer vertices = copyVertices(data.getCmdListVtxBufferData(list));
        int[] indices = copyIndices(data.getCmdListIdxBufferData(list), ImDrawData.sizeOfImDrawIdx());
        return new ImGuiMesh(vertices, indices);
    }

    static ByteBuffer copyVertices(ByteBuffer source) {
        return ByteBuffer.allocate(source.remaining()).order(ByteOrder.nativeOrder()).put(source).flip();
    }

    static int[] copyIndices(ByteBuffer source, int size) {
        if (size != Short.BYTES && size != Integer.BYTES) {
            throw new IllegalArgumentException("Unsupported ImDrawIdx width: " + size);
        }
        int[] indices = new int[source.remaining() / size];
        if (size == Integer.BYTES) {
            source.asIntBuffer().get(indices);
        } else {
            for (int i = 0; i < indices.length; i++) {
                indices[i] = Short.toUnsignedInt(source.getShort());
            }
        }
        return indices;
    }

    static ScreenRectangle clip(float x0, float y0, float x1, float y1, float scale, int width, int height) {
        if (x1 <= x0 || y1 <= y0) {
            return null;
        }
        int left = Math.max(0, (int) Math.floor(x0 / scale));
        int top = Math.max(0, (int) Math.floor(y0 / scale));
        int right = Math.min(width, (int) Math.ceil(x1 / scale));
        int bottom = Math.min(height, (int) Math.ceil(y1 / scale));
        return right > left && bottom > top ? new ScreenRectangle(left, top, right - left, bottom - top) : null;
    }

    record Quad(float x, float y, float width, float height) {}

    Quad quad(int first, int base, float scale) {
        int topLeft = (base + indices[first]) * STRIDE;
        int bottomRight = (base + indices[first + 2]) * STRIDE;
        float x = vertices.getFloat(topLeft);
        float y = vertices.getFloat(topLeft + 4);
        return new Quad(x / scale, y / scale, (vertices.getFloat(bottomRight) - x) / scale,
                (vertices.getFloat(bottomRight + 4) - y) / scale);
    }

    void emit(VertexConsumer target, int first, int count, int base, float scale) {
        for (int i = first; i < first + count; i += 3) {
            int a = (base + indices[i]) * STRIDE;
            int b = (base + indices[i + 1]) * STRIDE;
            int c = (base + indices[i + 2]) * STRIDE;
            // The textured GUI buffer uses quads. Match vanilla winding even on antialiased edges,
            // then collapse the second triangle by repeating the last vertex.
            float ax = vertices.getFloat(a);
            float ay = vertices.getFloat(a + 4);
            float cross = (vertices.getFloat(b) - ax) * (vertices.getFloat(c + 4) - ay)
                    - (vertices.getFloat(c) - ax) * (vertices.getFloat(b + 4) - ay);
            int last = cross > 0 ? b : c;
            vertex(target, a, scale);
            vertex(target, cross > 0 ? c : b, scale);
            vertex(target, last, scale);
            vertex(target, last, scale);
        }
    }

    private void vertex(VertexConsumer target, int offset, float scale) {
        target.vertex(vertices.getFloat(offset) / scale, vertices.getFloat(offset + 4) / scale, 0)
                .uv(vertices.getFloat(offset + 8), vertices.getFloat(offset + 12))
                .color(vertices.get(offset + 16) & 255, vertices.get(offset + 17) & 255,
                        vertices.get(offset + 18) & 255, vertices.get(offset + 19) & 255).endVertex();
    }
}
