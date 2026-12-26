package top.aihmc.voxitect.bridge;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class VoxitectBridge extends JavaPlugin {
    private Backend backend;

    @Override
    public void onEnable() {
        try {
            backend = Backend.detect(getServer());
            getLogger().info("Voxitect " + backend);
        } catch (IllegalStateException unsupported) {
            getLogger().severe(unsupported.getMessage());
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(String.valueOf(backend));
            return true;
        }
        try {
            player.sendMessage("Voxitect " + backend + " " + EngineAccess.inspect(player));
        } catch (IllegalStateException invalid) {
            player.sendMessage(invalid.getMessage());
        }
        return true;
    }
}
