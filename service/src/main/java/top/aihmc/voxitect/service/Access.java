package top.aihmc.voxitect.service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** UI capabilities are the intersection of engine commands and server features. */
public final class Access {
    public static final Set<String> PUBLIC = Set.of("use", "blueprint.list", "blueprint.read",
            "blueprint.save", "blueprint.delete");
    private static final List<String> ENGINE = List.of("selection.pos", "selection.shift",
            "selection.expand", "selection.contract", "analysis.distr",
            "region.set", "region.replace", "region.line", "region.hollow", "region.faces", "region.walls",
            "region.smooth", "region.stack", "region.move", "region.deform", "biome.set", "clipboard.copy",
            "clipboard.cut", "clipboard.paste", "clipboard.rotate", "clipboard.flip");

    private Access() {}

    public static Set<String> grants(Predicate<String> we, Predicate<String> local) {
        var grants = new LinkedHashSet<String>();
        if (!local.test("use")) return Set.of();
        grants.add("use");
        for (String node : ENGINE) {
            if (we.test("worldedit." + node)) grants.add(node);
        }
        for (String action : List.of("undo", "redo")) {
            String node = "worldedit.history." + action;
            if (we.test(node + ".self") || we.test(node)) grants.add(action);
        }
        if (local.test("blueprint.list") && we.test("worldedit.schematic.list")) grants.add("blueprint.list");
        boolean read = local.test("blueprint.read")
                && (we.test("worldedit.schematic.load") || we.test("worldedit.clipboard.load"));
        boolean write = local.test("blueprint.save")
                && (we.test("worldedit.schematic.save") || we.test("worldedit.clipboard.save"));
        if (read) grants.add("blueprint.read");
        if (write) grants.add("blueprint.save");
        if (local.test("blueprint.delete") && we.test("worldedit.schematic.delete")) grants.add("blueprint.delete");
        if (read && local.test("blueprint.download")) grants.add("blueprint.download");
        if (write && local.test("blueprint.publish")) grants.add("blueprint.publish");
        if (local.test("blueprint.upload") && (write || read)) grants.add("blueprint.upload");
        if (local.test("admin")) grants.add("admin");
        if (grants.contains("region.set")) {
            if (local.test("brush.expression")) grants.add("brush.expression");
            if (local.test("fluid.simulate")) grants.add("fluid.simulate");
            if (local.test("history.reverse") && grants.contains("undo")) grants.add("history.reverse");
        }
        return Set.copyOf(grants);
    }
}
