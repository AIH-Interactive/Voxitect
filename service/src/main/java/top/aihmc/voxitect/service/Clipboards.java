// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.EmptyClipboardException;
import com.sk89q.worldedit.entity.Entity;
import com.sk89q.worldedit.entity.metadata.EntityProperties;
import com.sk89q.worldedit.util.Location;
import top.aihmc.voxitect.protocol.Message;

import java.util.List;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.transform.BlockTransformExtent;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.transform.AffineTransform;
import com.sk89q.worldedit.math.transform.Transform;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BaseBlock;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Tool;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/** Bridge clipboard operations share the player's real WorldEdit holder and preserve the source mask. */
final class Clipboards {
    private Clipboards() {}

    static ClipboardHolder current(Engine engine) {
        try {
            return engine.local.getClipboard();
        } catch (EmptyClipboardException empty) {
            throw new IllegalStateException("剪贴板为空，请先复制或加载蓝图", empty);
        }
    }

    static ClipboardHolder capture(Engine engine, Selection selection, Draft draft) {
        var world = engine.peer.actor().getWorld();
        Selection.checkVolume(selection.box());
        Region region = selection.members() == null
                ? new CuboidRegion(world, Engine.vector(selection.box().min()), Engine.vector(selection.box().max()))
                : new ExactRegion(world, selection);
        var copy = new BlockArrayClipboard(region);
        copy.setOrigin(region.getMinimumPoint());
        selection.visit(p -> {
            engine.peer.check(p);
            var point = Engine.vector(p);
            var state = draft != null ? draft.read(engine, p) : world.getFullBlock(point);
            try {
                copy.setBlock(point, state);
            } catch (WorldEditException failed) {
                throw new IllegalStateException("无法复制此选区", failed);
            }
        });
        return new ClipboardHolder(copy);
    }

    private static List<? extends Entity> movable(Engine engine, Region region) {
        return engine.peer.actor().getWorld().getEntities(region).stream().filter(entity -> {
            var properties = entity.getFacet(EntityProperties.class);
            return properties != null && properties.isPasteable() && entity.getState() != null
                    && region.contains(entity.getLocation().toVector().toBlockPoint());
        }).toList();
    }

    static void stackEntities(BlockPlan plan, Region region, List<BlockVector3> offsets) {
        var entities = movable(plan.engine, region);
        BlockPlan.checkLimit((long) entities.size() * offsets.size());
        for (var entity : entities) {
            var loc = entity.getLocation();
            plan.engine.peer.check(Engine.cell(loc.toVector().toBlockPoint()));
            for (var offset : offsets) {
                plan.draft.spawn(plan.engine, new PasteProjection.Spawn(loc.toVector().add(offset.toVector3()),
                        loc.getDirection(), entity.getState()));
            }
        }
    }

    private static void extras(Engine engine, Clipboard clip, Message message, Draft draft, boolean remove) {
        if (message.fields().containsKey("origin")) {
            var origin = Engine.vector(Cell.parse(message.require("origin")));
            Box.checkCoordinates(origin);
            clip.setOrigin(origin);
        }
        if (Boolean.parseBoolean(message.get("biomes", "false"))) {
            var world = engine.peer.actor().getWorld();
            for (var p : clip.getRegion()) {
                if (draft != null) draft.observeBiome(engine, p);
                clip.setBiome(p, world.getBiome(p));
            }
        }
        if (Boolean.parseBoolean(message.get("entities", "false"))) {
            for (var entity : movable(engine, clip.getRegion())) {
                var loc = entity.getLocation();
                engine.peer.check(Engine.cell(loc.toVector().toBlockPoint()));
                if (clip.createEntity(new Location(clip, loc.toVector(), loc.getDirection()), entity.getState()) == null) {
                    throw new IllegalStateException("无法复制实体");
                }
                if (remove) draft.remove(engine, entity);
            }
        }
    }

    static void copy(Engine engine, Session session, Message request) {
        session.require("clipboard.copy");
        var holder = capture(engine, session.requireSelection(), null);
        extras(engine, holder.getClipboard(), request, null, false);
        engine.local.setClipboard(holder);
    }

