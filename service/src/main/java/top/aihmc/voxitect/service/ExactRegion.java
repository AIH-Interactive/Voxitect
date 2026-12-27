// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.AbstractRegion;
import com.sk89q.worldedit.regions.RegionOperationException;
import com.sk89q.worldedit.util.formatting.text.TextComponent;
import com.sk89q.worldedit.world.World;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.stream.Collectors;

final class ExactRegion extends AbstractRegion {
    private Selection cells;

    ExactRegion(World world, Selection cells) {
        super(world);
        if (cells.members().isEmpty()) {
            throw new IllegalArgumentException("空选区没有边界");
        }
        this.cells = cells;
    }

    Selection selection() {
        return cells;
    }

    @Override
    public BlockVector3 getMinimumPoint() {
        return Engine.vector(cells.box().min());
    }

    @Override
    public BlockVector3 getMaximumPoint() {
        return Engine.vector(cells.box().max());
    }

    @Override
    public Iterator<BlockVector3> iterator() {
        return cells.members().stream().map(Engine::vector).iterator();
    }

    @Override
    public boolean contains(BlockVector3 point) {
        return cells.contains(Engine.cell(point));
    }

    @Override
    public long getVolume() {
        return cells.members().size();
    }

    @Override
    public void shift(BlockVector3 delta) throws RegionOperationException {
        var bounds = cells.box().offset(delta.getX(), delta.getY(), delta.getZ());
        if (world != null && (bounds.min().y() < world.getMinY() || bounds.max().y() > world.getMaxY())) {
            throw new RegionOperationException(TextComponent.of("超出当前世界高度"));
        }
        cells = Selection.exact(cells.members().stream()
                .map(p -> p.offset(delta.getX(), delta.getY(), delta.getZ()))
                .collect(Collectors.toCollection(LinkedHashSet::new)));
    }

    @Override
    public void expand(BlockVector3... changes) throws RegionOperationException {
        throw new RegionOperationException(TextComponent.of("复合选区请使用加选"));
    }

    @Override
    public void contract(BlockVector3... changes) throws RegionOperationException {
        throw new RegionOperationException(TextComponent.of("复合选区请使用减选"));
    }
}
