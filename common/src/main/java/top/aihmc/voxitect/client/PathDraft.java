// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import top.aihmc.voxitect.EditorFont;
import top.aihmc.voxitect.world.BlueprintLibrary;
import top.aihmc.voxitect.world.PathCurve;
import top.aihmc.voxitect.world.PathOps;
import top.aihmc.voxitect.world.ShapeOps;

import java.util.ArrayList;
import java.util.List;

/** Control points are client drafts. Restoring one never steps the shared world history. */
final class PathDraft {
    record Saved(PathOps.Request request, int active, boolean freehand, boolean local, boolean onFace,
                 boolean lockHeight, boolean useFilter, int radius, int roll) {}

    private final EditorState editor;
    final List<PathCurve.Node> nodes = new ArrayList<>();
    private Saved pending;
    private record Frame(List<PathCurve.Node> nodes, int active) {}
    private final List<Frame> steps = new ArrayList<>();
    private int cursor;

    boolean hasSteps() {
        return !steps.isEmpty();
    }

    boolean canStep(boolean redo) {
        return redo ? cursor < steps.size() : cursor > 0;
    }

    void step(boolean redo) {
        cursor += redo ? 1 : -1;
        nodes.clear();
        active = -1;
        if (cursor > 0) {
            var frame = steps.get(cursor - 1);
            nodes.addAll(frame.nodes);
            active = frame.active;
        }
        changed();
        preview();
    }

    private void remember() {
        if (cursor == 0 ? nodes.isEmpty() : steps.get(cursor - 1).nodes.equals(nodes)) {
            return;
        }
        steps.subList(cursor, steps.size()).clear();
        steps.add(new Frame(List.copyOf(nodes), active));
        cursor++;
    }
    Saved saved;
    PathOps.Mode mode = PathOps.Mode.ROAD;
    PathCurve.Kind kind = PathCurve.Kind.BEZIER;
    BlueprintLibrary.Revision profile;
    List<PathCurve.Sample> guide = List.of();
    int active = -1;
    int radius = 4;
    int roll;
    int sag = 15;
    int columns = 3;
    int degrees = 360;
    int copies = 3;
    int exponent = 20;
    int supportDepth;
    int size = 12;
    int turns;
    String material = "minecraft:gray_concrete";
    String stripe = "minecraft:white_concrete";
    String foundation = "minecraft:stone";
    String text = "Voxitect";
    String font = EditorFont.FAMILY;
    boolean freehand;
    boolean lockHeight;
    boolean onFace;
    boolean local;
    boolean closed;
    boolean hollow;
    boolean keepExisting;
    boolean flat;
    boolean useFilter;

    PathDraft(EditorState editor) {
        this.editor = editor;
    }

    void mode(PathOps.Mode next) {
        if (editor.busy() || mode == next) {
            return;
        }
        clear();
        mode = next;
        degrees = switch (mode) {
            case TWIST, ARRAY -> 90;
            default -> 360;
        };
    }

    void hand(boolean enabled) {
        freehand = enabled;
        kind = enabled ? PathCurve.Kind.CATMULL : PathCurve.Kind.BEZIER;
        changed();
        preview();
    }

    PathCurve.Node current() {
        return active >= 0 && active < nodes.size() ? nodes.get(active) : null;
    }

    void select(int index) {
        if (!editor.busy() && !editor.gizmo.dragging() && index >= 0 && index < nodes.size()) {
            active = index;
            editor.status = "控制点 " + (active + 1) + " · " + current().position();
        }
    }

    boolean ready() {
        return nodes.size() >= mode.minimum
                && (mode != PathOps.Mode.PATCH || columns > 1 && nodes.size() >= 2 * columns && nodes.size() % columns == 0);
    }

    void changed() {
        editor.invalidateEdit();
        editor.error = null;
        pending = null;
        guide = List.of();
        if (mode.sweep() && ready()) {
            try {
                guide = PathCurve.sample(nodes, kind, closed, sag);
            } catch (IllegalArgumentException invalid) {
                editor.error = invalid.getMessage();
            }
        }
    }

    void clear() {
        steps.clear();
        cursor = 0;
        nodes.clear();
        active = -1;
        restoredFilter = null;
        changed();
    }

    void point(BlockVector3 hit, boolean start) {
        if (editor.busy()) {
            return;
        }
        var p = onFace && !editor.camera.design.planar ? hit.add(editor.face) : hit;
        if (lockHeight && !editor.camera.design.planar && !nodes.isEmpty() && mode.sweep()) {
            p = p.withY(nodes.get(0).position().getY());
        }
        boolean single = mode == PathOps.Mode.TEXT || mode.transform();
        boolean replace = !nodes.isEmpty() && (single || mode == PathOps.Mode.SUPER && nodes.size() == 2
                || !start && !(freehand && mode.sweep()));
        if (replace) {
            move(p);
        } else if (nodes.isEmpty() || !nodes.get(nodes.size() - 1).position().equals(p)) {
            if (nodes.size() >= 1024) {
                editor.error = "控制点已达上限 1024";
                return;
            }
            nodes.add(new PathCurve.Node(p, radius, roll, ""));
            active = nodes.size() - 1;
            changed();
        }
        editor.status = mode.label + " · " + nodes.size() + " 点 · " + p;
    }

