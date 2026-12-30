// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

import java.util.Objects;
import java.util.Set;

/** Read-only host information. The server computes the effective grants independently. */
public record ToolContext(ToolSpec.Mode mode, Set<String> grants) {
    public ToolContext {
        Objects.requireNonNull(mode);
        grants = Set.copyOf(grants);
    }
}
