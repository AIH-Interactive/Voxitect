// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fabric;

import com.sk89q.worldedit.entity.Player;
import com.sk89q.worldedit.fabric.FabricAdapter;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import top.aihmc.voxitect.platform.ModEngine;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.service.Access;

final class FabricEngine extends ModEngine {
    static final FabricEngine INSTANCE = new FabricEngine();
    private static final boolean PERMISSIONS = FabricLoader.getInstance().isModLoaded("fabric-permissions-api-v0");

    private FabricEngine() {
        super("Fabric", FabricLoader.getInstance().getModContainer("worldedit").orElseThrow()
                .getMetadata().getVersion().getFriendlyString());
    }

    @Override
    protected Player adapt(ServerPlayer player) {
        return FabricAdapter.adaptPlayer(player);
    }

    @Override
    protected void send(ServerPlayer player, Message message) {
        FabricHost.send(player, message);
    }

    @Override
    protected boolean allowed(ServerPlayer player, String node) {
        boolean fallback = Access.PUBLIC.contains(node)
                || player.server.getPlayerList().isOp(player.getGameProfile());
        return PERMISSIONS ? Permissions.check(player, node, fallback) : fallback;
    }

    private static final class Permissions {
        static boolean check(ServerPlayer player, String node, boolean fallback) {
            return me.lucko.fabric.api.permissions.v0.Permissions.check(player, "voxitect." + node, fallback);
        }
    }
}
