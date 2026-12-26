package top.aihmc.voxitect.world;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.function.mask.Mask;
import com.sk89q.worldedit.function.pattern.Pattern;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.Location;
import com.sk89q.worldedit.world.block.BaseBlock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Collect a bounded, deterministic transaction on the server. A second read precedes any writes. */
final class BlockPlan {
    private final EditContext context;
    private final EditSession reader;
    private final Selections.Snapshot selection;
    private final ShapeOps.Filter filter;
    private final Mask mask;
    private final Map<BlockVector3, BaseBlock> observed = new HashMap<>();
    private final Map<BlockVector3, BaseBlock> proposed = new LinkedHashMap<>();
    private final Set<String> permissions = new LinkedHashSet<>();
    private final Set<String> patterns = new LinkedHashSet<>();
    private final List<PasteProjection.Spawn> spawns = new ArrayList<>();
    private boolean allRequired;

    BlockPlan(EditContext context, EditSession reader, Selections.Snapshot selection, ShapeOps.Filter filter)
            throws Exception {
        this.context = context;
        this.reader = reader;
        this.selection = selection;
        this.filter = filter;
        if (selection == null || !selection.sameSelection(Selections.read(context))) {
            throw new IllegalStateException("选区已改变，请刷新");
        }
        mask = filter.compile(context, reader);
    }

    void require(String permission) {
        if (permissions.add(permission)) {
            Selections.permission(context, permission);
        }
    }

    Pattern pattern(String input) throws Exception {
        patterns.add(input);
        return Materials.pattern(context, reader, input);
    }

    Mask condition() {
        return mask;
    }

    BaseBlock read(BlockVector3 p) {
        checkPosition(p);
        var block = observed.computeIfAbsent(p, reader::getFullBlock);
        if (observed.size() > 2 * Selections.MAX_CELLS) {
            throw new IllegalArgumentException("采样区域过大，请缩小范围");
        }
        return context.edits().strokes().read(p, block);
    }

    boolean inHeight(BlockVector3 p) {
        return p.y() >= context.world().getMinY() && p.y() <= context.world().getMaxY();
    }

    private void checkPosition(BlockVector3 p) {
        Box.checkCoordinates(p);
        if (!inHeight(p)) {
            throw new IllegalArgumentException("超出维度高度 " + p);
        }
    }

    void put(BlockVector3 p, BaseBlock block) {
        checkPosition(p);
        proposed.put(p, Edits.payload(block));
        Edits.checkLimit(-1, proposed.size());
    }

    int proposedCount() {
        return proposed.size();
    }

    void requireAll() {
        allRequired = true;
    }

    void spawn(PasteProjection.Spawn spawn) {
        ClipboardOps.checkPoint(context, reader, spawn.position().toBlockPoint());
        spawns.add(spawn);
        Edits.checkLimit(-1, spawns.size());
    }

    Edits.Preview offer(String name, String note) throws Exception {
        return offer(name, note, (current, edit) -> {});
    }

    Edits.Preview offer(String name, String note, Edits.Operation validate) throws Exception {
        var changes = new LinkedHashMap<BlockVector3, Edits.Change>();
        int matched = 0;
        for (var e : proposed.entrySet()) {
            var p = e.getKey();
            if (!mask.test(p) || !Edits.allowed(reader, p)) {
                continue;
            }
            matched++;
            var old = read(p);
            if (!old.equals(e.getValue())) {
                changes.put(p, new Edits.Change(old, e.getValue()));
            }
        }
        int skipped = proposed.size() - matched;
        if (skipped > 0 && allRequired) {
            throw new IllegalArgumentException("遮罩会导致移动不完整，请先调整范围或条件");
        }
        if (skipped > 0) {
            note += " · 遮罩跳过 " + skipped + " 格";
        }
        if (!spawns.isEmpty()) {
            note += " · 新增实体 " + spawns.size();
        }
        Edits.Operation verify = (current, writer) -> {
            for (var permission : permissions) {
                Selections.permission(current, permission);
            }
            Edits.check(selection.sameSelection(Selections.read(current)));
            for (var input : patterns) {
                Materials.pattern(current, writer, input);
            }
            for (var e : observed.entrySet()) {
                Edits.check(e.getValue().equals(writer.getFullBlock(e.getKey())));
            }
            var checkMask = filter.compile(current, writer);
            for (var p : changes.keySet()) {
                Edits.check(checkMask.test(p) && Edits.allowed(writer, p));
            }
            for (var entity : spawns) {
                ClipboardOps.checkPoint(current, writer, entity.position().toBlockPoint());
            }
            validate.perform(current, writer);
        };
        var strokes = context.edits().strokes();
        if (strokes.drawing()) {
            Edits.check(spawns.isEmpty());
            return strokes.append(context, name, note, changes, verify);
        }
        return context.edits().offer(context, name, matched, changes, spawns.size(), note, (current, writer) -> {
            verify.perform(current, writer);
            for (var e : changes.entrySet()) {
                writer.setBlock(e.getKey(), e.getValue().after());
            }
            for (var spawn : spawns) {
                if (writer.createEntity(new Location(writer, spawn.position(), spawn.direction()), spawn.state()) == null) {
                    throw new IllegalStateException("实体写入失败");
                }
            }
        });
    }
}
