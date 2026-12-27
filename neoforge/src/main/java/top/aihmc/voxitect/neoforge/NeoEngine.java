// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.neoforge;

import com.sk89q.worldedit.entity.Player;
import com.sk89q.worldedit.neoforge.NeoForgeAdapter;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import top.aihmc.voxitect.platform.ModEngine;
import top.aihmc.voxitect.protocol.Message;

final class NeoEngine extends ModEngine {
    static final NeoEngine INSTANCE = new NeoEngine();

    private NeoEngine() {
        super("NeoForge", ModList.get().getModContainerById("worldedit").orElseThrow()
                .getModInfo().getVersion().toString());
    }

    @Override
    protected Player adapt(ServerPlayer player) {
        return NeoForgeAdapter.adaptPlayer(player);
    }

    @Override
    protected boolean allowed(ServerPlayer player, String node) {
        return Permissions.check(player, node);
    }

    @Override
    protected void send(ServerPlayer player, Message message) {
        VoxitectMod.send(player, message);
    }
}
