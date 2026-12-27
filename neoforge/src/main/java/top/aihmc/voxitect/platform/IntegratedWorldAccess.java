// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.platform;

import com.sk89q.worldedit.entity.Player;
import com.sk89q.worldedit.neoforge.NeoForgeAdapter;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import top.aihmc.voxitect.world.LocalWorldAccess;

public final class IntegratedWorldAccess extends LocalWorldAccess {
    public IntegratedWorldAccess(Minecraft client) {
        super(client);
    }

    @Override
    protected Player adapt(ServerPlayer player) {
        return NeoForgeAdapter.adaptPlayer(player);
    }
}
