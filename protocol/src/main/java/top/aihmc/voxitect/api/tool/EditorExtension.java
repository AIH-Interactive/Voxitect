// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

import java.util.List;
import java.util.Optional;

/** Register a stateless definition. Each selection creates its own client-side draft. */
@FunctionalInterface
public interface EditorExtension {
    default boolean available(ToolContext context) {
        return true;
    }

    ToolSession select(ToolContext context);

    /** Validate on the logical server. Only this callback can propose associated block edits. */
    default List<ToolObject.BlockEdit> validate(ToolContext context, Optional<ToolObject> previous, ToolObject next) {
        throw new IllegalArgumentException("此工具未提供服务端校验");
    }
}
