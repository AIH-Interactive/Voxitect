// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.extension.platform.Actor;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.regions.RegionSelector;
import com.sk89q.worldedit.regions.selector.CuboidRegionSelector;
import com.sk89q.worldedit.regions.selector.limit.SelectorLimits;
import com.sk89q.worldedit.util.formatting.text.Component;
import com.sk89q.worldedit.util.formatting.text.TextComponent;
import com.sk89q.worldedit.world.World;

import java.util.List;

/** Exact selection in LocalSession. A subsequent WorldEdit wand click starts a fresh cuboid. */
final class ExactSelector implements RegionSelector {
    private final CuboidRegionSelector corners;
    private ExactRegion exact;

    ExactSelector(World world, Selection cells) {
        exact = new ExactRegion(world, cells);
        corners = new CuboidRegionSelector(world);
    }

    @Override
    public World getWorld() {
        return corners.getWorld();
    }

    @Override
    public void setWorld(World world) {
        corners.setWorld(world);
        if (exact != null) {
            exact.setWorld(world);
        }
    }

    @Override
    public boolean selectPrimary(BlockVector3 p, SelectorLimits limits) {
        exact = null;
        return corners.selectPrimary(p, limits);
    }

    @Override
    public boolean selectSecondary(BlockVector3 p, SelectorLimits limits) {
        exact = null;
        return corners.selectSecondary(p, limits);
    }

    @Override
    public void explainPrimarySelection(Actor actor, LocalSession session, BlockVector3 p) {
        corners.explainPrimarySelection(actor, session, p);
    }

    @Override
    public void explainSecondarySelection(Actor actor, LocalSession session, BlockVector3 p) {
        corners.explainSecondarySelection(actor, session, p);
    }

    @Override
    public void explainRegionAdjust(Actor actor, LocalSession session) {
        if (exact == null) {
            corners.explainRegionAdjust(actor, session);
        } else {
            actor.print(getSelectionInfoLines().get(0));
        }
    }

    @Override
    public BlockVector3 getPrimaryPosition() throws IncompleteRegionException {
        return exact == null ? corners.getPrimaryPosition() : Engine.vector(exact.selection().members().iterator().next());
    }

    @Override
    public Region getRegion() throws IncompleteRegionException {
        return exact == null ? corners.getRegion() : exact;
    }

    @Override
    public Region getIncompleteRegion() {
        return exact == null ? corners.getIncompleteRegion() : exact;
    }

    @Override
    public boolean isDefined() {
        return exact != null || corners.isDefined();
    }

    @Override
    public long getVolume() {
        return exact == null ? corners.getVolume() : exact.getVolume();
    }

    @Override
    public void learnChanges() {
        if (exact == null) {
            corners.learnChanges();
        }
    }

    @Override
    public void clear() {
        exact = null;
        corners.clear();
    }

    @Override
    public String getTypeName() {
        return exact == null ? corners.getTypeName() : "Voxitect";
    }

    @Override
    public List<Component> getSelectionInfoLines() {
        return exact == null ? corners.getSelectionInfoLines()
                : List.of(TextComponent.of("Voxitect · " + getVolume() + " 格"));
    }
}
