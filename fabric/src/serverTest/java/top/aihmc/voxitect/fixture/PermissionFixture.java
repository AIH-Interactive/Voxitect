// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fixture;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.minecraft.server.level.ServerPlayer;

/** Dedicated test mod only. Vanilla scoreboard tags select the provider overrides. */
public final class PermissionFixture implements ModInitializer {
    @Override
    public void onInitialize() {
        PermissionEvents.ON_REQUEST.register(new PermissionEvents.OnRequest() {
            @Override
            public <T> T handlePermissionRequest(PermissionContext context, PermissionNode<T> node) {
                if (!(context.get(PermissionContext.ENTITY) instanceof ServerPlayer player)) return null;
                var tags = player.entityTags();
                return switch (node.key().toString()) {
                    case "voxitect:admin" -> node.cast(tags.contains("vx_admin"));
                    case "voxitect:reload" -> tags.contains("vx_deny") ? node.cast(false)
                            : tags.contains("vx_reload") ? node.cast(true) : null;
                    default -> null;
                };
            }
        });
    }
}
