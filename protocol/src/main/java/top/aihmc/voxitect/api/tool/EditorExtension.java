// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

/** Register a stateless definition. Each selection creates its own client-side draft. */
@FunctionalInterface
public interface EditorExtension {
    default boolean available(ToolContext context) {
        return true;
    }

    ToolSession select(ToolContext context);
}
