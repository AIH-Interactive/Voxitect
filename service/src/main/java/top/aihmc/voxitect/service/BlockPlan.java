// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.function.pattern.AbstractPattern;
import com.sk89q.worldedit.function.pattern.Pattern;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockState;
import top.aihmc.voxitect.protocol.Cell;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Run the editor geometry against a bounded read set. Only Draft.confirm may write the world. */
final class BlockPlan {
    final Engine engine;
    final Session session;
    final Draft draft;
    private final Map<BlockVector3, BaseBlock> proposed = new LinkedHashMap<>();
    private final Predicate<BlockVector3> filter;
    private final int chance;
    private final int seed;
    private boolean allRequired;

    BlockPlan(Engine engine, Session session, Gesture g) {
        this.engine = engine;
        this.session = session;
        draft = new Draft(engine, g.tool().name(), Set.of(g.tool().permission));
        if (g.tool().stroke() && session.draft != null) draft.underlay(session.draft.after);
        filter = BlockFilter.compile(engine, g.message(), this::read);
        chance = g.tool().stroke() || g.tool() == top.aihmc.voxitect.protocol.Tool.LINE
                || g.tool() == top.aihmc.voxitect.protocol.Tool.PATH ? g.number("chance", 100, 0, 100) : 100;
        seed = g.number("seed", 42, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    static void checkLimit(long size) {
        if (size < 0 || size > Selection.MAX_CELLS) throw new IllegalArgumentException("操作范围超过 " + Selection.MAX_CELLS + " 格");
    }

    Region region() {
        var selected = session.requireSelection();
        Selection.checkVolume(selected.box());
        var world = engine.peer.actor().getWorld();
        if (selected.members() != null) return new ExactRegion(world, selected);
        return new CuboidRegion(world, Engine.vector(selected.box().min()), Engine.vector(selected.box().max()));
    }

    void require(String node) {
        session.require(node);
        draft.permissions.add(node);
    }

    void requireAll() {
        allRequired = true;
    }

    boolean inHeight(BlockVector3 p) {
        var world = engine.peer.actor().getWorld();
        return p.getY() >= world.getMinY() && p.getY() <= world.getMaxY();
    }

    BaseBlock read(BlockVector3 p) {
        return draft.read(engine, Engine.cell(p));
    }

    boolean allowed(BlockVector3 p) {
        var point = Engine.cell(p);
        engine.peer.check(point);
        return filter.test(p) && draft.allows(point);
    }

    void put(BlockVector3 p, BaseBlock block) {
        proposed.put(p, block);
        checkLimit(proposed.size());
    }

    Pattern pattern(String input) {
        return BlockFilter.pattern(engine, input);
    }

    Pattern preserving(Pattern pattern) {
        return new AbstractPattern() {
            @Override
            public BaseBlock applyBlock(BlockVector3 point) {
                return preserve(read(point), pattern.applyBlock(point).toImmutableState()).toBaseBlock();
            }
        };
    }

    static BlockState preserve(BaseBlock old, BlockState target) {
        for (var entry : old.getStates().entrySet()) {
            for (var property : target.getBlockType().getProperties()) {
                if (property.getName().equals(entry.getKey().getName()) && property.getValues().contains(entry.getValue())) {
                    target = copyProperty(target, property, entry.getValue());
                    break;
                }
            }
        }
        return target;
    }

    private static <T> BlockState copyProperty(BlockState state, com.sk89q.worldedit.registry.state.Property<T> property,
                                                Object value) {
        return state.with(property, property.getValues().get(property.getValues().indexOf(value)));
    }

    Draft offer(String note) {
        for (var entry : proposed.entrySet()) {
            var p = entry.getKey();
            Cell cell = Engine.cell(p);
            if (!allowed(p)) {
                if (allRequired) throw new IllegalArgumentException("遮罩导致移动不完整，请调整范围或条件");
                draft.masked++;
            } else if (allRequired || chance == 100 || Geometry.noise(cell, seed) * 100 < chance) {
                draft.put(engine, cell, entry.getValue());
            }
        }
        draft.detail = " · " + note + (draft.masked == 0 ? "" : " · 遮罩跳过 " + draft.masked + " 格");
        return draft;
    }
}
