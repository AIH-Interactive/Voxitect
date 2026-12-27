// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.forge;

import com.sk89q.worldedit.entity.Player;
import com.sk89q.worldedit.forge.ForgeAdapter;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;
import top.aihmc.voxitect.platform.ModEngine;
import top.aihmc.voxitect.protocol.Message;

final class ForgeEngine extends ModEngine {
    static final ForgeEngine INSTANCE = new ForgeEngine();

    private ForgeEngine() {
        super("Forge", ModList.get().getModContainerById("worldedit").orElseThrow()
                .getModInfo().getVersion().toString());
    }

    @Override
    protected Player adapt(ServerPlayer player) {
        return ForgeAdapter.adaptPlayer(player);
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
