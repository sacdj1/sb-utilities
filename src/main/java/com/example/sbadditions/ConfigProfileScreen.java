package com.example.sbadditions;

import net.minecraft.client.gui.GuiGraphicsExtractor;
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
    private EditBox nameField;
    private String status = "";

    public ConfigProfileScreen() {
        super(Component.literal("Config Profiles"));
    }

    @Override
    protected void init() {
        profiles = ConfigProfiles.list();
        String active = SBAdditionsConfig.INSTANCE.activeProfileName;

        int rowY = LIST_Y;
        int leftX = this.width / 2 - 170;
        for (String name : profiles) {
            boolean isActive = name.equalsIgnoreCase(active);

            Button switchBtn = addRenderableWidget(
                Button.builder(Component.literal(isActive ? "Active" : "Switch"), b -> switchTo(name))
                    .bounds(leftX + 150, rowY, 60, ROW_H - 4)
                    .build());
            switchBtn.active = !isActive;

            addRenderableWidget(Button.builder(Component.literal("Copy"), b -> copy(name))
                .bounds(leftX + 214, rowY, 50, ROW_H - 4)
                .build());

            addRenderableWidget(Button.builder(Component.literal("Rename"), b -> rename(name))
                .bounds(leftX + 268, rowY, 60, ROW_H - 4)
                .build());

            Button deleteBtn = addRenderableWidget(
                Button.builder(Component.literal("x"), b -> delete(name))
                    .bounds(leftX + 332, rowY, 18, ROW_H - 4)
                    .build());
            deleteBtn.active = !isActive;

            rowY += ROW_H;
        }
        if (profiles.isEmpty()) rowY += ROW_H;

        int formY = rowY + 16;
        nameField = new EditBox(font, leftX, formY, 200, 20, Component.literal("name"));
        nameField.setPlaceholder(Component.literal("new / copy / rename target name"));
        nameField.setMaxLength(48);
        addRenderableWidget(nameField);

        addRenderableWidget(Button.builder(Component.literal("New From Current"), b -> createNew())
            .bounds(leftX + 210, formY, 140, 20)
            .build());

        addRenderableWidget(Button.builder(Component.literal("New Default"), b -> createDefault())
            .bounds(leftX + 210, formY + 24, 140, 20)
            .build());

        addRenderableWidget(Button.builder(Component.literal("Done"), b -> close())
            .bounds(this.width / 2 - 50, formY + 56, 100, 20)
            .build());
    }

    private String targetName() {
        return nameField.getText().trim();
    }

    private void switchTo(String name) {
        String err = ConfigProfiles.switchTo(name);
        status = err != null ? err : "Switched to '" + name + "'.";
        this.rebuildWidgets();
    }

    private void copy(String source) {
        String dest = targetName();
        if (dest.isEmpty()) { status = "Type a name in the field first."; return; }
        status = ConfigProfiles.copy(source, dest)
            ? "Copied '" + source + "' -> '" + dest + "'."
            : "Copy failed — name empty, taken, or source missing.";
        this.rebuildWidgets();
    }

    private void rename(String oldName) {
        String newName = targetName();
        if (newName.isEmpty()) { status = "Type a name in the field first."; return; }
        status = ConfigProfiles.rename(oldName, newName)
            ? "Renamed '" + oldName + "' -> '" + newName + "'."
            : "Rename failed — name empty or taken.";
        this.rebuildWidgets();
    }

    private void delete(String name) {
        status = ConfigProfiles.delete(name)
            ? "Deleted '" + name + "'."
            : "Delete failed — can't delete the active profile.";
        this.rebuildWidgets();
    }

    private void createNew() {
        String name = targetName();
        if (name.isEmpty()) { status = "Type a name in the field first."; return; }
        status = ConfigProfiles.createFromCurrent(name)
            ? "Created '" + name + "' from current settings."
            : "Create failed — name already taken.";
        this.rebuildWidgets();
    }

    private void createDefault() {
        String name = targetName();
        if (name.isEmpty()) { status = "Type a name in the field first."; return; }
        status = ConfigProfiles.createDefault(name)
            ? "Created '" + name + "' with default settings."
            : "Create failed — name already taken.";
        this.rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        ctx.centeredText(font, title, this.width / 2, 15, 0xFFFFFFFF);

        int rowY = LIST_Y;
        int leftX = this.width / 2 - 170;
        String active = SBAdditionsConfig.INSTANCE.activeProfileName;
        if (profiles.isEmpty()) {
            ctx.centeredText(font,
                Component.literal("No profiles yet — type a name below and click New From Current."),
                this.width / 2, rowY, 0xFFAAAAAA);
        }
        for (String name : profiles) {
            boolean isActive = name.equalsIgnoreCase(active);
            int color = isActive ? 0xFF55FF55 : 0xFFFFFFFF;
            ctx.text(font, (isActive ? "> " : "  ") + name, leftX, rowY + 6, color, true);
            rowY += ROW_H;
        }

        if (!status.isEmpty()) {
            ctx.centeredText(font, Component.literal(status).withStyle(ChatFormatting.GRAY),
                this.width / 2, this.height - 20, 0xFFAAAAAA);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
