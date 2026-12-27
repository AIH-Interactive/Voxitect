// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import top.aihmc.voxitect.world.BlueprintLibrary;
import top.aihmc.voxitect.world.Placement;
import top.aihmc.voxitect.world.ScatterOps;
import top.aihmc.voxitect.world.ShapeOps;

import java.util.ArrayList;
import java.util.List;

/** A selection pass or a stroke adds candidates. Editing a candidate never draws from the pool again. */
final class ScatterDraft {
    private final EditorState editor;
    final List<ScatterOps.Source> pool = new ArrayList<>();
    final List<ScatterOps.Stamp> stamps = new ArrayList<>();
    final List<BlockVector3> stroke = new ArrayList<>();
    int active = -1;
    int seed = 1;
    int chance = 100;
    int gap = 1;
    int percent;
    int turns = -1;
    int limit = 32;
    boolean ground = true;
    int depth = 64;
    int lift;
    int fall;
    int support;
    String foundation = "minecraft:stone";
    boolean useFilter;

    ScatterDraft(EditorState editor) {
        this.editor = editor;
    }

    void addSelected() {
        var file = editor.library.selected;
        if (file == null || editor.busy()) {
            editor.error = "请先在蓝图库选择一份蓝图";
            return;
        }
        editor.run(ctx -> BlueprintLibrary.inspect(ctx, file), this::add);
    }

    void add(BlueprintLibrary.Model model) {
        var file = model.revision();
        if (model.blocks() == 0) {
            editor.error = "空蓝图不能用于散布";
            return;
        }
        for (int i = 0; i < pool.size(); i++) {
            var item = pool.get(i);
            if (item.file().entry().path().equals(file.entry().path())) {
                if (!item.file().equals(file)) {
                    clear();
                    pool.set(i, new ScatterOps.Source(file, item.weight()));
                    editor.status = "已更新蓝图版本，请重新散布";
                } else {
                    editor.status = "蓝图池中已有 " + file.entry().name();
                }
                return;
            }
        }
        if (pool.size() == ScatterOps.MAX_POOL) {
            editor.error = "蓝图池已满，最多 " + ScatterOps.MAX_POOL + " 项";
            return;
        }
        pool.add(new ScatterOps.Source(file, 1));
        editor.status = "已加入散布池 · " + file.entry().name() + " · 共 " + pool.size() + " 项";
    }

    void weight(int index, int value) {
        pool.set(index, new ScatterOps.Source(pool.get(index).file(), Mth.clamp(value, 0, 1000)));
    }

    void removeSource(int index) {
        clear();
        pool.remove(index);
    }

    void clear() {
        editor.invalidateEdit();
        stamps.clear();
        stroke.clear();
        active = -1;
        editor.error = null;
    }

    void changed() {
        editor.invalidateEdit();
        editor.error = null;
        if (!stamps.isEmpty()) {
            editor.status = "生成条件已改 · 重新散布或核对当前清单";
        }
    }

    void point(BlockVector3 p, boolean start) {
        if (start) {
            stroke.clear();
        }
        if (pool.isEmpty()) {
            editor.error = "请先从蓝图库加入散布池";
            return;
        }
        editor.invalidateEdit();
        if (stroke.size() < 4096) {
            stroke.add(p);
            editor.status = "松开后追加散布 · 采样 " + stroke.size() + " 点";
        } else {
            editor.status = "已记录前 4096 个点，请松开鼠标";
        }
    }

    void release() {
        if (!stroke.isEmpty()) {
            calculate(false, List.copyOf(stroke));
            stroke.clear();
        }
    }

    void generate() {
        calculate(true, List.of());
    }

    void preview() {
        if (!stamps.isEmpty()) {
            calculate(false, List.of());
        }
    }

    record Saved(ScatterOps.Request request, int active, boolean useFilter) {}

    Saved snapshot() {
        var options = new ScatterOps.Options(seed, chance, gap, percent, turns, limit, ground, depth,
                lift, fall, support, foundation);
        var request = new ScatterOps.Request(pool, options, stamps, List.of(), false,
                useFilter ? editor.shape.filter() : ShapeOps.Filter.ANY);
        return new Saved(request, active, useFilter);
    }

    void restore(Saved saved) {
        var request = saved.request;
        var options = request.options();
        pool.clear();
        pool.addAll(request.pool());
        stamps.clear();
        stamps.addAll(request.fixed());
        active = saved.active;
        useFilter = saved.useFilter;
        if (useFilter) {
            editor.shape.filter(request.filter());
        }
        seed = options.seed();
        chance = options.chance();
        gap = options.gap();
        percent = options.percent();
        turns = options.turns();
        limit = options.limit();
        ground = options.ground();
        depth = options.depth();
        lift = options.lift();
        fall = options.fall();
        support = options.support();
        foundation = options.foundation();
        preview();
    }

    private void calculate(boolean selection, List<BlockVector3> points) {
        if (editor.busy()) {
            return;
        }
        changed();
        try {
            var options = new ScatterOps.Options(seed, chance, gap, percent, turns, limit, ground, depth,
                    lift, fall, support, foundation);
            var request = new ScatterOps.Request(pool, options, selection ? List.of() : stamps, points,
                    selection, useFilter ? editor.shape.filter() : ShapeOps.Filter.ANY);
            var expected = editor.selection;
            editor.status = "正在计算占地、朝向与地基";
            editor.run(ctx -> ScatterOps.preview(ctx, expected, request), result -> {
                stamps.clear();
                stamps.addAll(result.stamps());
                active = stamps.isEmpty() ? -1 : selection || active < 0 ? 0 : Math.min(active, stamps.size() - 1);
                editor.acceptPreview(result.preview());
                if (stamps.isEmpty()) {
                    editor.status = result.preview().note();
                }
            });
        } catch (IllegalArgumentException invalid) {
            editor.error = invalid.getMessage();
        }
    }

    ScatterOps.Stamp current() {
        return active >= 0 && active < stamps.size() ? stamps.get(active) : null;
    }

    boolean pick(Vec3 from, Vec3 to) {
        int nearest = -1;
        double distance = Double.POSITIVE_INFINITY;
        for (int i = 0; i < stamps.size(); i++) {
            var box = stamps.get(i).bounds();
            var bounds = Viewport.bounds(box.min(), box.max()).inflate(0.005);
            var hit = bounds.contains(from) ? from : bounds.clip(from, to).orElse(null);
            if (hit != null && hit.distanceToSqr(from) < distance) {
                distance = hit.distanceToSqr(from);
                nearest = i;
            }
        }
        if (nearest < 0 || editor.busy()) {
            return false;
        }
        active = nearest;
        editor.status = "散布候选 #" + (active + 1) + " · " + current().placement().target();
        return true;
    }

    void move(Placement next) {
        var stamp = current().at(next);
        stamp.bounds();
        editor.invalidateEdit();
        stamps.set(active, stamp);
    }

    void adjust(BlockVector3 target, int turns, boolean mirrorX, boolean mirrorZ) {
        if (current() == null || editor.busy()) {
            return;
        }
        try {
            move(new Placement(target, turns, mirrorX, mirrorZ));
            preview();
        } catch (IllegalArgumentException invalid) {
            editor.invalidateEdit();
            editor.error = invalid.getMessage();
        }
    }

    void remove() {
        if (current() != null && !editor.busy()) {
            changed();
            stamps.remove(active);
            active = Math.min(active, stamps.size() - 1);
            if (stamps.isEmpty()) {
                editor.status = "已移除最后一个候选";
            } else {
                preview();
            }
        }
    }
}
