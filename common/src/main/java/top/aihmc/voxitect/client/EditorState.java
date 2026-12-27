// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.client.EditorKeybindings.Action;
import com.sk89q.worldedit.math.BlockVector3;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.aihmc.voxitect.protocol.Conflicts;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Construction;
import top.aihmc.voxitect.world.Box;
import top.aihmc.voxitect.world.BuildOps;
import top.aihmc.voxitect.world.ClipboardOps;
import top.aihmc.voxitect.world.EditContext;
import top.aihmc.voxitect.world.Edits;
import top.aihmc.voxitect.world.Materials;
import top.aihmc.voxitect.world.Selections;
import top.aihmc.voxitect.world.StrokeHistory;
import top.aihmc.voxitect.world.WorldAccess;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Game-thread state of one editor. Live WorldEdit objects stay on the server. */
final class EditorState {
    private static final Logger LOGGER = LoggerFactory.getLogger(EditorState.class);

    enum Tool {
        INSPECT("取点", "grid"), HAND("查看", "hand"),
        SELECT("框选", "select"), SHIFT("平移选框", "move_selection"),
        MATERIAL("填充与换材", "replace"), HISTORY("历史", "history"),
        CLIPBOARD("剪贴板", "copy"), LIBRARY("蓝图库", "library"),
        SHAPE("复合选区", "magic"), BUILD("建造", "build"), BRUSH("笔刷与地形", "brush"),
        PATH("路径与建模", "path"), SCATTER("蓝图散布", "stamp"),
        EXPRESSION("表达式笔刷", "paint"), FLUID("流体模拟", "terrain"),
        RULER("标尺测量", "ruler"), NOTE("场景标注", "note"), DRAFTS("草稿箱", "save");

        final String label;
        final String icon;

