// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.world.block.BlockTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;

import java.nio.file.Files;
import java.util.List;
import java.util.Set;

public final class ComparisonCheck {
    private ComparisonCheck() {}

    private static void check(boolean valid, Object detail) {
        if (!valid) {
            throw new IllegalStateException("F12 comparison " + detail);
        }
    }

    private static BlockPos pos(BlockVector3 point) {
        return new BlockPos(point.x(), point.y(), point.z());
    }

    private static void archive(EditContext ctx, ServerLevel level, BlockVector3 base) throws Exception {
        for (int x = 0; x < 6; x++) {
            level.setBlockAndUpdate(pos(base.add(x, 0, 0)), Blocks.STONE.defaultBlockState());
        }
        var chest = pos(base.add(1, 1, 0));
        var sign = pos(base.add(3, 1, 0));
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(sign, Blocks.OAK_SIGN.defaultBlockState());
        ((ChestBlockEntity) level.getBlockEntity(chest)).setItem(4, new ItemStack(Items.DIAMOND, 7));
        var text = SignText.EMPTY.asMutable().setLine(0, Component.literal("东门 07")).asImmutable();
        ((SignBlockEntity) level.getBlockEntity(sign)).setText(text, SignTextSlot.FRONT);
        var stand = new ArmorStand(level, base.x() + 4.5, base.y() + 1, base.z() + 0.5);
        stand.setYRot(90);
        check(level.addFreshEntity(stand), "stand");
        var anchor = base.add(1, 0, 0);
        var sel = Selections.apply(ctx, new Box(base, base.add(5, 3, 0)));
        var info = ClipboardOps.copy(ctx, sel, anchor, new ClipboardOps.Options(true, true, false));
        check(info.entities() == 1, info);
        var original = ctx.session().getClipboard();
        var root = BlueprintLibrary.root();
        var file = root.resolve("gate-v2.schem");
        try (var stream = Files.newOutputStream(file);
             var writer = BuiltInClipboardFormat.SPONGE_V2_SCHEMATIC.getWriter(stream)) {
            writer.write(original.getClipboard());
        }
        var model = BlueprintLibrary.inspect(ctx, SchematicFiles.describe(root, file));
        check(model.format().equals("Sponge v2") && model.blockEntities() == 2 && model.entities() == 1
                && model.origin().subtract(model.bounds().min()).equals(BlockVector3.at(1, 0, 0)), model);
        var target = base.add(0, 0, 8);
        var placement = new Placement(target.add(1, 0, 0), 0, false, false);
        var region = new CuboidRegion(ctx.world(), target, target.add(5, 3, 0));
        for (boolean entities : List.of(false, true)) {
            var options = new ClipboardOps.Options(true, entities, false);
            var preview = BlueprintLibrary.preview(ctx, sel, model.revision(), model.origin(), placement, options);
            check(preview.changes() == (entities ? 9 : 8), preview);
            var applied = ctx.edits().confirm(ctx, preview.id());
            var box = (ChestBlockEntity) level.getBlockEntity(chest.offset(0, 0, 8));
            var label = (SignBlockEntity) level.getBlockEntity(sign.offset(0, 0, 8));
            check(!applied.partial() && box != null && label != null, applied);
            check(box.getItem(4).getCount() == 7 && box.getItem(4).is(Items.DIAMOND), "chest");
            check(label.getText(SignTextSlot.FRONT).getMessages(false).getFirst().getString().equals("东门 07"), "sign");
            var spawned = ctx.world().getEntities(region);
            check(spawned.size() == (entities ? 1 : 0), spawned);
            if (entities) {
                var where = spawned.getFirst().getLocation();
                check(where.toVector().toBlockPoint().equals(target.add(4, 1, 0))
                        && Math.abs(where.getYaw() - 90) < 0.1, where);
            }
            if (!entities) {
                var same = BlueprintLibrary.preview(ctx, sel, model.revision(), model.origin(), placement, options);
                check(same.changes() == 0, same);
                box.setItem(4, new ItemStack(Items.DIAMOND, 8));
                var book = ctx.edits().book();
                var history = book.read(ctx);
                var reverse = book.reverse(ctx, history.version(), history.cursor() - 1);
                check(reverse.changes() == 7 && reverse.note().contains("冲突跳过 1 格"), reverse);
                ctx.edits().cancel(reverse.id());
                check(box.getItem(4).getCount() == 8, "conflict overwritten");
                System.out.println("COMPARE_NBT PASS same=0 changedChestSkipped=1");
            }
            check(ctx.session().getClipboard() == original, "clipboard changed");
            var undone = ctx.edits().history(ctx, false);
            check(undone.changes() == preview.changes() && ctx.world().getEntities(region).isEmpty(), undone);
            for (var p : region) {
                check(ctx.world().getBlock(p).getBlockType() == BlockTypes.AIR, p);
            }
            System.out.println("COMPARE_ARCHIVE PASS SpongeV2 pivot=1 chest=7 text=东门07 entities=" + spawned.size()
                    + " sourceYaw=90 undo=" + undone.changes());
        }
    }

