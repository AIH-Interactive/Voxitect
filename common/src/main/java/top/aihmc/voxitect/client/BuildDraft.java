// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import top.aihmc.voxitect.world.BuildOps;
import top.aihmc.voxitect.world.ShapeOps;

import java.util.ArrayList;
import java.util.List;

final class BuildDraft {
    private final EditorState editor;
    private long gesture;
    record Hit(BlockVector3 block, BlockVector3 normal) {}

    final List<Hit> points = new ArrayList<>();
    BuildOps.Mode mode = BuildOps.Mode.DRAW;
    BlockVector3 direction = BlockVector3.at(0, 1, 0);
    BlockVector3 pivot;
    String material = "minecraft:stone_bricks";
    int radius;
    int count = 3;
    int step = 5;
    int grow;
    boolean shell;
    boolean skipAir = true;
    boolean entities;
    boolean within;
    boolean moveFace;
    boolean replaceable = true;
    boolean mirrorX;
    boolean mirrorY;
    boolean mirrorZ;
    int rotations = 1;
    boolean useFilter;
    boolean onFace = true;
    boolean followFace = true;

    BuildDraft(EditorState editor) {
        this.editor = editor;
    }

    void mode(BuildOps.Mode next) {
        if (editor.busy() || mode == next) {
            return;
        }
        if (!next.stroke()) {
            editor.discardStrokes();
        }
        changed();
        points.clear();
        mode = next;
        radius = mode == BuildOps.Mode.BALL || mode == BuildOps.Mode.CYLINDER ? 3 : 0;
        count = switch (mode) {
            case HOLLOW -> 1;
            case SMEAR -> 32;
            default -> 3;
        };
        if (mode == BuildOps.Mode.MIRROR && !mirrorX && !mirrorY && !mirrorZ && rotations == 1) {
            mirrorX = true;
        }
    }

    BlockVector3 pivot() {
        if (pivot != null) {
            return pivot;
        }
        if (editor.anchor != null) {
            return editor.anchor;
        }
        if (editor.frame() != null) {
            return editor.frame().first();
        }
        return points.isEmpty() ? BlockVector3.ZERO : position(points.get(0));
    }

    private BlockVector3 position(Hit hit) {
        return switch (mode) {
            case DRAW, LINE, BALL, CYLINDER -> onFace ? hit.block.add(hit.normal) : hit.block;
            default -> hit.block;
        };
    }

    List<BlockVector3> positions() {
        return points.stream().map(this::position).toList();
    }

    void point(BlockVector3 hit, boolean start) {
        if (editor.busy()) {
            return;
        }
        changed();
        if (start && followFace && !mode.region()) {
            direction = editor.face;
        }
        if (mode.region()) {
            if (mode == BuildOps.Mode.MIRROR) {
                pivot = hit;
            }
            return;
        }
        if (start || points.isEmpty()) {
            gesture++;
        }
        var contact = new Hit(hit, editor.camera.design.planar ? BlockVector3.ZERO : editor.face);
        if (mode == BuildOps.Mode.LINE) {
            if (points.size() == 2) {
                if (start) {
                    points.clear();
                } else {
                    points.remove(points.size() - 1);
                }
            }
        } else if (start || !mode.stroke()) {
            points.clear();
        }
        if (points.isEmpty() || !points.get(points.size() - 1).equals(contact)) {
            points.add(contact);
        }
        editor.status = mode.label + " · " + position(contact) + " · 松开预览";
    }

    void changed() {
        editor.invalidateEdit();
        editor.error = null;
    }

    boolean ready() {
        return mode.region() ? editor.frame() != null : points.size() >= (mode == BuildOps.Mode.LINE ? 2 : 1);
    }

    void release() {
        if (ready()) {
            preview();
        }
    }

    void preview() {
        if (editor.busy()) {
            return;
        }
        changed();
        var selection = editor.selection;
        try {
            var symmetry = mode == BuildOps.Mode.STACK || mode == BuildOps.Mode.ARRAY ? BuildOps.Symmetry.NONE
                    : new BuildOps.Symmetry(pivot(), mirrorX, mirrorY, mirrorZ, rotations);
            boolean hollow = shell && (mode == BuildOps.Mode.BALL || mode == BuildOps.Mode.CYLINDER);
            var options = new BuildOps.Request(mode, positions(), direction, radius, count, step, grow, material,
                    hollow, skipAir, entities, within && !mode.region(), moveFace, replaceable, symmetry,
                    useFilter ? editor.shape.filter() : ShapeOps.Filter.ANY);
            if (mode.stroke()) {
                editor.buildStroke(gesture, ctx -> BuildOps.preview(ctx, selection, options));
            } else {
                editor.preview(ctx -> BuildOps.preview(ctx, selection, options));
            }
        } catch (IllegalArgumentException invalid) {
            editor.error = invalid.getMessage();
        }
    }
}
