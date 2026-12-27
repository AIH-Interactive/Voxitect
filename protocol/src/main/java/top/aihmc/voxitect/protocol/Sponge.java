// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Data-only Sponge reader for the optional-WE client and both server platforms. */
public final class Sponge {
    private Sponge() {}

    public static Blueprint read(byte[] bytes, Blueprint.Limits limits) throws IOException {
        limits.checkBytes(bytes.length);
        try (var gzip = new GZIPInputStream(new ByteArrayInputStream(bytes));
             var bounded = new Bounded(gzip, limits.expanded());
             var data = new DataInputStream(new BufferedInputStream(bounded))) {
            var reader = new Reader(data, limits);
            if (data.readUnsignedByte() != 10) throw new IOException("需要 Sponge NBT 复合标签");
            String name = data.readUTF();
            if (!name.isEmpty() && !name.equals("Schematic")) throw new IOException("不是 Sponge 蓝图");
            reader.compound(Section.ROOT, 0);
            if (data.read() != -1) throw new IOException("蓝图包含多余数据");
            return reader.build();
        }
    }

    private static final class Bounded extends FilterInputStream {
        private long remaining;

        Bounded(InputStream source, long remaining) {
            super(source);
            this.remaining = remaining;
        }

        private void decrement(long count) throws IOException {
            remaining -= count;
            if (remaining < 0) throw new IOException("蓝图解压后数据量过大");
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value >= 0) decrement(1);
            return value;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int read = super.read(b, off, len);
            if (read > 0) decrement(read);
            return read;
        }

