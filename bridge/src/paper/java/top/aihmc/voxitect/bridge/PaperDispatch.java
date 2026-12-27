// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.bridge;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Loaded only after confirming the Paper API. Its public boundary uses Spigot types. */
final class PaperDispatch {
    private PaperDispatch() {}

    static void player(Plugin plugin, Player player, Runnable work) {
        player.getScheduler().execute(plugin, work, null, 1L);
    }

    static void tell(Player player, String message) {
        Audience audience = player;
        audience.sendMessage(Component.text(message));
    }

    static void main(Plugin plugin, Runnable work) {
        plugin.getServer().getGlobalRegionScheduler().execute(plugin, work);
    }

    static void async(Plugin plugin, Runnable work) {
        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> work.run());
    }
}
