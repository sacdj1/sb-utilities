package com.example.sbadditions.mixin;

import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.modules.TooltipScroll;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.Slot;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Lets {@link SBAdditionsConfig#scrollableTooltipsEnabled} scroll a hovered item's tooltip past
 * however many lines fit on screen — vanilla always draws the full tooltip regardless of length,
 * this just redraws it with {@link TooltipScroll}'s offset applied and cancels the original draw
 * once the player has actually scrolled past line 0.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class TooltipScrollMixin {

    @Shadow
    protected Slot hoveredSlot;

    @Shadow
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        throw new AssertionError();
    }

    @Inject(method = "extractTooltip", at = @At("HEAD"), cancellable = true)
    private void ssbux$scrollTooltip(GuiGraphicsExtractor context, int x, int y, CallbackInfo ci) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (!cfg.scrollableTooltipsEnabled) return;

        Slot slot = this.hoveredSlot;
        if (slot == null || !slot.hasItem()) return;

        TooltipScroll.noteSlot(slot);
        List<Component> lines = this.getTooltipFromContainerItem(slot.getItem());
        if (lines.size() <= 1) return;

        Minecraft mc = Minecraft.getInstance();

        if (cfg.scrollableTooltipsRemoveLines) {
            int offset = TooltipScroll.offset(lines.size() - 1);
            if (offset <= 0) return;
            context.setComponentTooltipForNextFrame(mc.font, lines.subList(offset, lines.size()), x, y);
            ci.cancel();
            return;
        }

        // Default: pan the whole tooltip block up instead of dropping lines — nothing is ever
        // hidden, scrolling just brings whatever ran off the bottom edge into view.
        int lineHeight = mc.font.lineHeight + 2;
        int screenHeight = mc.getWindow().getGuiScaledHeight();
        int visibleCapacity = Math.max(1, (screenHeight - y - 6) / lineHeight);
        int maxOffsetLines = Math.max(0, lines.size() - visibleCapacity);
        int offset = TooltipScroll.offset(maxOffsetLines);
        if (offset <= 0) return;

        context.setComponentTooltipForNextFrame(mc.font, lines, x, y - offset * lineHeight);
        ci.cancel();
    }
}
