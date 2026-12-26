package top.aihmc.voxitect.bridge;

import com.fastasyncworldedit.core.FaweAPI;

/** Only resolved on installations which provide FAWE. */
final class FastDispatch {
    private FastDispatch() {}

    static void edit(Runnable operation) {
        FaweAPI.getTaskManager().async(operation);
    }
}
