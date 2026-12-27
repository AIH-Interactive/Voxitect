// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.AbstractRegion;
import com.sk89q.worldedit.regions.RegionOperationException;
import com.sk89q.worldedit.util.formatting.text.TextComponent;
import com.sk89q.worldedit.world.World;

import java.util.Iterator;

final class CellRegion extends AbstractRegion {
    private Cells cells;

    CellRegion(World world, Cells cells) {
        super(world);
        if (cells.members().isEmpty()) {
            throw new IllegalArgumentException("空选区没有边界");
        }
        this.cells = cells;
    }

    Cells cells() {
        return cells;
    }

    @Override
    public BlockVector3 getMinimumPoint() {
        return cells.bounds().min();
    }

    @Override
    public BlockVector3 getMaximumPoint() {
        return cells.bounds().max();
    }

    @Override
    public Iterator<BlockVector3> iterator() {
        return cells.members().iterator();
    }

    @Override
    public boolean contains(BlockVector3 point) {
        return cells.members().contains(point);
    }

    @Override
    public long getVolume() {
        return cells.members().size();
    }

    @Override
    public void shift(BlockVector3 delta) throws RegionOperationException {
        var bounds = cells.bounds().shift(delta);
        if (world != null && (bounds.min().getY() < world.getMinY() || bounds.max().getY() > world.getMaxY())) {
            throw new RegionOperationException(TextComponent.of("超出当前世界高度"));
        }
        cells = Cells.of(cells.members().stream().map(p -> p.add(delta)).toList());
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
