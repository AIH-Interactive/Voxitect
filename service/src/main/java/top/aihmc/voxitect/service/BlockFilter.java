// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.function.pattern.AbstractPattern;
import com.sk89q.worldedit.function.pattern.Pattern;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockState;
import top.aihmc.voxitect.protocol.Message;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.function.Predicate;

/** Parse block lists through the actor's restricted parser. Neighbour reads participate in conflict detection. */
final class BlockFilter {
    private BlockFilter() {}

    static Predicate<BlockVector3> compile(Engine engine, Message request, Function<BlockVector3, BaseBlock> read) {
        int min = Integer.parseInt(request.get("minY", "-65536"));
        int max = Integer.parseInt(request.get("maxY", "65535"));
        if (min > max) throw new IllegalArgumentException("最低高度不能大于最高高度");
        String type = request.get("filter", "");
        String mask = request.get("mask", "");
        String neighbor = request.get("neighbor", "");
        boolean invert = Boolean.parseBoolean(request.get("invertNeighbor", "false"));
        var filter = matches(engine, type).and(matches(engine, mask));
        var adjacent = matches(engine, neighbor);
        var world = engine.peer.actor().getWorld();
        return p -> {
            if (p.getY() < min || p.getY() > max) return false;
            if ((!type.isBlank() || !mask.isBlank()) && !filter.test(read.apply(p))) return false;
            if (neighbor.isBlank()) return true;
            for (var step : Cells.SIDES) {
                var other = p.add(step);
                if (other.getY() >= world.getMinY() && other.getY() <= world.getMaxY()
                        && adjacent.test(read.apply(other))) return !invert;
            }
            return invert;
        };
    }

    private static List<String> parts(String input) {
        if (input.length() > 1024) throw new IllegalArgumentException("材质列表过长");
        var values = new ArrayList<String>();
        int start = 0;
        boolean state = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '[') state = true;
            if (c == ']') state = false;
            if (!state && c == ',') {
                values.add(input.substring(start, i).trim());
                start = i + 1;
            }
        }
        values.add(input.substring(start).trim());
        if (values.size() > 32) throw new IllegalArgumentException("材质列表最多 32 项");
        return values;
    }

    static Predicate<BaseBlock> matches(Engine engine, String input) {
        if (input.isBlank()) return b -> true;
        boolean negate = input.startsWith("!");
        Predicate<BaseBlock> test = b -> false;
        for (String id : parts(negate ? input.substring(1) : input)) {
            if (id.equals("#existing")) test = test.or(b -> !b.getBlockType().getMaterial().isAir());
            else if (id.equals("#solid")) test = test.or(b -> b.getBlockType().getMaterial().isSolid());
            else {
                BlockState state = engine.parse(id);
                test = test.or(id.contains("[") ? b -> b.toImmutableState().equals(state)
                        : b -> b.getBlockType().equals(state.getBlockType()));
            }
        }
        return negate ? test.negate() : test;
    }

    static Pattern pattern(Engine engine, String input) {
        var values = parts(input);
        var palette = new BaseBlock[values.size()];
        var weights = new double[values.size()];
        double sum = 0;
        for (int i = 0; i < values.size(); i++) {
            String value = values.get(i);
            int split = value.indexOf('%');
            double weight = split < 0 ? 1 : Double.parseDouble(value.substring(0, split));
            sum += weight;
            if (!Double.isFinite(sum) || weight <= 0) throw new IllegalArgumentException("材质权重必须为正数");
            weights[i] = sum;
            palette[i] = engine.parse(value.substring(split + 1)).toBaseBlock();
        }
        if (palette.length == 1) return palette[0];
        return new AbstractPattern() {
            @Override
            public BaseBlock applyBlock(BlockVector3 point) {
                double sample = ThreadLocalRandom.current().nextDouble(weights[weights.length - 1]);
                for (int i = 0; i < weights.length; i++) {
                    if (sample < weights[i]) return palette[i];
                }
                return palette[palette.length - 1];
            }
        };
    }
}
