// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.phys.Vec3;

/** A rendering hook that can be linked without the optional WorldEdit runtime. */
public interface EditorView {
    @FunctionalInterface
    interface Layer {
        void submit(PoseStack poses, SubmitNodeCollector output, Vec3 camera);
    }

    boolean hideSelf();

    EditorCamera camera();

    Layer layer();
}
