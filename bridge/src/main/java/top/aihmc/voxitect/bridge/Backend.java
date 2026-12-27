// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.bridge;

import org.bukkit.Server;
import org.bukkit.plugin.Plugin;

import java.util.Arrays;
import java.util.List;

/** Match real plugin identities, not aliases such as FAWE's "provides: WorldEdit". */
record Backend(String platform, String engine, String version) {
    static Backend detect(Server server) {
        var engines = Arrays.stream(server.getPluginManager().getPlugins())
                .filter(p -> isEngine(p.getName())).distinct().toList();
        var engine = single(engines.stream().map(Plugin::getName).toList());
        var plugin = engines.get(0);
        if (!plugin.isEnabled()) {
            throw new IllegalStateException(engine + " is disabled");
        }
        return new Backend(platform(server), engine, plugin.getDescription().getVersion());
    }

    static boolean isEngine(String name) {
        return name.equals("FastAsyncWorldEdit") || name.equals("WorldEdit");
    }

    static String single(List<String> names) {
        if (names.size() != 1) {
            throw new IllegalStateException(names.isEmpty()
                    ? "Install WorldEdit or FastAsyncWorldEdit"
                    : "WorldEdit and FastAsyncWorldEdit conflict. Enable only one engine.");
        }
        return names.get(0);
    }

    private static String platform(Server server) {
        ClassLoader loader = server.getClass().getClassLoader();
        if (available(loader, "io.papermc.paper.threadedregions.RegionizedServer")) {
            throw new IllegalStateException("Folia is not supported");
        }
        if (!available(loader, "io.papermc.paper.threadedregions.scheduler.EntityScheduler")) {
            return "Spigot";
        }
        try {
            Server.class.getMethod("getAsyncScheduler");
            return "Paper";
        } catch (NoSuchMethodException missing) {
            throw new IllegalStateException("Incomplete Paper scheduling API", missing);
        }
    }

    private static boolean available(ClassLoader loader, String name) {
        try {
            Class.forName(name, false, loader);
            return true;
        } catch (ClassNotFoundException missing) {
            return false;
        }
    }
}
