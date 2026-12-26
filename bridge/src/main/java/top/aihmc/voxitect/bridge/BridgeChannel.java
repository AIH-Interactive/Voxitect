package top.aihmc.voxitect.bridge;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.event.player.PlayerUnregisterChannelEvent;
import org.bukkit.plugin.messaging.PluginMessageListener;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.service.Endpoint;
import top.aihmc.voxitect.service.Peer;

import java.util.Map;

final class BridgeChannel implements Listener, PluginMessageListener {
    private final VoxitectBridge plugin;
    private final Backend backend;
    private final Endpoint endpoint;

    BridgeChannel(VoxitectBridge plugin, Backend backend) {
        this.plugin = plugin;
        this.backend = backend;
        endpoint = new Endpoint(plugin.getDataFolder().toPath());
    }

    void register() {
        var server = plugin.getServer();
        var messenger = server.getMessenger();
        messenger.registerOutgoingPluginChannel(plugin, Message.CHANNEL);
        messenger.registerIncomingPluginChannel(plugin, Message.CHANNEL, this);
        server.getPluginManager().registerEvents(this, plugin);
        server.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : server.getOnlinePlayers()) {
                if (endpoint.active(player.getUniqueId())) send(player, endpoint.refresh(peer(player)));
            }
        }, 20, 20);
    }

    void close() {
        var messenger = plugin.getServer().getMessenger();
        messenger.unregisterIncomingPluginChannel(plugin, Message.CHANNEL, this);
        messenger.unregisterOutgoingPluginChannel(plugin, Message.CHANNEL);
    }

    private Peer peer(Player player) {
        boolean paper = backend.platform().equals("Paper");
        var jobs = new Peer.Jobs(
                paper ? work -> PaperDispatch.main(plugin, work)
                        : work -> plugin.getServer().getScheduler().runTask(plugin, work),
                paper ? work -> PaperDispatch.async(plugin, work)
                        : work -> plugin.getServer().getScheduler().runTaskAsynchronously(plugin, work),
                backend.engine().equals("FastAsyncWorldEdit") ? FastDispatch::edit : null,
                result -> send(player, result));
        var position = player.getLocation();
        var world = player.getWorld();
        var border = world.getWorldBorder();
        return new Peer(player.getUniqueId(), player, player.getWorld().getUID().toString(),
                backend.platform(), backend.engine() + " " + backend.version(), BukkitAdapter.adapt(player),
                node -> player.hasPermission("voxitect." + node),
                p -> Math.abs(position.getBlockX() - p.x()) <= 256 && Math.abs(position.getBlockZ() - p.z()) <= 256
                        && world.isChunkLoaded(p.x() >> 4, p.z() >> 4)
                        && border.isInside(new Location(world, p.x() + 0.5, p.y(), p.z() + 0.5)), jobs);
    }

    private void send(Player player, Message msg) {
        if (msg != null && player.isOnline() && player.getListeningPluginChannels().contains(Message.CHANNEL)) {
            player.sendPluginMessage(plugin, Message.CHANNEL, msg.encode());
        }
    }

    @EventHandler
    public void onRegister(PlayerRegisterChannelEvent event) {
        if (!Message.CHANNEL.equals(event.getChannel())) return;
        var player = event.getPlayer();
        Runnable offer = () -> send(player, endpoint.offer());
        if (backend.platform().equals("Paper")) {
            PaperDispatch.player(plugin, player, offer);
        } else {
            plugin.getServer().getScheduler().runTask(plugin, offer);
        }
    }

    @EventHandler
    public void onUnregister(PlayerUnregisterChannelEvent event) {
        if (Message.CHANNEL.equals(event.getChannel())) endpoint.leave(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        endpoint.leave(event.getPlayer().getUniqueId());
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] bytes) {
        if (!Message.CHANNEL.equals(channel) || !player.getListeningPluginChannels().contains(channel)) return;
        Message message;
        try {
            message = Message.decode(bytes);
        } catch (IllegalArgumentException invalid) {
            send(player, Message.of(Message.Op.ERROR, 0, 0, 0, Map.of("status", invalid.getMessage())));
            return;
        }
        send(player, endpoint.request(peer(player), message));
    }
}
