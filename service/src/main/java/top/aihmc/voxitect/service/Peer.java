// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.entity.Player;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;

import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Fresh authority obtained from the receiving connection for one server-thread operation. */
public record Peer(UUID id, Object connection, String dimension, String platform, String engine, Player actor,
                   Predicate<String> permission, Predicate<Cell> available, Jobs jobs) {
    public record Jobs(Executor main, Executor files, Executor fastEdit, Consumer<Message> deliver) {}

    public Peer {
        if (!actor.getUniqueId().equals(id)) throw new IllegalStateException("编辑玩家身份不一致");
    }

    public void check(Cell point) {
        var world = actor.getWorld();
        if (point.y() < world.getMinY() || point.y() > world.getMaxY() || !available.test(point)) {
            throw new IllegalArgumentException("超出可编辑范围，或区块尚未加载，请靠近操作区域");
        }
    }
}
