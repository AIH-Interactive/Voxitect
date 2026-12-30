// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Only the host dispatches input. Submitting describes a proposed change and never writes the world. */
public interface ToolSession {
    record Property(String key, String label, String value) {}

    default void selection(SelectionSnapshot snapshot) {}

    default List<Property> properties() { return List.of(); }

    default void input(String property, String value) {}

    default void pick(SelectionSnapshot.Point block, SelectionSnapshot.Point face) {}

    default void moveHandle(int index, SelectionSnapshot.Point point) {}

    default void preview(ToolPreview preview) {}

    default List<SelectionSnapshot.Point> points() { return List.of(); }

    /** Acknowledged, authoritative value. Empty indicates a new or undone object. */
    default void load(Optional<ToolObject> value) {}

    Map<String, String> submit();

    default void cancel() {}
}
