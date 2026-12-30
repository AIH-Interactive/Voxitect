// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.type.ImString;
import top.aihmc.voxitect.api.tool.SelectionSnapshot;
import top.aihmc.voxitect.api.tool.ToolContext;
import top.aihmc.voxitect.api.tool.ToolRegistry;
import top.aihmc.voxitect.api.tool.ToolSession;
import top.aihmc.voxitect.api.tool.ToolSpec.Capability;
import top.aihmc.voxitect.api.tool.ToolSpec.Mode;
import top.aihmc.voxitect.protocol.Message;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/** One selected extension for the menu, rail, inspector and viewport of an editor. */
final class ToolPalette {
    final ToolContext context;
    final List<ToolRegistry.Entry> entries;
    private final ToolRegistry registry;
    private final Map<String, ImString> fields = new HashMap<>();
    ToolRegistry.Entry selected;
    ToolSession draft;
    private final ImString key = new ImString("main", 64);
    Consumer<Message> sender;
    ToolDocument document;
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
        viewport = new ToolViewport(camera, this);
        if (selected.spec().capabilities().contains(Capability.SELECTION)) draft.selection(snapshot);
        if (selected.spec().capabilities().contains(Capability.LAYERS)) {
            document = new ToolDocument(selected, draft, snapshot, sender);
            key.set("main");
        }
    }

    boolean pending() {
        return document != null && document.pending();
    }

    void changed() {
        if (document != null) document.confirmed = false;
    }

    void request(String action, EditorSession editor) {
        if (document != null && !editor.busy()) document.request(action, key.get(), editor.snapshot());
    }

    void receive(Message response) {
        if (document != null) document.receive(response);
    }

    boolean cancel() {
        if (draft == null) return false;
        draft.cancel();
        fields.clear();
        document = null;
        viewport = null;
        hint = "";
        draft = null;
        selected = null;
        return true;
    }

    void inspector(EditorSession editor) {
        var spec = selected.spec();
        EditorWidgets.sectionHeader(spec.category() + " · " + spec.label());
        if (!hint.isBlank()) ImGui.textWrapped(hint);
        ImGui.pushID(spec.id());
        ImGui.beginDisabled(editor.busy());
        try {
            if (document != null) {
                ImGui.textUnformatted("对象 ID");
                ImGui.setNextItemWidth(-70);
                if (ImGui.inputText("##object_key", key)) changed();
                ImGui.sameLine();
                if (ImGui.button("读取")) request("read", editor);
                boolean same = key.get().equals(document.key);
                ImGui.textDisabled((document.confirmed ? "已确认" : "草稿") + " · 修订 " + (same ? document.revision : 0));
            }
            for (var field : draft.properties()) {
                ImGui.textUnformatted(field.label());
                ImString buffer = fields.computeIfAbsent(field.key(), key -> new ImString(field.value(), 512));
                ImGui.setNextItemWidth(-1);
                if (ImGui.inputText("##" + field.key(), buffer)) {
                    changed();
                    draft.input(field.key(), buffer.get());
                } else if (!ImGui.isItemActive() && !buffer.get().equals(field.value())) {
                    buffer.set(field.value());
                }
            }
            if (document != null) {
                if (ImGui.button("确认  Enter")) request("save", editor);
                ImGui.sameLine();
                if (ImGui.button("撤销")) request("undo", editor);
                ImGui.sameLine();
                if (ImGui.button("重做")) request("redo", editor);
                if (spec.capabilities().contains(Capability.EXPORT)) {
                    ImGui.beginDisabled(!document.confirmed);
                    if (ImGui.button("导出已确认对象")) request("export", editor);
                    ImGui.endDisabled();
                }
                if (!document.status.isBlank()) ImGui.textWrapped(document.status);
            }
            if (ImGui.button("退出工具  Esc")) cancel();
        } finally {
            ImGui.endDisabled();
            ImGui.popID();
        }
    }
}
