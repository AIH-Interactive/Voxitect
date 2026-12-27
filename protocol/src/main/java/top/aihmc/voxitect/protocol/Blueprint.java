// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A block-only schematic in Sponge order (X changes first, then Z, then Y). */
public final class Blueprint {
    public record Limits(long bytes, long cells) {
        public static final Limits UNLIMITED = new Limits(Long.MAX_VALUE, Long.MAX_VALUE);

        public Limits {
            if (bytes <= 0 || cells <= 0) throw new IllegalArgumentException("蓝图限制必须为正整数");
        }

        private static long freeHeap() {
            var runtime = Runtime.getRuntime();
            return runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory();
        }

        public void checkBytes(long count) {
            if (count <= 0 || count > bytes) throw new IllegalArgumentException("蓝图文件为空或超过 " + bytes + " 字节");
            if (count > Integer.MAX_VALUE - 8 || count > freeHeap()) {
                throw new IllegalArgumentException("文件超过当前可用内存或字节数组容量");
            }
        }

        public int volume(int width, int height, int length) {
            if (width < 1 || height < 1 || length < 1 || width > 65535 || height > 65535 || length > 65535) {
                throw new IllegalArgumentException("蓝图尺寸超出 Sponge 格式范围");
            }
            long size = (long) width * height * length;
            if (size > cells) throw new IllegalArgumentException("蓝图超过 " + cells + " 格");
            if (size > Integer.MAX_VALUE - 8 || size * Integer.BYTES > freeHeap()) {
                throw new IllegalArgumentException("当前内存或数组无法容纳这份蓝图");
            }
            return (int) size;
        }

        long expanded() {
            // Enough for the block varints plus bounded metadata. Privileged transfers still obey JVM capacity.
            long budget = Math.min(cells, Integer.MAX_VALUE) * 5 + (16L << 20);
            return Math.min(budget, freeHeap());
        }
    }

    private final int format;
    private final int dataVersion;
    private final int width;
    private final int height;
    private final int length;
    private final Cell offset;
    private final List<String> palette;
    private final int[] indices;

    public Blueprint(int format, int dataVersion, int width, int height, int length,
                     Cell offset, List<String> palette, int[] indices) {
        if (format < 1 || format > 3 || dataVersion < 0 || palette.isEmpty() || palette.size() > 65536
                || indices.length != Limits.UNLIMITED.volume(width, height, length)) {
            throw new IllegalArgumentException("蓝图尺寸、版本或调色板无效");
        }
        this.format = format;
        this.dataVersion = dataVersion;
        this.width = width;
        this.height = height;
        this.length = length;
        this.offset = offset;
        this.palette = List.copyOf(palette);
        for (int index : indices) {
            if (index < 0 || index >= palette.size()) throw new IllegalArgumentException("蓝图调色板索引错误");
        }
        this.indices = indices.clone();
    }

    public int format() { return format; }
    public int dataVersion() { return dataVersion; }
    public int width() { return width; }
    public int height() { return height; }
    public int length() { return length; }
    public Cell offset() { return offset; }
    public List<String> palette() { return palette; }
    public int volume() { return indices.length; }
    public int index(int i) { return indices[i]; }
    public String state(int i) { return palette.get(indices[i]); }

    public Cell point(int i) {
        return new Cell(i % width, i / width / length, i / width % length);
    }

    public static boolean visible(String state) {
        return switch (state) {
            case "minecraft:air", "minecraft:cave_air", "minecraft:void_air", "minecraft:structure_void" -> false;
            default -> true;
        };
    }

    public Map<Cell, String> model() {
        var model = new LinkedHashMap<Cell, String>();
        int count = 0;
        for (int i = 0; i < volume(); i++) if (visible(state(i))) count++;
        int seen = 0;
        for (int i = 0; i < volume() && model.size() < Samples.MAX; i++) {
            if (!visible(state(i)) || (long) seen++ * Samples.MAX < (long) model.size() * count) continue;
            model.put(point(i), state(i));
        }
        return model;
    }
}