    void update(BlockVector3 position, int radius, int roll, String material) {
        if (current() == null || editor.busy()) {
            return;
        }
        try {
            nodes.set(active, new PathCurve.Node(position, radius, roll, material));
            changed();
        } catch (IllegalArgumentException invalid) {
            editor.invalidateEdit();
            editor.error = invalid.getMessage();
        }
    }

    void move(BlockVector3 next) {
        var current = current();
        if (current != null) {
            update(next, (int) current.radius(), (int) current.roll(), current.material());
        }
    }

    void remove() {
        if (current() != null && !editor.busy()) {
            nodes.remove(active);
            active = Math.min(active, nodes.size() - 1);
            changed();
            preview();
        }
    }

    void insert() {
        if (active < 0 || active + 1 >= nodes.size() || nodes.size() >= 1024 || editor.busy()) {
            return;
        }
        var first = current();
        var second = nodes.get(active + 1);
        var mid = first.position().toVector3().add(second.position().toVector3()).multiply(0.5).round().toBlockPoint();
        if (mid.equals(first.position()) || mid.equals(second.position())) {
            editor.error = "两点之间没有空余格";
            return;
        }
        nodes.add(++active, first.at(mid));
        changed();
        preview();
    }

    void useSelected() {
        var entry = editor.library.selected;
        if (entry == null || editor.busy()) {
            editor.error = "请先在蓝图库选中一份单层奇数宽路面";
            return;
        }
        changed();
        editor.run(ctx -> BlueprintLibrary.inspect(ctx, entry), this::useProfile);
    }

    void useProfile(BlueprintLibrary.Model model) {
        var bounds = model.bounds().size();
        if (bounds.getY() != 1 || bounds.getX() > 65 || bounds.getX() % 2 != 1 || model.blocks() == 0) {
            editor.error = "要求非空单层蓝图，X 宽为奇数且不超过 65 格";
            return;
        }
        mode(PathOps.Mode.ROAD);
        profile = model.revision();
        radius = bounds.getX() / 2;
        nodes.replaceAll(n -> new PathCurve.Node(n.position(), radius, n.roll(), n.material()));
        changed();
        editor.status = "已读取 " + bounds.getX() + "×" + bounds.getZ() + " 路面，沿 Z 逐行重复";
        preview();
    }

    void detach() {
        profile = null;
        changed();
        preview();
    }

    private ShapeOps.Filter restoredFilter;

    Saved snapshot() {
        var options = new PathOps.Options(kind, closed, hollow, sag, columns, degrees, copies,
                exponent, supportDepth, keepExisting);
        var lettering = new PathOps.Lettering(text, font, size, turns, flat);
        var filter = useFilter ? (restoredFilter == null ? editor.shape.filter() : restoredFilter) : ShapeOps.Filter.ANY;
        var request = new PathOps.Request(mode, nodes, options, material, stripe, foundation,
                mode == PathOps.Mode.ROAD ? profile : null, lettering, filter);
        return new Saved(request, active, freehand, local, onFace, lockHeight, useFilter, radius, roll);
    }

    void preview() {
        if (editor.busy()) {
            return;
        }
        remember();
        if (!ready()) {
            return;
        }
        changed();
        if (editor.error != null) {
            return;
        }
        try {
            var draft = snapshot();
            var selection = editor.selection;
            pending = draft;
            editor.preview(ctx -> PathOps.preview(ctx, selection, draft.request));
        } catch (IllegalArgumentException invalid) {
            editor.error = invalid.getMessage();
        }
    }

    void confirmed() {
        saved = pending;
        clear();
        editor.status += " · 可恢复路径控制点";
    }

    void restore() {
        if (saved != null && !editor.busy()) {
            restore(saved);
        }
    }

    void restore(Saved snapshot) {
        clear();
        var request = snapshot.request;
        var options = request.options();
        var lettering = request.text();
        mode = request.mode();
        nodes.addAll(request.nodes());
        active = snapshot.active;
        freehand = snapshot.freehand;
        onFace = snapshot.onFace;
        lockHeight = snapshot.lockHeight;
        local = snapshot.local;
        useFilter = snapshot.useFilter;
        restoredFilter = useFilter ? request.filter() : null;
        radius = snapshot.radius;
        roll = snapshot.roll;
        kind = options.curve();
        closed = options.closed();
        hollow = options.hollow();
        sag = options.sag();
        columns = options.columns();
        degrees = options.degrees();
        copies = options.copies();
        exponent = options.exponent();
        supportDepth = options.supportDepth();
        keepExisting = options.keepExisting();
        material = request.material();
        stripe = request.stripe();
        foundation = request.foundation();
        profile = request.profile();
        text = lettering.value();
        font = lettering.font();
        size = lettering.size();
        turns = lettering.turns();
        flat = lettering.flat();
        preview();
    }
}
