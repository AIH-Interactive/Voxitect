// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.vxnotes;

import net.minecraftforge.fml.common.Mod;
import top.aihmc.voxitect.api.tool.ToolRegistry;

@Mod("vxnotes")
public final class NotesMod {
    public NotesMod() {
        AnnotationBox.register(ToolRegistry.HOST);
    }
}
