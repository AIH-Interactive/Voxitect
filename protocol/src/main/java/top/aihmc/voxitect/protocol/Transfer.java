// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

/** Stop-and-wait transfer for one session. Receivers allocate only as actual chunks arrive. */
public final class Transfer {
    public static final int CHUNK = 19 * 1024;
    private static final long TIMEOUT = 30_000_000_000L;
    private final int total;
    private final String hash;
    private final byte[] source;
    private final ByteArrayOutputStream buffer;
    private long touched = System.nanoTime();
    private int next;

    private Transfer(int total, String hash, byte[] source) {
        this.total = total;
        this.hash = hash;
        this.source = source;
        buffer = source == null ? new ByteArrayOutputStream(Math.min(total, CHUNK)) : null;
    }

    public static String digest(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("缺少 SHA-256", unavailable);
        }
    }

    public static Transfer sending(byte[] data) {
        if (data.length == 0) throw new IllegalArgumentException("文件为空");
        return new Transfer(data.length, digest(data), data);
    }

    public static Transfer receiving(int total, String hash, Blueprint.Limits limits) {
        limits.checkBytes(total);
        if (!hash.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("文件摘要无效");
        return new Transfer(total, hash, null);
    }

    public String hash() { return hash; }
    public int total() { return total; }
    public int next() { return next; }
    public boolean receiving() { return buffer != null; }
    public boolean expired() { return System.nanoTime() - touched > TIMEOUT; }
    public int chunks() { return 1 + (total - 1) / CHUNK; }

    private void check(int i) {
        if (expired() || i < 0 || i >= chunks()) throw new IllegalArgumentException("分片超时或编号无效");
        touched = System.nanoTime();
    }

    public byte[] slice(int i) {
        check(i);
        if (source == null) throw new IllegalArgumentException("传输方向错误");
        int from = i * CHUNK;
        return Arrays.copyOfRange(source, from, from + Math.min(total - from, CHUNK));
    }

    public void append(int i, byte[] bytes) {
        check(i);
        if (buffer == null || i != next || bytes.length != Math.min(total - buffer.size(), CHUNK)) {
            throw new IllegalArgumentException("分片丢失、重复或长度不符");
        }
        buffer.writeBytes(bytes);
        next++;
    }

    public byte[] finish() {
        if (expired() || buffer == null || buffer.size() != total) throw new IllegalArgumentException("文件传输未完成");
        var bytes = buffer.toByteArray();
        if (!hash.equals(digest(bytes))) throw new IllegalArgumentException("蓝图文件校验失败");
        return bytes;
    }
}
