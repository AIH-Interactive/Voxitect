// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fixture;

import me.lucko.fabric.api.permissions.v0.PermissionCheckEvent;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/** Only present on the isolated permission test server. */
public final class PermissionFixture implements ModInitializer {
    @Override
    public void onInitialize() {
        PermissionCheckEvent.EVENT.register((source, node) -> {
            if (!(source instanceof CommandSourceStack stack) || !(stack.getEntity() instanceof ServerPlayer player)) {
                return TriState.DEFAULT;
            }
            if (Boolean.getBoolean("voxitect.check.reload")) {
                var tags = player.getTags();
                if (!tags.contains("vx_fixture")) return TriState.DEFAULT;
                if (node.equals("voxitect.admin")) return tags.contains("vx_admin") ? TriState.TRUE : TriState.FALSE;
                if (node.equals("voxitect.reload")) {
                    if (tags.contains("vx_deny")) return TriState.FALSE;
                    if (tags.contains("vx_reload")) return TriState.TRUE;
                }
                return TriState.DEFAULT;
            }
            return switch (node) {
                case "voxitect.admin" -> TriState.TRUE;
                case "voxitect.history.reverse", "voxitect.blueprint.upload" -> TriState.FALSE;
                default -> TriState.DEFAULT;
            };
        });
    }
}
