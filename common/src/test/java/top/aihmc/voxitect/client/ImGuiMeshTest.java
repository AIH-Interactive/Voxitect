// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

class ImGuiMeshTest {
    @Test
    void copiesSharedBufferAndPreservesUvsTintAndCommandOffsets() {
        ByteBuffer source = ByteBuffer.allocate(80).order(ByteOrder.nativeOrder());
        source.position(20);
        for (int[] point : new int[][]{{20, 10}, {40, 10}, {40, 30}}) {
            source.putFloat(point[0]).putFloat(point[1]).putFloat(0.25f).putFloat(0.75f);
            source.putInt(0x80402010);
        }
        source.flip();
        ByteBuffer vertices = ImGuiMesh.copyVertices(source);
        source.clear();
        source.putShort((short) 99).putShort((short) 0).putShort((short) 1).putShort((short) 2);
        source.flip();
        ImGuiMesh mesh = new ImGuiMesh(vertices, ImGuiMesh.copyIndices(source, 2));

        try (ByteBufferBuilder buffer = new ByteBufferBuilder(128)) {
            BufferBuilder builder = new BufferBuilder(buffer, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            mesh.emit(builder, 1, 3, 1, 2);
            try (MeshData data = builder.buildOrThrow()) {
                assertEquals(4, data.drawState().vertexCount());
                ByteBuffer result = data.vertexBuffer().order(ByteOrder.nativeOrder());
                for (int[] point : new int[][]{{10, 5}, {20, 15}, {20, 5}, {20, 5}}) {
                    assertEquals(point[0], result.getFloat());
                    assertEquals(point[1], result.getFloat());
                    assertEquals(0, result.getFloat());
                    assertEquals(0.25f, result.getFloat());
                    assertEquals(0.75f, result.getFloat());
                    assertEquals(0x80402010, result.getInt());
                }
            }
        }
    }

    @Test
    void indicesAreUnsignedAndIndependentOfNativeScratchBuffer() {
        ByteBuffer source = ByteBuffer.allocate(4).order(ByteOrder.nativeOrder());
        source.putShort((short) 0xffff).putShort((short) 0x8000).flip();
        int[] indices = ImGuiMesh.copyIndices(source, 2);
        source.clear().putInt(72000).flip();
        assertArrayEquals(new int[]{65535, 32768}, indices);
        assertArrayEquals(new int[]{72000}, ImGuiMesh.copyIndices(source, 4));
        assertThrows(IllegalArgumentException.class, () -> ImGuiMesh.copyIndices(source, 1));
    }

    @Test
    void clipRoundsOutAndNeverExtendsOutsideGui() {
        assertEquals(new ScreenRectangle(0, 2, 41, 38),
                ImGuiMesh.clip(-10, 5, 81, 200, 2, 80, 40));
        assertNull(ImGuiMesh.clip(161, 10, 180, 40, 2, 80, 40));
        assertNull(ImGuiMesh.clip(5, 2, 5, 9, 2, 80, 40));
    }
}
