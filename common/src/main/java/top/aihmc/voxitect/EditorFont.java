// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.IOException;
import java.io.UncheckedIOException;

/** The same bundled face is available to the editor and to world lettering. */
public final class EditorFont {
    public static final String FAMILY = "Noto Sans SC";
    public static final String RESOURCE = "/META-INF/voxitect/font/NotoSansSC-Regular.otf";

    private EditorFont() {}

    public static Font lettering(String family, int size) {
        if (FAMILY.equalsIgnoreCase(family)) {
            return Bundled.FONT.deriveFont((float) size);
        }
        return new Font(family, Font.PLAIN, size);
    }

    private static final class Bundled {
        private static final Font FONT = load();

        private static Font load() {
            try (var stream = EditorFont.class.getResourceAsStream(RESOURCE)) {
                if (stream == null) {
                    throw new IOException("Missing " + RESOURCE);
                }
                return Font.createFont(Font.TRUETYPE_FONT, stream);
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            } catch (FontFormatException error) {
                throw new IllegalStateException("Invalid " + RESOURCE, error);
            }
        }
    }
}
