// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/** Isolated local test provider. Never bundled in the Bridge or a client. */
public final class PermissionFixture extends JavaPlugin {
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof ConsoleCommandSender) || args.length != 1
                || !"127.0.0.1".equals(getServer().getIp())) return false;
        var player = getServer().getPlayerExact("VoxitectCheck");
        if (player == null || player.isOp() && !args[0].equals("grant")) return false;
        switch (args[0]) {
            case "admin" -> player.addAttachment(this, "voxitect.admin", true);
            case "revoke" -> player.addAttachment(this, "worldedit.region.set", false);
            case "opdeny", "grant" -> {
                player.addAttachment(this, "voxitect.admin", false);
                player.addAttachment(this, "voxitect.reload", args[0].equals("grant"));
            }
            default -> { return false; }
        }
        var root = getServer().getPluginCommand("voxitect");
        var suggestions = root.tabComplete(player, "voxitect", new String[] { "re" });
        if (suggestions.contains("reload") != player.hasPermission("voxitect.reload")) {
            throw new IllegalStateException("Reload command suggestion leaked");
        }
        getLogger().info("Test permission " + args[0] + " op=" + player.isOp());
        return true;
    }
}
