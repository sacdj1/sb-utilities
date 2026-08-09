package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Checklist-style screen: one progress bar per active material goal, plus a form to add new ones. */
public class MaterialGoalScreen extends Screen {

    private static final int ROW_H   = 24;
    private static final int BAR_H   = 14;
    private static final int LIST_Y  = 40;

    private List<MaterialGoalTracker.Progress> progress = List.of();
    private TextFieldWidget chainField;
    private TextFieldWidget tierField;
    private TextFieldWidget amountField;

    public MaterialGoalScreen() {
        super(Text.literal("Material Goals"));
    }

    @Override
    protected void init() {
        progress = MaterialGoalTracker.computeAll(MinecraftClient.getInstance());

        int rowY = LIST_Y;
        for (int i = 0; i < progress.size(); i++) {
            int idx = i;
            addDrawableChild(ButtonWidget.builder(Text.literal("x"), b -> removeGoal(idx))
                .dimensions(this.width / 2 + 150, rowY, 16, ROW_H - 4)
                .build());
            rowY += ROW_H;
        }

        int formY = rowY + 16;
        chainField = new TextFieldWidget(textRenderer, this.width / 2 - 150, formY, 100, 20, Text.literal("chain"));
        chainField.setPlaceholder(Text.literal("chain id"));
        tierField = new TextFieldWidget(textRenderer, this.width / 2 - 45, formY, 90, 20, Text.literal("tier"));
        tierField.setPlaceholder(Text.literal("tier id"));
        amountField = new TextFieldWidget(textRenderer, this.width / 2 + 50, formY, 70, 20, Text.literal("amount"));
        amountField.setPlaceholder(Text.literal("amount"));
        addDrawableChild(chainField);
        addDrawableChild(tierField);
        addDrawableChild(amountField);

        addDrawableChild(ButtonWidget.builder(Text.literal("Add Goal"), b -> addGoal())
            .dimensions(this.width / 2 + 125, formY, 60, 20)
            .build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close())
            .dimensions(this.width / 2 - 50, formY + 32, 100, 20)
            .build());
    }

    private void addGoal() {
        String chain  = chainField.getText().trim();
        String tier   = tierField.getText().trim();
        String amount = amountField.getText().trim();
        if (chain.isEmpty() || tier.isEmpty() || amount.isEmpty()) return;
        double parsed;
        try {
            parsed = Double.parseDouble(amount);
        } catch (NumberFormatException e) {
            return;
        }
        SBAdditionsConfig.INSTANCE.materialGoals.add(chain + " " + tier + " " + parsed);
        SBAdditionsConfig.save();
        this.clearAndInit();
    }

    private void removeGoal(int index) {
        List<MaterialGoalTracker.Goal> goals = MaterialGoalTracker.parseGoals(SBAdditionsConfig.INSTANCE.materialGoals);
        if (index < 0 || index >= goals.size()) return;
        SBAdditionsConfig.INSTANCE.materialGoals.remove(index);
        SBAdditionsConfig.save();
        this.clearAndInit();
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // Recomputed every frame (not just in init()) so progress bars/numbers update live while
        // the screen stays open, instead of showing a frozen snapshot from whenever it was opened
        // until you close and reopen it. Cheap — just re-reads the accumulator, doesn't rebuild any
        // widgets — and the goal LIST itself (row count/positions, built in init()) only changes
        // through this screen's own buttons anyway, so it doesn't need to follow along.
        progress = MaterialGoalTracker.computeAll(MinecraftClient.getInstance());

        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, title, this.width / 2, 15, 0xFFFFFFFF);

        int rowY = LIST_Y;
        if (progress.isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer,
                Text.literal("No goals yet — add one below."), this.width / 2, rowY, 0xFFAAAAAA);
        }
        for (MaterialGoalTracker.Progress p : progress) {
            int barX = this.width / 2 - 150;
            int barW = 290;
            int barY = rowY + 2;

            String label = p.chain().id() + " (" + p.tier().id() + "): "
                + fmt(p.currentInTier()) + " / " + fmt(p.targetInTier())
                + "  (" + (int) (p.fraction() * 100) + "%)";

            ctx.fill(barX, barY, barX + barW, barY + BAR_H, 0xFF202020);
            int fillW = (int) (barW * p.fraction());
            int barColor = p.fraction() >= 1.0 ? 0xFF55CC55 : 0xFF3388CC;
            if (fillW > 0) ctx.fill(barX, barY, barX + fillW, barY + BAR_H, barColor);
            ctx.drawText(textRenderer, label, barX + 4, barY + 3, 0xFFFFFFFF, true);

            rowY += ROW_H;
        }

        int formY = rowY + 2;
        ctx.drawText(textRenderer, "Available chains: " + availableChains(), this.width / 2 - 150, formY, 0xFFAAAAAA, false);
    }

    private String availableChains() {
        StringBuilder sb = new StringBuilder();
        for (String line : SBAdditionsConfig.INSTANCE.materialChains) {
            if (line == null || line.isBlank()) continue;
            String id = line.trim().split("\\s+")[0];
            if (sb.length() > 0) sb.append(", ");
            sb.append(id);
        }
        return sb.toString();
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) return String.valueOf(Math.round(v));
        return String.format("%.1f", v);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
