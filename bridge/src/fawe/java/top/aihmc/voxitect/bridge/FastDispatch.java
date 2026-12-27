// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.bridge;

import com.fastasyncworldedit.core.FaweAPI;
import com.fastasyncworldedit.core.configuration.Settings;
import com.sk89q.worldedit.entity.Player;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Region;

import java.util.function.Predicate;

/** Only resolved on installations which provide FAWE. */
final class FastDispatch {
    private FastDispatch() {}

    // FAWE applies these regions at write time. Read the same boundaries before sampling the
    // world so an out-of-region preview or clipboard cannot disclose protected blocks.
    static Predicate<BlockVector3> regionCheck(Player player) {
        var settings = Settings.settings();
        if (!settings.REGION_RESTRICTIONS || player.hasPermission("fawe.bypass.regions")) return point -> true;
        var allowed = player.getAllowedRegions();
        var denied = settings.REGION_RESTRICTIONS_OPTIONS.ALLOW_BLACKLISTS
                ? player.getDisallowedRegions() : new Region[0];
        return point -> contains(allowed, point) && !contains(denied, point);
    }

    private static boolean contains(Region[] regions, BlockVector3 point) {
        for (var region : regions) {
            if (region.contains(point)) return true;
        }
        return false;
    }

    static void edit(Runnable operation) {
        FaweAPI.getTaskManager().async(operation);
    }
}