    static ClipboardHolder checked(Engine engine, Session session, Draft draft) {
        var holder = current(engine);
        session.library.checkClipboard(holder);
        var previous = holder.getTransform();
        var origin = holder.getClipboard().getOrigin();
        draft.validateSource = () -> {
            session.library.checkClipboard(holder);
            if (current(engine) != holder || previous != holder.getTransform()
                    || !origin.equals(holder.getClipboard().getOrigin())) {
                throw new IllegalStateException("剪贴板已变化，请重新预览");
            }
        };
        return holder;
    }

    static Draft prepare(Engine engine, Session session, Gesture g) {
        var grants = new LinkedHashSet<String>();
        grants.add(g.tool().permission);
        int turns = g.number("turns", 0, 0, 3);
        if (turns != 0) grants.add("clipboard.rotate");
        boolean mirror = g.flag("mirror");
        if (g.tool().needsPaste()) grants.add("clipboard.paste");
        if (g.flag("biomes") && g.tool() != Tool.CUT) grants.add("biome.set");
        if (mirror || g.flag("mirrorZ")) grants.add("clipboard.flip");
        grants.forEach(session::require);
        var draft = new Draft(engine, g.tool().name(), grants);
        ClipboardHolder holder;
        if (g.tool().readsClipboard()) {
            holder = checked(engine, session, draft);
        } else {
            holder = capture(engine, session.requireSelection(), draft);
            extras(engine, holder.getClipboard(), g.message(), draft, g.tool() == Tool.CUT || g.tool() == Tool.MOVE);
        }
        var clip = holder.getClipboard();
        var size = Engine.cell(clip.getMinimumPoint()).to(Engine.cell(clip.getMaximumPoint()));
        Selection.checkVolume(size);
        if (g.tool() == Tool.CUT || g.tool() == Tool.MOVE) {
            var fill = BlockFilter.pattern(engine, g.value("backfill", "minecraft:air"));
            session.requireSelection().visit(p -> {
                if (!draft.allows(p)) throw new IllegalArgumentException("源区受遮罩保护");
                draft.put(engine, p, fill.applyBlock(Engine.vector(p)));
            });
            if (g.tool() == Tool.CUT) {
                draft.copyAfterWrite = holder;
                return draft;
            }
        }
        if (g.tool().group == Tool.Group.CLIPBOARD && (g.flag(Tool.FEATURE) || g.tool() == Tool.CLONE)) {
            var pivot = g.message().fields().containsKey("origin") ? g.vector("origin", "") : clip.getOrigin();
            var place = new Placement(Engine.vector(g.last()), turns, mirror, g.flag("mirrorZ"));
            PasteProjection paste;
            try {
                paste = PasteProjection.project(holder, pivot, place, g.flag("skipAir"), g.flag("entities"),
                        g.flag("biomes") && clip.hasBiomes());
            } catch (WorldEditException failure) {
                throw new IllegalArgumentException("剪贴板投影失败", failure);
            }
            var checked = new HashSet<String>();
            for (var entry : paste.blocks.entrySet()) {
                var point = Engine.cell(entry.getKey());
                if (g.flag("within") && !session.requireSelection().contains(point)) {
                    if (g.tool() == Tool.MOVE) throw new IllegalArgumentException("移动超出选区");
                    continue;
                }
                engine.peer.check(point);
                if (!draft.allows(point)) throw new IllegalArgumentException("目标受遮罩保护");
                checkBlock(engine, checked, entry.getValue());
                draft.put(engine, point, entry.getValue());
            }
            for (var biome : paste.biomes.values()) {
                if (biome.coverage() != -1L) throw new IllegalArgumentException("群系粘贴须对齐完整的 4×4×4 单元");
                draft.biome(engine, BiomeCell.writePoint(biome.point()), biome.type());
            }
            for (var spawn : paste.entities) draft.spawn(engine, spawn);
            return draft;
        }
        if (g.tool() == Tool.SWEEP) {
            if (turns != 0 || mirror || !holder.getTransform().isIdentity()) {
                throw new IllegalArgumentException("蓝图延伸需要原始朝向，沿 Z 轴延伸");
            }
            sweep(engine, draft, g, clip, size, g.flag("within") ? session.requireSelection() : null);
            return draft;
        }
        var transform = new AffineTransform().rotateY(turns * 90.0).scale(mirror ? -1 : 1, 1, 1)
                .combine(holder.getTransform());
        var targets = targets(g, size);
        if (targets.size() * size.volume() > Selection.MAX_CELLS) throw new IllegalArgumentException("粘贴范围过大");
        var verified = new HashSet<String>();
        var origin = clip.getOrigin();
        for (var source : clip.getRegion()) {
            var block = clip.getFullBlock(source);
            if (block.getBlockType().getId().equals("minecraft:structure_void")) continue;
            if (g.flag("skipAir") && block.getBlockType().getMaterial().isAir()) continue;
            checkBlock(engine, verified, block);
            var offset = transform.apply(source.subtract(origin).toVector3()).round().toBlockPoint();
            var value = transform.isIdentity() ? block : BlockTransformExtent.transform(block, transform);
            for (var destination : targets) {
                var target = destination.offset(offset.getX(), offset.getY(), offset.getZ());
                if (!g.flag("within") || session.requireSelection().contains(target)) draft.put(engine, target, value);
            }
        }
        return draft;
    }

