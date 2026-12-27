// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.function.mask.Mask;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.biome.BiomeType;
import com.sk89q.worldedit.world.biome.BiomeTypes;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;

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

    static Edits.Preview preview(EditContext ctx, EditSession edit, Selections.Snapshot selection,
                                  Region region, BrushOps.Request request, BrushField field) throws Exception {
        Selections.permission(ctx, "biome.set");
        var stroke = request.stroke();
        var target = resolve(request.palette().biome());
        boolean vertical = request.palette().vertical();
        var touches = BrushField.coverage(stroke.points(), stroke.radius(), stroke.spacing(), stroke.softness(), vertical);
        int bottom = ctx.world().getMinY();
        int top = ctx.world().getMaxY();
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
                        Edits.checkLimit(-1, origins.size());
                    }
                }
            }
        }
        var mask = stroke.filter().compile(ctx, edit);
        var previous = new LinkedHashMap<BlockVector3, BiomeType>();
        int matched = 0;
        for (var p : origins) {
            if (allowed(edit, p, region, mask)) {
                matched++;
                var original = edit.getBiome(p);
                if (!target.equals(original)) {
                    previous.put(p, original);
                }
            }
        }
        String note = target.getId() + " · 仅修改选区和遮罩完整覆盖的 4×4×4 群系单元，最多高亮 2048 个";
        var preview = ctx.edits().offer(ctx, "群系绘制", matched, Map.of(), previous.size(), note, (current, writer) -> {
            Selections.permission(current, "biome.set");
            Edits.check(target.equals(resolve(request.palette().biome())));
            Edits.check(selection.sameSelection(Selections.read(current)));
            var checkMask = stroke.filter().compile(current, writer);
            var area = region == null ? null : Selections.require(current, selection);
            for (var e : previous.entrySet()) {
                Edits.check(e.getValue().equals(writer.getBiome(e.getKey())) && allowed(writer, e.getKey(), area, checkMask));
            }
            for (var p : previous.keySet()) {
                writer.setBiome(BiomeCell.writePoint(p), target);
            }
        });
        return preview.withBiomeCells(previous.keySet().stream().limit(2048).toList());
    }

    private static boolean allowed(EditSession edit, BlockVector3 origin, Region region, Mask filter) {
        return BiomeCell.allMatch(origin, p -> (region == null || region.contains(p))
                && filter.test(p) && Edits.allowed(edit, p));
    }
}
