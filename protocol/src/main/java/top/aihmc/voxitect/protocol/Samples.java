// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** Server-to-client preview only. Never interpreted as an edit request. */
public final class Samples {
    public static final int MAX = 1024;
    private static final int CAPACITY = 19 * 1024;
    private static final int MAX_ID = 512;

    private Samples() {}

    public static byte[] encode(Map<Cell, String> blocks) {
        var buffer = ByteBuffer.allocate(CAPACITY);
        var indices = new LinkedHashMap<String, Integer>();
        buffer.putShort((short) 0);
        int count = 0;
        int seen = 0;
        for (var entry : blocks.entrySet()) {
            if (count >= MAX || buffer.remaining() < 14) break;
            if ((long) seen++ * MAX < (long) count * blocks.size()) continue;
            var point = entry.getKey();
            var state = entry.getValue();
            var index = indices.get(state);
            byte[] name = null;
            if (index == null) {
                name = state.getBytes(StandardCharsets.UTF_8);
                if (name.length > MAX_ID || buffer.remaining() < 16 + name.length) continue;
                index = indices.size();
                indices.put(state, index);
            }
            buffer.putInt(point.x()).putInt(point.y()).putInt(point.z()).putShort(index.shortValue());
            if (name != null) buffer.putShort((short) name.length).put(name);
            count++;
        }
        buffer.putShort(0, (short) count);
        return Arrays.copyOf(buffer.array(), buffer.position());
    }

    public static Map<Cell, String> decode(byte[] bytes) {
        if (bytes.length == 0) return Map.of();
        if (bytes.length > CAPACITY) throw new IllegalArgumentException("预览超过预算");
        var buffer = ByteBuffer.wrap(bytes);
        var blocks = new LinkedHashMap<Cell, String>();
        var states = new ArrayList<String>();
        try {
            int count = Short.toUnsignedInt(buffer.getShort());
            if (count > MAX) throw new IllegalArgumentException("预览样本过多");
            for (int i = 0; i < count; i++) {
                var point = new Cell(buffer.getInt(), buffer.getInt(), buffer.getInt());
                int index = Short.toUnsignedInt(buffer.getShort());
                if (index > states.size()) throw new IllegalArgumentException("无效的预览调色板");
                if (index == states.size()) {
                    int size = Short.toUnsignedInt(buffer.getShort());
                    if (size == 0 || size > MAX_ID || size > buffer.remaining()) {
                        throw new IllegalArgumentException("无效的方块状态");
                    }
                    states.add(StandardCharsets.UTF_8.newDecoder().decode(buffer.slice(buffer.position(), size)).toString());
                    buffer.position(buffer.position() + size);
                }
                if (blocks.put(point, states.get(index)) != null) throw new IllegalArgumentException("重复预览点");
            }
            if (buffer.hasRemaining()) throw new IllegalArgumentException("预览长度不一致");
            return java.util.Collections.unmodifiableMap(blocks);
        } catch (BufferUnderflowException | CharacterCodingException invalid) {
            throw new IllegalArgumentException("损坏的预览", invalid);
        }
    }
}
