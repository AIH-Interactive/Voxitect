// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.extension.platform.Capability;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BlockState;
import top.aihmc.voxitect.protocol.Blueprint;
import top.aihmc.voxitect.protocol.Cell;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.TreeMap;

/** Bind only fully resolved palettes to an engine clipboard. Never accept silent block/state substitution. */
final class BlueprintClipboard {
    private BlueprintClipboard() {}

    static int format() {
        return Arrays.stream(BuiltInClipboardFormat.values()).anyMatch(f -> f.name().equals("SPONGE_V3_SCHEMATIC"))
                ? 3 : 2;
    }

    static int dataVersion() {
        return WorldEdit.getInstance().getPlatformManager().queryCapability(Capability.WORLD_EDITING).getDataVersion();
    }

    static Blueprint capture(ClipboardHolder holder, Blueprint.Limits limits) {
        if (!holder.getTransform().isIdentity()) throw new IllegalArgumentException("请先将剪贴板变换实际应用后再保存");
        var clip = holder.getClipboard();
        if (clip.hasBiomes() || !clip.getEntities().isEmpty()) {
            throw new IllegalArgumentException("远程保存暂不支持生物群系或实体");
        }
        var size = Engine.cell(clip.getMinimumPoint()).to(Engine.cell(clip.getMaximumPoint()));
        int volume = limits.volume(size.width(), size.height(), size.length());
        var offset = Engine.cell(clip.getMinimumPoint().subtract(clip.getOrigin()));
        int[] values = new int[volume];
        var palette = new LinkedHashMap<String, Integer>();
        var region = clip.getRegion();
        for (int i = 0; i < volume; i++) {
            var point = clip.getMinimumPoint().add(i % size.width(), i / size.width() / size.length(),
                    i / size.width() % size.length());
            String state = "minecraft:structure_void";
            if (region.contains(point)) {
                var block = clip.getFullBlock(point);
                if (block.hasNbtData()) throw new IllegalArgumentException("远程保存暂不支持方块实体");
                state = block.toImmutableState().getAsString();
            }
            values[i] = palette.computeIfAbsent(state, ignored -> palette.size());
        }
        return new Blueprint(format(), dataVersion(), size.width(), size.height(), size.length(), offset,
                List.copyOf(palette.keySet()), values);
    }

    private static java.util.Map<String, String> properties(String name) {
        var result = new TreeMap<String, String>();
        int start = name.indexOf('[');
        if (start < 0) return result;
        if (!name.endsWith("]")) throw new IllegalArgumentException("方块属性无效");
        for (var pair : name.substring(start + 1, name.length() - 1).split(",")) {
            var field = pair.split("=", -1);
            if (field.length != 2 || result.put(field[0], field[1]) != null) {
                throw new IllegalArgumentException("方块属性无效");
            }
        }
        return result;
    }

    static List<BlockState> resolve(Engine engine, Blueprint source) {
        return source.palette().stream().map(name -> {
            var state = engine.parse(name);
            if (!properties(state.getAsString()).equals(properties(name))) {
                throw new IllegalArgumentException("当前引擎无法无损读取方块状态 · " + name);
            }
            return state;
        }).toList();
    }

    static ClipboardHolder create(Blueprint source, List<BlockState> palette) {
        Cell offset = source.offset();
        var max = BlockVector3.at(source.width() - 1, source.height() - 1, source.length() - 1);
        var clip = new BlockArrayClipboard(new CuboidRegion(BlockVector3.ZERO, max));
        clip.setOrigin(BlockVector3.at(-offset.x(), -offset.y(), -offset.z()));
        try {
            for (int i = 0; i < source.volume(); i++) {
                clip.setBlock(Engine.vector(source.point(i)), palette.get(source.index(i)));
            }
        } catch (WorldEditException failed) {
            throw new IllegalStateException("当前引擎无法构造蓝图剪贴板", failed);
        }
        return new ClipboardHolder(clip);
    }
}
