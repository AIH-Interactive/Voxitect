// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.platform;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.forge.ForgeWorld;
import com.sk89q.worldedit.history.change.BiomeChange3D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/** WE 7.2.15 marks changed chunks dirty but does not send their new biomes to the client. */
public final class BiomeUpdates {
    private final Set<ChunkPos> chunks = new HashSet<>();

    public void include(BiomeChange3D change) {
        var point = change.getPosition();
        chunks.add(new ChunkPos(point.getBlockX() >> 4, point.getBlockZ() >> 4));
    }

    public void send(EditSession edit) {
        if (chunks.isEmpty() || !(edit.getWorld() instanceof ForgeWorld world)) return;
        var source = world.getWorld().getChunkSource();
        var batch = new ArrayList<ChunkAccess>(64);
        for (var pos : chunks) {
            var chunk = source.getChunkNow(pos.x, pos.z);
            if (chunk == null) continue;
            batch.add(chunk);
            if (batch.size() == 64) {
                source.chunkMap.resendBiomesForChunks(batch);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) source.chunkMap.resendBiomesForChunks(batch);
    }

    public static void sendHistory(EditSession original) {
        var updates = new BiomeUpdates();
        var entries = original.getChangeSet().forwardIterator();
        while (entries.hasNext()) {
            if (entries.next() instanceof BiomeChange3D biome) updates.include(biome);
        }
        updates.send(original);
    }
}
