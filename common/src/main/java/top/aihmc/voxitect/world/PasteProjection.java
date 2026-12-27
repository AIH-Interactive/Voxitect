// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.entity.BaseEntity;
import com.sk89q.worldedit.entity.Entity;
import com.sk89q.worldedit.extent.NullExtent;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.Vector3;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.biome.BiomeType;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockStateHolder;
import com.sk89q.worldedit.world.block.BlockTypes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A WorldEdit paste target that only records transformed output, including directional block NBT. */
final class PasteProjection extends NullExtent {
    record Spawn(Vector3 position, Vector3 direction, BaseEntity state) {}
    record Biome(BlockVector3 point, BiomeType type, long coverage) {}

    final Map<BlockVector3, BaseBlock> blocks = new LinkedHashMap<>();
    final Map<BlockVector3, Biome> biomes = new LinkedHashMap<>();
    final List<Spawn> entities = new ArrayList<>();

    static PasteProjection project(ClipboardHolder original, BlockVector3 pivot, Placement place,
                                    boolean ignoreAir, boolean entities, boolean biomes) throws WorldEditException {
        var clip = original.getClipboard();
        var region = clip.getRegion();
        var bounds = new Box(region.getMinimumPoint(), region.getMaximumPoint());
        Edits.checkLimit(-1, bounds.volume());
        var holder = new ClipboardHolder(clip);
        var transform = place.transform().combine(original.getTransform());
        holder.setTransform(transform);
        // A custom pivot changes only the landing point. Never change the shared clipboard origin.
        var offset = transform.apply(clip.getOrigin().subtract(pivot).toVector3())
                .subtract(transform.apply(Vector3.ZERO)).toBlockPoint();
        var out = new PasteProjection();
        Operations.complete(holder.createPaste(out).to(place.target().add(offset)).ignoreAirBlocks(ignoreAir)
                .copyEntities(entities).copyBiomes(biomes).build());
        return out;
    }

    @Override
    public <B extends BlockStateHolder<B>> boolean setBlock(BlockVector3 p, B block) {
        if (block.getBlockType() == BlockTypes.STRUCTURE_VOID) return false;
        blocks.put(p, Edits.payload(block.toBaseBlock()));
        return true;
    }

    @Override
    public boolean setBiome(BlockVector3 p, BiomeType biome) {
        var origin = BiomeCell.origin(p);
        var old = biomes.get(origin);
        if (old != null && !old.type().equals(biome)) {
            throw new IllegalArgumentException("同一 4×4×4 单元包含不同群系，请对齐落点或关闭群系粘贴");
        }
        int bit = (p.getX() & 3) + 4 * (p.getZ() & 3) + 16 * (p.getY() & 3);
        long coverage = (old == null ? 0 : old.coverage()) | (1L << bit);
        biomes.put(origin, new Biome(origin, biome, coverage));
        return true;
    }

    @Override
    public Entity createEntity(Location location, BaseEntity entity) {
        entities.add(new Spawn(location.toVector(), location.getDirection(), entity));
        return null;
    }
}
