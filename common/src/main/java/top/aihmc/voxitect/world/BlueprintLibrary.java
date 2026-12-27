// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BlockTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import top.aihmc.voxitect.world.SchematicFiles.Entry;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipException;

import static com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat.SPONGE_SCHEMATIC;

/** WorldEdit readers and registry lookups execute in the integrated server's request. */
public final class BlueprintLibrary {
    public static final int MODEL_LIMIT = 8192;

    public record Voxel(BlockVector3 point, String state) {}
    public record Revision(Entry entry, long checksum) {}
    public record Model(Revision revision, String format, Box bounds, BlockVector3 origin,
                        int blocks, int blockEntities, int entities, boolean biomes,
                        List<Voxel> voxels, String warning) {}

    private record Source(Revision revision, BuiltInClipboardFormat format, CompoundTag metadata, Clipboard clip) {}

    private BlueprintLibrary() {}

    static Path root() throws IOException {
        var we = WorldEdit.getInstance();
        return Files.createDirectories(we.getWorkingDirectoryPath(we.getConfiguration().saveDir)).toRealPath();
    }

    public static SchematicFiles.Index index(EditContext ctx) throws IOException {
        Selections.permission(ctx, "schematic.list");
        return SchematicFiles.scan(root());
    }

    private static void authorize(EditContext ctx, String action) {
        if (!ctx.actor().hasPermission("worldedit.clipboard." + action)) {
            Selections.permission(ctx, "schematic." + action);
        }
    }

    private static long availableHeap() {
        var runtime = Runtime.getRuntime();
        return runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory();
    }

    private static byte[] contents(Path file) throws IOException {
        long size = Files.size(file);
        if (size > Integer.MAX_VALUE - 8 || size > availableHeap()) {
            throw new IOException("当前 Java 堆或字节数组无法容纳此蓝图文件");
        }
        return Files.readAllBytes(file);
    }

    private static Revision revision(Entry entry, byte[] bytes) {
        var crc = new CRC32();
        crc.update(bytes);
        return new Revision(entry, crc.getValue());
    }

    static void check(EditContext ctx, Revision expected) throws IOException {
        authorize(ctx, "load");
        Path path = SchematicFiles.resolve(root(), expected.entry);
        if (!revision(expected.entry, contents(path)).equals(expected)) {
            throw new IOException("蓝图内容已更改，请刷新后重新预览");
        }
    }

