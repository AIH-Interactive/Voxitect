package top.aihmc.voxitect.service;

import com.sk89q.worldedit.entity.Player;

import java.util.UUID;
import java.util.function.Predicate;

/** Fresh authority obtained from the receiving connection for one server-thread operation. */
public record Peer(UUID id, Object connection, String dimension, String platform, String engine, Player actor,
                   Predicate<String> permission) {
    public Peer {
        if (!actor.getUniqueId().equals(id)) throw new IllegalStateException("编辑玩家身份不一致");
    }
}
