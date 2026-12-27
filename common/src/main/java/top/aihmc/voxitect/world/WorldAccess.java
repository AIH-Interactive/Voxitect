// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/** Operations run on the integrated server. Return immutable values, never live world handles. */
public interface WorldAccess {
    boolean isCurrent();

    Path workspace();

    @FunctionalInterface
    interface Task<T> {
        T run(EditContext context) throws Exception;
    }

    /** Submit on the client thread. Both success and failure are delivered on that thread. */
    <T> CompletableFuture<T> submit(Task<T> task);
}