    private static CompoundTag preflight(byte[] bytes) throws IOException {
        CompoundTag root;
        try (var in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))) {
            root = NbtIo.read(in, new NbtAccounter(availableHeap()));
        } catch (RuntimeException invalid) {
            // 1.20.1 reports quota, depth and decoder failures as unchecked exceptions.
            throw new IOException("蓝图所需内存不足、嵌套过深或 NBT 无效", invalid);
        } catch (ZipException | EOFException corrupt) {
            throw new IOException("蓝图压缩数据损坏或不完整", corrupt);
        }
        var tag = root.contains("Schematic") ? root.getCompound("Schematic") : root;
        long volume = 1;
        for (String side : List.of("Width", "Height", "Length")) {
            volume *= Short.toUnsignedInt(tag.getShort(side));
        }
        if (volume == 0) {
            throw new IOException("蓝图损坏，尺寸无效");
        }
        checkCapacity(volume);
        return tag;
    }

    private static void checkCapacity(long volume) throws IOException {
        if (volume > Integer.MAX_VALUE - 8 || volume * Integer.BYTES > availableHeap()) {
            throw new IOException("当前 Java 堆或 WorldEdit 剪贴板无法容纳此蓝图");
        }
    }

    private static Source read(EditContext ctx, Entry entry) throws IOException {
        authorize(ctx, "load");
        var path = SchematicFiles.resolve(root(), entry);
        var bytes = contents(path);
        var metadata = preflight(bytes);
        if (metadata.getInt("Version") > 2) {
            throw new IOException("当前 WorldEdit 仅支持 Sponge v1/v2，请使用适合 1.20.1 的蓝图");
        }
        if (!(ClipboardFormats.findByFile(path.toFile()) instanceof BuiltInClipboardFormat format)) {
            throw new IOException("蓝图损坏或格式暂不支持");
        }
        try (var reader = format.getReader(new ByteArrayInputStream(bytes))) {
            return new Source(revision(entry, bytes), format, metadata, reader.read());
        }
    }

    static Clipboard load(EditContext ctx, Revision expected) throws IOException {
        var source = read(ctx, expected.entry);
        if (!source.revision.equals(expected)) {
            throw new IOException("蓝图内容已更改，请刷新后重新预览");
        }
        return source.clip;
    }

    public static Edits.Preview preview(EditContext ctx, Selections.Snapshot expected, Revision file,
                                       BlockVector3 origin, Placement placement, ClipboardOps.Options options)
            throws Exception {
        Edits.check(expected.sameSelection(Selections.read(ctx)));
        var holder = new ClipboardHolder(load(ctx, file));
        var request = new ClipboardOps.Request(ClipboardOps.Mode.PASTE, origin, placement, options, null);
        try (var edit = ctx.open()) {
            return ClipboardOps.prepare(ctx, edit, holder, request, (current, writer) -> {
                Edits.check(expected.sameSelection(Selections.read(current)));
                check(current, file);
            });
        }
    }

    private static String warnings(Source source, int blockEntities) {
        var tag = source.metadata;
        var notes = new ArrayList<String>();
        if (source.format == BuiltInClipboardFormat.MCEDIT_SCHEMATIC) {
            notes.add("MCEdit 旧数字 ID 映射可能丢失状态和模组内容");
            if (!tag.contains("WEOriginX") || !tag.contains("WEOffsetX")) {
                notes.add("缺少旧版原点或偏移，按读取器默认值定位");
            }
        } else {
            if (!tag.contains("Offset")) {
                notes.add("缺少 Offset，按默认偏移定位");
            }
            int unknown = 0;
            for (var state : tag.getCompound("Palette").getAllKeys()) {
                int bracket = state.indexOf('[');
                var id = ResourceLocation.tryParse(bracket < 0 ? state : state.substring(0, bracket));
                if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
                    unknown++;
                }
            }
            if (unknown > 0) {
                notes.add(unknown + " 项旧版或未知方块，可能被替换");
            }
        }
        int tiles = tag.getList("BlockEntities", net.minecraft.nbt.Tag.TAG_COMPOUND).size() + tag.getList("TileEntities", net.minecraft.nbt.Tag.TAG_COMPOUND).size();
        if (tiles != blockEntities) {
            notes.add("方块实体 " + tiles + " → " + blockEntities);
        }
        int entities = tag.getList("Entities", net.minecraft.nbt.Tag.TAG_COMPOUND).size();
        if (entities != source.clip.getEntities().size()) {
            notes.add("普通实体 " + entities + " → " + source.clip.getEntities().size());
        }
        return String.join(" · ", notes);
    }

    public static Model inspect(EditContext ctx, Entry entry) throws IOException {
        var source = read(ctx, entry);
        var clip = source.clip;
        var samples = new ArrayList<Voxel>();
        int nonAir = 0;
        int tiles = 0;
        for (var point : clip.getRegion()) {
            var block = clip.getFullBlock(point);
            if (block.getNbtData() != null) {
                tiles++;
            }
            if (!block.getBlockType().getMaterial().isAir() && block.getBlockType() != BlockTypes.STRUCTURE_VOID
                    && ++nonAir <= MODEL_LIMIT) {
                samples.add(new Voxel(point, block.toImmutableState().getAsString()));
            }
        }
        String format = switch (source.format) {
            case MCEDIT_SCHEMATIC -> "MCEdit";
            case SPONGE_SCHEMATIC -> "Sponge v" + source.metadata.getInt("Version");
        };
        return new Model(source.revision, format, new Box(clip.getMinimumPoint(), clip.getMaximumPoint()),
                clip.getOrigin(), nonAir, tiles, clip.getEntities().size(), clip.hasBiomes(),
                nonAir > MODEL_LIMIT ? List.of() : List.copyOf(samples), warnings(source, tiles));
    }

    public static Entry save(EditContext ctx, Selections.Snapshot selection, BlockVector3 origin,
                             ClipboardOps.Options options, String name, Entry overwrite) throws Exception {
        authorize(ctx, "save");
        Selections.permission(ctx, "clipboard.copy");
        var region = Selections.forExport(ctx, selection);
        checkCapacity(selection.bounds().volume());
        try (var edit = ctx.open()) {
            var clip = ClipboardOps.capture(edit, region, origin, options).getClipboard();
            return write(ctx, clip, name, overwrite, null);
        }
    }

    public static Entry convert(EditContext ctx, Revision source, String name, Entry overwrite) throws IOException {
        authorize(ctx, "save");
        return write(ctx, load(ctx, source), name, overwrite, source.entry);
    }

    private static Entry write(EditContext ctx, Clipboard clip, String name, Entry overwrite, Entry source)
            throws IOException {
        var root = root();
        var file = SchematicFiles.output(root, name);
        var temp = Files.createTempFile(file.getParent(), ".voxitect-", ".tmp");
        try {
            try (var stream = Files.newOutputStream(temp);
                 var writer = SPONGE_SCHEMATIC.getWriter(stream)) {
                writer.write(clip);
            }
            preflight(contents(temp));
            if (overwrite == null) {
                Files.move(temp, file);
            } else {
                Selections.permission(ctx, "schematic.delete");
                if (!SchematicFiles.resolve(root, overwrite).equals(file)
                        || source != null && Files.isSameFile(file, SchematicFiles.resolve(root, source))) {
                    throw new IOException("请使用不同于源文件的新名称");
                }
                var existing = preflight(contents(file));
                if (existing.getInt("Version") != 2 || ClipboardFormats.findByFile(file.toFile()) != SPONGE_SCHEMATIC) {
                    throw new IOException("保留旧格式及未知文件，请另存为新名称");
                }
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return SchematicFiles.describe(root, file);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
