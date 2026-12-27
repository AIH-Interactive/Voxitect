// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.bridge;

import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.world.block.BlockTypes;
import org.bukkit.entity.Player;

final class EngineAccess {
    private EngineAccess() {}

    static boolean blocksReady() {
        // A provider may stay enabled after its own adapter failed during registry initialization.
        try {
            return BlockTypes.AIR != null && BlockTypes.STONE != null && BlockTypes.STONE.getDefaultState() != null;
        } catch (ExceptionInInitializerError | NoClassDefFoundError brokenRegistry) {
            return false;
        }
    }

    static String inspect(Player player) {
        var actor = BukkitAdapter.adapt(player);
        if (!player.getUniqueId().equals(actor.getUniqueId())) {
            throw new IllegalStateException("WorldEdit actor identity mismatch");
        }
        var session = WorldEdit.getInstance().getSessionManager().getIfPresent(actor);
        var world = actor.getWorld();
        long volume = 0;
        if (session != null && session.isSelectionDefined(world)) {
            try {
                volume = session.getSelection(world).getVolume();
            } catch (IncompleteRegionException changed) {
                throw new IllegalStateException("Selection changed, please retry", changed);
            }
        }
        return "actor=" + actor.getUniqueId() + " world=" + world.getName() + " selection=" + volume;
    }
}
