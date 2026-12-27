// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.fixture;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.handler.DefaultPermissionHandler;
import net.neoforged.neoforge.server.permission.handler.IPermissionHandler;
import net.neoforged.neoforge.server.permission.nodes.PermissionDynamicContext;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

@Mod("voxitect_permission_fixture")
public final class PermissionFixture {
    private static final ResourceLocation ID = ResourceLocation.parse("vxcheck:fixture");

    public PermissionFixture() {
        NeoForge.EVENT_BUS.addListener((PermissionGatherEvent.Handler event) ->
                event.addPermissionHandler(ID, Handler::new));
    }

    private static final class Handler implements IPermissionHandler {
        private final DefaultPermissionHandler defaults;

        Handler(Collection<PermissionNode<?>> nodes) {
            defaults = new DefaultPermissionHandler(nodes);
        }

        @Override
        public ResourceLocation getIdentifier() {
            return ID;
        }

        @Override
        public Set<PermissionNode<?>> getRegisteredNodes() {
            return defaults.getRegisteredNodes();
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getPermission(ServerPlayer player, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
            if (node.getType() == PermissionTypes.BOOLEAN) {
                if (Boolean.getBoolean("voxitect.check.reload")) {
                    var tags = player.getTags();
                    if (tags.contains("vx_fixture")) {
                        if (node.getNodeName().equals("voxitect.admin")) return (T) Boolean.valueOf(tags.contains("vx_admin"));
                        if (node.getNodeName().equals("voxitect.reload")) {
                            if (tags.contains("vx_deny")) return (T) Boolean.FALSE;
                            if (tags.contains("vx_reload")) return (T) Boolean.TRUE;
                        }
                    }
                    return defaults.getPermission(player, node, context);
                }
                switch (node.getNodeName()) {
                    case "voxitect.admin" -> { return (T) Boolean.TRUE; }
                    case "voxitect.history.reverse", "voxitect.blueprint.upload" -> { return (T) Boolean.FALSE; }
                }
            }
            return defaults.getPermission(player, node, context);
        }

        @Override
        public <T> T getOfflinePermission(UUID player, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
            return defaults.getOfflinePermission(player, node, context);
        }
    }
}
