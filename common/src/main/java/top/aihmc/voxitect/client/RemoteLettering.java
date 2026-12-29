// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.EditorFont;
import top.aihmc.voxitect.protocol.LetterMask;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.util.BitSet;

final class RemoteLettering {
    private RemoteLettering() {}

    static LetterMask render(String text, String family, int size) {
        if (text.isBlank() || text.length() > 128 || size < 4 || size > 128) {
            throw new IllegalArgumentException("文字为 1–128 个字符，字号 4–128");
        }
        var font = EditorFont.lettering(family, size);
        if (!font.getFamily().equalsIgnoreCase(family) && !font.getName().equalsIgnoreCase(font.getFamily())
                && !font.getFamily(java.util.Locale.ROOT).equalsIgnoreCase(family)) {
            throw new IllegalArgumentException("未安装字体 " + family);
        }
        if (font.canDisplayUpTo(text) >= 0) throw new IllegalArgumentException("所选字体缺少字形");
        var context = new FontRenderContext(null, true, true);
        char[] chars = text.toCharArray();
        var outline = font.layoutGlyphVector(context, chars, 0, chars.length, Font.LAYOUT_LEFT_TO_RIGHT).getOutline();
        var bounds = outline.getBounds();
        if ((long) bounds.width * bounds.height > 131072) throw new IllegalArgumentException("文字范围过大，请分段");
        var bits = new BitSet();
        for (int y = 0; y < bounds.height; y++) {
            for (int x = 0; x < bounds.width; x++) {
                if (outline.intersects(bounds.x + x + 0.2, bounds.y + y + 0.2, 0.6, 0.6)) {
                    bits.set(x + (bounds.height - 1 - y) * bounds.width);
                }
            }
        }
        return new LetterMask(bounds.width, bounds.height, bits);
    }
}
