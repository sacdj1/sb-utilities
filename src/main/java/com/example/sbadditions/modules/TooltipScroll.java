package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;

/**
 * Shared scroll-offset state for {@link com.example.sbadditions.mixin.TooltipScrollMixin} — mouse
 * wheel input arrives via a Fabric API screen event (registered fresh per screen open here), while
 * the actual "which lines to draw" decision happens inside the mixin's tooltip injection, so the
 * two need a place to hand the offset back and forth.
 */
public class TooltipScroll {
    private static int offset = 0;
    private static Slot lastSlot = null;

    public static void init() {
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (!(screen instanceof AbstractContainerScreen<?>)) return;
            offset = 0;
            lastSlot = null;
            ScreenMouseEvents.beforeMouseScroll(screen).register((scr, mouseX, mouseY, horizontal, vertical) -> {
                if (!SBAdditionsConfig.INSTANCE.scrollableTooltipsEnabled) return;
                if (vertical > 0) offset = Math.max(0, offset - 1);
                else if (vertical < 0) offset++;
            });
        });
    }

    /** Resets the scroll offset whenever the hovered slot changes, so a freshly-hovered item's
     *  tooltip always starts unscrolled. */
    public static void noteSlot(Slot slot) {
        if (slot != lastSlot) {
            lastSlot = slot;
            offset = 0;
        }
    }

    public static int offset(int maxOffset) {
        if (offset > maxOffset) offset = maxOffset;
        if (offset < 0) offset = 0;
        return offset;
    }
}
