// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.extension.input.InputParseException;
import com.sk89q.worldedit.function.mask.Mask;
import com.sk89q.worldedit.function.mask.Mask2D;
import com.sk89q.worldedit.function.mask.Masks;
import com.sk89q.worldedit.function.pattern.Pattern;
import com.sk89q.worldedit.function.pattern.TypeApplyingPattern;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.world.block.BaseBlock;
import top.aihmc.voxitect.service.BlockValues;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

public final class Materials {
    public enum Mode { FILL, REPLACE, CLEAR }

    public record Request(Mode mode, String source, String target, String mask, boolean preserve) {
        public Request {
            source = source.trim();
            mask = mask.trim();
            target = mode == Mode.CLEAR ? "minecraft:air" : target.trim();
            preserve = mode == Mode.REPLACE && preserve;
            if (mode == Mode.REPLACE && source.isEmpty()) {
                throw new IllegalArgumentException("请选择来源状态或填写来源遮罩");
            }
            if (target.isEmpty()) {
                throw new IllegalArgumentException("请填写目标材质");
            }
        }
    }

    private Materials() {}

    static Pattern pattern(EditContext ctx, EditSession edit, String input) throws InputParseException {
        return WorldEdit.getInstance().getPatternFactory().parseFromInput(input, ctx.parser(edit));
    }

    static Pattern preserving(EditSession edit, Pattern target) {
        // WE 7.3 accepts a single state. Evaluate weighted patterns at each actual position.
        return new Pattern() {
            @Override
            public BaseBlock applyBlock(BlockVector3 position) {
                var state = target.applyBlock(position).toImmutableState();
                return new TypeApplyingPattern(edit, state).applyBlock(position);
            }
        };
    }

    static Mask mask(Predicate<BlockVector3> test) {
        return new Mask() {
            @Override
            public boolean test(BlockVector3 position) {
                return test.test(position);
            }

            @Override
            public Mask2D toMask2D() {
                return null;
            }
        };
    }

    static Mask mask(EditContext ctx, EditSession edit, String input) throws InputParseException {
        if (input.isBlank()) {
            return Masks.alwaysTrue();
        }
        var parser = ctx.parser(edit);
        parser.setPreferringWildcard(true);
        return WorldEdit.getInstance().getMaskFactory().parseFromInput(input, parser);
    }

    private static Map<BlockVector3, BaseBlock> matches(EditContext ctx, EditSession edit, Region region,
                                                         Request request) throws InputParseException {
        Selections.permission(ctx, request.mode == Mode.REPLACE ? "region.replace" : "region.set");
        var source = request.mode == Mode.REPLACE ? mask(ctx, edit, request.source) : Masks.alwaysTrue();
        var local = mask(ctx, edit, request.mask);
        Map<BlockVector3, BaseBlock> blocks = new LinkedHashMap<>();
        int count = edit.countBlocks(region, mask(p -> {
            if (source.test(p) && local.test(p) && Edits.allowed(edit, p)) {
                blocks.put(p, edit.getFullBlock(p));
                return true;
            }
            return false;
        }));
        Edits.check(count == blocks.size());
        return blocks;
    }

    public static Edits.Preview preview(EditContext ctx, Selections.Snapshot selection, Request request)
            throws Exception {
        var region = Selections.require(ctx, selection);
        try (var edit = ctx.open()) {
            var matched = matches(ctx, edit, region, request);
            var target = pattern(ctx, edit, request.target);
            if (request.preserve) {
                target = preserving(edit, target);
            }
            var changes = new LinkedHashMap<BlockVector3, Edits.Change>();
            for (var item : matched.entrySet()) {
                var next = target.applyBlock(item.getKey());
                if (!BlockValues.same(next, item.getValue())) {
                    changes.put(item.getKey(), new Edits.Change(item.getValue(), next));
                }
            }
            String name = switch (request.mode) {
                case FILL -> "填充";
                case REPLACE -> "替换";
                case CLEAR -> "清空为空气";
            };
            return ctx.edits().offer(ctx, name, matched.size(), changes, matched, 0, "高亮预计变化范围，随机材质以实际结果为准",
                    (current, writer) -> {
                        var area = Selections.require(current, selection);
                        var live = matches(current, writer, area, request);
                        Edits.check(live.keySet().equals(matched.keySet()));
                        matched.forEach((p, block) -> Edits.check(BlockValues.same(block, live.get(p))));
                        pattern(current, writer, request.target);
                        var fixed = Edits.fixed(changes);
                        if (request.mode != Mode.REPLACE && changes.size() == area.getVolume()) {
                            writer.setBlocks(area, fixed);
                        } else {
                            writer.replaceBlocks(area, mask(changes::containsKey), fixed);
                        }
                    });
        }
    }
}