    private static ShapeOps.Preview lasso(EditContext ctx, Selections.Snapshot selection, BlockVector3 origin,
                                           int depth, boolean include) throws Exception {
        var view = new Sightline.View(origin.x() + 1.5, origin.y() + 1.5, origin.z() - 8.5, BlockVector3.at(0, 0, -1));
        var corners = List.of(origin, origin.add(2, 0, 0), origin.add(2, 2, 0), origin.add(0, 2, 0));
        var request = new ShapeOps.Request(ShapeOps.Mode.LASSO, Cells.Combine.REPLACE, corners, 0, 0, false, 0, 32,
                false, ShapeOps.Filter.ANY, false, new Sightline(view, depth, include));
        return ShapeOps.preview(ctx, selection, request);
    }

    private static void depth(EditContext ctx, BlockVector3 origin) throws Exception {
        var selection = Selections.apply(ctx, new Box(origin, origin.add(2, 2, 4)));
        var torch = origin.add(1, 1, -1);
        try (var edit = ctx.open()) {
            for (int y = 0; y <= 2; y++) {
                for (int x = 0; x <= 2; x++) {
                    edit.setBlock(origin.add(x, y, 0), BlockTypes.STONE.getDefaultState());
                    edit.setBlock(origin.add(x, y, 4), BlockTypes.GOLD_BLOCK.getDefaultState());
                }
            }
            edit.setBlock(torch, BlockTypes.WALL_TORCH.getDefaultState());
        }
        check(ctx.world().getBlock(torch).getBlockType() == BlockTypes.WALL_TORCH
                && !BlockTypes.WALL_TORCH.getMaterial().isSolid(), "non-solid fixture");
        var front = lasso(ctx, selection, origin, 1, false);
        var outside = lasso(ctx, selection, origin, -1, false);
        var all = lasso(ctx, selection, origin, 1, true);
        check(front.cells().members().size() == 9 && front.cells().members().stream().allMatch(p -> p.z() == origin.z()), front);
        check(outside.cells().members().size() == 9 && outside.air() == 8 && outside.cells().members().contains(torch), outside);
        check(all.cells().members().contains(torch) && !all.cells().members().contains(torch.add(0, 0, 1)), all);
        try {
            lasso(ctx, selection, origin, 0, false);
            throw new IllegalStateException("zero depth accepted");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("深度"), expected);
        }
        check(selection.sameSelection(Selections.read(ctx)), "preview changed selection");
        System.out.println("COMPARE_LASSO PASS front=9 rear=0 outward=9 air=8 nonSolid=1 zero=rejected");
    }

    private static void wand(EditContext ctx, BlockVector3 start) throws Exception {
        var selection = Selections.apply(ctx, new Box(start, start.add(4, 1, 0)));
        var stones = Set.of(start, start.add(2, 0, 0), start.add(4, 0, 0));
        try (var edit = ctx.open()) {
            for (var p : stones) {
                edit.setBlock(p, BlockTypes.STONE.getDefaultState());
            }
            edit.setBlock(start.add(0, 1, 0), BlockTypes.STONE.getDefaultState());
        }
        for (int gap : List.of(0, 1)) {
            var request = new ShapeOps.Request(ShapeOps.Mode.WAND, Cells.Combine.REPLACE, List.of(start), 0, 0,
                    false, gap, 32, false, ShapeOps.Filter.ANY, true, null);
            var result = ShapeOps.preview(ctx, selection, request);
            check(result.cells().members().equals(gap == 0 ? Set.of(start) : stones) && result.air() == 0, result);
        }
        System.out.println("COMPARE_WAND PASS adjacent=1 acrossGap=3 air=0 vertical=0");
    }

    public static void run(EditContext ctx, ServerLevel level) throws Exception {
        var y = ctx.actor().getBlockIn().toVector().toBlockPoint().y() + 5;
        archive(ctx, level, BlockVector3.at(9, y, -16));
        wand(ctx, BlockVector3.at(-14, y, -16));
        depth(ctx, BlockVector3.at(-1, y, -16));
        AdvancedCheck.center = BlockVector3.at(0, y, 18);
        var a = AdvancedCheck.center;
        var selected = Selections.apply(ctx, new Box(a.add(-10, 0, -10), a.add(10, 0, 10)));
        try (var writer = ctx.open()) {
            for (var p : Selections.require(ctx, selected)) {
                writer.setBlock(p, BlockTypes.SMOOTH_STONE.getDefaultState());
                writer.setBlock(p.add(0, -3, 0), BlockTypes.GOLD_BLOCK.getDefaultState());
            }
        }
    }
}
