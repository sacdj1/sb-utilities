package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.PingTracker;
import com.example.sbadditions.Commands;
import com.example.sbadditions.EspColor;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.Identifier;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.world.level.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Hypixel staff (and anti-cheat generally) sometimes test a suspected macro/killaura user by
 * forcibly snapping their camera/position — a legitimate player notices and reacts; a bot running
 * on autopilot keeps doing whatever it was doing, which is exactly the tell that gets people
 * banned. That snap arrives over the same packet as any ordinary teleport or respawn (see
 * TeleportGuardMixin — there's no separate "test" packet to distinguish), so this can't tell a
 * real staff check apart from a normal teleport command or a portal, and doesn't try to. Instead
 * it treats every server-forced reposition as "better safe than sorry": briefly force off whatever
 * automation is configured here and alert the player, so a check catches you looking normal
 * (not moving/aiming yet, since you likely haven't reacted in time) rather than mid-autopilot.
 */
public class TeleportGuard {

    private static int pauseTicksRemaining = 0;
    // Runtime-only — remembers each force-disabled feature's value from right before the pause,
    // same pattern as CaptureHideOverlay's Stream Mode force-disable (see Commands.get()).
    private static final Map<String, String> savedFeatureStates = new LinkedHashMap<>();

    // SkyBlock has plenty of items/abilities that legitimately move/reorient you server-side —
    // Ender Pearl, Aspect of the End, Wither Impact, Rift Prism, Spirit Leap, warp scrolls, etc.
    // Every one of those arrives over the exact same packet a real staff camera-test does, so
    // without filtering, using any of them would trigger this constantly during totally normal
    // play. Deliberately narrow: only right-clicking while holding an item matching
    // teleportGuardActionItemPatterns counts — an earlier version matched ANY right-click or
    // left-click/attack at all, which meant ordinary mining/attacking (constant during actual
    // gameplay, exactly when a real check is most likely) silently suppressed the guard almost
    // permanently. Regular mining/combat has nothing to do with teleporting and must never be able
    // to suppress this.
    // <p>
    // Hooked via UseItemCallback/UseBlockCallback (fires synchronously as part of the SAME
    // input-processing pass that sends the outgoing interact packet), NOT by polling the use key's
    // isPressed() state once per client tick — a tick-polled version raced against the reposition
    // packet on a low-latency connection: the server's response could arrive back and fire
    // onServerReposition() before that tick's own input poll had recorded the click that caused it,
    // so lastActionTick hadn't been updated yet and the suppression check saw a stale value. The
    // event-based hook is causally ordered correctly (click recorded -> packet sent -> any
    // response processed after) regardless of how fast the round trip is.
    private static int  tickCounter    = 0;
    private static int  lastActionTick = -100000;

    // Respawning after death ALSO reuses this same position/look packet — with no preceding
    // right-click/attack to suppress it via the check above. Set directly from TeleportGuardMixin's
    // onPlayerRespawn hook (fires on the actual ClientboundRespawnPacket, which vanilla always sends
    // BEFORE the follow-up position-sync packet for the same respawn), not inferred by polling
    // health once per tick — a tick-polled version raced against the reposition on a low-latency
    // connection: the position packet could arrive and fire onServerReposition() before that tick's
    // own health poll had noticed the respawn happened, so lastRespawnTick hadn't been updated yet.
    // Uses its own, more generous window (teleportGuardRespawnSuppressWindowTicks) rather than
    // sharing the tight action-suppression one — a void/instant death can trigger a FOLLOW-UP
    // position correction once the new world/chunks finish loading, landing noticeably later than
    // a simple click's round-trip, so the same tight window that works for clicks was too short
    // and let that second correction slip through as a false positive.
    private static int lastRespawnTick = -100000;

    // A SkyBlock death is frequently NOT a clean vanilla death at all — some death causes (fall
    // into void, certain dungeon/instance deaths) send you straight to a different world (hub, your
    // island) without ever driving vanilla health to 0 or sending a real ClientboundRespawnPacket on
    // this same connection, so neither of the two respawn signals above fires. That transition IS
    // still a same-connection level load though — the exact signal Server Swap detection elsewhere
    // in this mod already uses — so tracking it here too catches this class of death regardless of
    // whether Hypixel ever sends a "normal" respawn packet for it.
    private static boolean wasLoadingScreenLastTick = false;
    private static int lastLevelLoadTick = -100000;

    // Joining (or rejoining) ANY server — including Hypixel's own lobby<->game transitions, which
    // are full reconnects under the hood, not just a same-connection dimension change — sends its
    // own initial position sync too, with no preceding action to suppress it via the check above.
    // Reuses the action-suppression window (tickCounter - lastJoinTick), since "just connected" and
    // "just clicked something" are the same kind of "there's an ordinary explanation" signal.
    private static int lastJoinTick = -100000;

    // Teleport PADS (Crystal Hollows/Dwarven Mines fast travel, private island warp pads, ...) are
    // walked onto, not right-clicked — the held-item check above has nothing to catch there. Polled
    // once per tick (not event-hooked like the click case) since there's no discrete "activated a
    // pad" client event to hook. Tracks the tick of the most recent OFF-pad -> ON-pad TRANSITION,
    // deliberately not "was standing on a pad block this tick" — farming setups often have players
    // parked on/near pad-tagged blocks continuously for long stretches (not just passing through),
    // and re-arming on every tick you merely happen to still be standing there would make the guard
    // permanently blind for as long as you're parked there — exactly wrong, since staff checks
    // during idle farming ("doing nothing, only a slight camera nudge") are specifically what this
    // needs to still catch. Bounding it to "arrived recently" keeps genuine pad activations (which
    // are inherently momentary — you arrive, then get teleported away almost immediately) covered
    // without creating an indefinite blind spot.
    private static int lastPadTick = -100000;
    private static boolean wasOnPadLastTick = false;

    // Alt-tabbing away and back can desync the client's predicted position enough that the server
    // sends a correcting reposition packet — not a staff check. The correction is usually provoked
    // by the first real mouse movement after tabbing back in, so lastFocusRegainTick re-arms on
    // every tick the mouse moves within FOCUS_MOUSE_DETECT_TICKS of regaining focus (ported from SSBU).
    private static int lastFocusRegainTick = -100000;
    private static int focusRegainAnchorTick = -100000;
    private static boolean wasWindowFocused = true;
    private static double lastMouseX = -1, lastMouseY = -1;
    private static final int FOCUS_MOUSE_DETECT_TICKS = 40; // 2s

    // Set at the end of every successful suppression above, regardless of which specific reason
    // matched — lets a burst of RELATED follow-up repositions chain off whichever one fired first,
    // without needing every individual check (pad, action, ...) to separately race against it. This
    // is what actually covers "landed on a pad via AOTE, and the pad's own follow-up teleport fires
    // before onTick ever got a chance to notice you standing there": the AOTE teleport suppresses
    // via the action check and sets this, then the pad's near-immediate follow-up chains off THAT
    // recent suppression instead of needing its own separate pad-arrival signal. Crucially this only
    // ever gets set as a side effect of an ALREADY-justified suppression, so it can't itself become a
    // standalone loophole the way an unconditional "are you currently on a pad" check would.
    private static int lastSuppressedTick = -100000;

    // Nag-on-arrival tracking for teleportGuardWarnOnMiningIsland/FarmingIsland — transition-based
    // (fires once when you ARRIVE, not every tick you're merely standing there) same reasoning as
    // wasOnPadLastTick above.
    private static boolean wasOnMiningIsland  = false;
    private static boolean wasOnFarmingIsland = false;
    // The sidebar scoreboard text this transition is detected from isn't perfectly stable tick to
    // tick (coins/timers/other lines reflowing can transiently drop the area line for a tick), which
    // could otherwise flicker the OFF->ON transition and re-send the nag repeatedly in a short burst.
    // A cooldown on top of the transition check absorbs that without needing to fix the flicker
    // itself — you still get warned promptly on a genuine arrival, just not more than once a minute.
    private static int lastMiningWarnTick  = -100000;
    private static int lastFarmingWarnTick = -100000;
    private static final int AREA_WARNING_COOLDOWN_TICKS = 1200; // 60s

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(TeleportGuard::onTick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("sb-additions", "teleport_guard_hud"), TeleportGuard::onHudRender);
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            lastJoinTick = tickCounter;
            onJoin(client);
        });
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (world.isClientSide() && heldItemMatchesTeleportPattern(Minecraft.getInstance(), hand)) {
                lastActionTick = tickCounter;
            }
            return InteractionResult.PASS;
        });
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (world.isClientSide() && heldItemMatchesTeleportPattern(Minecraft.getInstance(), hand)) {
                lastActionTick = tickCounter;
            }
            return InteractionResult.PASS;
        });
        // Some teleports are triggered by a typed command (e.g. a warp) rather than right-clicking a
        // held item — nothing above catches that at all. Fires after the command is actually sent
        // (non-cancelable, observation-only, same as everything else here).
        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.COMMAND.register(command -> {
            if (commandMatchesTeleportPattern(command)) lastActionTick = tickCounter;
        });
        // Some teleports are triggered by right-clicking an NPC (e.g. a fast-travel NPC) rather
        // than a held item or a command — nothing above catches that either.
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (world.isClientSide() && entityMatchesTeleportPattern(entity)) {
                lastActionTick = tickCounter;
            }
            return InteractionResult.PASS;
        });
    }

    /** Nags once per connection if you're joining Hypixel specifically with the whole feature off
     *  — easy to forget it's disabled and only notice after an actual check goes unnoticed. Doesn't
     *  fire on other servers (e.g. this mod's own local test setups) where it isn't relevant. */
    private static void onJoin(Minecraft mc) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (cfg.teleportGuardEnabled) return;
        var serverInfo = mc.getCurrentServer();
        String address = serverInfo != null && serverInfo.ip != null ? serverInfo.ip.toLowerCase() : "";
        if (!address.contains("hypixel.net")) return;
        if (mc.player == null) return;
        mc.player.sendSystemMessage(Component.literal(
            "[SSBU] Teleport Guard is OFF — you won't be warned about camera/position checks. "
            + "Enable it in ModMenu (Teleport/Camera Test Guard) if you want protection.")
            .withStyle(ChatFormatting.GOLD));
    }

    /** Nags once per arrival if Teleport Guard is off and you've just entered a configured mining or
     *  farming island — reportedly the kind of long, repetitive gameplay where a macro/killaura
     *  check is most likely and most likely to matter. Transition-based (only fires on OFF->ON), not
     *  repeated every tick you're simply still standing there. */
    private static void tickAreaWarning(Minecraft mc, SBAdditionsConfig cfg) {
        String area = getSidebarText(mc);
        boolean onMining  = cfg.teleportGuardWarnOnMiningIsland  && matchesAnyAreaPattern(area, cfg.teleportGuardMiningIslandPatterns);
        boolean onFarming = cfg.teleportGuardWarnOnFarmingIsland && matchesAnyAreaPattern(area, cfg.teleportGuardFarmingIslandPatterns);

        // Covers both "globally off" and "on, but restricted away from this island" — either way
        // protection genuinely isn't active right now, which is what the nag is actually about.
        boolean guardLive = isGuardActiveForIsland(area, cfg);
        if (onMining && !wasOnMiningIsland && !guardLive
                && tickCounter - lastMiningWarnTick >= AREA_WARNING_COOLDOWN_TICKS) {
            mc.player.sendSystemMessage(Component.literal(
                "[SSBU] Teleport Guard is OFF — you're on a mining island and won't be warned about camera/position checks. "
                + "Enable it in ModMenu (Teleport/Camera Test Guard) if you want protection.")
                .withStyle(ChatFormatting.GOLD));
            lastMiningWarnTick = tickCounter;
        }
        if (onFarming && !wasOnFarmingIsland && !guardLive
                && tickCounter - lastFarmingWarnTick >= AREA_WARNING_COOLDOWN_TICKS) {
            mc.player.sendSystemMessage(Component.literal(
                "[SSBU] Teleport Guard is OFF — you're on a farming island and won't be warned about camera/position checks. "
                + "Enable it in ModMenu (Teleport/Camera Test Guard) if you want protection.")
                .withStyle(ChatFormatting.GOLD));
            lastFarmingWarnTick = tickCounter;
        }
        wasOnMiningIsland  = onMining;
        wasOnFarmingIsland = onFarming;
    }

    private static boolean matchesAnyAreaPattern(String area, java.util.List<String> patterns) {
        for (String pattern : patterns) {
            if (pattern == null || pattern.isBlank()) continue;
            if (area.contains(pattern.toLowerCase())) return true;
        }
        return false;
    }

    /** Every visible sidebar scoreboard line concatenated (lowercase, no colour codes) — same
     *  technique Tool Swap's area filter already uses (see ToolSwapper#getCurrentArea) for matching
     *  the current island/area name without needing an API call. */
    private static String getSidebarText(Minecraft mc) {
        if (mc.level == null) return "";
        var sb = mc.level.getScoreboard();
        var obj = sb.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
        if (obj == null) return "";
        StringBuilder result = new StringBuilder();
        for (var entry : sb.listPlayerScores(obj)) {
            if (entry.isHidden()) continue;
            String name = entry.owner();
            var team = sb.getPlayersTeam(name);
            String raw = team != null
                ? team.getPlayerPrefix().getString() + name + team.getPlayerSuffix().getString()
                : name;
            result.append(raw.replaceAll("§.", "").toLowerCase()).append(' ');
        }
        return result.toString();
    }

    /** Whether the guard is actually live right now: globally enabled, and — if restricted to
     *  certain islands — currently ON one of them. An empty {@code teleportGuardActiveIslandPatterns}
     *  fails OPEN (treated as "no restriction") so enabling the restriction toggle without populating
     *  the list first can't silently turn protection off everywhere. */
    private static boolean isGuardActiveForIsland(String sidebarText, SBAdditionsConfig cfg) {
        if (!cfg.teleportGuardEnabled) return false;
        if (!cfg.teleportGuardOnlyOnCertainIslands) return true;
        if (cfg.teleportGuardActiveIslandPatterns.isEmpty()) return true;
        return matchesAnyAreaPattern(sidebarText, cfg.teleportGuardActiveIslandPatterns);
    }

    /** Called from TeleportGuardMixin the instant the server sets our position/look. The mixin
     *  injects at the HEAD of the packet handler, which normally dispatches its own real work onto
     *  the main/render thread before doing anything — but our injection runs BEFORE that dispatch,
     *  so this can fire directly on the network (Netty) thread instead, especially with other mods'
     *  packet-pipeline mixins (ViaFabricPlus, skyblock-api, ...) in the mix. Running on the wrong
     *  thread here isn't just a style nit: this method sends chat/HUD title text and (once, for a
     *  never-before-seen glyph) that triggers a font-atlas texture upload, which is a raw OpenGL
     *  call — those hard-crash with "RenderSystem called from wrong thread" if not on the thread
     *  that owns the GL context, which took down an entire play session once already. Redirecting
     *  the WHOLE method (not just the risky parts) onto the main thread when needed also protects
     *  the plain-int suppression-state fields below from being written by two threads at once. */
    public static void onServerReposition() {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            mc.execute(TeleportGuard::onServerReposition);
            return;
        }
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (mc.player == null) return; // e.g. the very first spawn packet, nothing running yet to pause
        if (!isGuardActiveForIsland(getSidebarText(mc), cfg)) return;

        if (tickCounter - lastSuppressedTick <= pingAwareWindowTicks(cfg)) {
            // Continuation of a just-suppressed burst — e.g. a separate look-only correction Hypixel
            // sends a few ticks after a genuine teleport's position update to finalize the exact
            // camera angle, or a pad's own follow-up teleport firing moments after an AOTE teleport
            // landed you directly on it. Only ever reachable as a side effect of one of the concrete
            // reasons below having ALREADY fired, so this can't become its own standalone loophole.
            lastSuppressedTick = tickCounter;
            return;
        }
        if (cfg.teleportGuardSuppressAfterAction
                && tickCounter - lastActionTick <= pingAwareWindowTicks(cfg)) {
            lastActionTick = tickCounter;
            lastSuppressedTick = tickCounter;
            return; // very likely a self-triggered ability (ender pearl, Aspect of the End, ...), not a staff check
        }
        if (cfg.teleportGuardSuppressOnJoin
                && tickCounter - lastJoinTick <= pingAwareWindowTicks(cfg)) {
            lastJoinTick = tickCounter;
            lastSuppressedTick = tickCounter;
            return; // just (re)connected — including Hypixel lobby<->game transitions — not a staff check
        }
        if (tickCounter - lastRespawnTick <= cfg.teleportGuardRespawnSuppressWindowTicks) {
            lastRespawnTick = tickCounter;
            lastSuppressedTick = tickCounter;
            return; // just respawned — not a staff check
        }
        if (tickCounter - lastLevelLoadTick <= cfg.teleportGuardRespawnSuppressWindowTicks) {
            lastLevelLoadTick = tickCounter;
            lastSuppressedTick = tickCounter;
            return; // just finished loading a new world (hub/island) — likely a death that skipped
                    // the normal respawn packet entirely, not a staff check
        }
        if ((cfg.teleportGuardSuppressOnPad || cfg.teleportGuardSuppressOnBedrock)
                && tickCounter - lastPadTick <= pingAwareWindowTicks(cfg)) {
            lastSuppressedTick = tickCounter;
            return; // recently stepped onto a teleport pad (or bedrock, if enabled) — not a staff check
        }
        if (tickCounter - lastFocusRegainTick <= cfg.teleportGuardFocusSuppressWindowTicks) {
            lastSuppressedTick = tickCounter;
            return; // just alt-tabbed back in — likely a movement-desync correction, not a staff check
        }

        boolean alreadyPaused = pauseTicksRemaining > 0;
        pauseTicksRemaining = Math.max(1, cfg.teleportGuardPauseTicks);

        if (!alreadyPaused) {
            applyForceDisable(cfg);
            if (cfg.teleportGuardSound) {
                // A local-only (never broadcast) alert. Not gated by Stream Mode: it's audio, not
                // a visual tell, so it can't leak into a window/video capture. See AlertSound.java
                // for the volume-override/custom-file mechanics shared with other alert sounds.
                AlertSound.play(cfg.teleportGuardSoundOverrideVolume, cfg.teleportGuardSoundVolumePercent,
                    cfg.teleportGuardSoundFile, SoundEvents.BELL_BLOCK, "Teleport Guard");
            }
            if (cfg.teleportGuardAlert) {
                mc.gui.hud.setTitle(Component.literal("⚠ UR BEING MACRO CHECKED ⚠").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
                mc.gui.hud.setSubtitle(Component.literal("Act natural").withStyle(ChatFormatting.YELLOW));
                mc.player.sendSystemMessage(Component.literal(
                    "[SSBU] Your position/camera was just changed by the server — possible staff/macro check.")
                    .withStyle(ChatFormatting.YELLOW));
            }
        }
    }

    private static void onHudRender(net.minecraft.client.gui.GuiGraphicsExtractor ctx, net.minecraft.client.DeltaTracker tickCounter) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        boolean preview = pauseTicksRemaining <= 0 && HudDrag.editing(); // HUD Edit Mode: show so it can be moved
        if (pauseTicksRemaining <= 0 && !preview) return;
        if (!cfg.teleportGuardAlert) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null) return;

        double secs = preview ? 2.5 : pauseTicksRemaining / 20.0;
        String msg = String.format("UR BEING MACRO CHECKED — %.1fs", secs);
        int w = mc.font.width(msg);
        int x = cfg.teleportGuardHudX >= 0 ? cfg.teleportGuardHudX + 6 : mc.getWindow().getGuiScaledWidth() / 2 - w / 2;
        int y = cfg.teleportGuardHudY >= 0 ? cfg.teleportGuardHudY + 3 : 20;
        int[] moved = HudDrag.handle(ctx, "teleport_guard", x - 6, y - 3, w + 12, 14);
        if (moved != null) { cfg.teleportGuardHudX = moved[0]; cfg.teleportGuardHudY = moved[1]; x = moved[0] + 6; y = moved[1] + 3; }
        ctx.fill(x - 6, y - 3, x + w + 6, y + 11, 0xA0770000);
        ctx.text(mc.font, msg, x, y, 0xFFFF5555, true);
    }

    /** Called from TeleportGuardMixin's onPlayerRespawn hook, the instant the actual respawn packet
     *  arrives — see the field comment on lastRespawnTick for why this can't be tick-polled instead. */
    public static void onRespawnPacket() {
        lastRespawnTick = tickCounter;
    }

    private static void onTick(Minecraft mc) {
        tickCounter++;

        boolean loadingScreenNow = mc.gui.screen() instanceof net.minecraft.client.gui.screens.LevelLoadingScreen;
        if (wasLoadingScreenLastTick && !loadingScreenNow) lastLevelLoadTick = tickCounter;
        wasLoadingScreenLastTick = loadingScreenNow;

        boolean windowFocusedNow = mc.isWindowActive();
        if (windowFocusedNow && !wasWindowFocused) {
            lastFocusRegainTick = tickCounter;
            focusRegainAnchorTick = tickCounter;
            lastMouseX = mc.mouseHandler.xpos();
            lastMouseY = mc.mouseHandler.ypos();
        }
        wasWindowFocused = windowFocusedNow;
        if (windowFocusedNow && tickCounter - focusRegainAnchorTick <= FOCUS_MOUSE_DETECT_TICKS) {
            double mx = mc.mouseHandler.xpos(), my = mc.mouseHandler.ypos();
            if (mx != lastMouseX || my != lastMouseY) lastFocusRegainTick = tickCounter;
            lastMouseX = mx;
            lastMouseY = my;
        }

        SBAdditionsConfig padCfg = SBAdditionsConfig.INSTANCE;
        if (mc.player != null && mc.level != null
                && (padCfg.teleportGuardSuppressOnPad || padCfg.teleportGuardSuppressOnBedrock)) {
            boolean onPadNow = standingOnPadBlock(mc);
            if (onPadNow && !wasOnPadLastTick) lastPadTick = tickCounter;
            wasOnPadLastTick = onPadNow;
        }

        if (mc.player != null && mc.level != null
                && (padCfg.teleportGuardWarnOnMiningIsland || padCfg.teleportGuardWarnOnFarmingIsland)) {
            tickAreaWarning(mc, padCfg);
        }

        if (pauseTicksRemaining <= 0) return;
        pauseTicksRemaining--;
        if (pauseTicksRemaining == 0) restoreForceDisable();
    }

    /** Whether the block at or just below the player's feet matches one of
     *  {@code teleportGuardPadBlockPatterns}, or is bedrock when {@code teleportGuardSuppressOnBedrock}
     *  is on — checks both feet-level and one below since a "pad" could be a thin block (carpet/slab)
     *  at foot level or the solid block underneath it, and this doesn't need to be precise, just
     *  generous enough to catch it. Bedrock is a separate, off-by-default toggle rather than folded
     *  into the pattern list: some farming setups have players parked on a bedrock floor/platform for
     *  the whole session, and bedrock is common enough elsewhere (world borders, spawn platforms,
     *  obsidian generators) that blanket-matching it isn't something everyone would want on. */
    private static boolean standingOnPadBlock(Minecraft mc) {
        BlockPos feet = mc.player.blockPosition();
        return matchesPadPattern(mc, feet) || matchesPadPattern(mc, feet.below());
    }

    private static boolean matchesPadPattern(Minecraft mc, BlockPos pos) {
        Block blk = mc.level.getBlockState(pos).getBlock();
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (cfg.teleportGuardSuppressOnBedrock && blk == net.minecraft.world.level.block.Blocks.BEDROCK) return true;
        if (!cfg.teleportGuardSuppressOnPad) return false;
        String blockId   = BuiltInRegistries.BLOCK.getKey(blk).toString();
        String blockName = blk.getName().getString().toLowerCase();
        for (String pattern : cfg.teleportGuardPadBlockPatterns) {
            if (pattern == null || pattern.isBlank()) continue;
            if (SBAdditionsConfig.matchesBlock(blockId, blockName, pattern)) return true;
        }
        return false;
    }

    /** Extra ticks allowed beyond the configured baseline suppression window, scaled to current
     *  ping. The round trip for a click's (or a pad step's) packet to reach the server and the
     *  resulting teleport's position packet to come back isn't a fixed number of ticks — it's
     *  bounded by connection latency, which varies moment to moment (server hiccups, wifi jitter,
     *  and — since a lagging server also delays its own pong reply — genuine server-side TPS drops
     *  too, so this already accounts for server lag, not just network latency). A flat window
     *  either stays tight and misses slower round trips (occasional false triggers on real ability
     *  use — "a little inconsistent with my AOTE presses") or gets raised across the board, which
     *  also loosens the check against genuine staff repositions. Scaling with measured ping (same
     *  technique already used for Mining Stall Detection's ping buffer) fixes the flaky case
     *  without touching the tuned baseline, and only widens the window as far as the player's
     *  actual connection genuinely needs. */
    private static int pingAwareWindowTicks(SBAdditionsConfig cfg) {
        int ping = PingTracker.get();
        if (ping <= 0) return cfg.teleportGuardSuppressWindowTicks;
        int pingTicks = (ping + 49) / 50; // round up ms -> ticks
        return cfg.teleportGuardSuppressWindowTicks + pingTicks;
    }

    /** Whether the item in whichever hand actually triggered this interaction matches one of
     *  {@code teleportGuardActionItemPatterns} (case-insensitive substring, underscores = spaces —
     *  same convention as every other name-pattern list in this mod). Checking the hand the callback
     *  reports — not always the main hand — matters because some players keep a teleport item in the
     *  off-hand; checking only getMainHandStack() would silently miss every off-hand click, leaving
     *  lastActionTick stale and the guard false-triggering on a legitimate off-hand AOTE/pearl use. */
    private static boolean heldItemMatchesTeleportPattern(Minecraft mc, net.minecraft.world.InteractionHand hand) {
        var stack = hand == net.minecraft.world.InteractionHand.OFF_HAND
            ? mc.player.getOffhandItem() : mc.player.getMainHandItem();
        if (stack.isEmpty()) return false;
        String name = stack.getHoverName().getString().toLowerCase();
        for (String pattern : SBAdditionsConfig.INSTANCE.teleportGuardActionItemPatterns) {
            if (pattern == null || pattern.isBlank()) continue;
            if (name.contains(pattern.toLowerCase().replace('_', ' '))) return true;
        }
        return false;
    }

    /** Whether a typed command (without its leading slash, e.g. {@code "warp home"}) matches one of
     *  {@code teleportGuardActionCommandPatterns} — same case-insensitive substring convention as
     *  every other pattern list here. Covers teleports triggered by a command instead of right-
     *  clicking a held item (island warp commands, etc.), which the action-item check has nothing
     *  to catch. */
    private static boolean commandMatchesTeleportPattern(String command) {
        if (command == null || command.isBlank()) return false;
        String lower = command.toLowerCase();
        for (String pattern : SBAdditionsConfig.INSTANCE.teleportGuardActionCommandPatterns) {
            if (pattern == null || pattern.isBlank()) continue;
            if (lower.contains(pattern.toLowerCase())) return true;
        }
        return false;
    }

    /** Whether an interacted entity (type name or display name, e.g. an NPC's custom name) matches
     *  one of {@code teleportGuardActionNpcPatterns} — same case-insensitive substring convention as
     *  every other pattern list here. Covers teleports triggered by right-clicking an NPC (a fast-
     *  travel NPC, etc.) instead of a held item or a command. Empty by default — there's no generic
     *  "teleport NPC" name every server/area shares, so this only does anything once a specific NPC
     *  is added. */
    private static boolean entityMatchesTeleportPattern(net.minecraft.world.entity.Entity entity) {
        String typeName = entity.getType().getDescription().getString().toLowerCase();
        String dispName = entity.getDisplayName() != null
            ? entity.getDisplayName().getString().replaceAll("§.", "").toLowerCase() : "";
        for (String pattern : SBAdditionsConfig.INSTANCE.teleportGuardActionNpcPatterns) {
            if (pattern == null || pattern.isBlank()) continue;
            String norm = pattern.toLowerCase().replace('_', ' ');
            if (typeName.contains(norm) || dispName.contains(norm)) return true;
        }
        return false;
    }

    private static void applyForceDisable(SBAdditionsConfig cfg) {
        savedFeatureStates.clear();
        boolean changed = false;
        for (String key : cfg.teleportGuardForceDisableKeys) {
            Commands.CE ce = Commands.get(key);
            if (ce == null) continue;
            savedFeatureStates.put(key, ce.getter().get());
            ce.setter().apply("false");
            changed = true;
        }
        if (changed) SBAdditionsConfig.save();
    }

    private static void restoreForceDisable() {
        boolean changed = false;
        for (var entry : savedFeatureStates.entrySet()) {
            Commands.CE ce = Commands.get(entry.getKey());
            if (ce != null) { ce.setter().apply(entry.getValue()); changed = true; }
        }
        savedFeatureStates.clear();
        if (changed) SBAdditionsConfig.save();
        Minecraft mc = Minecraft.getInstance();
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        if (cfg.teleportGuardAlert && mc.player != null) {
            String msg = "[SSBU] All clear.";
            mc.player.sendOverlayMessage(Component.literal(msg).withStyle(ChatFormatting.GRAY));
        }
    }
}
