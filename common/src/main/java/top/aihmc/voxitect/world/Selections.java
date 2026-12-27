// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.extension.platform.permission.ActorSelectorLimits;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.regions.selector.CuboidRegionSelector;

import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

public final class Selections {
    public static final int MAX_CELLS = 262_144;

    public record Snapshot(EditContext.Info info, Box bounds, BlockVector3 partial, boolean cuboid, Cells cells) {
        public Snapshot(EditContext.Info info, Box bounds, BlockVector3 partial, boolean cuboid) {
            this(info, bounds, partial, cuboid, null);
        }

        public boolean hasSelection() {
            return bounds != null || partial != null;
        }

        boolean sameSelection(Snapshot other) {
            return equals(other) || !hasSelection() && !other.hasSelection()
                    && info.dimension().equals(other.info.dimension());
        }
    }

    public record Row(String id, int count) {}

    public record Distribution(List<Row> types, List<Row> states) {
        static Distribution group(List<Row> states) {
            var totals = new TreeMap<String, Integer>();
            for (var row : states) {
                int properties = row.id().indexOf('[');
                String id = properties < 0 ? row.id() : row.id().substring(0, properties);
                totals.merge(id, row.count(), Math::addExact);
            }
            var types = totals.entrySet().stream().map(e -> new Row(e.getKey(), e.getValue())).toList();
            return new Distribution(types, states.stream().sorted(Comparator.comparing(Row::id)).toList());
        }
    }

    private Selections() {}

    public static Snapshot read(EditContext ctx) throws IncompleteRegionException {
        var info = ctx.inspect();
        var session = WorldEdit.getInstance().getSessionManager().getIfPresent(ctx.actor());
        if (session == null || !ctx.world().equals(session.getSelectionWorld())) {
            return new Snapshot(info, null, null, false);
        }
        if (session.isSelectionDefined(ctx.world())) {
            Region region = session.getSelection(ctx.world());
            if (region instanceof CuboidRegion cube) {
                return new Snapshot(info, new Box(cube.getPos1(), cube.getPos2()), null, true);
            }
            var bounds = new Box(region.getMinimumPoint(), region.getMaximumPoint());
            Cells cells = region instanceof CellRegion exact ? exact.cells()
                    : bounds.volume() <= MAX_CELLS ? Cells.of(region) : null;
            return new Snapshot(info, bounds, null, false, cells);
        }
        var selector = session.getRegionSelector(ctx.world());
        if (selector instanceof CuboidRegionSelector cube) {
            return new Snapshot(info, null, new Partial(cube).point(), true);
        }
        try {
            return new Snapshot(info, null, selector.getPrimaryPosition(), false);
        } catch (IncompleteRegionException noPrimary) {
            return new Snapshot(info, null, null, false);
        }
    }

    // The incomplete region uses zero as a placeholder. A selector copy retains null even for //pos2 first.
    private static final class Partial extends CuboidRegionSelector {
        Partial(CuboidRegionSelector source) {
            super(source);
        }

        BlockVector3 point() {
            return position1 != null ? position1 : position2;
        }
    }

    public static void permission(EditContext ctx, String name) {
        if (!ctx.actor().hasPermission("worldedit." + name)) {
            throw new IllegalStateException("缺少权限 worldedit." + name);
        }
    }

    public static void checkHeight(EditContext ctx, Box box) {
        if (box.min().getY() < ctx.world().getMinY() || box.max().getY() > ctx.world().getMaxY()) {
            throw new IllegalArgumentException("超出当前维度高度 " + ctx.world().getMinY() + " 至 " + ctx.world().getMaxY());
        }
    }

    public static Snapshot apply(EditContext ctx, Box box) throws IncompleteRegionException {
        permission(ctx, "selection.pos");
        checkHeight(ctx, box);
        var selector = new CuboidRegionSelector(ctx.world());
        var limits = ActorSelectorLimits.forActor(ctx.actor());
        if (!selector.selectPrimary(box.first(), limits) || !selector.selectSecondary(box.second(), limits)) {
            throw new IllegalStateException("WorldEdit 拒绝选点");
        }
        var session = ctx.session();
        session.setRegionSelector(ctx.world(), selector);
        session.dispatchCUISelection(ctx.actor());
        return read(ctx);
    }

    public static Snapshot deselect(EditContext ctx, Snapshot expected) throws IncompleteRegionException {
        var current = read(ctx);
        if (!expected.sameSelection(current)) {
            throw new IllegalStateException("选区已改变，请刷新后再取消选择");
        }
        if (!current.hasSelection()) {
            return current;
        }
        // Match WorldEdit's //desel without switching the selector type or opening an edit session.
        var session = ctx.session();
        session.getRegionSelector(ctx.world()).clear();
        session.dispatchCUISelection(ctx.actor());
        return read(ctx);
    }

    static Region forExport(EditContext ctx, Snapshot expected) throws IncompleteRegionException {
        if (expected == null || expected.bounds() == null || !expected.equals(read(ctx))) {
            throw new IllegalStateException("选区未完成或已变化，请刷新");
        }
        return ctx.session().getSelection(ctx.world());
    }

    public static Region require(EditContext ctx, Snapshot expected) throws IncompleteRegionException {
        var region = forExport(ctx, expected);
        if (expected.bounds().volume() > MAX_CELLS) {
            throw new IllegalArgumentException("选区外框超过 " + MAX_CELLS + " 格，请缩小范围");
        }
        return region;
    }

    public static Distribution analyze(EditContext ctx, Snapshot expected) throws IncompleteRegionException {
        permission(ctx, "analysis.distr");
        var region = require(ctx, expected);
        try (var edit = ctx.open()) {
            return Distribution.group(edit.getBlockDistribution(region, true).stream()
                    .map(item -> new Row(item.getID().getAsString(), item.getAmount())).toList());
        }
    }
}
