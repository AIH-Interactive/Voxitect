// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.forge;

import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.event.EventNetworkChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.aihmc.voxitect.api.tool.ToolRegistry;
import top.aihmc.voxitect.platform.BridgePayload;
import top.aihmc.voxitect.protocol.Message;

import java.util.Map;
import java.util.stream.Collectors;

@Mod("voxitect")
public final class VoxitectMod {
    private static final Logger LOGGER = LoggerFactory.getLogger(VoxitectMod.class);
    private static final String PROTOCOL = "1";
    static final EventNetworkChannel CHANNEL = NetworkRegistry.newEventChannel(BridgePayload.ID, () -> PROTOCOL,
            NetworkRegistry.acceptMissingOr(PROTOCOL), NetworkRegistry.acceptMissingOr(PROTOCOL));
    private final boolean installed = ModList.get().isLoaded("worldedit");

    public VoxitectMod(FMLJavaModLoadingContext context) {
        if (!installed && FMLEnvironment.dist == Dist.DEDICATED_SERVER) {
            throw new IllegalStateException("Voxitect requires WorldEdit on a dedicated server. Install WorldEdit in mods/.");
        }
        context.getModEventBus().addListener(this::setupTools);
        CHANNEL.addListener(this::receive);
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(this::commands);
        bus.addListener(this::start);
        bus.addListener(this::stop);
        bus.addListener(this::join);
        bus.addListener(this::leave);
        bus.addListener(this::tick);
        bus.addListener(Permissions::register);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            new VoxitectClient(context.getModEventBus());
        }
    }

    private void setupTools(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> ToolRegistry.HOST.freeze(ModList.get().getMods().stream()
                .map(mod -> mod.getModId()).collect(Collectors.toSet())));
    }

    private void commands(RegisterCommandsEvent event) {
        if (installed) ForgeEngine.INSTANCE.commands(event.getDispatcher());
    }

    private void start(ServerStartedEvent event) {
        if (installed) ForgeEngine.INSTANCE.start(FMLPaths.CONFIGDIR.get());
        LOGGER.info("Voxitect server={} WorldEdit={}", event.getServer().isDedicatedServer() ? "dedicated" : "integrated",
                ModList.get().getModContainerById("worldedit")
                        .map(mod -> mod.getModInfo().getVersion().toString()).orElse("absent"));
    }

    private void stop(ServerStoppedEvent event) {
        if (installed) ForgeEngine.INSTANCE.stop();
    }

    private void join(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && (player.server.isDedicatedServer() || player.server.isPublished())) {
            send(player, installed ? ForgeEngine.INSTANCE.offer() : Message.of(Message.Op.OFFER, 0, 0, 0, Map.of()));
        }
    }

    private void leave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (installed && event.getEntity() instanceof ServerPlayer player) ForgeEngine.INSTANCE.leave(player);
    }

    private void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !installed) return;
        var server = event.getServer();
        if (server.getTickCount() % 20 == 0) {
            for (var player : server.getPlayerList().getPlayers()) ForgeEngine.INSTANCE.refresh(player);
        }
    }

    // Forge 47 names payload events after the sender, not the recipient.
    private void receive(NetworkEvent.ClientCustomPayloadEvent event) {
        var context = event.getSource().get();
        if (context.getDirection() != NetworkDirection.PLAY_TO_SERVER) return;
        context.setPacketHandled(true);
        var payload = BridgePayload.copy(event.getPayload());
        context.enqueueWork(() -> {
            var player = context.getSender();
            if (player != null && player.connection.connection == context.getNetworkManager()
                    && player.connection.connection.isConnected()) {
                handle(player, payload);
            }
        });
    }

    private void handle(ServerPlayer player, BridgePayload payload) {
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
        ForgeEngine.INSTANCE.handle(player, request);
    }

    static boolean hasChannel(Connection connection) {
        // The integrated host shares this mod and uses an in-memory connection without remote registration.
        return connection.isMemoryConnection() || CHANNEL.isRemotePresent(connection);
    }

    static void send(ServerPlayer player, Message message) {
        if (message != null && hasChannel(player.connection.connection)) {
            var payload = new BridgePayload(message.encode());
            player.connection.send(new ClientboundCustomPayloadPacket(BridgePayload.ID, payload.buffer()));
        }
    }
}
