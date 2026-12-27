// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.EmptyClipboardException;
import com.sk89q.worldedit.entity.Entity;
import com.sk89q.worldedit.entity.metadata.EntityProperties;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.function.operation.ForwardExtentCopy;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.biome.BiomeType;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockTypes;
import top.aihmc.voxitect.service.BlockValues;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ClipboardOps {
    public enum Mode {
        CUT("剪切", "clipboard.cut"), MOVE("移动建筑", "region.move"),
        CLONE("放置副本", "clipboard.copy"), PASTE("粘贴", "clipboard.paste");

        final String label;
        final String permission;

        Mode(String label, String permission) {
            this.label = label;
            this.permission = permission;
        }
    }

    public record Options(boolean ignoreAir, boolean entities, boolean biomes) {}
    public record Request(Mode mode, BlockVector3 origin, Placement placement, Options options, String backfill) {}
    public record Info(Box bounds, BlockVector3 origin, int entities, boolean biomes) {}

    private ClipboardOps() {}

    static ClipboardHolder capture(EditSession edit, Region region, BlockVector3 origin, Options options)
            throws Exception {
        if (origin != null) {
            Box.checkCoordinates(origin);
        }
        var clip = region instanceof CuboidRegion ? new BlockArrayClipboard(region) : new SparseClipboard(region);
        clip.setOrigin(origin == null ? region.getMinimumPoint() : origin);
        var copy = new ForwardExtentCopy(edit, region, clip, region.getMinimumPoint());
        copy.setCopyingEntities(options.entities);
        copy.setCopyingBiomes(options.biomes);
        Operations.complete(copy);
        return new ClipboardHolder(clip);
    }

    // Sponge serializes the entire bounding cuboid. Preserve excluded positions during export.
    private static final class SparseClipboard extends BlockArrayClipboard {
        private final Region selected;

        SparseClipboard(Region region) {
            super(region);
            selected = getRegion();
        }

        @Override
        public BaseBlock getFullBlock(BlockVector3 point) {
            return selected.contains(point) ? super.getFullBlock(point)
                    : BlockTypes.STRUCTURE_VOID.getDefaultState().toBaseBlock();
        }
    }

    public static Info copy(EditContext ctx, Selections.Snapshot selection, BlockVector3 origin, Options options)
            throws Exception {
        Selections.permission(ctx, "clipboard.copy");
        var region = Selections.require(ctx, selection);
        try (var edit = ctx.open()) {
            var holder = capture(edit, region, origin, options);
            ctx.session().setClipboard(holder);
            return describe(holder);
        }
    }

    public static Info inspect(EditContext ctx) {
        try {
            return describe(ctx.session().getClipboard());
        } catch (EmptyClipboardException empty) {
            return null;
        }
    }

    static Info describe(ClipboardHolder holder) {
        var clip = holder.getClipboard();
        var region = clip.getRegion();
        return new Info(new Box(region.getMinimumPoint(), region.getMaximumPoint()), clip.getOrigin(),
                clip.getEntities().size(), clip.hasBiomes());
    }

    private static void authorize(EditContext ctx, Request request) {
        Selections.permission(ctx, request.mode.permission);
        if (request.mode == Mode.CLONE) {
            Selections.permission(ctx, "clipboard.paste");
        }
        if (request.mode != Mode.CUT) {
            if (request.placement.turns() != 0) {
                Selections.permission(ctx, "clipboard.rotate");
            }
            if (request.placement.mirrorX() || request.placement.mirrorZ()) {
                Selections.permission(ctx, "clipboard.flip");
            }
        }
    }

    public static Edits.Preview preview(EditContext ctx, Selections.Snapshot selection, Request request)
            throws Exception {
        authorize(ctx, request);
        try (var edit = ctx.open()) {
            if (request.mode == Mode.PASTE) {
                var original = ctx.session().getClipboard();
                var transform = original.getTransform();
                var origin = original.getClipboard().getOrigin();
                return prepare(ctx, edit, original, request, (current, writer) -> {
                    Edits.check(current.session().getClipboard() == original && original.getTransform() == transform
                            && origin.equals(original.getClipboard().getOrigin()));
                    Edits.check(selection.sameSelection(Selections.read(current)));
                });
            }
            var region = Selections.require(ctx, selection);
            var captured = capture(edit, region, request.origin, request.options);
            return prepare(ctx, edit, captured, request, (current, writer) -> {
                var actual = Selections.require(current, selection);
                var clip = captured.getClipboard();
                var area = clip.getRegion();
                for (var p : actual) {
                    Edits.check(area.contains(p) && BlockValues.same(writer.getFullBlock(p), clip.getFullBlock(p)));
                    if (request.options.biomes) {
                        Edits.check(writer.getBiome(p).equals(clip.getBiome(p)));
                    }
                }
            });
        }
    }

    static Edits.Preview prepare(EditContext ctx, EditSession edit, ClipboardHolder source, Request request,
                                 Edits.Operation validate) throws Exception {
        authorize(ctx, request);
        var clip = source.getClipboard();
        var options = request.options;
        var origin = request.origin == null ? clip.getOrigin() : request.origin;
        if (request.origin != null) {
            Box.checkCoordinates(origin);
        }
        boolean clearSource = request.mode == Mode.CUT || request.mode == Mode.MOVE;
        var paste = request.mode == Mode.CUT ? new PasteProjection()
                : PasteProjection.project(source, origin, request.placement, options.ignoreAir,
                        options.entities, options.biomes);
        Map<BlockVector3, BaseBlock> output = new LinkedHashMap<>();
        int overlap = 0;
        if (clearSource) {
            var fill = Materials.pattern(ctx, edit, request.backfill);
            for (var p : clip.getRegion()) {
                if (!Edits.allowed(edit, p)) {
                    throw new IllegalArgumentException("源区受会话遮罩保护，请调整选区或遮罩");
                }
                if (paste.blocks.containsKey(p)) {
                    overlap++;
                } else {
                    output.put(p, fill.applyBlock(p));
                }
            }
        }
        output.putAll(paste.blocks);
        var changes = new LinkedHashMap<BlockVector3, Edits.Change>();
        var observed = new LinkedHashMap<BlockVector3, BaseBlock>();
        if (request.mode != Mode.PASTE) {
            for (var point : clip.getRegion()) observed.put(point, clip.getFullBlock(point));
        }
        int collisions = 0;
        for (var e : output.entrySet()) {
            var p = e.getKey();
            checkPoint(ctx, edit, p);
            var old = edit.getFullBlock(p);
            observed.putIfAbsent(p, old);
            if (!BlockValues.same(old, e.getValue())) {
                if (paste.blocks.containsKey(p) && !old.getBlockType().getMaterial().isAir()) {
                    collisions++;
                }
                changes.put(p, new Edits.Change(old, e.getValue()));
            }
        }
        Map<BlockVector3, BiomeType> previous = new LinkedHashMap<>();
        for (var cell : paste.biomes.values()) {
            var old = edit.getBiome(cell.point());
            if (!old.equals(cell.type())) {
                if (cell.coverage() != -1L) {
                    throw new IllegalArgumentException("群系粘贴须覆盖完整的 4×4×4 单元，请调整落点或关闭群系粘贴");
                }
                checkBiome(ctx, edit, cell.point());
                previous.put(cell.point(), old);
            }
        }
        for (var spawn : paste.entities) {
            checkPoint(ctx, edit, spawn.position().toBlockPoint());
        }
        int removed = clearSource && options.entities ? clip.getEntities().size() : 0;
        int extras = removed + paste.entities.size() + previous.size();
        String note = "覆盖非空气 " + collisions + " 格 · 源目标重叠 " + overlap + " 格，重叠处优先放置";
        if (extras > 0) {
            note += " · 群系单元 " + previous.size() + "，实体新增 " + paste.entities.size() + "、移除 " + removed;
        }
        return ctx.edits().offer(ctx, request.mode.label, output.size(), changes, observed, extras, note, (current, writer) -> {
            authorize(current, request);
            validate.perform(current, writer);
            if (clearSource) {
                Materials.pattern(current, writer, request.backfill);
            }
            for (var p : changes.keySet()) {
                checkPoint(current, writer, p);
            }
            for (var e : previous.entrySet()) {
                checkBiome(current, writer, e.getKey());
                Edits.check(writer.getBiome(e.getKey()).equals(e.getValue()));
            }
            var toRemove = clearSource && options.entities ? movable(writer, clip.getRegion()) : List.<Entity>of();
            Edits.check(toRemove.size() == removed);
            for (int i = 0; i < removed; i++) {
                Entity before = clip.getEntities().get(i);
                Entity live = toRemove.get(i);
                Edits.check(before.getLocation().toVector().equals(live.getLocation().toVector())
                        && before.getState().getType().equals(live.getState().getType()));
            }
            for (var e : changes.entrySet()) {
                writer.setBlock(e.getKey(), e.getValue().after());
            }
            for (var cell : paste.biomes.values()) {
                if (previous.containsKey(cell.point())) {
                    writer.setBiome(BiomeCell.writePoint(cell.point()), cell.type());
                }
            }
            for (var spawn : paste.entities) {
                if (writer.createEntity(new Location(writer, spawn.position(), spawn.direction()), spawn.state()) == null) {
                    throw new IllegalStateException("实体创建失败");
                }
            }
            if (request.mode == Mode.CUT) {
                current.session().setClipboard(source);
            }
            for (var entity : toRemove) {
                if (!entity.remove()) {
                    throw new IllegalStateException("源实体移除失败");
                }
            }
        });
    }

    private static void checkBiome(EditContext ctx, EditSession edit, BlockVector3 origin) {
        Selections.checkHeight(ctx, new Box(origin, origin.add(3, 3, 3)));
        if (!BiomeCell.allMatch(origin, p -> Edits.allowed(edit, p))) {
            throw new IllegalArgumentException("群系单元内有方块受会话遮罩保护");
        }
    }

    static void checkPoint(EditContext ctx, EditSession edit, BlockVector3 p) {
        Selections.checkHeight(ctx, new Box(p, p));
        if (!Edits.allowed(edit, p)) {
            throw new IllegalArgumentException("目标受会话遮罩保护，请调整落点或遮罩");
        }
    }

    private static List<? extends Entity> movable(EditSession edit, Region region) {
        return edit.getEntities(region).stream().filter(e -> {
            var properties = e.getFacet(EntityProperties.class);
            return properties == null || properties.isPasteable();
        }).toList();
    }
}
