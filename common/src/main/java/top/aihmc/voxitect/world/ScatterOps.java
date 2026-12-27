// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BaseBlock;
import top.aihmc.voxitect.world.BlueprintLibrary.Revision;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** The server projects each unique orientation once. Only fixed transforms and descriptions leave it. */
public final class ScatterOps {
    public static final int MAX_POOL = 16;
    public static final int MAX_STAMPS = 256;

    public record Source(Revision file, int weight) {}

    public record Options(int seed, int chance, int gap, int percent, int turns, int limit,
                          boolean ground, int depth, int lift, int fall, int support, String foundation) {
        public Options {
            if (chance < 0 || chance > 100 || gap < 0 || gap > 256 || percent < 0 || percent > 800
                    || turns < -1 || turns > 3 || limit < 1 || limit > MAX_STAMPS) {
                throw new IllegalArgumentException("出现率 0–100%，净距 0–256 格或 0–800%，候选 1–256 项");
            }
            if (depth < 1 || depth > 256 || lift < -128 || lift > 128 || fall < 0 || fall > 128
                    || support < 0 || support > 128) {
                throw new IllegalArgumentException("探地 1–256 格，高差 ±128 格，下落与地基 0–128 格");
            }
        }
    }

    public record Stamp(int source, Placement placement, Box original, BlockVector3 origin) {
        public Box bounds() {
            return placement.project(original, origin);
        }

        public Stamp at(Placement next) {
            return new Stamp(source, next, original, origin);
        }
    }

    public record Request(List<Source> pool, Options options, List<Stamp> fixed, List<BlockVector3> sites,
                          boolean selection, ShapeOps.Filter filter) {
        public Request {
            pool = List.copyOf(pool);
            fixed = List.copyOf(fixed);
            sites = List.copyOf(sites);
            if (pool.isEmpty() || pool.size() > MAX_POOL || fixed.size() > options.limit
                    || sites.size() > Selections.MAX_CELLS) {
                throw new IllegalArgumentException("请选择 1–16 个蓝图，候选数量不能超过本批上限");
            }
        }
    }

    public record Result(List<Stamp> stamps, Edits.Preview preview, int missed, int rejected, int absent,
                         int unsupported, int foundations) {}

    private record Form(int source, int turns, boolean mirrorX, boolean mirrorZ) {}
    private record Model(Map<BlockVector3, BaseBlock> blocks, List<BlockVector3> bottoms, int minY) {}

    private final Request request;
    private final BlockPlan plan;
    private final List<Clipboard> clips = new ArrayList<>();
    private final Map<Form, Model> models = new HashMap<>();
    private final List<Stamp> accepted = new ArrayList<>();
    private final List<Box> footprints = new ArrayList<>();
    private final Map<BlockVector3, BaseBlock> blocks = new LinkedHashMap<>();
    private int misses;
    private int rejected;
    private int absent;

    private ScatterOps(Request request, BlockPlan plan) {
        this.request = request;
        this.plan = plan;
    }

    public static Result preview(EditContext ctx, Selections.Snapshot selection, Request request) throws Exception {
        try (var edit = ctx.open()) {
            var plan = new BlockPlan(ctx, edit, selection, request.filter);
            plan.require("clipboard.paste");
            var batch = new ScatterOps(request, plan);
            long volume = 0;
            for (var source : request.pool) {
                var clip = BlueprintLibrary.load(ctx, source.file);
                volume += new Box(clip.getMinimumPoint(), clip.getMaximumPoint()).volume();
                Edits.checkLimit(-1, volume);
                batch.clips.add(clip);
            }
            for (var stamp : request.fixed) {
                var clip = batch.clips.get(stamp.source);
                var original = new Box(clip.getMinimumPoint(), clip.getMaximumPoint());
                Edits.check(original.equals(stamp.original) && clip.getOrigin().equals(stamp.origin));
                if (!batch.fits(stamp.bounds())) {
                    throw new IllegalArgumentException("第 " + (batch.accepted.size() + 1) + " 个落点与其他项间距不足");
                }
                batch.accept(stamp, batch.model(stamp.source, stamp.placement));
            }
            if (request.selection || !request.sites.isEmpty()) {
                batch.generate(ctx, selection);
            }
            return batch.finish();
        }
    }

    private Model model(int index, Placement placement) throws Exception {
        var key = new Form(index, placement.turns(), placement.mirrorX(), placement.mirrorZ());
        Model cached = models.get(key);
        if (cached != null) {
            return cached;
        }
        var clip = clips.get(index);
        var transform = new Placement(BlockVector3.ZERO, key.turns, key.mirrorX, key.mirrorZ);
        var projected = PasteProjection.project(new ClipboardHolder(clip), clip.getOrigin(), transform,
                true, false, false);
        if (projected.blocks.isEmpty()) {
            throw new IllegalArgumentException(request.pool.get(index).file.entry().name() + " 没有可放置的方块");
        }
        var bottoms = new LinkedHashMap<BlockVector3, BlockVector3>();
        int low = Integer.MAX_VALUE;
        for (var p : projected.blocks.keySet()) {
            low = Math.min(low, p.getY());
            bottoms.merge(p.withY(0), p, (a, b) -> a.getY() < b.getY() ? a : b);
        }
        var model = new Model(projected.blocks, List.copyOf(bottoms.values()), low);
        models.put(key, model);
        return model;
    }

