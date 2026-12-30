// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

import java.util.Set;
import java.util.regex.Pattern;

/** A stable extension identity, independent of the built-in tool names and wire ordinals. */
public record ToolSpec(String id, String label, String category, int order, Set<Mode> modes,
                       Set<String> requiredMods, Set<Capability> capabilities) {
    public enum Mode { LOCAL, REMOTE }
    public enum Capability { SELECTION, PREVIEW, LAYERS, BLOCKS, EXPORT }

    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_]{1,63}:[a-z0-9_][a-z0-9_.-]{0,63}");

    public ToolSpec {
        if (!ID.matcher(id).matches()) throw new IllegalArgumentException("工具 ID 应为 namespace:name");
        if (label.isBlank() || category.isBlank() || label.length() > 64 || category.length() > 64
                || label.contains("##") || category.contains("##")) {
            throw new IllegalArgumentException("工具名与分类须为 1～64 个字符，不能含 ##");
        }
        modes = Set.copyOf(modes);
        if (modes.isEmpty()) throw new IllegalArgumentException("未指定适用端");
        requiredMods = Set.copyOf(requiredMods);
        capabilities = Set.copyOf(capabilities);
        if (capabilities.contains(Capability.BLOCKS) && !capabilities.contains(Capability.LAYERS)) {
            throw new IllegalArgumentException("方块操作必须关联图层对象");
        }
    }
}
