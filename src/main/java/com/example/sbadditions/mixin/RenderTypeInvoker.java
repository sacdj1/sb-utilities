package com.example.sbadditions.mixin;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** RenderType's own factory (formerly public {@code RenderType.of(...)} in Yarn) is package-private
 *  in 26.1 ({@code static RenderType create(String, RenderSetup)}) — exposes it for our own custom
 *  ESP/highlight render layers, same technique as GameRendererInvoker elsewhere in this project. */
@Mixin(RenderType.class)
public interface RenderTypeInvoker {
    @Invoker("create")
    static RenderType sb$create(String name, RenderSetup setup) {
        throw new AssertionError();
    }
}