        Tool(String label, String icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    final EditorCamera camera = new EditorCamera();
    final GizmoControls gizmo = new GizmoControls(this);
    Vec3 focus;
    private final WorldAccess world;
    final LibraryState library;
    final FileDraft file = new FileDraft(this);
    private CompletableFuture<?> pending;
    EditContext.Info info;
    Selections.Snapshot selection;
    Selections.Distribution stats;
    Edits.Preview preview;
    Conflicts conflicts = Conflicts.NONE;
    private CompletableFuture<Conflicts> review;
    private int reviewTicks;
    final Deque<Edits.Result> recent = new ArrayDeque<>();
    String pickedSource;
    final ClipDraft clip = new ClipDraft(this);
    final ShapeDraft shape = new ShapeDraft(this);
    final BuildDraft build = new BuildDraft(this);
    final BrushDraft brush = new BrushDraft(this);
    final PathDraft path = new PathDraft(this);
    final ScatterDraft scatter = new ScatterDraft(this);
    final CandidateGhost candidates = new CandidateGhost();
    final HistoryDraft history = new HistoryDraft(this);
    final AdvancedDraft advanced = new AdvancedDraft(this);
    final SceneNotes scene;
    final SceneGuides guides = new SceneGuides();
    final ToolShelf shelf;
    Materials.Request material;
    Materials.Request restoredMaterial;
    private long started;
    Box frameDraft;
    private Box dragStart;
    private BlockVector3 dragOrigin;
    private boolean dragFirst;
    private boolean waitingForSecond;
    String status = "正在读取世界";
    String error;
    Tool tool = Tool.INSPECT;
    BlockVector3 hover;
    BlockVector3 face = BlockVector3.at(0, 1, 0);
    BlockVector3 draft;
    BlockVector3 anchor;
    boolean showGuides = true;
    boolean hideSelf = true;
    private int strokeCursor;
    private int strokeCount;
    boolean exitRequested;

    EditorState(WorldAccess world, WorkspaceFiles files) {
        this.world = world;
        library = new LibraryState(this, world);
        scene = new SceneNotes(this, files);
        shelf = new ToolShelf(this, files);
    }

    boolean busy() {
        return pending != null && !pending.isDone();
    }

    <T> void run(WorldAccess.Task<T> task, Consumer<T> accept) {
        if (busy()) {
            return;
        }
        error = null;
        started = System.nanoTime();
        var request = world.submit(task);
        pending = request;
        request.whenComplete((value, failure) -> {
            if (request != pending || request.isCancelled()) {
                return;
            }
            if (failure != null) {
                if (failure instanceof Edits.Changed changed) {
                    conflicts = changed.conflicts();
                } else {
                    LOGGER.warn("Editor operation failed", failure);
                }
                error = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
            } else {
                accept.accept(value);
            }
        });
    }

    void refresh() {
        if (!busy()) {
            cancel();
            stats = null;
            run(Selections::read, snapshot -> {
                sync(snapshot);
                status = "世界与选区已更新";
                if (tool == Tool.HISTORY) {
                    history.refresh();
                }
            });
        }
    }

    void sync(Selections.Snapshot snapshot) {
        selection = snapshot;
        info = snapshot.info();
        stats = null;
    }

    Box frame() {
        return frameDraft != null ? frameDraft : selection == null ? null : selection.bounds();
    }

    boolean canDeselect() {
        return !busy() && !gizmo.dragging() && preview == null && strokeCount == 0
                && (selection != null && selection.hasSelection() || frameDraft != null
                || shape.pending != null || !shape.points.isEmpty());
    }

    void deselect() {
        if (!canDeselect()) {
            if (preview != null && !busy()) {
                status = "请先确认写入或按 Esc 取消预览，再取消选择";
            }
            return;
        }
        var expected = selection;
        if (expected == null || !expected.hasSelection()) {
            clearSelectionDraft();
            status = "已取消选择";
            return;
        }
        run(ctx -> Selections.deselect(ctx, expected), snapshot -> {
            sync(snapshot);
            clearSelectionDraft();
            status = "已取消选择，未改动方块";
        });
    }

    private void clearSelectionDraft() {
        conflicts = Conflicts.NONE;
        frameDraft = null;
        waitingForSecond = false;
        dragStart = null;
        dragOrigin = null;
        shape.clear();
    }

    void analyze() {
        if (busy() || hasDraft()) {
            return;
        }
        var expected = selection;
        stats = null;
        run(ctx -> Selections.analyze(ctx, expected), result -> {
            stats = result;
            status = "已统计 " + result.states().size() + " 种完整状态";
        });
    }

    void setBox(BlockVector3 first, BlockVector3 second) {
        updateBox(() -> new Box(first, second));
        waitingForSecond = false;
    }

    private boolean canAdjustBox() {
        if (frame() != null && frameDraft == null && !selection.cuboid()) {
            error = "当前形状不能按外框平移或改尺寸";
            return false;
        }
        return frame() != null;
    }

    void resize(BlockVector3 size) {
        if (canAdjustBox()) {
            updateBox(() -> frame().resize(size));
        }
    }

    void shift(BlockVector3 offset) {
        if (canAdjustBox()) {
            updateBox(() -> frame().shift(offset));
        }
    }

    private void updateBox(java.util.function.Supplier<Box> update) {
        if (busy()) {
            return;
        }
        try {
            frameDraft = update.get();
            stats = null;
            error = null;
            status = "选框草稿 · " + frameDraft.volume() + " 格，确认只更新选区";
        } catch (IllegalArgumentException invalid) {
            error = invalid.getMessage();
        }
    }

    void point(BlockVector3 point, boolean start) {
        if (busy()) {
            return;
        }
        if (tool == Tool.INSPECT) {
            pick(point);
        } else if (tool == Tool.SHAPE) {
            shape.point(point, start);
        } else if (tool == Tool.BUILD) {
            build.point(point, start);
        } else if (tool == Tool.BRUSH) {
            brush.point(point, start);
        } else if (tool == Tool.PATH) {
            path.point(point, start);
        } else if (tool == Tool.SCATTER) {
            scatter.point(point, start);
        } else if (tool == Tool.EXPRESSION || tool == Tool.FLUID) {
            advanced.point(point, start);
        } else if (tool == Tool.RULER || tool == Tool.NOTE) {
            scene.point(point, start);
        } else if (tool == Tool.LIBRARY && file.active()) {
            file.drag(camera.design.planar ? point : point.add(0, 1, 0));
        } else if (tool == Tool.CLIPBOARD && clip.action != ClipboardOps.Mode.CUT) {
            invalidateEdit();
            clip.landing = camera.design.planar ? point : point.add(0, 1, 0);
            status = "目标 " + clip.landing + "，松开计算预览";
        } else if (tool == Tool.SHIFT) {
            if (start) {
                dragStart = canAdjustBox() ? frame() : null;
                dragOrigin = point;
            }
            if (dragStart != null) {
                updateBox(() -> dragStart.shift(point.subtract(dragOrigin)));
            }
        } else if (tool == Tool.SELECT) {
            if (start) {
                Box current = frameDraft == null && selection != null && !selection.cuboid() ? null : frame();
                dragFirst = current != null && point.equals(current.first()) && !waitingForSecond;
                if (waitingForSecond || dragFirst || current != null && point.equals(current.second())) {
                    dragStart = current;
                } else if (current == null && selection != null && selection.partial() != null) {
                    dragStart = new Box(selection.partial(), point);
                } else {
                    dragStart = new Box(point, point);
                    setBox(point, point);
                    waitingForSecond = true;
                    return;
                }
            }
            if (dragStart != null) {
                setBox(dragFirst ? point : dragStart.first(), dragFirst ? dragStart.second() : point);
            }
        }
    }

    void releasePoint() {
        if (!busy() && tool == Tool.SHAPE) {
            shape.release();
        } else if (!busy() && tool == Tool.BUILD) {
            build.release();
        } else if (!busy() && tool == Tool.BRUSH) {
            brush.preview();
        } else if (!busy() && tool == Tool.PATH) {
            path.preview();
        } else if (!busy() && tool == Tool.SCATTER) {
            scatter.release();
        } else if (!busy() && (tool == Tool.EXPRESSION || tool == Tool.FLUID) && !advanced.points.isEmpty()) {
            advanced.preview();
        } else if (!busy() && file.active() && file.landing != null) {
            file.preview();
        } else if (!busy() && tool == Tool.CLIPBOARD && clip.landing != null && clip.action != ClipboardOps.Mode.CUT) {
            clip.preview();
        }
    }

    private static Cell cell(BlockVector3 p) {
        return new Cell(p.getX(), p.getY(), p.getZ());
    }

    Cell.Bounds designBounds() {
        var frame = frame();
        return frame == null ? null : cell(frame.min()).to(cell(frame.max()));
    }

    void construct(Construction shape, String material) {
        if (busy() || hasDraft() || previewHistory() || file.active()) {
            camera.design.message = "请先确认或取消当前草稿";
            return;
        }
        var expected = selection;
        preview(ctx -> BuildOps.construct(ctx, expected, shape, material));
    }

    boolean building() {
        return preview != null && (preview.name().equals("路径墙体") || preview.name().equals("轮廓拉伸"));
    }

    void overhead() {
        var box = frame();
        if (box != null) {
            var size = box.size();
            var center = box.min().toVector3().add(size.toVector3().multiply(0.5));
            camera.overhead(new Vec3(center.getX(), box.max().getY() + 1, center.getZ()),
                    Math.max(12, Math.max(size.getX(), size.getZ()) * 1.3));
        } else if (focus != null) {
            camera.overhead(focus, 20);
        }
        status = "俯视 · 滚轮缩放，中键平移，" + Action.RESET_CAMERA.key() + " 复位";
    }

    void resetCamera() {
        camera.reset();
        status = "已回到玩家视角";
    }

    void select(Tool next) {
        if (!busy() && next != tool) {
            if (!shelf.capture()) {
                return;
            }
            cancel();
            camera.design.begin(Drafting.Mode.NONE);
            tool = next;
            status = next.label;
            if (tool == Tool.CLIPBOARD) {
                clip.read();
            } else if (tool == Tool.LIBRARY) {
                library.refresh();
            } else if (tool == Tool.HISTORY) {
                history.refresh();
            }
        }
    }

    void pick(BlockVector3 point) {
        if (!busy()) {
            select(Tool.INSPECT);
            error = null;
            draft = point;
            status = "已吸附方块格，确认后保留参考点";
        }
    }

    void source(String id) {
        if (!busy()) {
            select(Tool.MATERIAL);
            pickedSource = id;
            status = "来源已设为 " + id;
        }
    }

    void previewMaterial(Materials.Mode mode, String source, String target, String mask, boolean preserve) {
        if (busy()) {
            return;
        }
        invalidateEdit();
        var expected = selection;
        try {
            var options = new Materials.Request(mode, source, target, mask, preserve);
            material = options;
            preview(ctx -> Materials.preview(ctx, expected, options));
        } catch (IllegalArgumentException invalid) {
            error = invalid.getMessage();
        }
    }

    void preview(WorldAccess.Task<Edits.Preview> prepare) {
        if (busy()) {
            return;
        }
        invalidateEdit();
        status = "正在计算预览";
        run(prepare, this::acceptPreview);
    }

    void reviewPreview() {
        if (preview == null || preview.changes() == 0 || busy() || error != null
                || review != null && !review.isDone() || ++reviewTicks < 20) return;
        reviewTicks = 0;
        var expected = preview;
        review = world.submit(ctx -> ctx.edits().review(ctx, expected.id()));
        review.whenComplete((result, failure) -> {
            if (preview != expected || !world.isCurrent()) return;
            if (failure != null) {
                conflicts = Conflicts.NONE;
                error = failure.getMessage();
            } else if (result != null) {
                conflicts = result;
            }
        });
    }

    void acceptPreview(Edits.Preview result) {
        preview = result;
        conflicts = result.conflicts();
        reviewTicks = 0;
        status = result.name() + " · 匹配 " + result.matched() + " 格"
                + (result.changes() == 0 ? "，无变化" : "，预计修改 " + result.changes() + " 格")
                + " · " + elapsed() + " ms";
    }

    long elapsed() {
        return (System.nanoTime() - started) / 1_000_000;
    }

    void stroke(WorldAccess.Task<Edits.Preview> prepare) {
        run(ctx -> ctx.edits().strokes().draw(ctx, prepare), this::showStrokes);
    }

    void buildStroke(long gesture, WorldAccess.Task<Edits.Preview> prepare) {
        run(ctx -> ctx.edits().strokes().drawBuild(ctx, gesture, prepare), this::showStrokes);
    }

    private void showStrokes(StrokeHistory.State state) {
        strokeCursor = state.cursor();
        strokeCount = state.size();
        if (strokeCursor == 0 && strokeCount > 0) {
            preview = null;
            conflicts = Conflicts.NONE;
        } else {
            acceptPreview(state.preview());
        }
        status = "预览 · " + strokeCursor + "/" + strokeCount + " 笔 · " + state.preview().changes() + " 格";
    }

    void discardStrokes() {
        if (strokeCount > 0) {
            strokeCount = strokeCursor = 0;
            world.submit(ctx -> {
                ctx.edits().strokes().clear();
                return null;
            });
        }
        invalidateEdit();
    }

    void invalidateEdit() {
        if (strokeCount > 0) {
            return;
        }
        if (!busy()) conflicts = Conflicts.NONE;
        if (preview != null && !busy()) {
            long id = preview.id();
            preview = null;
            world.submit(ctx -> {
                ctx.edits().cancel(id);
                return null;
            }).exceptionally(failure -> {
                LOGGER.debug("Discarding draft in a closed world", failure);
                return null;
            });
            status = "预览已清除";
        }
    }

    void applied(Edits.Result result) {
        conflicts = Conflicts.NONE;
        recent.addFirst(result);
        if (recent.size() > 50) {
            recent.removeLast();
        }
        status = result.message() + " · " + elapsed() + " ms";
        error = result.partial() ? result.message() : null;
    }

    boolean previewHistory() {
        return strokeCount > 0 || tool == Tool.PATH && path.hasSteps();
    }

    boolean canHistory(boolean redo) {
        if (busy() || gizmo.dragging()) {
            return false;
        }
        if (strokeCount > 0) {
            return redo ? strokeCursor < strokeCount : strokeCursor > 0;
        }
        return tool == Tool.PATH && path.hasSteps() ? path.canStep(redo) : !hasDraft();
    }

    void history(boolean redo) {
        if (!canHistory(redo)) {
            return;
        }
        if (strokeCount > 0) {
            run(ctx -> ctx.edits().strokes().move(ctx, redo), this::showStrokes);
        } else if (tool == Tool.PATH && path.hasSteps()) {
            path.step(redo);
        } else {
            stats = null;
            status = redo ? "正在重做" : "正在撤销";
            run(ctx -> ctx.edits().history(ctx, redo), result -> {
                applied(result);
                if (tool == Tool.HISTORY) {
                    history.refresh(true);
                }
            });
        }
    }

    boolean hasDraft() {
        return draft != null || frameDraft != null || preview != null || shape.pending != null
                || history.target >= 0 || scene.pending();
    }

    String draftLabel() {
        if (history.target >= 0) {
            return history.label();
        }
        if (scene.pending()) {
            return scene.action();
        }
        if (shape.pending != null) {
            int count = shape.pending.cells().members().size();
            return count == 0 ? "清除选区" : "复合选区 · " + count + " 格";
        }
        if (preview != null) {
            return preview.name() + " · " + preview.changes() + " 格";
        }
        return frameDraft != null ? "更新选框 · " + frameDraft.volume() + " 格" : "参考点 " + draft;
    }

    boolean canConfirm() {
        return !busy() && !gizmo.dragging() && hasDraft() && error == null
                && (!scene.pending() || scene.ready()) && (preview == null || preview.changes() > 0);
    }

    void confirm() {
        if (!canConfirm()) {
            return;
        }
        if (history.target >= 0) {
            history.confirm();
        } else if (scene.pending()) {
            scene.confirm();
            if (error == null) {
                shelf.consumed();
            }
        } else if (shape.pending != null) {
            shape.confirm();
        } else if (preview != null) {
            boolean building = building();
            long id = preview.id();
            strokeCount = strokeCursor = 0;
            status = "正在提交 " + preview.name();
            preview = null;
            conflicts = Conflicts.NONE;
            stats = null;
            run(ctx -> ctx.edits().confirm(ctx, id), result -> {
                applied(result);
                if (building) return;
                if (!result.partial()) {
                    shelf.consumed();
                }
                if (tool == Tool.HISTORY) {
                    history.refresh(true);
                } else if ((tool == Tool.EXPRESSION || tool == Tool.FLUID) && !result.partial()) {
                    advanced.points.clear();
                } else if (tool == Tool.BUILD && !result.partial()) {
                    build.points.clear();
                } else if (tool == Tool.BRUSH && !result.partial()) {
                    brush.points.clear();
                } else if (tool == Tool.PATH && !result.partial()) {
                    path.confirmed();
                } else if (tool == Tool.SCATTER && !result.partial()) {
                    scatter.clear();
                } else if (file.active() && !result.partial()) {
                    file.clear();
                    tool = Tool.INSPECT;
                } else if (tool == Tool.CLIPBOARD && clip.action == ClipboardOps.Mode.CUT && !result.partial()) {
                    run(ClipboardOps::inspect, info -> clip.info = info);
                } else if (tool == Tool.CLIPBOARD && !result.partial()) {
                    clip.landing = null;
                }
            });
        } else if (frameDraft != null) {
            var box = frameDraft;
            run(ctx -> Selections.apply(ctx, box), snapshot -> {
                sync(snapshot);
                cancel();
                status = "WorldEdit 选区已更新，未移动方块";
                shelf.consumed();
            });
        } else {
            anchor = draft;
            draft = null;
            status = "参考点已更新";
            shelf.consumed();
        }
    }

    boolean cancel() {
        if (!busy() && building()) {
            invalidateEdit();
            error = null;
            return true;
        }
        if (gizmo.cancel()) {
            return true;
        }
        if (busy() || conflicts.total() == 0 && !previewHistory() && !hasDraft() && !file.active()
                && shape.points.isEmpty() && build.points.isEmpty()
                && brush.points.isEmpty() && path.nodes.isEmpty() && scatter.stamps.isEmpty() && scatter.stroke.isEmpty()
                && advanced.points.isEmpty() && !(tool == Tool.CLIPBOARD && clip.landing != null)) {
            return false;
        }
        if (tool == Tool.CLIPBOARD) {
            clip.landing = null;
        }
        discardStrokes();
        file.clear();
        clearSelectionDraft();
        build.points.clear();
        brush.points.clear();
        path.clear();
        scatter.clear();
        scene.clear();
        advanced.clear();
        history.target = -1;
        invalidateEdit();
        error = null;
        draft = null;
        status = "已取消草稿";
        return true;
    }

    void close() {
        shelf.capture();
        library.close();
        preview = null;
        conflicts = Conflicts.NONE;
        if (review != null) review.cancel(false);
        if (pending != null) {
            pending.cancel(false);
        }
    }
}
