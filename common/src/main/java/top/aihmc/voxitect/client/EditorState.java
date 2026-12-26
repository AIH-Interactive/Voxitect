package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.aihmc.voxitect.world.EditContext;
import top.aihmc.voxitect.world.WorldAccess;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Game-thread state of one editor. Live WorldEdit objects stay on the server. */
final class EditorState {
    private static final Logger LOGGER = LoggerFactory.getLogger(EditorState.class);

    enum Tool {
        INSPECT("取点", "grid"), HAND("查看", "hand");

        final String label;
        final String icon;

        Tool(String label, String icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private final WorldAccess world;
    private CompletableFuture<?> pending;
    EditContext.Info info;
    String status = "正在读取世界";
    String error;
    Tool tool = Tool.INSPECT;
    BlockVector3 hover;
    BlockVector3 draft;
    BlockVector3 anchor;
    boolean showGuides = true;
    boolean exitRequested;

    EditorState(WorldAccess world) {
        this.world = world;
    }

    boolean busy() {
        return pending != null && !pending.isDone();
    }

    <T> void run(WorldAccess.Task<T> task, Consumer<T> accept) {
        if (busy()) {
            return;
        }
        error = null;
        var request = world.submit(task);
        pending = request;
        request.whenComplete((value, failure) -> {
            if (request != pending || request.isCancelled()) {
                return;
            }
            if (failure != null) {
                LOGGER.warn("Editor operation failed", failure);
                error = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
            } else {
                accept.accept(value);
            }
        });
    }

    void refresh() {
        run(EditContext::inspect, snapshot -> {
            info = snapshot;
            status = "世界信息已更新";
        });
    }

    void select(Tool next) {
        if (!busy() && next != tool) {
            cancel();
            tool = next;
            status = next.label;
        }
    }

    void pick(BlockVector3 point) {
        if (!busy()) {
            draft = point;
            status = "已吸附方块格，确认后保留参考点";
        }
    }

    boolean canConfirm() {
        return !busy() && draft != null;
    }

    void confirm() {
        if (canConfirm()) {
            anchor = draft;
            draft = null;
            status = "参考点已更新";
        }
    }

    boolean cancel() {
        if (busy() || draft == null) {
            return false;
        }
        draft = null;
        status = "已取消草稿";
        return true;
    }

    void close() {
        if (pending != null) {
            pending.cancel(false);
        }
    }
}
