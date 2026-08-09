package com.example.sbadditions;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import java.util.List;

/** Manage multiple named config profiles (see {@link ConfigProfiles}) — switch, copy, rename,
 *  delete, or snapshot the current settings as a new one. Opened via /ssbu profile open or
 *  Right Ctrl. */
public class ConfigProfileScreen extends Screen {

    private static final int ROW_H  = 24;
    private static final int LIST_Y = 40;

    private List<String> profiles = List.of();
    private TextFieldWidget nameField;
    private String status = "";

    public ConfigProfileScreen() {
        super(Text.literal("Config Profiles"));
    }

    @Override
    protected void init() {
        profiles = ConfigProfiles.list();
        String active = SBAdditionsConfig.INSTANCE.activeProfileName;

        int rowY = LIST_Y;
        int leftX = this.width / 2 - 170;
        for (String name : profiles) {
            boolean isActive = name.equalsIgnoreCase(active);

            ButtonWidget switchBtn = addDrawableChild(
                ButtonWidget.builder(Text.literal(isActive ? "Active" : "Switch"), b -> switchTo(name))
                    .dimensions(leftX + 150, rowY, 60, ROW_H - 4)
                    .build());
            switchBtn.active = !isActive;

            addDrawableChild(ButtonWidget.builder(Text.literal("Copy"), b -> copy(name))
                .dimensions(leftX + 214, rowY, 50, ROW_H - 4)
                .build());

            addDrawableChild(ButtonWidget.builder(Text.literal("Rename"), b -> rename(name))
                .dimensions(leftX + 268, rowY, 60, ROW_H - 4)
                .build());

            ButtonWidget deleteBtn = addDrawableChild(
                ButtonWidget.builder(Text.literal("x"), b -> delete(name))
                    .dimensions(leftX + 332, rowY, 18, ROW_H - 4)
                    .build());
            deleteBtn.active = !isActive;

            rowY += ROW_H;
        }
        if (profiles.isEmpty()) rowY += ROW_H;

        int formY = rowY + 16;
        nameField = new TextFieldWidget(textRenderer, leftX, formY, 200, 20, Text.literal("name"));
        nameField.setPlaceholder(Text.literal("new / copy / rename target name"));
        nameField.setMaxLength(48);
        addDrawableChild(nameField);

        addDrawableChild(ButtonWidget.builder(Text.literal("New From Current"), b -> createNew())
            .dimensions(leftX + 210, formY, 140, 20)
            .build());

        addDrawableChild(ButtonWidget.builder(Text.literal("New Default"), b -> createDefault())
            .dimensions(leftX + 210, formY + 24, 140, 20)
            .build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close())
            .dimensions(this.width / 2 - 50, formY + 56, 100, 20)
            .build());
    }

    private String targetName() {
        return nameField.getText().trim();
    }

    private void switchTo(String name) {
        String err = ConfigProfiles.switchTo(name);
        status = err != null ? err : "Switched to '" + name + "'.";
        this.clearAndInit();
    }

    private void copy(String source) {
        String dest = targetName();
        if (dest.isEmpty()) { status = "Type a name in the field first."; return; }
        status = ConfigProfiles.copy(source, dest)
            ? "Copied '" + source + "' -> '" + dest + "'."
            : "Copy failed — name empty, taken, or source missing.";
        this.clearAndInit();
    }

    private void rename(String oldName) {
        String newName = targetName();
        if (newName.isEmpty()) { status = "Type a name in the field first."; return; }
        status = ConfigProfiles.rename(oldName, newName)
            ? "Renamed '" + oldName + "' -> '" + newName + "'."
            : "Rename failed — name empty or taken.";
        this.clearAndInit();
    }

    private void delete(String name) {
        status = ConfigProfiles.delete(name)
            ? "Deleted '" + name + "'."
            : "Delete failed — can't delete the active profile.";
        this.clearAndInit();
    }

    private void createNew() {
        String name = targetName();
        if (name.isEmpty()) { status = "Type a name in the field first."; return; }
        status = ConfigProfiles.createFromCurrent(name)
            ? "Created '" + name + "' from current settings."
            : "Create failed — name already taken.";
        this.clearAndInit();
    }

    private void createDefault() {
        String name = targetName();
        if (name.isEmpty()) { status = "Type a name in the field first."; return; }
        status = ConfigProfiles.createDefault(name)
            ? "Created '" + name + "' with default settings."
            : "Create failed — name already taken.";
        this.clearAndInit();
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, title, this.width / 2, 15, 0xFFFFFFFF);

        int rowY = LIST_Y;
        int leftX = this.width / 2 - 170;
        String active = SBAdditionsConfig.INSTANCE.activeProfileName;
        if (profiles.isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer,
                Text.literal("No profiles yet — type a name below and click New From Current."),
                this.width / 2, rowY, 0xFFAAAAAA);
        }
        for (String name : profiles) {
            boolean isActive = name.equalsIgnoreCase(active);
            int color = isActive ? 0xFF55FF55 : 0xFFFFFFFF;
            ctx.drawText(textRenderer, (isActive ? "> " : "  ") + name, leftX, rowY + 6, color, true);
            rowY += ROW_H;
        }

        if (!status.isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(status).formatted(Formatting.GRAY),
                this.width / 2, this.height - 20, 0xFFAAAAAA);
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
