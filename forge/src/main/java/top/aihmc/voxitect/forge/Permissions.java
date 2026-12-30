// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.forge;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.server.permission.PermissionAPI;
import net.minecraftforge.server.permission.events.PermissionGatherEvent;
import net.minecraftforge.server.permission.nodes.PermissionNode;
import net.minecraftforge.server.permission.nodes.PermissionTypes;
import top.aihmc.voxitect.service.Access;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class Permissions {
    private static final Map<String, PermissionNode<Boolean>> NODES = new LinkedHashMap<>();

    static {
        for (String node : List.of("use", "blueprint.list", "blueprint.read", "blueprint.save", "blueprint.delete",
                "blueprint.upload", "blueprint.download", "blueprint.publish", "brush.expression",
                "fluid.simulate", "history.reverse", "tools.edit", "admin", "reload")) {
            NODES.put(node, new PermissionNode<>("voxitect", node, PermissionTypes.BOOLEAN,
                    (player, id, context) -> Access.PUBLIC.contains(node)
                            || player != null && player.server.getPlayerList().isOp(player.getGameProfile())));
        }
    }

    private Permissions() {}

    static void register(PermissionGatherEvent.Nodes event) {
        event.addNodes(NODES.values().toArray(PermissionNode<?>[]::new));
    }

    static boolean check(ServerPlayer player, String node) {
        var permission = NODES.get(node);
        return permission != null && PermissionAPI.getPermission(player, permission);
    }
}
