// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.neoforge;

import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.aihmc.voxitect.platform.BridgePayload;
import top.aihmc.voxitect.protocol.Message;

import java.util.Map;

@Mod("voxitect")
public final class VoxitectMod {
    private static final Logger LOGGER = LoggerFactory.getLogger(VoxitectMod.class);
    private final boolean installed = ModList.get().isLoaded("worldedit");

    public VoxitectMod(IEventBus modBus) {
        if (!installed && FMLEnvironment.dist == Dist.DEDICATED_SERVER) {
            throw new IllegalStateException("Voxitect requires WorldEdit on a dedicated server. Install WorldEdit in mods/.");
        }
        modBus.addListener(this::register);
        NeoForge.EVENT_BUS.addListener(this::commands);
        NeoForge.EVENT_BUS.addListener(this::start);
        NeoForge.EVENT_BUS.addListener(this::stop);
        NeoForge.EVENT_BUS.addListener(this::join);
        NeoForge.EVENT_BUS.addListener(this::leave);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(Permissions::register);
    }

    private void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playBidirectional(BridgePayload.TYPE, BridgePayload.CODEC, this::receive);
    }

    private void commands(RegisterCommandsEvent event) {
        if (installed) NeoEngine.INSTANCE.commands(event.getDispatcher());
    }

    private void start(ServerStartedEvent event) {
        if (installed) NeoEngine.INSTANCE.start(FMLPaths.CONFIGDIR.get());
        LOGGER.info("Voxitect server={} WorldEdit={}", event.getServer().isDedicatedServer() ? "dedicated" : "integrated",
                ModList.get().getModContainerById("worldedit")
                        .map(mod -> mod.getModInfo().getVersion().toString()).orElse("absent"));
    }

    private void stop(ServerStoppedEvent event) {
        if (installed) NeoEngine.INSTANCE.stop();
    }

    private void join(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && (player.server.isDedicatedServer() || player.server.isPublished())) {
            send(player, installed ? NeoEngine.INSTANCE.offer() : Message.of(Message.Op.OFFER, 0, 0, 0, Map.of()));
        }
    }

    private void leave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (installed && event.getEntity() instanceof ServerPlayer player) NeoEngine.INSTANCE.leave(player);
    }

    private void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (installed && server.getTickCount() % 20 == 0) {
            for (var player : server.getPlayerList().getPlayers()) NeoEngine.INSTANCE.refresh(player);
        }
    }

    private void receive(BridgePayload payload, IPayloadContext context) {
        if (context.flow() == PacketFlow.CLIENTBOUND) {
            VoxitectClient.handle(payload, context);
            return;
        }
        var player = (ServerPlayer) context.player();
        if (!player.server.isDedicatedServer() && !player.server.isPublished()) return;
        Message request;
        try {
            request = Message.decode(payload.data());
        } catch (IllegalArgumentException invalid) {
            send(player, Message.of(Message.Op.ERROR, 0, 0, 0, Map.of("status", invalid.getMessage())));
            return;
        }
        if (!installed) {
            send(player, Message.of(Message.Op.ERROR, request.request(), 0, 0,
                    Map.of("status", "服务器未安装 WorldEdit，请联系服主")));
            return;
        }
        NeoEngine.INSTANCE.handle(player, request);
    }

    static void send(ServerPlayer player, Message message) {
        if (message != null && player.connection.hasChannel(BridgePayload.TYPE)) {
            player.connection.send(new BridgePayload(message.encode()));
        }
    }
}
