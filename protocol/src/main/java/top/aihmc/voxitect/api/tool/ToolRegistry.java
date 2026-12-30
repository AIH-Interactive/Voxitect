// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Forge add-ons register against HOST in their mod constructors, before common setup. */
public final class ToolRegistry {
    public static final int API_VERSION = 1;
    public static final ToolRegistry HOST = new ToolRegistry();

    public record Entry(ToolSpec spec, EditorExtension tool, String missing) {
        public String disabledReason(ToolContext context) {
            if (!spec.modes().contains(context.mode())) return "不支持当前编辑端";
            if (!missing.isEmpty()) return "缺少模组 " + missing;
            if (!context.grants().contains("use")) return "没有编辑权限";
            return tool.available(context) ? "" : "当前环境不可用";
        }
    }

    private final Map<String, Entry> pending = new LinkedHashMap<>();
    private volatile Map<String, Entry> catalog;

    public synchronized void register(ToolSpec spec, EditorExtension tool) {
        if (catalog != null) throw new IllegalStateException("工具注册已结束");
        var entry = new Entry(spec, Objects.requireNonNull(tool), "");
        if (pending.putIfAbsent(spec.id(), entry) != null) {
            throw new IllegalArgumentException("工具 ID 重复 " + spec.id());
        }
    }

    /** Called once by the host after all mod constructors have run. */
    public synchronized void freeze(Set<String> installedMods) {
        if (catalog != null) throw new IllegalStateException("工具注册已结束");
        pending.replaceAll((id, entry) -> {
            String missing = entry.spec().requiredMods().stream().filter(mod -> !installedMods.contains(mod))
                    .sorted().findFirst().orElse("");
            return new Entry(entry.spec(), entry.tool(), missing);
        });
        catalog = Map.copyOf(pending);
        pending.clear();
    }

    public Entry require(String id, ToolContext context) {
        var entry = catalog == null ? null : catalog.get(id);
        if (entry == null) throw new IllegalArgumentException("未知扩展工具 " + id);
        String reason = entry.disabledReason(context);
        if (!reason.isEmpty()) throw new IllegalStateException(reason);
        return entry;
    }
}
