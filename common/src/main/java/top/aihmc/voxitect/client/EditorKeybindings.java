// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Session-independent client preferences. Never serialize platform key codes or modifier masks. */
final class EditorKeybindings {
    enum Action {
        DESIGN("建筑设计", "V"),
        OVERHEAD("俯视", "B"),
        RESET_CAMERA("复位视角", "Home"),
        UNDO("撤销", "Ctrl+Z"),
        REDO("重做", "Ctrl+Y"),
        DESELECT("取消选择", "Ctrl+D"),
        PIN("快速标注 · 单机", "N");

        final String title;
        final String initial;

        Action(String title, String initial) {
            this.title = title;
            this.initial = initial;
        }

        String key() {
            return active.label(this);
        }
    }

    private record Config(int version, Map<String, String> bindings) {}
    private static final String FILE = "keybindings.json";
    private static final Map<Integer, String> NAMES = names();
    private static EditorKeybindings active = new EditorKeybindings();
    private final EnumMap<Action, String> keys = new EnumMap<>(Action.class);

    EditorKeybindings() {
        for (var action : Action.values()) keys.put(action, action.initial);
    }

    private static Map<Integer, String> names() {
        var result = new HashMap<Integer, String>();
        for (int i = 0; i < 26; i++) result.put(InputConstants.KEY_A + i, String.valueOf((char) ('A' + i)));
        for (int i = 0; i < 9; i++) {
            result.put(InputConstants.KEY_1 + i, Integer.toString(i + 1));
            result.put(InputConstants.KEY_NUMPAD1 + i, "Num" + (i + 1));
        }
        for (int i = 0; i < 12; i++) {
            result.put(InputConstants.KEY_F1 + i, "F" + (i + 1));
            result.put(InputConstants.KEY_F13 + i, "F" + (i + 13));
        }
        result.put(InputConstants.KEY_0, "0");
        result.put(InputConstants.KEY_NUMPAD0, "Num0");
        result.put(InputConstants.KEY_HOME, "Home");
        result.put(InputConstants.KEY_END, "End");
        result.put(InputConstants.KEY_PAGEUP, "PageUp");
        result.put(InputConstants.KEY_PAGEDOWN, "PageDown");
        result.put(InputConstants.KEY_TAB, "Tab");
        result.put(InputConstants.KEY_SPACE, "Space");
        result.put(InputConstants.KEY_INSERT, "Insert");
        result.put(InputConstants.KEY_DELETE, "Delete");
        result.put(InputConstants.KEY_BACKSPACE, "Backspace");
        result.put(InputConstants.KEY_UP, "Up");
        result.put(InputConstants.KEY_DOWN, "Down");
        result.put(InputConstants.KEY_LEFT, "Left");
        result.put(InputConstants.KEY_RIGHT, "Right");
        result.put(InputConstants.KEY_LBRACKET, "[");
        result.put(InputConstants.KEY_RBRACKET, "]");
        result.put(InputConstants.KEY_BACKSLASH, "\\");
        result.put(InputConstants.KEY_GRAVE, "`");
        result.put(InputConstants.KEY_APOSTROPHE, "'");
        result.put(InputConstants.KEY_COMMA, ",");
        result.put(InputConstants.KEY_PERIOD, ".");
        result.put(InputConstants.KEY_SEMICOLON, ";");
        result.put(InputConstants.KEY_SLASH, "/");
        result.put(InputConstants.KEY_EQUALS, "=");
        result.put(InputConstants.KEY_MINUS, "-");
        result.put(InputConstants.KEY_ADD, "NumAdd");
        result.put(InputConstants.KEY_MULTIPLY, "NumMultiply");
        result.put(InputConstants.KEY_NUMPADEQUALS, "NumEquals");
        result.put(InputConstants.KEY_NUMPADCOMMA, "NumComma");
        result.put(InputConstants.KEY_PAUSE, "Pause");
        return Map.copyOf(result);
    }

    static String chord(int key, int modifiers) {
        String name = NAMES.get(key);
        return name == null ? null : ImGuiInput.prefix(modifiers) + name;
    }

    private static boolean valid(String chord) {
        if (chord == null) return false;
        if (chord.isEmpty()) return true;
        for (String prefix : new String[]{"Ctrl+", "Shift+", "Alt+", "Super+"}) {
            if (chord.startsWith(prefix)) chord = chord.substring(prefix.length());
        }
        return NAMES.containsValue(chord);
    }

    static void load(WorkspaceFiles files) throws IOException {
        Config config = files.read(FILE, Config.class, new Config(1, Map.of()));
        if (config.version != 1 || config.bindings == null) throw new IOException("快捷键配置版本或格式无效");
        var loaded = new EditorKeybindings();
        for (var action : Action.values()) {
            String key = config.bindings.getOrDefault(action.name().toLowerCase(Locale.ROOT), action.initial);
            if (!valid(key)) throw new IOException("无法识别快捷键 · " + action.title);
            loaded.keys.put(action, key);
        }
        for (var action : Action.values()) {
            String conflict = loaded.assign(action, loaded.keys.get(action));
            if (conflict != null) throw new IOException(conflict);
        }
        active = loaded;
    }

    static EditorKeybindings edit() {
        var copy = new EditorKeybindings();
        copy.keys.putAll(active.keys);
        return copy;
    }

    void save(WorkspaceFiles files) throws IOException {
        var values = new LinkedHashMap<String, String>();
        keys.forEach((action, key) -> values.put(action.name().toLowerCase(Locale.ROOT), key));
        files.write(FILE, new Config(1, values));
        active = this;
    }

    String label(Action action) {
        String key = keys.get(action);
        return key.isEmpty() ? "未绑定" : key;
    }

    String assign(Action action, String chord) {
        if (!valid(chord)) return "不支持此按键";
        if (!chord.isEmpty()) {
            for (var other : Action.values()) {
                if (other != action && chord.equals(keys.get(other))) {
                    return chord + " 已用于「" + other.title + "」，请先清除原绑定";
                }
            }
        }
        keys.put(action, chord);
        return null;
    }

    static Action match(int key, int modifiers) {
        String chord = chord(key, modifiers);
        if (chord != null) {
            for (var entry : active.keys.entrySet()) {
                if (entry.getValue().equals(chord)) return entry.getKey();
            }
        }
        return null;
    }
}
