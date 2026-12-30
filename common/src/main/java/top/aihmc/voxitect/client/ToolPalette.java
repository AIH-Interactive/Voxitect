// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.type.ImString;
import top.aihmc.voxitect.api.tool.SelectionSnapshot;
import top.aihmc.voxitect.api.tool.ToolContext;
import top.aihmc.voxitect.api.tool.ToolSpec.Capability;
import top.aihmc.voxitect.api.tool.ToolRegistry;
import top.aihmc.voxitect.api.tool.ToolSession;
import top.aihmc.voxitect.api.tool.ToolSpec.Mode;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** One selected extension for the menu, rail, inspector and viewport of an editor. */
final class ToolPalette {
    final ToolContext context;
    final List<ToolRegistry.Entry> entries;
    private final ToolRegistry registry;
    private final Map<String, ImString> fields = new HashMap<>();
    ToolRegistry.Entry selected;
    ToolSession draft;
    SelectionSnapshot source;
    ToolViewport viewport;
    String hint = "";

    static ToolPalette local() {
        return new ToolPalette(ToolRegistry.HOST, new ToolContext(Mode.LOCAL, Set.of("use")), "");
    }

    ToolPalette(ToolRegistry registry, ToolContext context, String offer) {
        this.registry = registry;
        this.context = context;
        var supported = Set.copyOf(Arrays.asList(offer.split(",")));
        entries = registry.entries(context.mode()).stream()
                .filter(e -> context.mode() == Mode.LOCAL || supported.contains(e.signature())).toList();
    }

    void select(String id) {
        var entry = registry.require(id, context);
        if (!entries.contains(entry)) throw new IllegalArgumentException("服务端未提供此工具");
        if (selected == entry) return;
        cancel();
        draft = Objects.requireNonNull(entry.tool().select(context));
        selected = entry;
    }

    void capture(SelectionSnapshot snapshot, EditorCamera camera) {
        source = snapshot;
        viewport = new ToolViewport(camera, this);
        if (selected.spec().capabilities().contains(Capability.SELECTION)) draft.selection(snapshot);
    }

    boolean cancel() {
        if (draft == null) return false;
        draft.cancel();
        fields.clear();
        source = null;
        viewport = null;
        hint = "";
        draft = null;
        selected = null;
        return true;
    }

    void inspector() {
        var spec = selected.spec();
        EditorWidgets.sectionHeader(spec.category() + " · " + spec.label());
        if (!hint.isBlank()) ImGui.textWrapped(hint);
        ImGui.pushID(spec.id());
        try {
            for (var field : draft.properties()) {
                ImGui.textUnformatted(field.label());
                ImString buffer = fields.computeIfAbsent(field.key(), key -> new ImString(field.value(), 512));
                ImGui.setNextItemWidth(-1);
                if (ImGui.inputText("##" + field.key(), buffer)) draft.input(field.key(), buffer.get());
                else if (!ImGui.isItemActive() && !buffer.get().equals(field.value())) buffer.set(field.value());
            }
            if (ImGui.button("取消草稿  Esc")) cancel();
        } finally {
            ImGui.popID();
        }
    }
}
