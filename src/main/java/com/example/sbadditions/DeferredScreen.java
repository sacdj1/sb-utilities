package com.example.sbadditions;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Opens a screen on the next client tick instead of right now. A client command runs while the
 * chat screen is still open and mid-way through handling Enter — chat closes itself right AFTER the
 * command returns, so a screen opened directly from a command shows for a single frame and is then
 * immediately replaced by chat's own close. Waiting one tick lets chat finish closing first.
 */
public final class DeferredScreen {

    private DeferredScreen() {}

    private static Screen pending;

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (pending == null) return;
            Screen s = pending;
            pending = null;
            mc.setScreenAndShow(s);
        });
    }

    public static void open(Screen screen) {
        pending = screen;
    }

    /** For callers that might run from a command OR from normal code: direct when no chat is up. */
    public static void openSafely(Screen screen) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen) open(screen);
        else mc.setScreenAndShow(screen);
    }
}
