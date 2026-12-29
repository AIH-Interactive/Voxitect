// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.session.ClipboardHolder;
import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.PathPoints;
import top.aihmc.voxitect.protocol.Tool;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Sources are player-owned holders. Clients can address only slots in their own session. */
final class Scatter {
    private record Source(ClipboardHolder holder, ServerLibrary.Binding binding, Box bounds) {}
    private final List<Source> palette = new ArrayList<>();

    private void verify(Session session) {
        session.require("clipboard.paste");
        for (var source : palette) {
            if (source.binding != null) session.library.checkBinding(source.binding);
            if (!source.holder.getTransform().isIdentity()) throw new IllegalStateException("请重新加载未变换的蓝图");
        }
    }

    Message handle(Engine engine, Session session, Message request) {
        session.require("clipboard.paste");
        switch (request.require("scatter")) {
            case "add" -> {
                if (palette.size() >= 16) throw new IllegalArgumentException("蓝图列表已满");
                var holder = Clipboards.current(engine);
                session.library.checkClipboard(holder);
                var clip = holder.getClipboard();
                var bounds = new Box(clip.getMinimumPoint(), clip.getMaximumPoint());
                BlockPlan.checkLimit(bounds.volume() + palette.stream().mapToLong(a -> a.bounds.volume()).sum());
                var binding = session.host.clipboards.get(engine.peer.id());
                if (binding != null && binding.holder().get() != holder) binding = null;
                if (!holder.getTransform().isIdentity()) throw new IllegalArgumentException("请使用未变换的剪贴板");
                palette.add(new Source(holder, binding, bounds));
            }
            case "clear" -> palette.clear();
            case "remove" -> {
                int index = Integer.parseInt(request.require("index"));
                if (index < 0 || index >= palette.size()) throw new IllegalArgumentException("蓝图编号无效");
                palette.remove(index);
            }
            case "generate" -> {
                verify(session);
                return generate(engine, session, new Gesture(Tool.STAMP, List.of(), request));
            }
            default -> throw new IllegalArgumentException("未知散布操作");
        }
        return Message.of(Message.Op.COPY, session.sequence, session.id, session.revision,
                Map.of("slots", Integer.toString(palette.size()), "status", "散布来源 " + palette.size() + " 项"));
    }

    private Message generate(Engine engine, Session session, Gesture g) {
        if (palette.isEmpty()) throw new IllegalArgumentException("请先加入蓝图");
        var selected = session.requireSelection();
        Selection.checkVolume(selected.box());
        int seed = g.number("seed", 42, Integer.MIN_VALUE, Integer.MAX_VALUE);
        int chance = g.number("chance", 35, 0, 100);
        int gap = g.number("gap", 0, 0, 128);
        int percent = g.number("percent", 0, 0, 400);
        int turns = g.number("turns", 0, -1, 3);
        if (turns != 0) session.require("clipboard.rotate");
        int depth = g.number("depth", 32, 1, 256);
        String[] values = g.value("weights", "").split(",");
        if (values.length != palette.size()) throw new IllegalArgumentException("请刷新散布来源");
        int[] weights = java.util.Arrays.stream(values).mapToInt(Integer::parseInt).toArray();
        int total = ScatterLayout.total(weights);
        var columns = new LinkedHashMap<BlockVector3, BlockVector3>();
        selected.visit(p -> {
            var site = Engine.vector(p);
            columns.merge(site.withY(0), site, (a, b) -> a.getY() > b.getY() ? a : b);
        });
        var area = new ScatterLayout.Area(new Box(Engine.vector(selected.box().min()), Engine.vector(selected.box().max())),
                columns.keySet());
        var points = new ArrayList<Cell>();
        var boxes = new ArrayList<Box>();
        var controls = new StringBuilder();
        var world = engine.peer.actor().getWorld();
        var plan = new BlockPlan(engine, session, g);
        int work = 0;
        for (var site : columns.values()) {
            var choice = ScatterLayout.choose(site, seed, chance, weights, total, turns);
            if (choice == null) continue;
            var source = palette.get(choice.source());
            var target = site;
            if (g.flag("ground")) {
                var hit = ScatterLayout.ground(site, depth, world.getMinY(),
                        p -> !plan.read(p).getBlockType().getMaterial().isAir());
                if (hit.isEmpty()) continue;
                target = site.withY(hit.getAsInt() + 1);
            }
            if (!plan.allowed(target)) continue;
            var place = new Placement(target, choice.turns(), g.flag("mirror"), g.flag("mirrorZ"));
            var box = place.project(source.bounds, source.holder.getClipboard().getOrigin());
            if (!area.contains(box)) continue;
            work += boxes.size();
            if (work > 4000000) throw new IllegalArgumentException("散布范围过大，请缩小选区或降低概率");
            if (boxes.stream().anyMatch(b -> !ScatterLayout.separated(box, b, gap, percent))) continue;
            boxes.add(box);
            points.add(Engine.cell(target));
            controls.append(choice.source()).append(':').append(choice.turns()).append(';');
            if (points.size() >= 512) break;
        }
        return new Message(Message.Op.COPY, session.sequence, session.id, session.revision,
                Map.of("layout", controls.toString(), "status", "已生成 " + points.size() + " 个候选位置，请核对后预览"),
                PathPoints.encode(points));
    }

    Draft preview(Engine engine, Session session, Gesture g) {
        verify(session);
        var flags = g.value("variants", "").split(";");
        if (flags.length != g.points().size() || flags.length > 512) throw new IllegalArgumentException("散布清单无效");
        var fields = new java.util.HashMap<>(g.message().fields());
        fields.remove("chance");
        var request = Message.of(Message.Op.PREVIEW, 0, 0, 0, fields);
        var plan = new BlockPlan(engine, session, new Gesture(g.tool(), g.points(), request));
        var verified = new HashSet<String>();
        long volume = 0;
        for (int i = 0; i < flags.length; i++) {
            var args = flags[i].split(":");
            if (args.length != 4) throw new IllegalArgumentException("无效的散布变换");
            int index = Integer.parseInt(args[0]);
            if (index < 0 || index >= palette.size()) throw new IllegalArgumentException("请重新选择蓝图");
            var source = palette.get(index);
            volume += source.bounds.volume();
            BlockPlan.checkLimit(volume);
            var place = new Placement(Engine.vector(g.points().get(i)), Integer.parseInt(args[1]),
                    args[2].equals("1"), args[3].equals("1"));
            if (place.turns() != 0) plan.require("clipboard.rotate");
            if (place.mirrorX() || place.mirrorZ()) plan.require("clipboard.flip");
            var clip = source.holder.getClipboard();
            for (var p : clip.getRegion()) {
                var block = clip.getFullBlock(p);
                if (block.getBlockType().getMaterial().isAir() || block.getBlockType().getId().equals("minecraft:structure_void")) continue;
                Clipboards.checkBlock(engine, verified, block);
                var target = place.project(p, clip.getOrigin());
                if (!g.flag("within") || session.requireSelection().contains(Engine.cell(target))) {
                    plan.put(target, com.sk89q.worldedit.extent.transform.BlockTransformExtent.transform(block, place.transform()));
                }
            }
        }
        var sources = List.copyOf(palette);
        plan.draft.validateSource = () -> {
            if (!palette.equals(sources)) throw new IllegalStateException("散布来源已改变，请重新预览");
            verify(session);
        };
        return plan.offer("蓝图散布 " + flags.length + " 份");
    }
}
