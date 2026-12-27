// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check.mixin;

import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.server.LanServerPinger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.net.InetAddress;

/** Keep the functional test's published world on loopback and off LAN discovery. */
@Mixin(IntegratedServer.class)
abstract class LanIsolationMixin {
    @ModifyArg(method = "publishServer(Lnet/minecraft/server/MinecraftServer$MultiplayerScope;I)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerConnectionListener;"
                    + "startTcpServerListener(Ljava/net/InetAddress;I)V"), index = 0)
    private InetAddress voxitectCheck$loopback(InetAddress address) {
        return InetAddress.getLoopbackAddress();
    }

    @Redirect(method = "publishServer(Lnet/minecraft/server/MinecraftServer$MultiplayerScope;I)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/server/LanServerPinger;start()V"))
    private void voxitectCheck$noBroadcast(LanServerPinger pinger) {
        pinger.interrupt();
    }
}
