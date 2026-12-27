// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.ClipboardOps;
import top.aihmc.voxitect.world.PathCurve;
import top.aihmc.voxitect.world.Placement;

/** A handle owns the pointer until release, including when it crosses a panel. */
final class GizmoControls {
    private enum Mode { BOX, CLIPBOARD, BLUEPRINT, PATH, SCATTER }
    private record Target(Mode mode, Box box, BlockVector3 pivot, int turns, PathCurve.Frame basis) {
        Target(Mode mode, Box box, BlockVector3 pivot, int turns) {
            this(mode, box, pivot, turns, null);
        }

        Vec3 center() {
            if (box == null) {
                return new Vec3(pivot.getX() + .5, pivot.getY() + .5, pivot.getZ() + .5);
            }
            var min = box.min();
            var size = box.size();
            return new Vec3(min.getX() + size.getX() * .5, min.getY() + size.getY() * .5, min.getZ() + size.getZ() * .5);
        }
    }

    private record Grab(Target target, Gizmo.Layout layout, Gizmo.Part part, Gizmo.Point start,
                        Box previousDraft, boolean previewed) {}

    private final EditorState editor;
    private Grab grab;
    private int amount;
    Gizmo.Layout layout;
    Gizmo.Part hover;

    GizmoControls(EditorState editor) {
        this.editor = editor;
    }

    boolean dragging() {
        return grab != null;
    }

    boolean local() {
        return editor.tool == EditorState.Tool.PATH && editor.path.local;
    }

    String label(Gizmo.Part part) {
        if (local() && part.side == 0 && part != Gizmo.Part.TURN) {
            return switch (part) {
                case X -> "局部侧向";
                case Y -> "局部上方";
                case Z -> "局部切向";
                default -> part.label();
            };
        }
        return part.label();
    }

    private Target target() {
        if (!editor.showGuides || editor.busy()) {
            return null;
        }
        if (editor.tool == EditorState.Tool.SCATTER && editor.scatter.current() != null) {
            var place = editor.scatter.current().placement();
            return new Target(Mode.SCATTER, null, place.target(), place.turns());
        }
        if (editor.tool == EditorState.Tool.PATH && editor.path.current() != null) {
            var path = editor.path;
            var basis = grab != null ? grab.target.basis : local()
                    ? PathCurve.local(path.nodes, path.active, path.closed, path.guide) : null;
            return new Target(Mode.PATH, null, path.current().position(), 0, basis);
        }
        if ((editor.tool == EditorState.Tool.SELECT || editor.tool == EditorState.Tool.SHIFT)
                && editor.frame() != null && (editor.frameDraft != null || editor.selection.cuboid())) {
            return new Target(Mode.BOX, editor.frame(), null, 0);
        }
        if (editor.tool == EditorState.Tool.CLIPBOARD && editor.clip.action != ClipboardOps.Mode.CUT
                && editor.clip.landing != null) {
            return new Target(Mode.CLIPBOARD, null, editor.clip.landing, editor.clip.turns);
        }
        if (editor.file.active() && editor.file.landing != null) {
            return new Target(Mode.BLUEPRINT, null, editor.file.landing, editor.file.turns);
        }
        return null;
    }

    boolean update(Camera camera, float width, float height, Gizmo.Point cursor, boolean available,
                   boolean pressed, boolean down) {
        var target = target();
        if (target == null) {
            layout = null;
            hover = null;
            grab = null;
            return false;
        }
        var projection = WorldGuides.projection(new Matrix4f());
        layout = Gizmo.project(projection, camera.getPosition(), width, height, target.center(), target.box,
                target.mode == Mode.CLIPBOARD || target.mode == Mode.BLUEPRINT || target.mode == Mode.SCATTER, target.basis);
        if (grab != null) {
            hover = grab.part;
            move(cursor);
            if (!down) {
                var previous = grab;
                grab = null;
                if (amount != 0 || previous.previewed && editor.preview == null) {
                    recalculate(previous.target);
                }
            }
            return true;
        }
        hover = available && layout != null ? layout.pick(cursor) : null;
        if (target.mode == Mode.PATH && available && pressed && hover == null) {
            var path = editor.path;
            float best = 10;
            int nearest = -1;
            for (int i = 0; i < path.nodes.size(); i++) {
                var point = Gizmo.projectPoint(projection, camera.getPosition(), width, height, path.nodes.get(i).position());
                if (point != null && point.minus(cursor).length() < best) {
                    best = point.minus(cursor).length();
                    nearest = i;
                }
            }
            if (nearest >= 0 && !(path.freehand && nearest == path.active)) {
                path.select(nearest);
                return true;
            }
        }
        if (hover != null && pressed) {
            grab = new Grab(target, layout, hover, cursor, editor.frameDraft, editor.preview != null);
            amount = 0;
            return true;
        }
        return false;
    }

    private void move(Gizmo.Point cursor) {
        var part = grab.part;
        int next = part == Gizmo.Part.TURN ? grab.layout.turns(grab.start, cursor)
                : grab.layout.axes().get(part.axis).motion(cursor.minus(grab.start));
        if (next == amount) {
            return;
        }
        try {
            apply(grab.target, part, next);
            amount = next;
            editor.error = null;
            editor.status = label(part) + " · " + (part == Gizmo.Part.TURN ? next * 90 + "°" : next + " 格");
        } catch (IllegalArgumentException invalid) {
            editor.error = invalid.getMessage();
        }
    }

    private void apply(Target target, Gizmo.Part part, int value) {
        if (target.mode == Mode.BOX) {
            var next = part.side == 0 ? target.box.shift(Gizmo.vector(part.axis, value))
                    : Gizmo.resize(target.box, part, value);
            editor.setBox(next.first(), next.second());
            return;
        }
        if (target.mode == Mode.PATH) {
            var offset = target.basis == null ? Gizmo.vector(part.axis, value)
                    : target.basis.axis(part.axis).multiply(value).round().toBlockPoint();
            var point = target.pivot.add(offset);
            Box.checkCoordinates(point);
            editor.path.move(point);
            return;
        }
        int turns = target.turns;
        var landing = target.pivot;
        if (part == Gizmo.Part.TURN) {
            turns = Math.floorMod(turns + value, 4);
        } else {
            landing = landing.add(Gizmo.vector(part.axis, value));
            Box.checkCoordinates(landing);
        }
        editor.invalidateEdit();
        if (target.mode == Mode.CLIPBOARD) {
            editor.clip.landing = landing;
            editor.clip.turns = turns;
        } else if (target.mode == Mode.SCATTER) {
            var place = editor.scatter.current().placement();
            editor.scatter.move(new Placement(landing, turns, place.mirrorX(), place.mirrorZ()));
        } else {
            editor.file.landing = landing;
            editor.file.turns = turns;
        }
    }

    private void recalculate(Target target) {
        if (target.mode == Mode.CLIPBOARD) {
            editor.clip.preview();
        } else if (target.mode == Mode.BLUEPRINT) {
            editor.file.preview();
        } else if (target.mode == Mode.PATH) {
            editor.path.preview();
        } else if (target.mode == Mode.SCATTER) {
            editor.scatter.preview();
        }
    }

    boolean cancel() {
        if (grab == null) {
            return false;
        }
        var previous = grab;
        grab = null;
        editor.error = null;
        editor.status = "已取消本次手柄拖动";
        if (previous.target.mode == Mode.BOX) {
            editor.frameDraft = previous.previousDraft;
        } else {
            apply(previous.target, previous.part, 0);
            if (previous.previewed) {
                recalculate(previous.target);
            }
        }
        return true;
    }
}
