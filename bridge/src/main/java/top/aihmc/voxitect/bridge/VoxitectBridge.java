// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.bridge;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import top.aihmc.voxitect.protocol.Message;

import java.util.List;
import java.util.Map;

public final class VoxitectBridge extends JavaPlugin {
    private Backend backend;
    private BridgeChannel channel;
    private String unavailable;

    @Override
    public void onEnable() {
        try {
            backend = Backend.detect(getServer());
        } catch (IllegalStateException unsupported) {
            getLogger().severe(unsupported.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        try {
            getLogger().info("Voxitect " + backend + " server=" + getServer().getBukkitVersion()
                    + " java=" + Runtime.version());
            channel = new BridgeChannel(this, backend);
            channel.register();
        } catch (IllegalStateException unsupported) {
            getLogger().severe(unsupported.getMessage());
            unavailable = unsupported.getMessage();
            var messenger = getServer().getMessenger();
            messenger.registerOutgoingPluginChannel(this, Message.CHANNEL);
            messenger.registerIncomingPluginChannel(this, Message.CHANNEL, (name, player, data) -> {
                if (player.getListeningPluginChannels().contains(Message.CHANNEL)) {
                    var reason = Message.of(Message.Op.ERROR, 0, 0, 0,
                            Map.of("status", "服务端配置不可用 · " + unavailable));
                    player.sendPluginMessage(this, Message.CHANNEL, reason.encode());
                }
            });
        }
    }

    @Override
    public void onDisable() {
        if (channel != null) channel.close();
    }

    private void tell(Player player, String message) {
        if (backend.platform().equals("Paper")) {
            PaperDispatch.tell(player, message);
        } else {
            player.sendMessage(message);
        }
    }

    private static boolean canReload(CommandSender sender) {
        return sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender
                || sender instanceof Player && sender.hasPermission("voxitect.reload");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && canReload(sender) && "reload".regionMatches(true, 0, args[0], 0, args[0].length())) {
            return List.of("reload");
        }
        return List.of();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (unavailable != null) {
            sender.sendMessage(unavailable);
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!canReload(sender)) {
                sender.sendMessage("没有 voxitect.reload 权限");
                return true;
            }
            try {
                sender.sendMessage(channel.reload());
            } catch (IllegalStateException failed) {
                sender.sendMessage("Voxitect 重载失败 · " + failed.getMessage());
            }
            return true;
        }
        if (sender instanceof Player && !sender.hasPermission("voxitect.use")) {
            sender.sendMessage("没有 voxitect.use 权限");
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(String.valueOf(backend));
            return true;
        }
        try {
            tell(player, "Voxitect " + backend + " " + EngineAccess.inspect(player));
        } catch (IllegalStateException invalid) {
            tell(player, invalid.getMessage());
        }
        return true;
    }
}