    private static Set<Cell> targets(Gesture gesture, Cell.Bounds size) {
        var sites = new LinkedHashSet<Cell>();
        switch (gesture.tool()) {
            case STACK -> {
                var base = size.min();
                var to = gesture.last();
                int count = gesture.number("count", 2, 1, 32);
                if (to.equals(base)) throw new IllegalArgumentException("堆叠步长不能为零");
                for (int i = 1; i <= count; i++) {
                    sites.add(base.offset(i * (to.x() - base.x()), i * (to.y() - base.y()), i * (to.z() - base.z())));
                }
            }
            case STAMP -> {
                int seed = gesture.number("seed", 42, Integer.MIN_VALUE, Integer.MAX_VALUE);
                int chance = gesture.number("chance", 35, 0, 100);
                for (var point : Geometry.stroke(gesture.points())) {
                    if (Geometry.noise(point, seed) * 100 >= chance) continue;
                    if (sites.stream().noneMatch(p -> Math.abs(point.x() - p.x()) < size.width()
                            && Math.abs(point.z() - p.z()) < size.length())) sites.add(point);
                    if (sites.size() > 512) throw new IllegalArgumentException("本次散布副本过多");
                }
            }
            default -> sites.add(gesture.last());
        }
        if (sites.isEmpty()) throw new IllegalArgumentException("未命中散布点，请增大概率或延长笔迹");
        return sites;
    }

    static void checkBlock(Engine engine, Set<String> verified, BaseBlock block) {
        var id = block.getBlockType().getId();
        if (verified.add(id)) engine.parse(id);
        if (block.hasNbtData() && !engine.peer.actor().hasPermission("worldedit.setnbt")) {
            throw new IllegalArgumentException("粘贴方块实体需要 worldedit.setnbt");
        }
    }

    private static void sweep(Engine engine, Draft draft, Gesture g, Clipboard clip, Cell.Bounds size, Selection within) {
        var columns = Geometry.road(g.points(), g.curve(), size.width());
        if ((long) columns.size() * size.height() > Selection.MAX_CELLS) {
            throw new IllegalArgumentException("延伸范围过大");
        }
        var verified = new HashSet<String>();
        Transform[] rotations = new Transform[4];
        for (int i = 0; i < rotations.length; i++) rotations[i] = new AffineTransform().rotateY(i * 90.0);
        var origin = clip.getMinimumPoint();
        for (var entry : columns.entrySet()) {
            var column = entry.getValue();
            for (int y = 0; y < size.height(); y++) {
                BlockVector3 point = origin.add(column.across(), y, column.along() % size.length());
                if (!clip.getRegion().contains(point)) continue;
                var block = clip.getFullBlock(point);
                if (block.getBlockType().getId().equals("minecraft:structure_void")) continue;
                if (g.flag("skipAir") && block.getBlockType().getMaterial().isAir()) continue;
                checkBlock(engine, verified, block);
                var rotated = BlockTransformExtent.transform(block, rotations[column.turns()]);
                var pointOut = entry.getKey().offset(0, y, 0);
                if (within == null || within.contains(pointOut)) draft.put(engine, pointOut, rotated);
            }
        }
    }
}
