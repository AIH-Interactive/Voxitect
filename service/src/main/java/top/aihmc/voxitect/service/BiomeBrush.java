// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.biome.BiomeType;
import com.sk89q.worldedit.world.biome.BiomeTypes;

import java.util.LinkedHashSet;

final class BiomeBrush {
    private BiomeBrush() {}

    private static BiomeType resolve(String input) {
        String id = input.trim();
        var biome = BiomeTypes.get(id.contains(":") ? id : "minecraft:" + id);
        if (biome == null) {
            throw new IllegalArgumentException("当前世界没有群系 " + id);
        }
        return biome;
    }

    static Draft preview(BlockPlan plan, Region region, BrushOps.Request request, BrushField field) {
        plan.require("biome.set");
        var world = plan.engine.peer.actor().getWorld();
        var stroke = request.stroke();
        var target = resolve(request.palette().biome());
        boolean vertical = request.palette().vertical();
        var touches = BrushField.coverage(stroke.points(), stroke.radius(), stroke.spacing(), stroke.softness(), vertical);
        int bottom = world.getMinY();
        int top = world.getMaxY();
        var origins = new LinkedHashSet<BlockVector3>();
        for (var e : touches.entrySet()) {
            var p = e.getKey();
            if (field.roll(p) >= e.getValue().weight() * stroke.strength() / 100) {
                continue;
            }
            int low = vertical ? bottom & ~3 : p.getY();
            int high = vertical ? top : p.getY();
            for (int y = low; y <= high; y += 4) {
                if (y >= bottom && y <= top) {
                    var origin = BiomeCell.origin(p.withY(y));
                    if (region == null || region.contains(origin)) {
                        origins.add(origin);
                        BlockPlan.checkLimit(origins.size());
                    }
                }
            }
        }
        for (var p : origins) {
            if (BiomeCell.allMatch(p, at -> plan.inHeight(at) && (region == null || region.contains(at))
                    && plan.allowed(at))) {
                plan.draft.biome(plan.engine, BiomeCell.writePoint(p), target);
            }
        }
        return plan.offer(target.getId() + " · 仅完整覆盖的 4×4×4 群系单元");
    }
}
