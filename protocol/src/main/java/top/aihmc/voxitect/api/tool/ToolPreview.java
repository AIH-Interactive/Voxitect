// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.api.tool;

/** A frame-scoped sink supplied by the host. Do not retain it. */
public interface ToolPreview {
    void hint(String text);
}