    private void generate(EditContext ctx, Selections.Snapshot selection) throws Exception {
        var sites = request.sites;
        ScatterLayout.Area area = null;
        var options = request.options;
        if (request.selection) {
            var columns = new LinkedHashMap<BlockVector3, BlockVector3>();
            for (var p : Selections.require(ctx, selection)) {
                columns.merge(p.withY(0), p, (a, b) -> a.getY() > b.getY() ? a : b);
            }
            sites = new ArrayList<>(columns.values());
            area = new ScatterLayout.Area(selection.bounds(), columns.keySet());
            Collections.shuffle(sites, new Random(options.seed));
        }
        int[] weights = request.pool.stream().mapToInt(Source::weight).toArray();
        int total = ScatterLayout.total(weights);
        var visited = new HashSet<BlockVector3>();
        for (var p : sites) {
            if (accepted.size() >= options.limit) {
                break;
            }
            if (!visited.add(p.withY(0))) {
                continue;
            }
            var choice = ScatterLayout.choose(p, options.seed, options.chance, weights, total, options.turns);
            if (choice == null) {
                absent++;
                continue;
            }
            var clip = clips.get(choice.source());
            var source = new Box(clip.getMinimumPoint(), clip.getMaximumPoint());
            var placement = new Placement(p, choice.turns(), false, false);
            var stamp = new Stamp(choice.source(), placement, source, clip.getOrigin());
            var bounds = stamp.bounds();
            if (area != null && !area.contains(bounds) || !fits(bounds)) {
                rejected++;
                continue;
            }
            var model = model(stamp.source, placement);
            var target = land(ctx, p, model);
            if (target == null) {
                misses++;
                continue;
            }
            accept(stamp.at(new Placement(target, choice.turns(), false, false)), model);
        }
    }

    private boolean fits(Box bounds) {
        for (var box : footprints) {
            if (!ScatterLayout.separated(bounds, box, request.options.gap, request.options.percent)) {
                return false;
            }
        }
        return true;
    }

    private BlockVector3 land(EditContext ctx, BlockVector3 site, Model model) {
        var options = request.options;
        int min = ctx.world().getMinY();
        int y = site.getY();
        if (options.ground) {
            var hit = ScatterLayout.ground(site, options.depth, min, this::solid);
            if (hit.isEmpty()) {
                return null;
            }
            y = hit.getAsInt();
        }
        var target = site.withY(y + 1 + options.lift - model.minY);
        if (options.fall > 0) {
            var distance = ScatterLayout.fall(model.bottoms, target, options.fall, min, this::solid);
            if (distance.isEmpty()) {
                return null;
            }
            target = target.add(0, -distance.getAsInt(), 0);
        }
        return target;
    }

    private boolean solid(BlockVector3 p) {
        return plan.inHeight(p) && plan.read(p).getBlockType().getMaterial().isMovementBlocker();
    }

    private void accept(Stamp stamp, Model model) {
        Edits.checkLimit(-1, (long) blocks.size() + model.blocks.size());
        accepted.add(stamp);
        footprints.add(stamp.bounds());
        for (var e : model.blocks.entrySet()) {
            var p = stamp.placement.target().add(e.getKey());
            if (!plan.inHeight(p)) {
                throw new IllegalArgumentException("第 " + accepted.size() + " 项超出维度高度");
            }
            blocks.put(p, e.getValue());
        }
    }

    private Result finish() throws Exception {
        var options = request.options;
        int unsupported = 0;
        int foundations = 0;
        if (options.support > 0) {
            plan.require("region.set");
            unsupported = PathOps.foundation(plan, blocks, plan.pattern(options.foundation), options.support);
            foundations = plan.proposedCount();
        }
        blocks.forEach(plan::put);
        String note = accepted.size() + " 项 · 概率跳过 " + absent + " · 间距或边界 " + rejected
                + " · 未接地跳过 " + misses + " · 地基 " + foundations + " 格 · 未支撑 " + unsupported + " 列";
        var files = request.pool.stream().map(Source::file).toList();
        var preview = plan.offer("蓝图散布", note, (ctx, writer) -> {
            for (var file : files) {
                BlueprintLibrary.check(ctx, file);
            }
        });
        return new Result(List.copyOf(accepted), preview, misses, rejected, absent, unsupported, foundations);
    }
}
