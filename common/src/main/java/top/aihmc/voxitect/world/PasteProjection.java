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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A WorldEdit paste target that only records transformed output, including directional block NBT. */
final class PasteProjection extends NullExtent {
    record Spawn(Vector3 position, Vector3 direction, BaseEntity state) {}
    record Biome(BlockVector3 point, BiomeType type) {}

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
                .ignoreStructureVoidBlocks(true).copyEntities(entities).copyBiomes(biomes).build());
        return out;
    }

    @Override
    public <B extends BlockStateHolder<B>> boolean setBlock(BlockVector3 p, B block) {
        blocks.put(p, block.toBaseBlock());
        return true;
    }

    @Override
    public boolean setBiome(BlockVector3 p, BiomeType biome) {
        // Minecraft stores one biome per 4x4x4 cell, including at negative coordinates.
        var key = BlockVector3.at(p.x() >> 2, p.y() >> 2, p.z() >> 2);
        biomes.put(key, new Biome(p, biome));
        return true;
    }

    @Override
    public Entity createEntity(Location location, BaseEntity entity) {
        entities.add(new Spawn(location.toVector(), location.getDirection(), entity));
        return null;
    }
}
