// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.check.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MouseHandler.class)
public interface MouseInput {
    @Invoker("onMove")
    void move(long handle, double x, double y);

    @Invoker("onPress")
    void button(long handle, int button, int action, int modifiers);

    @Invoker("onScroll")
    void scroll(long handle, double dx, double dy);
}
