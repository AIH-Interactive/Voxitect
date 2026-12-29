// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.util.Base64;
import java.util.BitSet;
import java.util.Map;

/** Client fonts are rasterised on the client. The server accepts a bounded plane, never arbitrary world data. */
public record LetterMask(int width, int height, BitSet pixels) {
    public LetterMask {
        if (width < 1 || height < 1 || width > 4096 || height > 512
                || (long) width * height > 131072 || pixels.isEmpty() || pixels.length() > width * height) {
            throw new IllegalArgumentException("文字范围过大或没有可用字形，请缩小字号或分段");
        }
        pixels = (BitSet) pixels.clone();
    }

    public void describe(Map<String, String> fields) {
        fields.put("width", Integer.toString(width));
        fields.put("height", Integer.toString(height));
        fields.put("pixels", Base64.getEncoder().encodeToString(pixels.toByteArray()));
    }

    public static LetterMask read(Message request) {
        return new LetterMask(Integer.parseInt(request.require("width")), Integer.parseInt(request.require("height")),
                BitSet.valueOf(Base64.getDecoder().decode(request.require("pixels"))));
    }
}
