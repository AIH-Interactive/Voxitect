// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

import java.util.Map;

/** Only the host dispatches input. Submitting describes a proposed change and never writes the world. */
public interface ToolSession {
    default void input(String property, String value) {}

    default void preview(ToolPreview preview) {}

    Map<String, String> submit();

    default void cancel() {}
}
