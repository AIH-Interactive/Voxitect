// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import org.junit.jupiter.api.Test;
import top.aihmc.voxitect.api.tool.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static top.aihmc.voxitect.api.tool.ToolSpec.*;

class ToolPaletteTest {
    @Test
    void bothEntrypointsShareOneFilteredSelectionAndPropertyOwner() {
        var registry = new ToolRegistry();
        var events = new ArrayList<String>();
        for (String id : List.of("demo:z", "demo:b", "demo:a", "demo:local", "demo:missing")) {
            var modes = id.endsWith("local") ? Set.of(Mode.LOCAL) : Set.of(Mode.LOCAL, Mode.REMOTE);
            var needs = id.endsWith("missing") ? Set.of("absent") : Set.<String>of();
            registry.register(new ToolSpec(id, id, "标注", id.endsWith("z") ? 0 : 2, modes, needs, Set.of()),
                    context -> {
                        events.add(id);
                        return new ToolSession() {
                            public void input(String key, String value) { events.add(key + "=" + value); }
                            public void cancel() { events.add("cancel"); }
                            public Map<String, String> submit() { return Map.of(); }
                        };
                    });
        }
        registry.freeze(Set.of());
        var remote = new ToolContext(Mode.REMOTE, Set.of("use"));
        var palette = new ToolPalette(registry, remote, registry.offer(remote));
        assertEquals(List.of("demo:z", "demo:a", "demo:b"),
                palette.entries.stream().map(entry -> entry.spec().id()).toList());
        assertTrue(new ToolPalette(registry, remote, "").entries.isEmpty());
        var local = new ToolPalette(registry, new ToolContext(Mode.LOCAL, Set.of("use")), "");
        assertEquals(5, local.entries.size());
        assertFalse(local.entries.get(4).disabledReason(local.context).isEmpty());
        palette.select("demo:a");
        palette.select("demo:a");
        palette.draft.input("name", "门");
        palette.select("demo:b");
        assertTrue(palette.cancel());
        assertFalse(palette.cancel());
        assertEquals(List.of("demo:a", "name=门", "cancel", "demo:b", "cancel"), events);
    }
}
