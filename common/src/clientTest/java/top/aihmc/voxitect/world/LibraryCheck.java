// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BlockTypes;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPOutputStream;

public final class LibraryCheck {
    private static final ClipboardOps.Options BLOCKS = new ClipboardOps.Options(false, false, false);
    private static ClipboardHolder original;

    private LibraryCheck() {}

    private static void check(boolean ok, Object where) {
        if (!ok) {
            throw new IllegalStateException("Library check failed at " + where);
        }
    }

    private static CompoundTag dimensions(int w, int h, int d) {
        var tag = new CompoundTag();
        tag.putShort("Width", (short) w);
        tag.putShort("Height", (short) h);
        tag.putShort("Length", (short) d);
        return tag;
    }

    private static void named(Path file, CompoundTag tag) throws IOException {
        try (var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)))) {
            out.writeByte(10);
            out.writeUTF("Schematic");
            tag.write(out);
        }
    }

    private static void sponge(Path file, int version, int w, int h, int d, byte[] data) throws IOException {
        var tag = dimensions(w, h, d);
        tag.putInt("Version", version);
        tag.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        tag.putIntArray("Offset", new int[]{-14, 60, 8});
        var meta = new CompoundTag();
        meta.putInt("WEOffsetX", -2);
        meta.putInt("WEOffsetY", 0);
        meta.putInt("WEOffsetZ", -1);
        if (data.length > 262144) {
            var payload = new byte[16 << 20];
            new java.util.Random(472).nextBytes(payload);
            meta.putByteArray("Fixture", payload);
        }
        tag.put("Metadata", meta);
        var palette = new CompoundTag();
        palette.putInt("minecraft:air", 0);
        palette.putInt("minecraft:stone_bricks", 1);
        palette.putInt("minecraft:red_concrete", 2);
        palette.putInt("minecraft:white_concrete", 3);
        palette.putInt("minecraft:sea_lantern", 4);
        tag.putInt("PaletteMax", palette.size());
        tag.put("Palette", palette);
        tag.putByteArray("BlockData", data);
        named(file, tag);
    }

    private static void legacy(Path root) throws IOException {
        byte[] arch = new byte[9 * 7 * 3];
        for (int y = 0; y < 7; y++) {
            for (int x = 0; x < 9; x++) {
                int side = Math.min(x, 8 - x);
                if (side < 2 || y >= 4 + Math.min(2, side - 2)) {
                    for (int z = 0; z < 3; z++) {
                        arch[(y * 3 + z) * 9 + x] = (byte) (side == 4 ? 4 : 1);
                    }
                }
            }
        }
        sponge(root.resolve("01-arch.schem"), 1, 9, 7, 3, arch);
        var beacon = new byte[5 * 5 * 12];
        for (int y = 0; y < 12; y++) {
            for (int z = 0; z < 5; z++) {
                for (int x = 0; x < 5; x++) {
                    int radius = Math.max(Math.abs(x - 2), Math.abs(z - 2));
                    if (radius <= 1 || y == 0 || y == 8 || y == 11) {
                        beacon[(y * 5 + z) * 5 + x] = (byte) (y == 9 || y == 10 ? 4 : y / 2 % 2 == 0 ? 2 : 3);
                    }
                }
            }
        }
        sponge(root.resolve("02-beacon.schem"), 2, 5, 12, 5, beacon);

        var wall = dimensions(10, 5, 2);
        var ids = new byte[100];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = (byte) (i < 80 || i % 2 == 0 ? 4 : 0);
        }
        wall.putString("Materials", "Alpha");
        wall.putByteArray("Blocks", ids);
        wall.putByteArray("Data", new byte[ids.length]);
        wall.put("Entities", new ListTag());
        wall.put("TileEntities", new ListTag());
        named(root.resolve("03-wall.schematic"), wall);
        Files.writeString(root.resolve("04-damaged.schem"), "invalid data");
        sponge(root.resolve("05-empty.schem"), 2, 2, 2, 2, new byte[8]);
        named(root.resolve("06-empty-side.schem"), dimensions(512, 512, 0));
        byte[] moreThanOldLimit = new byte[513 * 512];
        Arrays.fill(moreThanOldLimit, (byte) 1);
        sponge(root.resolve("08-wide.schem"), 2, 513, 1, 512, moreThanOldLimit);
        byte[] large = new byte[21 * 21 * 21];
        Arrays.fill(large, (byte) 1);
        sponge(root.resolve("07-dense.schem"), 2, 21, 21, 21, large);
    }

    static Selections.Snapshot cabin(EditContext ctx, BlockVector3 base) throws Exception {
        var selection = Selections.apply(ctx, new Box(base, base.add(8, 6, 6)));
        try (var edit = ctx.open()) {
            for (var p : ctx.session().getSelection(ctx.world())) {
                var v = p.subtract(base);
                int x = v.getX();
                int y = v.getY();
                int z = v.getZ();
                int roof = 6 - Math.abs(z - 3);
                var type = BlockTypes.AIR;
                if (y == roof) {
                    type = BlockTypes.RED_TERRACOTTA;
                } else if (x > 0 && x < 8 && z > 0 && z < 6 && y < roof) {
                    if (y == 0) {
                        type = BlockTypes.STONE_BRICKS;
                    } else if (x == 1 || x == 7 || z == 1 || z == 5) {
                        type = (x == 1 || x == 7) && (z == 1 || z == 5)
                                ? BlockTypes.SPRUCE_LOG : BlockTypes.BIRCH_PLANKS;
                        if (x == 4 && z == 5 && y < 3) {
                            type = BlockTypes.AIR;
                        } else if (y == 2 && (x == 2 || x == 6 || z == 3)) {
                            type = BlockTypes.LIGHT_BLUE_STAINED_GLASS;
                        }
                    }
                }
                edit.setBlock(p, type.getDefaultState());
            }
        }
        return selection;
    }

    private static SchematicFiles.Entry find(EditContext ctx, String path) throws IOException {
        return BlueprintLibrary.index(ctx).files().stream().filter(f -> f.path().equals(path)).findFirst().orElse(null);
    }

    public static void run(EditContext ctx) throws Exception {
        var root = BlueprintLibrary.root();
        Files.createDirectories(root.resolve("Houses/Loft"));
        Files.createDirectories(root.resolve("Converted"));
        var base = ctx.actor().getBlockIn().toVector().toBlockPoint().add(4, 0, 5);
        var selection = cabin(ctx, base);
        var anchor = base.add(4, 0, 5);
        ClipboardOps.copy(ctx, selection, base, BLOCKS);
        original = ctx.session().getClipboard();
        long start = System.nanoTime();
        var saved = BlueprintLibrary.save(ctx, selection, anchor, BLOCKS, "00-cabin", find(ctx, "00-cabin.schem"));
        var model = BlueprintLibrary.inspect(ctx, saved);
        check(model.bounds().equals(selection.bounds()) && model.origin().equals(anchor), model.bounds() + "/" + model.origin());
        check(model.format().equals("Sponge v2") && model.voxels().stream()
                .anyMatch(v -> v.point().equals(base.add(4, 6, 3)) && v.state().contains("red_terracotta")), "cabin");
        try {
            BlueprintLibrary.save(ctx, selection, base, BLOCKS, "00-cabin", null);
            throw new IllegalStateException("Unconfirmed overwrite");
        } catch (FileAlreadyExistsException expected) {
            BlueprintLibrary.check(ctx, model.revision());
        }
        long ms = (System.nanoTime() - start) / 1_000_000;
        for (var length : List.of(3, 16)) {
            var name = "concrete-road-9x" + length + ".schem";
            var file = root.resolve("Converted").resolve(name);
            try (var originalFile = LibraryCheck.class.getResourceAsStream("/fixtures/sponge-v3/" + name)) {
                Files.copy(originalFile, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            try {
                BlueprintLibrary.inspect(ctx, find(ctx, "Converted/" + name));
                throw new IllegalStateException("Unsupported Sponge v3 accepted " + name);
            } catch (IOException expected) {
                check(expected.getMessage().contains("Sponge v1/v2"), expected);
                System.out.println("LIBRARY_V3_REJECT PASS " + name);
            }
        }
        legacy(root);
        var arch = BlueprintLibrary.inspect(ctx, find(ctx, "01-arch.schem"));
        var beacon = BlueprintLibrary.inspect(ctx, find(ctx, "02-beacon.schem"));
        var old = BlueprintLibrary.inspect(ctx, find(ctx, "03-wall.schematic"));
        check(arch.format().equals("Sponge v1") && beacon.format().equals("Sponge v2"), "Sponge versions");
        check(old.format().equals("MCEdit") && old.blocks() == 90 && old.warning().contains("原点"), old.warning());
        check(old.voxels().get(0).state().contains("cobblestone"), "Legacy numeric mapping");
        var target = "Converted/arch.schem";
        var converted = BlueprintLibrary.convert(ctx, arch.revision(), target, find(ctx, target));
        var modern = BlueprintLibrary.inspect(ctx, converted);
        check(modern.format().equals("Sponge v2") && modern.origin().equals(arch.origin())
                && modern.bounds().equals(arch.bounds()) && modern.voxels().equals(arch.voxels()), "converted arch");
        BlueprintLibrary.check(ctx, arch.revision());
        String copy = "Houses/Loft/00-cabin.schem";
        BlueprintLibrary.convert(ctx, beacon.revision(), copy, find(ctx, copy));
        try {
            BlueprintLibrary.convert(ctx, model.revision(), saved.path(), saved);
            throw new IllegalStateException("Replaced original");
        } catch (IOException expected) {
            BlueprintLibrary.check(ctx, model.revision());
        }
        for (var invalid : List.of("04-damaged.schem", "06-empty-side.schem")) {
            try {
                BlueprintLibrary.inspect(ctx, find(ctx, invalid));
                throw new IllegalStateException("Bad file accepted " + invalid);
            } catch (IOException expected) {
                System.out.println("LIBRARY_REJECT " + invalid + " " + expected.getMessage());
            }
        }
        check(BlueprintLibrary.inspect(ctx, find(ctx, "05-empty.schem")).blocks() == 0, "air");
        var wide = find(ctx, "08-wide.schem");
        check(wide.size() > 16L << 20, "file fixture");
        var large = BlueprintLibrary.inspect(ctx, wide);
        check(large.blocks() == 513 * 512 && large.voxels().isEmpty(), "unlimited singleplayer");
        System.out.println("LARGE_LIBRARY PASS " + wide.size() + " bytes, " + large.blocks() + " blocks");
        var dense = BlueprintLibrary.inspect(ctx, find(ctx, "07-dense.schem"));
        check(dense.blocks() == 9261 && dense.voxels().isEmpty(), "model budget");
        var index = BlueprintLibrary.index(ctx);
        check(index.view(true, "", "00-cabin").size() == 2
                && index.view(false, "Houses/Loft", "00-cabin").size() == 1, index);
        System.out.println("LIBRARY_FILES PASS MCEdit + Sponge v1/v2, saved " + model.blocks()
                + " blocks, anchor " + anchor + " in " + ms + "ms including reread and overwrite rejection");
    }

    public static void verify(EditContext ctx) throws Exception {
        check(ctx.session().getClipboard() == original, "Clipboard changed");
        System.out.println("LIBRARY_CHECK PASS unchanged shared clipboard after browsing");
    }
}
