// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Client-side lookup only. The server still parses and authorizes each edit. */
public final class BlockCatalog {
    public record Entry(String id, String name, ItemStack icon) {
        public boolean hasIcon() {
            return icon != null && !icon.isEmpty();
        }

        public boolean matches(String query) {
            String term = query.strip().toLowerCase(Locale.ROOT);
            return id.contains(term) || name.toLowerCase(Locale.ROOT).contains(term);
        }
    }

    private final Map<String, Entry> byId = new LinkedHashMap<>();
    private Language language;
    private String lastQuery;
    private List<Entry> results = List.of();

    private void index() {
        Language current = Language.getInstance();
        if (language == current) {
            return;
        }
        byId.clear();
        lastQuery = null;
        // Registry iteration follows numeric registration order. entrySet() may shuffle between games.
        for (var block : BuiltInRegistries.BLOCK) {
            var item = block.asItem();
            var icon = item == Items.AIR ? null : item.getDefaultInstance();
            String key = BuiltInRegistries.BLOCK.getKey(block).toString();
            String name = icon == null ? block.getName().getString() : icon.getHoverName().getString();
            byId.put(key, new Entry(key, name, icon));
        }
        language = current;
    }

    static String id(String input) {
        int bracket = input.indexOf('[');
        var key = ResourceLocation.tryParse((bracket < 0 ? input : input.substring(0, bracket)).strip());
        return key == null ? null : key.toString();
    }

    public Entry lookup(String input) {
        index();
        return byId.get(id(input));
    }

    public List<Entry> search(String query) {
        index();
        if (!query.equals(lastQuery)) {
            results = byId.values().stream().filter(entry -> entry.matches(query))
                    .sorted(Comparator.comparing(Entry::hasIcon).reversed()).toList();
            lastQuery = query;
        }
        return results;
    }
}