        @Override
        public long skip(long count) throws IOException {
            long skipped = super.skip(Math.min(remaining + 1, count));
            decrement(skipped);
            return skipped;
        }
    }

    private enum Section { ROOT, SCHEMATIC, META, WORLD_EDIT, BLOCKS, PALETTE, UNKNOWN }

    private static final class Reader {
        private final DataInputStream in;
        private final Blueprint.Limits limits;
        private int width;
        private int height;
        private int length;
        private int version;
        private int dataVersion;
        private int tags;
        private int paletteMax = -1;
        private boolean nested;
        private boolean blockGroup;
        private final Map<Integer, String> palette = new HashMap<>();
        private byte[] indices;
        private final int[] oldOffset = new int[3];
        private Cell offset = new Cell(0, 0, 0);

        Reader(DataInputStream in, Blueprint.Limits limits) {
            this.in = in;
            this.limits = limits;
        }

        private static void expect(boolean valid) throws IOException {
            if (!valid) throw new IOException("Sponge 标签、版本或数组长度无效");
        }

        private int size() throws IOException {
            int length = in.readInt();
            expect(length >= 0);
            return length;
        }

        private void compound(Section section, int depth) throws IOException {
            expect(depth <= 32);
            var names = new HashSet<String>();
            for (int type; (type = in.readUnsignedByte()) != 0;) {
                var name = in.readUTF();
                expect(++tags <= 131072 && name.length() <= 512 && names.add(name));
                if (section == Section.PALETTE) {
                    expect(type == 3 && !name.isBlank() && palette.size() < 65536);
                    int id = in.readInt();
                    expect(id >= 0 && id < 65536 && palette.put(id, name) == null);
                } else if (section == Section.META && name.matches("WEOffset[XYZ]")) {
                    expect(type == 3);
                    oldOffset[name.charAt(8) - 'X'] = in.readInt();
                } else if (section == Section.META && name.equals("WorldEdit")) {
                    expect(type == 10);
                    compound(Section.WORLD_EDIT, depth + 1);
                } else if (section == Section.WORLD_EDIT && name.equals("Offset")) {
                    expect(type == 11 && size() == 3);
                    for (int i = 0; i < 3; i++) oldOffset[i] = in.readInt();
                } else if (section == Section.ROOT && name.equals("Schematic")) {
                    expect(type == 10 && names.size() == 1);
                    nested = true;
                    compound(Section.SCHEMATIC, depth + 1);
                } else if (section == Section.ROOT || section == Section.SCHEMATIC || section == Section.BLOCKS) {
                    expect(section != Section.ROOT || !nested);
                    field(section, name, type, depth);
                } else {
                    skip(type, depth);
                }
            }
        }

        private void field(Section section, String name, int type, int depth) throws IOException {
            switch (name) {
                case "Version", "DataVersion", "PaletteMax" -> {
                    expect(section != Section.BLOCKS && type == 3);
                    int n = in.readInt();
                    if (name.equals("Version")) version = n;
                    else if (name.equals("DataVersion")) dataVersion = n;
                    else paletteMax = n;
                }
                case "Width", "Height", "Length" -> {
                    expect(section != Section.BLOCKS && type == 2);
                    int n = in.readUnsignedShort();
                    if (name.equals("Width")) width = n;
                    else if (name.equals("Height")) height = n;
                    else length = n;
                }
                case "Offset" -> {
                    expect(section != Section.BLOCKS && type == 11 && size() == 3);
                    offset = new Cell(in.readInt(), in.readInt(), in.readInt());
                }
                case "Metadata" -> {
                    expect(type == 10 && section != Section.BLOCKS);
                    compound(Section.META, depth + 1);
                }
                case "Blocks" -> {
                    if (type == 7) throw new IOException("MCEdit 数字 ID 需要先在单机中核对并转换");
                    expect(type == 10 && section != Section.BLOCKS && palette.isEmpty() && indices == null);
                    blockGroup = true;
                    compound(Section.BLOCKS, depth + 1);
                }
                case "BlockData", "Data" -> {
                    expect(type == 7 && indices == null && name.equals(section == Section.BLOCKS ? "Data" : "BlockData"));
                    int bytes = size();
                    expect(bytes > 0 && bytes <= limits.expanded());
                    indices = in.readNBytes(bytes);
                    expect(indices.length == bytes);
                }
                case "Palette" -> {
                    expect(type == 10 && palette.isEmpty() && blockGroup == (section == Section.BLOCKS));
                    compound(Section.PALETTE, depth + 1);
                }
                case "BlockEntities", "Entities", "TileEntities" -> {
                    expect(type == 9);
                    in.readUnsignedByte();
                    if (size() != 0) throw new IOException("远程蓝图暂不支持实体和方块实体，请另存纯方块蓝图");
                }
                case "Biomes", "BiomeData", "BiomePalette" -> throw new IOException("远程蓝图暂不支持生物群系");
                default -> throw new IOException("无法无损读取蓝图字段 " + name);
            }
        }

        private void skip(int type, int depth) throws IOException {
            expect(depth <= 32);
            switch (type) {
                case 1 -> in.readByte();
                case 2 -> in.readShort();
                case 3, 5 -> in.readInt();
                case 4, 6 -> in.readLong();
                case 7 -> in.skipNBytes(size());
                case 8 -> in.skipNBytes(in.readUnsignedShort());
                case 9 -> {
                    int item = in.readUnsignedByte();
                    int count = size();
                    expect(count <= 131072 - tags);
                    tags += count;
                    for (int i = 0; i < count; i++) skip(item, depth + 1);
                }
                case 10 -> compound(Section.UNKNOWN, depth + 1);
                case 11 -> in.skipNBytes(4L * size());
                case 12 -> in.skipNBytes(8L * size());
                default -> throw new IOException("NBT 标签类型无效");
            }
        }

        private Blueprint build() throws IOException {
            expect(version >= 1 && version <= 3 && blockGroup == (version == 3) && dataVersion >= 0);
            expect(indices != null && !palette.isEmpty() && (paletteMax == -1 || paletteMax == palette.size()));
            int volume = limits.volume(width, height, length);
            expect(indices.length >= volume && indices.length <= 3L * volume);
            var states = new String[palette.size()];
            for (var entry : palette.entrySet()) {
                expect(entry.getKey() < states.length);
                states[entry.getKey()] = entry.getValue();
            }
            int[] values = new int[volume];
            int position = 0;
            for (int i = 0; i < volume; i++) {
                int id = 0;
                for (int shift = 0; ; shift += 7) {
                    expect(shift <= 14 && position < indices.length);
                    int b = Byte.toUnsignedInt(indices[position++]);
                    id |= (b & 127) << shift;
                    if (b < 128) break;
                }
                expect(id < states.length);
                values[i] = id;
            }
            expect(position == indices.length);
            if (version != 3) offset = new Cell(oldOffset[0], oldOffset[1], oldOffset[2]);
            return new Blueprint(version, dataVersion, width, height, length, offset, Arrays.asList(states), values);
        }
    }

    public static byte[] write(Blueprint source, int format, Blueprint.Limits limits) throws IOException {
        if (format != 2 && format != 3) throw new IOException("仅能写入 Sponge v2 或 v3");
        limits.volume(source.width(), source.height(), source.length());
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            boolean modern = format == 3;
            tag(out, 10, modern ? "" : "Schematic");
            if (modern) tag(out, 10, "Schematic");
            integer(out, "Version", format);
            integer(out, "DataVersion", source.dataVersion());
            tag(out, 2, "Width");
            out.writeShort(source.width());
            tag(out, 2, "Height");
            out.writeShort(source.height());
            tag(out, 2, "Length");
            out.writeShort(source.length());
            tag(out, 11, "Offset");
            out.writeInt(3);
            out.writeInt(modern ? source.offset().x() : 0);
            out.writeInt(modern ? source.offset().y() : 0);
            out.writeInt(modern ? source.offset().z() : 0);
            if (modern) {
                tag(out, 10, "Blocks");
            } else {
                tag(out, 10, "Metadata");
                integer(out, "WEOffsetX", source.offset().x());
                integer(out, "WEOffsetY", source.offset().y());
                integer(out, "WEOffsetZ", source.offset().z());
                out.writeByte(0);
                integer(out, "PaletteMax", source.palette().size());
            }
            tag(out, 10, "Palette");
            for (int i = 0; i < source.palette().size(); i++) integer(out, source.palette().get(i), i);
            out.writeByte(0);
            tag(out, 7, modern ? "Data" : "BlockData");
            long length = 0;
            for (int i = 0; i < source.volume(); i++) {
                int id = source.index(i);
                length += id < 128 ? 1 : id < 16384 ? 2 : 3;
            }
            if (length > Integer.MAX_VALUE) throw new IOException("方块数据超出 NBT 格式范围");
            out.writeInt((int) length);
            for (int i = 0; i < source.volume(); i++) {
                int id = source.index(i);
                while (id >= 128) {
                    out.writeByte((id & 127) | 128);
                    id >>>= 7;
                }
                out.writeByte(id);
            }
            tag(out, 9, "BlockEntities");
            out.writeByte(10);
            out.writeInt(0);
            out.writeByte(0);
            if (modern) out.writeShort(0);
        }
        limits.checkBytes(bytes.size());
        return bytes.toByteArray();
    }

    private static void tag(DataOutputStream out, int type, String name) throws IOException {
        out.writeByte(type);
        out.writeUTF(name);
    }

    private static void integer(DataOutputStream out, String name, int value) throws IOException {
        tag(out, 3, name);
        out.writeInt(value);
    }
}
