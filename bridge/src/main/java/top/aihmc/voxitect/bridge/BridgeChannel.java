// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.bridge;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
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
import java.util.concurrent.Executor;

final class BridgeChannel implements Listener, PluginMessageListener {
    private static final boolean TRACE_DISPATCH = Boolean.getBoolean("voxitect.traceDispatch");
    private final VoxitectBridge plugin;
    private final Backend backend;
    private final Endpoint endpoint;

    BridgeChannel(VoxitectBridge plugin, Backend backend) {
        this.plugin = plugin;
        this.backend = backend;
        endpoint = new Endpoint(plugin.getDataFolder().toPath());
    }

    String reload() {
        return endpoint.reload();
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

    private void trace(String operation) {
        if (TRACE_DISPATCH) {
            plugin.getLogger().info("Dispatch " + operation + " on " + Thread.currentThread().getName());
        }
    }

    private Executor traced(String name, Executor executor) {
        if (!TRACE_DISPATCH) return executor;
        return work -> executor.execute(() -> {
            trace(name);
            work.run();
        });
    }

    private Peer peer(Player player) {
        boolean paper = backend.platform().equals("Paper");
        boolean fawe = backend.engine().equals("FastAsyncWorldEdit");
        var actor = BukkitAdapter.adapt(player);
        var regions = fawe ? FastDispatch.regionCheck(actor) : null;
        var jobs = new Peer.Jobs(
                traced("main", paper ? work -> PaperDispatch.main(plugin, work)
                        : work -> plugin.getServer().getScheduler().runTask(plugin, work)),
                traced("files", paper ? work -> PaperDispatch.async(plugin, work)
                        : work -> plugin.getServer().getScheduler().runTaskAsynchronously(plugin, work)),
                fawe ? traced("fawe", FastDispatch::edit) : null,
                result -> send(player, result));
        var position = player.getLocation();
        var world = player.getWorld();
        var border = world.getWorldBorder();
        return new Peer(player.getUniqueId(), player, player.getWorld().getUID().toString(),
                backend.platform(), backend.engine() + " " + backend.version(), actor,
                node -> player.hasPermission("voxitect." + node),
                p -> Math.abs(position.getBlockX() - p.x()) <= 256 && Math.abs(position.getBlockZ() - p.z()) <= 256
                        && world.isChunkLoaded(p.x() >> 4, p.z() >> 4)
                        && border.isInside(new Location(world, p.x() + 0.5, p.y(), p.z() + 0.5))
                        && (regions == null || regions.test(BlockVector3.at(p.x(), p.y(), p.z()))), jobs);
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
        Runnable offer = () -> {
            trace("player");
            send(player, endpoint.offer());
        };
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
        if (message.op() == Message.Op.HELLO && !EngineAccess.blocksReady()) {
            String cause = backend.engine() + " 方块表不可用，请检查引擎启动日志与服端版本";
            send(player, Message.of(Message.Op.ERROR, message.request(), 0, 0, Map.of("status", cause)));
            return;
        }
        if (message.op() == Message.Op.CONFIRM) trace("confirm");
        send(player, endpoint.request(peer(player), message));
    }
}
