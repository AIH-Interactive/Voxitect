// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.nio.BufferOverflowException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** The entire custom payload body. Fabric and Bukkit use exactly the same bytes. */
public record Message(Op op, long request, long session, long revision, Map<String, String> fields, byte[] data) {
    public static final String CHANNEL = "voxitect:bridge";
    public static final int LIMIT = 24 * 1024;
    private static final int MAGIC = 0x56584D50;
    private static final int MAJOR = 1;
    private static final int MINOR = 0;
    private static final int MAX_FIELDS = 64;

    public enum Op {
        OFFER(1), HELLO(2), WELCOME(3), OPEN(4), CLOSE(5), ERROR(6), STATE(7), INVALIDATE(8),
        SELECT(10), CLEAR(11), ANALYZE(12), MATERIALS(13), SAMPLE(14),
        PREVIEW(20), CONFIRM(21), CANCEL(22), STEP(23), UNDO(24), REDO(25), STATUS(26), RESULT(27), QUEUED(28),
        COPY(30), HISTORY(31), LIST(40), MODEL(41), SAVE(42), LOAD(43), DELETE(44),
        BEGIN(50), CHUNK(51), ACK(52), FINISH(53), ABORT(54), TOOL(55);

        private final int code;

        Op(int code) {
            this.code = code;
        }

        static Op parse(int code) {
            for (var op : values()) {
                if (op.code == code) return op;
            }
            throw new IllegalArgumentException("未知的操作码");
        }
    }

    public Message {
        Objects.requireNonNull(op);
        if (fields.size() > MAX_FIELDS || data.length > LIMIT || request < 0 || revision < 0) {
            throw new IllegalArgumentException("无效的消息大小或序号");
        }
        fields = Map.copyOf(fields);
        data = data.clone();
    }

    public static Message of(Op op, long request, long session, long revision, Map<String, String> fields) {
        return new Message(op, request, session, revision, fields, new byte[0]);
    }

    @Override
    public byte[] data() {
        return data.clone();
    }

    public String require(String name) {
        String value = fields.get(name);
        if (value == null) throw new IllegalArgumentException("缺少字段 " + name);
        return value;
    }

    public String get(String name, String fallback) {
        return fields.getOrDefault(name, fallback);
    }

    public byte[] encode() {
        var buffer = ByteBuffer.allocate(LIMIT);
        try {
            buffer.putInt(MAGIC).put((byte) MAJOR).put((byte) MINOR).put((byte) op.code)
                    .putLong(request).putLong(session).putLong(revision).put((byte) fields.size());
            for (var entry : fields.entrySet()) {
                write(buffer, entry.getKey());
                write(buffer, entry.getValue());
            }
            buffer.putShort((short) data.length).put(data);
            return java.util.Arrays.copyOf(buffer.array(), buffer.position());
        } catch (BufferOverflowException overflow) {
            throw new IllegalArgumentException("消息超过单帧限制", overflow);
        }
    }

    public static Message decode(byte[] packet) {
        if (packet.length > LIMIT) throw new IllegalArgumentException("消息超过单帧限制");
        var buffer = ByteBuffer.wrap(packet);
        try {
            if (buffer.getInt() != MAGIC || buffer.get() != MAJOR) {
                throw new IllegalArgumentException("Voxitect 协议版本不兼容");
            }
            buffer.get(); // Minor revisions only add negotiated operations.
            var op = Op.parse(Byte.toUnsignedInt(buffer.get()));
            long request = buffer.getLong();
            long session = buffer.getLong();
            long revision = buffer.getLong();
            int count = Byte.toUnsignedInt(buffer.get());
            if (count > MAX_FIELDS) throw new IllegalArgumentException("字段过多");
            var fields = new HashMap<String, String>();
            for (int i = 0; i < count; i++) {
                if (fields.put(read(buffer), read(buffer)) != null) {
                    throw new IllegalArgumentException("重复字段");
                }
            }
            int size = Short.toUnsignedInt(buffer.getShort());
            if (buffer.remaining() != size) throw new IllegalArgumentException("消息长度不匹配");
            byte[] data = new byte[size];
            buffer.get(data);
            return new Message(op, request, session, revision, fields, data);
        } catch (BufferUnderflowException | CharacterCodingException malformed) {
            throw new IllegalArgumentException("无效的协议数据", malformed);
        }
    }

    private static void write(ByteBuffer buffer, String text) {
        if (text.length() > LIMIT) throw new IllegalArgumentException("字段过长");
        var bytes = text.getBytes(StandardCharsets.UTF_8);
        buffer.putShort((short) bytes.length).put(bytes);
    }

    private static String read(ByteBuffer buffer) throws CharacterCodingException {
        int size = Short.toUnsignedInt(buffer.getShort());
        if (size > buffer.remaining()) throw new BufferUnderflowException();
        String value = StandardCharsets.UTF_8.newDecoder().decode(buffer.slice(buffer.position(), size)).toString();
        buffer.position(buffer.position() + size);
        return value;
    }
}
