// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.world.phys.Vec3;
import top.aihmc.voxitect.world.Box;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class SceneNotes {
    enum Kind {
        RULER("标尺", 2), PIN("文字", 1), DRAW("画笔", 2), OUTLINE("轮廓", 3), IMAGE("图片", 1),
        MOVE("移动", 1), ERASE("擦除", 1);

        final String label;
        final int minimum;

        Kind(String label, int minimum) {
            this.label = label;
            this.minimum = minimum;
        }
    }

    record Note(int id, Kind kind, List<BlockVector3> points, String text, String tag, int color, String image) {
        Note {
            points = List.copyOf(points);
            if (kind == Kind.ERASE || kind == Kind.MOVE || points.size() < kind.minimum || points.size() > 1024
                    || text.length() > 160 || tag.length() > 40 || id < 1) {
                throw new IllegalArgumentException("请检查标注的点数、文字（160 字）和标签（40 字）");
            }
            for (var p : points) {
                Box.checkCoordinates(p);
            }
        }

        Note moved(BlockVector3 destination) {
            var delta = destination.subtract(points.get(0));
            return new Note(id, kind, points.stream().map(p -> p.add(delta)).toList(), text, tag, color, image);
        }

        String label() {
            String title = text.isBlank() ? kind.label : text;
            if (kind == Kind.RULER) {
                title += String.format(Locale.ROOT, " · %.2f 格", Measurement.of(points).length());
            }
            return "#" + id + " " + title;
        }
    }

    record Page(List<Note> notes) {
        Page {
            notes = List.copyOf(notes);
            if (notes.size() > 256) {
                throw new IllegalArgumentException("标注数量上限 256");
            }
        }
    }

    private static final String FILE = "annotations.json";
    private final EditorState editor;
    private final WorkspaceFiles files;
    private boolean readable = true;
    final AnnotationImages pictures;
    List<String> images = List.of();
    List<Note> notes = List.of();
    final List<BlockVector3> points = new ArrayList<>();
    Kind kind = Kind.PIN;
    String text = "";
    String tag = "";
    String filter = "";
    String image = "";
    int color = 0xFFFFD78A;
    int active = -1;
    boolean visible = true;
    boolean erasing;

    SceneNotes(EditorState editor, WorkspaceFiles files) {
        this.editor = editor;
        this.files = files;
        pictures = files.images();
    }

    void refreshImages() {
        try {
            images = pictures.list();
            editor.status = "找到 " + images.size() + " 个本地 PNG";
        } catch (IOException failure) {
            editor.error = failure.getMessage();
        }
    }

    void load() {
        try {
            notes = files.read(FILE, Page.class, new Page(List.of())).notes;
        } catch (IOException failure) {
            readable = false;
            editor.error = "标注读取失败，已保留原文件 · " + failure.getMessage();
        }
    }

    boolean ruler() {
        return editor.tool == EditorState.Tool.RULER;
    }

    Kind mode() {
        return ruler() ? Kind.RULER : kind;
    }

    void mode(Kind next) {
        if (next != kind) {
            clear();
            kind = next;
            if (kind == Kind.IMAGE) {
                refreshImages();
            }
        }
    }

    boolean matches(Note note) {
        return filter.isBlank() || (note.tag + " " + note.label()).toLowerCase(Locale.ROOT)
                .contains(filter.strip().toLowerCase(Locale.ROOT));
    }

    Note selected() {
        return notes.stream().filter(n -> n.id == active).findFirst().orElse(null);
    }

    void select(int id, boolean focus) {
        clear();
        active = id;
        var note = selected();
        if (note == null) {
            return;
        }
        text = note.text;
        tag = note.tag;
        color = note.color;
        image = note.image;
        if (focus) {
            var box = Measurement.of(note.points).bounds();
            var center = box.min().toVector3().add(box.size().toVector3().multiply(0.5));
            editor.camera.overhead(new Vec3(center.getX(), box.max().getY() + 1, center.getZ()),
                    Math.max(12, Math.max(box.size().getX(), box.size().getZ()) * 1.4));
        }
        editor.status = note.label() + " · " + note.points.get(0);
    }

    void point(BlockVector3 p, boolean start) {
        editor.error = null;
        var mode = mode();
        if (mode == Kind.ERASE) {
            if (start) {
                erase();
            }
            return;
        }
        erasing = false;
        if (mode == Kind.MOVE && selected() == null) {
            editor.error = "请先选中需要移动的标注";
            return;
        }
        if (mode == Kind.DRAW && start || mode == Kind.MOVE || mode == Kind.PIN || mode == Kind.IMAGE) {
            points.clear();
        } else if (!start && mode != Kind.DRAW && !points.isEmpty()) {
            points.remove(points.size() - 1);
        }
        if (points.size() < 1024 && (points.isEmpty() || !points.get(points.size() - 1).equals(p))) {
            points.add(p);
        }
        editor.status = mode.label + " · " + points.size() + " 点 · " + p;
    }

    void erase() {
        if (selected() != null) {
            clear();
            erasing = true;
            editor.status = "确认删除本地标注 #" + active;
        } else {
            editor.error = "请先选中标注";
        }
    }

    boolean pending() {
        return erasing || !points.isEmpty();
    }

    boolean ready() {
        return erasing || points.size() >= mode().minimum;
    }

    String action() {
        return erasing ? "删除标注 #" + active : mode().label + " · " + points.size() + " 点";
    }

    void clear() {
        erasing = false;
        points.clear();
        editor.error = null;
    }

    void useBounds() {
        var current = selected();
        var source = points.isEmpty() && current != null ? current.points : points;
        if (!source.isEmpty()) {
            var box = Measurement.of(source).bounds();
            editor.select(EditorState.Tool.SELECT);
            editor.setBox(box.first(), box.second());
        }
    }

    void rename() {
        var current = selected();
        if (current != null) {
            save(true);
        }
    }

    void confirm() {
        save(false);
    }

    private void save(boolean rename) {
        if (!readable) {
            editor.error = "原标注文件无法读取，请先检查 annotations.json";
            return;
        }
        try {
            if (!erasing && !rename && mode() == Kind.IMAGE) {
                pictures.read(image);
            }
            var result = new ArrayList<>(notes);
            var current = selected();
            int id = active;
            if (rename) {
                if (current.kind == Kind.IMAGE) {
                    pictures.read(image);
                }
                result.set(result.indexOf(current), new Note(id, current.kind, current.points, text, tag, color,
                        current.kind == Kind.IMAGE ? image : ""));
            } else if (erasing) {
                result.remove(current);
                id = -1;
            } else if (mode() == Kind.MOVE) {
                result.set(result.indexOf(current), current.moved(points.get(points.size() - 1)));
            } else {
                id = notes.stream().mapToInt(Note::id).max().orElse(0) + 1;
                result.add(new Note(id, mode(), points, text, tag, color, mode() == Kind.IMAGE ? image : ""));
            }
            var page = new Page(result);
            files.write(FILE, page);
            notes = page.notes;
            active = id;
            clear();
            editor.status = "本地标注已保存 · " + notes.size() + " 项 · 未修改世界";
        } catch (IOException | IllegalArgumentException invalid) {
            editor.error = invalid.getMessage();
        }
    }
}
