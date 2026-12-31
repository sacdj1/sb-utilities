package com.example.sbadditions;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class SBAdditionsConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("sb-additions.json");

    public static SBAdditionsConfig INSTANCE = new SBAdditionsConfig();

    // Config Profiles — which named profile (see ConfigProfiles.java) the settings below currently
    // belong to. Purely bookkeeping (which file to save back to on switch/rename) — doesn't affect
    // any feature's behavior on its own.
    public String activeProfileName = "Default";

    // How long StatusToast's brief on-screen banner stays up (Mob Hitbox's "N entities matched"
    // warning, Deploy Helper's redeploy alert, Menu Throttle Detection, Mining Stall Detection, ...
    // every feature that uses StatusToast.show shares this one duration).
    public double statusToastSeconds = 3.0;

    // Lets the mouse wheel scroll a hovered item's tooltip when it has more lines than fit on
    // screen at once, instead of the tooltip just getting cut off / running off-screen. Off by
    // default since it changes what scrolling does while hovering an item.
    public boolean scrollableTooltipsEnabled = true;
    // Default mode slides the whole tooltip block up so lines that ran off the bottom of the
    // screen come into view — nothing is ever hidden, you're just panning. Turning this on
    // switches to the old mode instead: scrolling drops lines off the top one at a time.
    public boolean scrollableTooltipsRemoveLines = false;

    // Gates /ssbu debug's subcommands — off by default so they don't clutter tab-complete/usage for
    // normal play. Toggle with /ssbu devmode.
    public boolean devModeEnabled = false;

    // Vanilla positions the crosshair via integer math ((screenWidth - 15) / 2), truncating away
    // the fractional half-pixel that would put it at the screen's true mathematical center — small
    // but visible, and shifts with window size/GUI scale parity. Redirects vanilla's own crosshair
    // draw to a float-precision equivalent instead — see CrosshairCenterMixin.
    public boolean centerCrosshairEnabled = false;

    // Attackable Indicator — small triangle drawn just below the crosshair whenever whatever's
    // under it right now is a live, attackable entity (same one vanilla itself would swing at).
    // Purely visual, never touches your aim or attack.
    public boolean attackableIndicatorEnabled  = true;
    // [Debug] Off by default so this can't be used to detect fully invisible mobs/players that
    // shouldn't be detectable at all (charged creepers are always shown regardless — vanilla
    // already reveals their glow outline while invisible).
    public boolean attackableIndicatorShowInvisible = false;
    public boolean attackableIndicatorUseText  = true;
    // Positions using the same sub-pixel-precise true center CrosshairCenterMixin uses, instead of
    // the window's already-rounded getScaledWidth()/2 — keeps this lined up with the crosshair
    // even at window sizes/GUI scales where plain integer centering is a pixel off.
    public boolean attackableIndicatorMatchCrosshair = false;
    public String  attackableIndicatorText     = "🞖";
    public float   attackableIndicatorTextScale = 1.0f;
    public int     attackableIndicatorSize     = 6;
    public int     attackableIndicatorOffsetY  = 12;
    public int     attackableIndicatorColorR   = 255;
    public int     attackableIndicatorColorG   = 60;
    public int     attackableIndicatorColorB   = 60;
    public int     attackableIndicatorAlpha    = 255;

    // SkyBlock's combat is a custom RPG system, but the client still runs vanilla's own attack-
    // strength timing locally and plays entity.player.attack.weak whenever IT thinks your swing
    // wasn't fully charged — nothing to do with SkyBlock's real damage. Fast-clicking makes it
    // fire constantly, so muting it independently of the normal sound sliders is just noise
    // reduction — see WeakHitSoundMixin.java.
    public boolean muteWeakHitSound = false;

    // Wind HUD
    public boolean windEnabled            = false;
    public boolean windHudEnabled         = true;
    // The small "you're already aligned" marker — same option set as Attackable Indicator: a plain
    // square by default, optionally a text label, and an option to position it using the same
    // sub-pixel-precise true screen center CrosshairCenterMixin uses.
    public boolean windDotUseText        = false;
    public String  windDotText           = "🞖";
    public float   windDotTextScale      = 1.0f;
    public int     windDotSize           = 4;
    public boolean windDotMatchCrosshair = false;
    public boolean windAutoAim            = false;
    public double  windAutoSpeed          = 1.5;
    public boolean windInvert             = false;
    public boolean windOnlyCrouching      = false;
    public boolean windOnlyBreaking       = false;
    public boolean windArrowAutoAim       = false;
    public double  windArrowAutoSpeed     = 1.5;
    public boolean windArrowOnlyCrouching = false;
    public boolean windArrowOnlyBreaking  = false;

    // TPS / Ping HUD
    public boolean hudTpsEnabled   = true;
    public boolean hudClockEnabled    = false;
    public boolean hudClock12Hour     = false;
    public boolean hudFpsEnabled   = false;
    // Draggable HUD elements (Deploy Helper, Material Goals, TPS/Clock/FPS) only respond to mouse
    // drags while this is on — off by default so a normal left-click during gameplay can never
    // accidentally start dragging a HUD. Toggle with the keybind or the ModMenu entry.
    public boolean hudEditMode     = false;
    public int     hudAlpha        = 255;
    public int     hudPingIntervalTicks = 40; // how often (in ticks) to re-measure ping; 20 ticks = 1 second
    public int     hudTpsX         = 5;
    public int     hudTpsY         = 5;
    public boolean hudBorderEnabled = true;
    public int     hudBorderColor  = 0xFFFFFF;
    public int     hudColorGood    = 0x55FF55;
    public int     hudColorWarn    = 0xFFFF55;
    public int     hudColorBad     = 0xFF5555;

    // Held Item HUD — draws the currently-held item near the crosshair with the same white
    // top-down cooldown wipe vanilla draws over hotbar slots (SkyBlock items like the Artisanal/
    // Runaan's Bow use this same vanilla ItemCooldowns for their ability cooldown), so it's
    // readable without glancing down at the hotbar. -1/-1 = not yet positioned; resolves to a
    // sensible spot just below the crosshair the first time it renders, then persists like any
    // other draggable HUD.
    public boolean heldItemHudEnabled = false;
    public int     heldItemHudX       = -1;
    public int     heldItemHudY       = -1;
    public float   heldItemHudScale   = 2.0f;

    // Cooldown Timers HUD — separate draggable widget listing EVERY item currently on a vanilla
    // cooldown (not just the held one) with its remaining time, e.g. "Runaan's Bow: 2.3s". Reads
    // ItemCooldowns's internal entries directly (via reflection — it has no public
    // enumeration API) rather than needing a user-maintained watch list, so it picks up whatever's
    // actually on cooldown automatically.
    public boolean cooldownTimersHudEnabled = false;
    public int     cooldownTimersHudX       = -1;
    public int     cooldownTimersHudY       = -1;
    public float   cooldownTimersHudScale   = 1.0f;

    // Cooldown Icons HUD — same wipe-overlay idea as Held Item HUD, but as a draggable row of
    // icons for EVERY item currently on cooldown across the whole hotbar (and optionally the rest
    // of the inventory too), not just whatever's currently held.
    public boolean cooldownIconsHudEnabled           = false;
    public boolean cooldownIconsHudIncludeInventory  = false;
    public boolean cooldownIconsHudShowTime          = true;
    public int     cooldownIconsHudX                 = -1;
    public int     cooldownIconsHudY                 = -1;
    public float   cooldownIconsHudScale              = 1.5f;
    public int     hudColorUnknown = 0xAAAAAA;

    // Tool Swapper
    public boolean toolSwapEnabled         = false;
    public boolean toolSwapWildcard        = true;
    public boolean toolSwapOnlyBreaking    = false;
    public boolean toolSwapOnlyCrouching   = false;
    public boolean toolSwapSearchInventory = false;
    public boolean toolSwapPreventOnWeapon = false;
    public boolean toolSwapPauseMining    = false;
    public List<String> toolSwapRules        = new ArrayList<>();
    public List<String> toolSwapWeaponRules       = new ArrayList<>(); // "entityPat weaponPat"
    public boolean toolSwapWeaponEnabled       = true;  // master toggle for weapon swap
    public boolean toolSwapWeaponOnlyBreaking  = false;
    public boolean toolSwapWeaponOnlyCrouching = false;
    public boolean weaponSwapAttackOnSwap   = false;

    // Tool Swap — Pickobulus override: only affects Tool Swap Rules whose tool token exactly
    // matches toolSwapPickobulusPattern below (e.g. "gemstone pickobulus") — for those rules
    // only, while a Pickobulus is off cooldown in the hotbar, it looks out to Pickobulus Range
    // instead of normal reach and ignores Only When Breaking/Crouching. It does NOT make
    // Pickobulus get equipped for other rules — you need a dedicated rule targeting it.
    public boolean toolSwapPickobulusOverride = false;
    public String  toolSwapPickobulusPattern  = "pickobulus";
    public double  toolSwapPickobulusRange    = 18.0;

    // Tool Swap — Mining Stall Detection: while attack is continuously held on the same block,
    // if vanilla's local break-stage (0-9) stops advancing for miningStallTicks, briefly abort
    // mining for miningStallPauseTicks. Releasing attack or switching targets resets tracking.
    public boolean miningStallDetectionEnabled = false;
    public int     miningStallTicks            = 40; // ~2s of no stage change before triggering
    public int     miningStallPauseTicks       = 10; // ~0.5s suppression after triggering
    public boolean miningStallSound            = true;
    public int     miningStallSoundVolumePercent = 60; // 0-200, 100 = normal
    // See modules/AlertSound.java: ON bypasses Minecraft's own volume sliders entirely (only the
    // OS's output volume applies), and lets miningStallSoundFile point at a custom sound.
    public boolean miningStallSoundOverrideVolume = false;
    public String  miningStallSoundFile           = "";
    public boolean miningStallCounter          = false;
    // Per-block overrides: "blockPattern ticks" — some blocks legitimately take longer between
    // break-stage increments (harder blocks, deliberately-slower tools) than the global default
    // allows for. First matching pattern wins; falls back to miningStallTicks if none match.
    public List<String> miningStallBlockOverrides = new ArrayList<>();
    // Blocks stall detection never watches at all, regardless of threshold — for blocks that are
    // never really "mined" for progress but can still get held-left-click aimed at them for a long
    // time as part of normal, intentional gameplay (e.g. torches during the Crystal Hollows
    // Puzzler's memory puzzle, which has you holding attack on the same torch while lining up the
    // sequence) — from the detector's perspective that's indistinguishable from a genuine stuck
    // stall, so it fired incorrectly. Defaults to torch since that's the confirmed case; add more if
    // another intentionally-unbreakable/slow interaction block trips this.
    public List<String> miningStallIgnoreBlocks = new ArrayList<>(Arrays.asList(
        "torch"
    ));
    public boolean miningStallHudEnabled = false;
    public int     miningStallHudX       = 5;
    public int     miningStallHudY       = 220;

    // Menu Throttle Detection — Hypixel rate-limits opening/clicking menus too fast ("This menu
    // has been throttled! Please slow down"), a SERVER-side limit a client mod can't truly
    // bypass — this only detects the chat message and reacts (alert + optional auto-close)
    // instead of leaving you staring at a frozen, unresponsive menu.
    public boolean menuThrottleDetectionEnabled = false;
    public boolean menuThrottleAutoClose        = false;
    public boolean menuThrottleSound            = true;
    public int     menuThrottleSoundVolumePercent = 60; // 0-200, 100 = normal
    public boolean menuThrottleSoundOverrideVolume = false;
    public String  menuThrottleSoundFile           = "";
    public double  menuThrottleCooldownSec      = 5.0; // approximate — not publicly documented by Hypixel

    // Teleport/Camera Test Guard — the server forcibly repositioning/reorienting you (an ordinary
    // teleport/respawn, OR the same packet a staff "camera test" snap on a suspected macro/
    // killaura user uses — there's no separate packet to tell them apart) briefly force-disables
    // the automation features listed below and alerts you, so a manual check catches you looking
    // normal rather than mid-autopilot. See modules/TeleportGuard.java / mixin/TeleportGuardMixin.java.
    public boolean teleportGuardEnabled = false;
    public int     teleportGuardPauseTicks = 100; // ~5s
    public boolean teleportGuardAlert = true;
    public boolean teleportGuardSound = true;
    public int     teleportGuardSoundVolumePercent = 100; // 0-200, 100 = normal
    // ON by default (unlike Mining Stall/Menu Throttle's equivalent, which default off) — this
    // alert is specifically meant to be as attention-grabbing as possible, so it bypasses
    // Minecraft's own volume sliders (only the OS's output volume applies) out of the box.
    public boolean teleportGuardSoundOverrideVolume = true;
    // Defaults to a real Minecraft sound id (routed through the override path — see AlertSound's
    // vanilla-sound resolution) instead of leaving this blank, which fell through to the
    // synthesized beep. Bell fits the "you're being watched, act natural" urgency this alert wants.
    public String  teleportGuardSoundFile           = "block.bell.use";
    // SkyBlock abilities (Ender Pearl, Aspect of the End, Wither Impact, warp scrolls, ...) all
    // reposition you over the same packet a real staff check would — suppress triggering if the
    // player recently right-clicked while holding an item matching teleportGuardActionItemPatterns,
    // since a genuine staff check happens with no preceding input from you at all. Deliberately
    // scoped to a specific held item, not "any right-click/attack at all" — ordinary mining/combat
    // has nothing to do with teleporting and must never be able to suppress a real check.
    public boolean teleportGuardSuppressAfterAction  = true;
    public List<String> teleportGuardActionItemPatterns = new ArrayList<>(Arrays.asList(
        "ender pearl", "aspect of the end", "wither impact", "spirit leap", "rift prism",
        "warp scroll", "personal teleporter", "portable ender chest", "grappling hook"
    ));
    // Same idea as teleportGuardActionItemPatterns, but for teleports triggered by a typed COMMAND
    // (e.g. an island's own /warp) instead of right-clicking a held item — the action-item check has
    // nothing to catch there at all, so using a warp command false-triggered the guard.
    public List<String> teleportGuardActionCommandPatterns = new ArrayList<>(Arrays.asList(
        "warp"
    ));
    // Same idea again, but for teleports triggered by right-clicking an NPC (e.g. a fast-travel
    // NPC) instead of a held item or a command. Empty by default — there's no generic "teleport
    // NPC" name every server/area shares, so add the specific NPC's name once you hit a false
    // positive from it.
    public List<String> teleportGuardActionNpcPatterns = new ArrayList<>();
    // 4 ticks (~0.2s) confirmed by live testing (SSBUX) as the lowest value that still reliably
    // suppresses real self-triggered actions/pads (event-based click detection means this no longer
    // needs generous slack for timing-race reasons — it's just covering the packet round-trip). Does
    // NOT apply to respawn — see teleportGuardRespawnSuppressWindowTicks below, which needs more slack.
    public int     teleportGuardSuppressWindowTicks  = 4;
    // Respawn gets its own, more generous window — a void/instant death can trigger a follow-up
    // position correction once the new world/chunks finish loading, arriving noticeably later than
    // the tight action-suppression window above allows for, which was confirmed live (SSBUX) to let
    // that second correction slip through as a false positive. Now armed from the moment health hits
    // 0 (TeleportGuardMixin's onHealthUpdate hook), not just an actual respawn packet — SkyBlock's
    // custom combat system means the death moment itself is the only guaranteed-reliable signal, and
    // the window has to span the WHOLE death screen -> respawn -> world-load sequence from there,
    // not just the last leg of it, hence the generous default.
    public int     teleportGuardRespawnSuppressWindowTicks = 200; // ~10s
    // Alt-tab regaining focus gets its own, more generous window too — confirmed live to still
    // false-trigger at the tight 4-tick action window: the actual desync-correction packet isn't
    // necessarily sent the INSTANT focus returns, it's typically provoked by the first mouse
    // movement/look update after tabbing back in, which can land anywhere from instantly to a couple
    // seconds later depending on how quickly the player actually moves the mouse again. A 0.2s window
    // barely covers "focus regained," let alone "focus regained, then moved the mouse a moment later."
    public int     teleportGuardFocusSuppressWindowTicks = 100; // ~5s
    // Teleport pads (Crystal Hollows/Dwarven Mines fast travel, private island warp pads, ...) are
    // walked onto, not right-clicked, so the held-item action check has nothing to catch there —
    // suppresses if you were standing on a block matching teleportGuardPadBlockPatterns just before
    // the reposition. Defaults to end_portal_frame — Hypixel commonly builds pads from that block,
    // just reskinned via their own texture pack. Add more if a specific pad uses something else
    // (F3 + look at the block to find its id).
    public boolean teleportGuardSuppressOnPad        = true;
    public List<String> teleportGuardPadBlockPatterns = new ArrayList<>(Arrays.asList(
        "end_portal_frame"
    ));
    // Off by default and kept separate from teleportGuardPadBlockPatterns: some farming setups have
    // players parked on a bedrock floor/platform for the whole session (not just passing through),
    // and bedrock is common enough elsewhere (world borders, spawn platforms, obsidian generators)
    // that blanket-matching it isn't something everyone would want on. Uses the same arrival-based
    // (not "currently standing there") suppression as pad blocks, so idling on bedrock doesn't create
    // a permanent blind spot against a real check.
    public boolean teleportGuardSuppressOnBedrock    = false;
    public List<String> teleportGuardForceDisableKeys = new ArrayList<>(Arrays.asList(
        "toolswap.enabled", "toolswap.weapon_enabled"
    ));
    // Nags once per arrival (same idea as the join-nag, but scoped to specific island types instead
    // of "just connected to Hypixel at all") if Teleport Guard isn't live — easy to forget it's
    // disabled and only notice after an actual check goes unnoticed, and macro/killaura checks are
    // reportedly most common during exactly this kind of long, repetitive automation-prone
    // gameplay. Matched against the sidebar scoreboard text, same technique Tool Swap's area filter
    // already uses. Two independent toggles/pattern lists since mining and farming are different
    // enough activities a player might only care about being warned for one of them.
    public boolean teleportGuardWarnOnMiningIsland   = true;
    public List<String> teleportGuardMiningIslandPatterns = new ArrayList<>(Arrays.asList(
        "gold mine", "deep caverns", "dwarven mines", "crystal hollows", "mining islands", "glacite"
    ));
    public boolean teleportGuardWarnOnFarmingIsland  = true;
    public List<String> teleportGuardFarmingIslandPatterns = new ArrayList<>(Arrays.asList(
        "the garden"
    ));
    // Off by default (guard stays active everywhere, matching prior behavior). When ON, the whole
    // guard — suppression tracking, alerts, force-disable, everything — is only actually live while
    // the sidebar text matches one of teleportGuardActiveIslandPatterns; anywhere else it behaves as
    // if teleportGuardEnabled were false. An EMPTY pattern list is treated as "no restriction" (fails
    // open to always-active) rather than "matches nothing", so turning this on without populating the
    // list first can't silently disable protection everywhere.
    public boolean teleportGuardOnlyOnCertainIslands = false;
    public List<String> teleportGuardActiveIslandPatterns = new ArrayList<>();

    // Block Groups: name, default weight, pattern1|pattern2|... — user-editable via
    // ModMenu/commands, see modules/BlockGroups.java. Single source of truth every feature's
    // block matching resolves aliases through, instead of each feature hardcoding its own copy.
    public List<String> blockGroups = new ArrayList<>(Arrays.asList(
        "mithril 0 mithril|gray_wool|cyan_terracotta|light_blue_wool",
        "mithril_all 0 mithril|gray_wool|cyan_terracotta|light_blue_wool",
        "titanium 0 polished_diorite"
    ));

    /**
     * Matches a block against a pattern using registry ID, display name (translated name),
     * alias expansion (via {@code modules.BlockGroups}), and | OR operator.
     * Use this for all block matching that may involve Hypixel-renamed blocks.
     */
    public static boolean matchesBlock(String actualId, String blockDisplayName, String pattern) {
        return matchesBlock(actualId, blockDisplayName, pattern, false);
    }

    /** @param exact  false (default): pattern may match anywhere inside the display name, and the
     *  registry id may match as a "_pattern" suffix — e.g. "blue_stained_glass" also matches "Blue
     *  Stained Glass Pane"/minecraft:blue_stained_glass_pane. true: display name and registry id
     *  must match the FULL pattern exactly, no partial/suffix matching. */
    public static boolean matchesBlock(String actualId, String blockDisplayName, String pattern, boolean exact) {
        String resolved = com.example.sbadditions.modules.BlockGroups.resolve(pattern);
        if (resolved.contains("|")) {
            for (String sub : resolved.split("\\|")) {
                // An empty segment (a leading/trailing "|", or "||" from a typo) must NOT reach
                // matchesBlockSingle — every string contains "", so it would silently match every
                // block in the game, turning one bad entry into "nothing can ever be broken" instead
                // of a clean no-op. Skipping blank segments here is what makes that impossible.
                String trimmed = sub.trim();
                if (trimmed.isEmpty()) continue;
                if (matchesBlockSingle(actualId, blockDisplayName, trimmed, exact)) return true;
            }
            return false;
        }
        if (resolved.isBlank()) return false;
        return matchesBlockSingle(actualId, blockDisplayName, resolved, exact);
    }

    private static boolean matchesBlockSingle(String actualId, String blockDisplayName, String pattern, boolean exact) {
        String lowerPat  = pattern.toLowerCase();
        String lowerName = lowerPat.replace('_', ' ');
        if (exact ? blockDisplayName.equals(lowerName) : blockDisplayName.contains(lowerName)) return true;
        String fullPat = lowerPat.contains(":") ? lowerPat : "minecraft:" + lowerPat;
        if (actualId.toLowerCase().equals(fullPat)) return true;
        if (exact) return false; // no suffix matching on the registry id in strict mode
        String path = fullPat.contains(":") ? fullPat.substring(fullPat.indexOf(':') + 1) : fullPat;
        return actualId.toLowerCase().endsWith("_" + path);
    }

    // No Break
    public boolean noBreakEnabled   = false;
    public boolean noBreakWhitelist = true;
    public List<String> noBreakBlocks = new ArrayList<>(Arrays.asList(
        "stained_glass", "gemstone",
        "minecraft:prismarine", "minecraft:prismarine_bricks",
        "minecraft:cyan_terracotta", "minecraft:gray_wool"
    ));
    public List<String> noBreakTools  = new ArrayList<>(Arrays.asList("Pickonimbus"));
    public List<String> noBreakRules  = new ArrayList<>(Arrays.asList("gemstone pickonimbus")); // "blockPat toolPat"

    // No Interact
    public boolean noInteractEnabled        = false;
    public boolean noInteractPreventUse     = false;
    public boolean noInteractPreventAbility = false;
    public boolean noInteractWhitelist      = true;
    public List<String> noInteractBlocks = new ArrayList<>(Arrays.asList(
        "stained_glass", "gemstone",
        "minecraft:prismarine", "minecraft:prismarine_bricks",
        "minecraft:cyan_terracotta", "minecraft:gray_wool"
    ));
    public List<String> noInteractTools  = new ArrayList<>();
    public List<String> noInteractRules  = new ArrayList<>(); // "blockPat toolPat"

    // Material Goals — conversion chains: "chainId tier0:pattern:1 tier1:pattern:ratioFromPrevTier ..."
    // Ratios verified against the official Hypixel SkyBlock Wiki (wiki.hypixel.net) 2026-07-18.
    public List<String> materialChains = new ArrayList<>(Arrays.asList(
        "mithril raw:mithril:1 enchanted:enchanted_mithril:160 refined:refined_mithril:160",
        "iron raw:iron_ingot:1 enchanted:enchanted_iron:160",
        "gold raw:gold_ingot:1 enchanted:enchanted_gold:160",
        "diamond raw:diamond:1 enchanted:enchanted_diamond:160",
        "coal raw:coal:1 enchanted:enchanted_coal:160",
        "redstone raw:redstone:1 enchanted:enchanted_redstone:160",
        "lapis raw:lapis_lazuli:1 enchanted:enchanted_lapis_lazuli:160",
        "emerald raw:emerald:1 enchanted:enchanted_emerald:160",
        "obsidian raw:obsidian:1 enchanted:enchanted_obsidian:160",
        "ender_pearl raw:ender_pearl:1 enchanted:enchanted_ender_pearl:20",
        "gunpowder raw:gunpowder:1 enchanted:enchanted_gunpowder:160",
        "wheat raw:wheat:1 enchanted:enchanted_wheat:160",
        "carrot raw:carrot:1 enchanted:enchanted_carrot:160",
        "pumpkin raw:pumpkin:1 enchanted:enchanted_pumpkin:1000",
        "potato raw:potato:1 enchanted:enchanted_potato:1800",
        "melon slice:melon_slice:1 enchanted_slice:enchanted_melon_slice:160 enchanted:enchanted_melon:160",
        "glowstone dust:glowstone_dust:1 enchanted_dust:enchanted_glowstone_dust:160 enchanted:enchanted_glowstone:160",
        "quartz raw:nether_quartz:1 enchanted:enchanted_nether_quartz:160 block:enchanted_quartz_block:160",
        // Gemstones: Rough -> Flawed -> Fine -> Flawless are each 80x the previous tier; Perfect
        // is forged from 5 Flawless + a Gemstone Crystal (the Crystal itself isn't tracked here).
        "ruby rough:rough_ruby:1 flawed:flawed_ruby:80 fine:fine_ruby:80 flawless:flawless_ruby:80 perfect:perfect_ruby:5",
        "amber rough:rough_amber:1 flawed:flawed_amber:80 fine:fine_amber:80 flawless:flawless_amber:80 perfect:perfect_amber:5",
        "sapphire rough:rough_sapphire:1 flawed:flawed_sapphire:80 fine:fine_sapphire:80 flawless:flawless_sapphire:80 perfect:perfect_sapphire:5",
        "jade rough:rough_jade:1 flawed:flawed_jade:80 fine:fine_jade:80 flawless:flawless_jade:80 perfect:perfect_jade:5",
        "amethyst rough:rough_amethyst:1 flawed:flawed_amethyst:80 fine:fine_amethyst:80 flawless:flawless_amethyst:80 perfect:perfect_amethyst:5",
        "topaz rough:rough_topaz:1 flawed:flawed_topaz:80 fine:fine_topaz:80 flawless:flawless_topaz:80 perfect:perfect_topaz:5",
        "jasper rough:rough_jasper:1 flawed:flawed_jasper:80 fine:fine_jasper:80 flawless:flawless_jasper:80 perfect:perfect_jasper:5",
        "opal rough:rough_opal:1 flawed:flawed_opal:80 fine:fine_opal:80 flawless:flawless_opal:80 perfect:perfect_opal:5",
        "onyx rough:rough_onyx:1 flawed:flawed_onyx:80 fine:fine_onyx:80 flawless:flawless_onyx:80 perfect:perfect_onyx:5",
        "aquamarine rough:rough_aquamarine:1 flawed:flawed_aquamarine:80 fine:fine_aquamarine:80 flawless:flawless_aquamarine:80 perfect:perfect_aquamarine:5",
        "citrine rough:rough_citrine:1 flawed:flawed_citrine:80 fine:fine_citrine:80 flawless:flawless_citrine:80 perfect:perfect_citrine:5",
        "peridot rough:rough_peridot:1 flawed:flawed_peridot:80 fine:fine_peridot:80 flawless:flawless_peridot:80 perfect:perfect_peridot:5",
        // Combat collection materials — ratios verified against the community SkyBlock wiki
        // (hypixelskyblock.minecraft.wiki) rather than assumed, since a wrong ratio here silently
        // produces wrong goal progress. Gunpowder and Ender Pearl are already covered above.
        "rotten_flesh raw:rotten_flesh:1 enchanted:enchanted_rotten_flesh:160",
        "bone raw:bone:1 enchanted:enchanted_bone:160",
        "string raw:string:1 enchanted:enchanted_string:160",
        "spider_eye raw:spider_eye:1 enchanted:enchanted_spider_eye:160",
        "ghast_tear raw:ghast_tear:1 enchanted:enchanted_ghast_tear:5",
        "slimeball raw:slime_ball:1 enchanted:enchanted_slime_ball:160",
        "magma_cream raw:magma_cream:1 enchanted:enchanted_magma_cream:160",
        // Husbandry collection materials — same wiki-verified sourcing. Leather is a genuine
        // outlier (its recipe yields 2x Enchanted Leather per 160 raw, an 80:1 true ratio, unlike
        // every other item here); Rabbit's Foot is an outlier too (9:1, not the usual 160:1); Egg
        // uses 144 (eggs stack in 16s, 9 stacks) instead of the usual 160 (64s).
        "feather raw:feather:1 enchanted:enchanted_feather:160",
        "leather raw:leather:1 enchanted:enchanted_leather:80",
        "raw_beef raw:beef:1 enchanted:enchanted_raw_beef:160",
        "raw_chicken raw:chicken:1 enchanted:enchanted_raw_chicken:160",
        "raw_porkchop raw:porkchop:1 enchanted:enchanted_raw_porkchop:160",
        "raw_rabbit raw:rabbit:1 enchanted:enchanted_raw_rabbit:160",
        "rabbit_foot raw:rabbit_foot:1 enchanted:enchanted_rabbit_foot:9",
        "rabbit_hide raw:rabbit_hide:1 enchanted:enchanted_rabbit_hide:160",
        "raw_mutton raw:mutton:1 enchanted:enchanted_raw_mutton:160",
        "wool raw:white_wool:1 enchanted:enchanted_wool:160",
        "egg raw:egg:1 enchanted:enchanted_egg:144"
    ));
    // Material Goals — active goals: "chainId tierId targetAmount"
    public List<String> materialGoals = new ArrayList<>();
    // Stat Goals — a separate, lighter-weight goal category for progress that isn't a material
    // chain at all (kill counts, and whatever else gets added later): just a raw counter against a
    // target, no tier/chain/sack concept. Lines: "statKey targetAmount", e.g. "kill_zombie 500".
    // See StatGoalTracker.java/statCounters below.
    public List<String> statGoals = new ArrayList<>();
    // Current value of each tracked stat, by key (e.g. "kill_zombie" -> 187). Monotonic by
    // convention — trackers that feed this (KillTracker, ...) only ever raise a key's value, same
    // "progress never silently drops" principle Material Goals already follows, so a stray
    // reconnect/replay can't reset a goal's progress back down.
    public Map<String, Double> statCounters = new LinkedHashMap<>();
    // Material Goals — last-scanned Sack contents, in base(tier0) units per "chainId@tierId" (see
    // modules/MaterialChains#sackKey). Populated by opening the relevant Sack GUI (sacks aren't
    // otherwise readable by the client); persists across restarts so goal progress stays accurate
    // even when you're not looking at your sacks.
    public Map<String, Double> materialSackBase = new LinkedHashMap<>();
    // Default used when a goal is created — each goal then stores its own resolved copy of this
    // (see MaterialGoalTracker.Goal.sackTracking), so it can be toggled per-goal afterward via
    // /ssbu goal sack <index> <true|false> without affecting other goals or future ones.
    public boolean materialGoalsSackTracking = true;
    // Goal progress tracking, gain-accumulator model (replaces plain "current total minus
    // baseline"): a monotonically-increasing running total that only grows when your holdings
    // increase, never shrinks when they drop — selling, depositing, crafting up a tier, or trading
    // materials away no longer erases progress you already made, and (when suppression is on)
    // buying from the Bazaar/Auction House doesn't get miscounted as progress either. Modeled after
    // how SkyHanni's item-profit trackers work (inventory tick-diffing + a purchase-suppression
    // window) — see modules/MaterialGainTracker.java.
    public Map<String, Double> materialGoalsAccumulatedNoSack = new LinkedHashMap<>();
    // Per-tier ("chainId@tierId", same key shape as materialSackBase) mirror of
    // materialGoalsAccumulatedNoSack — inventory-only gains, kept per-tier instead of collapsed to
    // one chain-level number so a goal can tell "raw material still craftable up into its target
    // tier" apart from "a higher tier already, which can't convert back down" (see
    // materialGoalsExcludeHigherTiers).
    public Map<String, Double> materialGoalsAccumulatedNoSackByTier = new LinkedHashMap<>();
    // The sack-tracking ("with sack") replacement for the old flat "current total minus baseline"
    // model — per-tier, diff-accumulated from the COMBINED (inventory + sack + any currently-open
    // container) total each tick instead of "inventory-only ratchet + live sack total added on
    // top". That old formula double-counted: moving material from inventory into a sack/chest (or
    // back) changes WHERE it's reflected but the old model counted it via BOTH sides at different
    // times, permanently inflating progress every time material got deposited or withdrawn —
    // completely normal, frequent SkyBlock behavior, not an edge case. Diffing the SUM instead
    // means a pure transfer nets to zero (moving owned material between containers isn't a gain),
    // while genuine mining/looting gains still get credited normally, and selling/using material is
    // still ignored so progress isn't erased. A "chainId@tierId" key seen for the first time SEEDS
    // this ratchet directly from its current value instead of diffing from an implicit zero — a
    // tier's sack/container contents can jump from "totally unknown" straight to a large real
    // number the instant its screen is opened for the first time, and diffing that from zero would
    // misread the reveal itself as a huge fake gain.
    public Map<String, Double> materialGoalsAccumulatedCombinedByTier = new LinkedHashMap<>();
    // ON by default: SkyBlock material conversion only goes one direction (raw -> enchanted ->
    // enchanted block, never back down), so owning a HIGHER tier than whatever a goal targets
    // doesn't actually give you usable units of the tier it's aiming for — counting it toward the
    // goal anyway overstates progress. Turning this off restores the old behavior (every tier of a
    // chain pooled together, converted through the goal's tier regardless of direction).
    public boolean materialGoalsExcludeHigherTiers    = true;
    public boolean materialGoalsAccumulatedSeeded     = false; // one-time: seed from current holdings instead of starting at 0, so existing goals' baselines don't jump
    public boolean materialGoalsSuppressPurchases     = true;  // briefly ignore inventory gains right after a detected Bazaar/AH purchase confirmation
    public int     materialGoalsPurchaseSuppressTicks = 100;   // ~5s
    public boolean materialGoalsShowRaw      = true; // display progress converted down to the base (raw) tier
    public boolean materialGoalsHudEnabled   = true;
    public int     materialGoalsHudX         = 5;
    public int     materialGoalsHudY         = 160;
    public float   materialGoalsHudScale     = 1.0f;

    // Auto-Throw Experience Bottles — while holding right-click on a matching bottle, re-throws it
    // every few ticks instead of needing a fresh click per throw. Randomized interval (min-max,
    // re-rolled after every throw) so consecutive throws aren't perfectly evenly spaced — see
    // modules/AutoThrowExpBottles.java.
    public boolean autoThrowExpBottlesEnabled  = false;
    public int     autoThrowExpBottlesMinTicks = 2;
    public int     autoThrowExpBottlesMaxTicks = 4;
    // Which held item counts as a throwable bottle — EXACT display name match (not the usual
    // substring convention), since SkyBlock's Grand/Titanic/Colossal Experience Bottle tiers all
    // contain "Experience Bottle" as a substring of their own names. Defaults to just the plain
    // common tier — someone probably wants their rarer, far-more-valuable bottles thrown
    // deliberately by hand, not blasted through at the same rate as the cheap ones.
    public List<String> autoThrowExpBottlesPatterns = new ArrayList<>(Arrays.asList(
        "experience_bottle"
    ));

    // Deploy Helper — tracks "how long until item X's effect runs out" (e.g. Mithril Lantern,
    // Healing Wand) and reminds you (sound + countdown HUD) to redeploy it yourself. Never touches
    // your hotbar or uses/places anything on its own — see DeployHelper.java.
    public boolean deployHelperEnabled = false;
    // One rule per line: "itemPattern durationSeconds [bufferSeconds]"
    public List<String> deployHelperRules = new ArrayList<>();
    // Auto Mode — finds deployables on its own (tooltip says "Ability: Deploy" / "... DEPLOYABLE"),
    // reads each one's duration from its tooltip, and lists them in the HUD. No rules needed.
    public boolean deployHelperAutoMode = true;
    public double  deployHelperAutoBufferSec = 3.0;
    public boolean deployHelperAutoShowReady = true; // list found-but-not-yet-deployed items too
    public boolean deployHelperSound = true;
    public int     deployHelperSoundVolumePercent = 100; // 0-200, 100 = normal
    public boolean deployHelperSoundOverrideVolume = false;
    public String  deployHelperSoundFile = "";
    public boolean deployHelperAlert = true; // toast message alongside the sound
    public boolean deployHelperHudEnabled = true;
    public int     deployHelperHudX = 5;
    public int     deployHelperHudY = 140;
    public float   deployHelperHudScale = 1.0f;
    public boolean deployHelperResetTimerOnToggle = true;
    public boolean deployHelperResetTimerOnIslandChange = false;
    // How long after the level-loading screen closes before actually resetting — chunks, entities,
    // and hotbar state aren't necessarily settled yet the instant it closes.
    public int deployHelperServerSwapDelayTicks = 20; // ~1s

    // Invisible players (vanilla Invisible flag, e.g. Potion of Invisibility) — SSBU keeps this
    // to just forcing their name tag to stay visible. No ESP box or tab-list marker here; that's
    // SSBUX-only.
    public boolean invisPlayerShowNameTag    = true; // force-render name tags on invisible players

    // Creeper Warning: alerts (sound + optional chat message) the first time a Creeper enters
    // creeperWarningRange of the player — meant for mining spots (e.g. the gunpowder-heavy mines)
    // where one can silently walk up next to you while you're focused on a block. Reskinned
    // SkyBlock creepers still use the real vanilla Creeper type under the hood, so this
    // doesn't need its own pattern-matching list. Warns once per creeper (tracked by UUID) rather
    // than every tick it stays nearby.
    public boolean creeperWarningEnabled           = false;
    public double  creeperWarningRange             = 10.0;
    public boolean creeperWarningAlert             = true; // chat message alongside the sound
    public boolean creeperWarningSound             = true;
    public int     creeperWarningSoundVolumePercent = 100; // 0-200, 100 = normal
    public boolean creeperWarningSoundOverrideVolume = false;
    public String  creeperWarningSoundFile           = "";
    // Plays the sound AT the creeper's actual position through Minecraft's own sound engine (real
    // stereo pan/falloff toward it) instead of the flat non-positional default. Only possible while
    // Sound Volume Override above is off.
    public boolean creeperWarningDirectionalSound    = true;
    // Both off by default (plain proximity, the original behavior). Require Ignited only counts a
    // creeper once its fuse has actually started (a real, client-synced flag). Require Facing
    // approximates "is it actually engaging me" for the non-ignited case — Creepers don't expose a
    // synced AI-target flag, so a sustained facing-toward-the-player angle is the best proxy.
    public boolean creeperWarningRequireIgnited      = false;
    public boolean creeperWarningRequireFacing       = false;
    public double  creeperWarningFacingAngleDegrees  = 45.0;
    public int     creeperWarningFacingTicks         = 10;
    public boolean creeperWarningArrowEnabled        = true;
    public int     creeperWarningArrowRadius         = 60;
    // On (default): the arrow tilts up/down for a target above/below your eye level, not just
    // left/right for one to the side — see DirectionArrow's own pitchAware doc. Off: a simpler
    // "flat compass" that only ever points left/right, ignoring target height entirely.
    public boolean creeperWarningArrowPitchAware     = true;

    // Angry Mob Warning: generalizes Creeper Warning's proximity model to mobs actually
    // angry/targeting the player — NeutralMob mobs (Wolf, Bee, Zombified Piglin, Polar Bear) use
    // their real synced anger state; everything else (zombies, skeletons, ...) uses a sustained
    // facing-toward-the-player check instead, since there's no synced AI-target flag for them.
    public boolean angryMobWarningEnabled             = false;
    public double  angryMobWarningRange               = 16.0;
    public boolean angryMobWarningAlert               = true;
    public boolean angryMobWarningSound               = true;
    public int     angryMobWarningSoundVolumePercent  = 100;
    public boolean angryMobWarningSoundOverrideVolume = false;
    public String  angryMobWarningSoundFile           = "";
    public boolean angryMobWarningDirectionalSound    = true;
    public boolean angryMobWarningArrowEnabled        = true;
    public int     angryMobWarningArrowRadius         = 60;
    // Same idea as Creeper Warning's own version of this toggle — see its comment.
    public boolean angryMobWarningArrowPitchAware     = true;
    public double  angryMobWarningFacingAngleDegrees  = 45.0;
    public int     angryMobWarningFacingTicks         = 10;
    public boolean angryMobWarningExcludeInvisible    = true;

    // Optimal Mining Helper — the target-picking half of SSBUX's Aim Assist (same priority-weighted
    // scan + visible-face geometry), with none of the camera-moving/mining-gating half: it never
    // touches your view or your mining, it only draws a small marker on whichever matched block
    // within range is the best one to mine next. Purely advisory, same spirit as Block Highlight.
    public boolean optimalMiningEnabled = false;
    public double  optimalMiningRange   = 4.5;
    public double  optimalMiningFov     = 30.0;
    public double  optimalMiningMarkerSize = 0.35;
    public float   optimalMiningLineWidth  = 1.5f;
    public int     optimalMiningColorR = 0, optimalMiningColorG = 220, optimalMiningColorB = 255;
    public int     optimalMiningAlpha  = 255;
    // "pattern [priority]" per line, same syntax as SSBUX's Aim Blocks — a trailing integer makes
    // that pattern preferred over plain (priority 0) matches and lower-priority ones.
    public List<String> optimalMiningBlocks = new ArrayList<>();
    public boolean optimalMiningTargetAll           = false;
    public boolean optimalMiningTargetDiamond       = false;
    public boolean optimalMiningTargetEmerald       = false;
    public boolean optimalMiningTargetGold          = false;
    public boolean optimalMiningTargetIron          = false;
    public boolean optimalMiningTargetCoal          = false;
    public boolean optimalMiningTargetLapis         = false;
    public boolean optimalMiningTargetRedstone      = false;
    public boolean optimalMiningTargetAncientDebris = false;
    public boolean optimalMiningTargetObsidian      = false;
    public int optimalMiningPriorityDiamond       = 0;
    public int optimalMiningPriorityEmerald       = 0;
    public int optimalMiningPriorityGold          = 0;
    public int optimalMiningPriorityIron          = 0;
    public int optimalMiningPriorityCoal          = 0;
    public int optimalMiningPriorityLapis         = 0;
    public int optimalMiningPriorityRedstone      = 0;
    public int optimalMiningPriorityAncientDebris = 0;
    public int optimalMiningPriorityObsidian      = 0;

    // Block Highlight — deliberately NOT called "ESP": depth-tested (hidden behind walls/terrain
    // like any normal in-world object, never drawn through solid blocks) and only ever fills in a
    // translucent colored overlay on each matched block's EXPOSED faces (a face touching an actual
    // air block) rather than drawing a full wireframe box. Fully buried matches (every one of the 6
    // neighbours solid, nothing exposed at all) are skipped entirely during the scan — not just
    // hidden visually — so large deep veins don't cost render time for blocks you could never see
    // anyway.
    public boolean blockHighlightEnabled      = false;
    public List<String> blockHighlightBlocks  = new ArrayList<>(Arrays.asList(
        "stained_glass",
        "mithril",
        "minecraft:prismarine",
        "minecraft:prismarine_bricks",
        "minecraft:cyan_terracotta",
        "minecraft:gray_wool"
    ));
    public int     blockHighlightScanRadius   = 24;
    // Off by default — the scan volume is a sphere (positions farther than the radius in straight-
    // line distance are skipped), not a cube — a cube scans roughly twice as many positions for the
    // same radius, all of them past the sphere's edge in every direction, purely wasted work for a
    // feature that's supposed to look like a round "range." On restores the old cube-shaped scan.
    public boolean blockHighlightSquareRadius = false;
    // On by default (per user testing: covers every matching block with no measurable performance
    // impact, exactly the "just changes the texture everywhere no matter what" behavior asked for).
    // On: skips the position-scanning thread and scan radius entirely — instead, every loaded block
    // whose TYPE matches a configured pattern gets tinted via Mesh Mode, regardless of distance from
    // the player, with zero scan cost (the match is computed once per pattern-list change, keyed by
    // Block type, not recomputed per position/tick). Forces Mesh Mode on while active, since there's
    // no separate overlay draw path for "everywhere." The tradeoff: a mined block stops being
    // highlighted the instant it's no longer a matching type (which is already how mining actually
    // works — the block changes into something else), but there's no more per-position
    // removeMinedBlocks/view-cone/radius tuning, since none of that applies to a global type match.
    // Turn off to go back to the old scan-radius-based system (still fully supported alongside this).
    public boolean blockHighlightGlobalMode = true;
    // On by default: Mesh Mode's tint (both the per-position path and Global Mode) replaces the
    // block's own texture with a flat solid color instead of blending toward it — reads like a real
    // texture swap ("resource-pack style") rather than a color-tinted-over-the-original-texture
    // overlay. Off restores the blend: the tint is composited over the block's own actual texture at
    // Alpha's strength (0 = pure original texture, 255 = fully flat, same math either way — this
    // toggle just controls whether Alpha's value or a forced 255 picks the blend strength). Applies
    // per-pixel in the fragment shader at render time, not baked into a separate static texture, so
    // it's exactly as cheap as the existing tint and needs no new texture assets.
    public boolean blockHighlightFlatColor = true;
    // 0 (default) = off, no effect. 1-15 = a real vanilla block-light value used as a MINIMUM floor
    // for the highlighted fill's rendered brightness — the exact mechanism vanilla's own
    // glowstone/sea lantern luminance property uses (a manually packed lightmap coordinate, see
    // HighlightMeshModel.packLight()), so a match never renders darker than this level regardless of
    // the block's actual local lighting (dark cave, night, shadow, ...), but can still render
    // brighter than it in direct light. Per-pattern "glow0".."glow15" (see BlockHighlight.
    // buildPatterns) overrides this global default just for that pattern.
    public int     blockHighlightEmissiveLevel = 0;
    // Minimum ticks between scan STARTS, not a fixed cadence — a scan that finishes faster than
    // this starts its successor immediately rather than waiting out the rest of a window it didn't
    // need (see BlockHighlight.onTick). Low by default since this is depth-tested and meant to look
    // attached to the currently-visible world — unlike an X-ray ESP, staleness here reads as
    // genuinely broken, not just "a bit behind."
    public int     blockHighlightScanInterval = 2;
    public int     blockHighlightColorR       = 255;
    public int     blockHighlightColorG       = 100;
    public int     blockHighlightColorB       = 0;
    public int     blockHighlightAlpha        = 90; // 0-255 — this IS the whole visual (no wireframe), so more visible than a typical "subtle fill" default
    // Drops a block from the highlight the instant you mine it, instead of waiting up to
    // blockHighlightScanInterval ticks for the next periodic rescan.
    public boolean blockHighlightRemoveMinedBlocks = true;
    // Off (default) = the current flat translucent fill. On = blended with BlendFunction.OVERLAY
    // instead, reading more like a tint on the block's actual rendered color than a flat colored
    // fill sitting on top of it. Still plain LevelRenderEvents geometry either way — no chunk-mesh
    // integration, so this is unaffected by Sodium replacing vanilla's own chunk renderer.
    public boolean blockHighlightTintMode = false;
    // Default on: bakes highlight quads directly into the chunk mesh via a
    // ModelModifier.AfterBakeBlock wrapper (see HighlightMeshModel) instead of a separate
    // LevelRenderEvents draw call every frame. Goes through Sodium's own mesh build and
    // occlusion/frustum culling exactly like any other block face (Sodium 0.6.0+ has native Fabric
    // Rendering API support, no Indium needed), so this is what actually makes Block Highlight feel
    // real-time on a large scan radius — the cost is paid once per chunk rebuild, not once per frame.
    // Overrides Tint Mode above while on (they render through different pipelines entirely).
    public boolean blockHighlightMeshMode = true;
    // ON by default — off, "stone" as a pattern silently matches every block with "stone" anywhere
    // in its name (cobblestone, sandstone, stone bricks, ...), which reads as broken/surprising for
    // the common case of wanting exactly one block. Turn off to get the old substring/suffix
    // matching back (e.g. "blue_stained_glass" also matching the "_pane" variant).
    public boolean blockHighlightExactMatch = true;
    // A thin border around each highlighted face in its own color, distinct from the fill — default
    // width matches "1 pixel on a 16x16 texture" (1/16 of a block face), a familiar reference scale.
    // Works in both the normal overlay and Mesh Mode.
    public boolean blockHighlightBorderEnabled = false;
    public double  blockHighlightBorderWidth   = 1.0 / 16.0;
    public int     blockHighlightBorderColorR  = 255;
    public int     blockHighlightBorderColorG  = 255;
    public int     blockHighlightBorderColorB  = 255;
    public int     blockHighlightBorderAlpha   = 255;
    // Caution-tape style: the border alternates between Border Color above and Border Color 2 in
    // segments along its length, instead of one solid color. Segment Length is world-space (blocks)
    // per stripe. Animated scrolls the alternation over time (normal overlay only — see
    // blockHighlightBorderStripeAnimated's own comment for why Mesh Mode's version is static).
    public boolean blockHighlightBorderStriped        = false;
    public int     blockHighlightBorderColor2R        = 0;
    public int     blockHighlightBorderColor2G        = 0;
    public int     blockHighlightBorderColor2B        = 0;
    public int     blockHighlightBorderColor2Alpha    = 255;
    public double  blockHighlightBorderStripeSegmentLength = 0.1;
    // Redraws every frame anyway, so animating the stripe phase costs nothing extra there. Mesh
    // Mode's border is baked once per chunk rebuild — animating it would mean rebuilding the chunk
    // mesh continuously just for a cosmetic scroll, which is exactly the kind of cost Mesh Mode
    // exists to avoid, so its stripes are always static regardless of this toggle.
    public boolean blockHighlightBorderStripeAnimated  = true;
    public double  blockHighlightBorderStripeSpeed     = 1.0; // blocks/sec the pattern scrolls
    // Coarse "skip positions well outside the view cone" pre-filter during the scan — a real perf
    // win for the normal (non-mesh) overlay path, but off by default because under Mesh Mode it makes
    // the matched SET itself churn just from turning the camera (a position leaves/re-enters the view
    // cone with no actual world change), and every such change is a real chunk mesh rebuild there —
    // costly enough to cause serious lag on a large scan radius. Safe to opt into once your radius is
    // small enough that the extra rebuilds this can cause under Mesh Mode aren't a problem.
    public boolean blockHighlightViewConeFilter = false;
    // Extra degrees added on top of your actual FOV before a position counts as "outside the view
    // cone" — without real margin, a block sitting right at the edge of your screen would pop in/out
    // of the highlighted set (and, under Mesh Mode, trigger a rebuild) every time it crosses that
    // exact boundary as you turn, which reads as a small delay before it appears. Higher = blocks
    // get included earlier (before they're actually on screen), trading a bit of wasted scan work
    // for that pop-in being less noticeable.
    public double blockHighlightViewConeMarginDegrees = 40.0;
    // Cycles each highlighted block's color through blockHighlightColorCycleColors over time,
    // instead of a fixed color — each block runs on its own offset (derived from its position) so
    // they're not all synced to the same phase. Overrides both the global Color and any per-pattern
    // color override while on.
    public boolean blockHighlightColorCycleEnabled = false;
    public List<String> blockHighlightColorCycleColors = new ArrayList<>(Arrays.asList(
        "red", "gold", "yellow", "lime", "aqua", "light_purple"
    ));
    public double  blockHighlightColorCycleSeconds = 1.5; // seconds to fade from one color to the next

    // RGB Mode — smooth full-spectrum rainbow instead of a fixed color or a manual Color Cycle list;
    // each block runs on its own hue offset (derived from its position, same idea as Color Cycle)
    // so they're not all synced to the same color. Overrides Color/per-pattern color (fill) or
    // Border Color/Striped (border) while its own toggle is on. Independent toggles for fill vs
    // border since you might want one animated and not the other. In Mesh Mode the fill/border are
    // baked once per chunk rebuild, so RGB Mode there is a STATIC rainbow (hue purely from position,
    // no time term) rather than animated — same reasoning as Border Stripe Animated being non-mesh
    // only, see its comment.
    public boolean blockHighlightRgbMode            = false;
    public double  blockHighlightRgbSpeed            = 0.2; // full hue rotations per second
    public boolean blockHighlightBorderRgbMode       = false;
    public double  blockHighlightBorderRgbSpeed      = 0.2;

    // Border's own Color Cycle — same idea as the fill's (a configurable list, not the full rainbow
    // RGB Mode is), for parity between the fill and border coloring options: each gets Static /
    // Cycle(list) / RGB(rainbow), with Striped as an extra border-only spatial option on top. Two
    // colors in the list gives a simple back-and-forth pulse; more than two cycles through all of
    // them in order. Overrides Border Color and any per-pattern outline color while on (same
    // precedence Color Cycle already has over the fill's own per-pattern color) — RGB Mode still
    // takes precedence over this if both are somehow on, same as it does over Striped.
    public boolean blockHighlightBorderColorCycleEnabled = false;
    public List<String> blockHighlightBorderColorCycleColors = new ArrayList<>(Arrays.asList(
        "white", "black"
    ));
    public double  blockHighlightBorderColorCycleSeconds = 1.5;

    // Off by default (extra per-target world lookup every frame in the normal overlay): follows the
    // block's own actual collision shape instead of always drawing a full 1x1x1 cube, so a lever,
    // hopper, bed, etc. highlights as its real thin/short/angled shape rather than a full block. In
    // Mesh Mode the fill already inherently follows the real shape (it tints the block's own actual
    // quads, whatever shape those are) regardless of this toggle — this only changes the BORDER
    // there, and the fill+border shape in the normal overlay.
    public boolean blockHighlightRespectBlockShape = false;

    // Mob Hitbox — deliberately NOT called "ESP": a normal depth-tested wireframe box around
    // matched entities, hidden behind walls/terrain like anything else in the world, never drawn
    // through solid blocks. Just makes a mob's actual hitbox visible at a glance (useful for
    // aiming/range judgment), not a way to see something you couldn't otherwise.
    public boolean mobHitboxEnabled    = false;
    public List<String> mobHitboxPatterns = new ArrayList<>();
    public double  mobHitboxRange      = 32.0;
    public int     mobHitboxColorR     = 0;
    public int     mobHitboxColorG     = 220;
    public int     mobHitboxColorB     = 255;
    public int     mobHitboxColorA     = 255;
    public float   mobHitboxLineWidth  = 2.0f;
    // Semi-transparent fill on the hitbox's faces, alongside the wireframe — same color as the
    // wireframe (mobHitboxColorR/G/B), just its own independent (lower) alpha.
    public boolean mobHitboxFillEnabled = true;
    public int     mobHitboxFillAlpha   = 40;
    public boolean mobHitboxExactMatch = false;
    public int     mobHitboxMaxRendered = 300; // 0 = uncapped
    // Recenters each hitbox on the entity's own interpolated (lastRenderX/Y/Z -> current position)
    // spot every frame instead of the raw once-per-tick snapshot, so fast-moving mobs don't visibly
    // "step" between ticks — matches how vanilla renders the entity's own model.
    public boolean mobHitboxInterpolate = true;

    public static void load() {
        if (!Files.exists(PATH)) { save(); return; }
        try (Reader r = Files.newBufferedReader(PATH)) {
            SBAdditionsConfig loaded = GSON.fromJson(r, SBAdditionsConfig.class);
            if (loaded != null) INSTANCE = loaded;
        } catch (IOException e) {
            System.err.println("[sb-additions] Failed to load config: " + e.getMessage());
        }
    }

    public static void save() {
        try (Writer w = Files.newBufferedWriter(PATH)) {
            GSON.toJson(INSTANCE, w);
        } catch (IOException e) {
            System.err.println("[sb-additions] Failed to save config: " + e.getMessage());
        }
    }

    /**
     * Gzip+base64-encoded snapshot of only the fields that differ from a fresh default config,
     * for sharing (paste into Discord, a file, etc). Most users only ever touch a fraction of
     * the config — resending every unchanged toggle/list every time wastes space — so this diffs
     * against {@code new SBAdditionsConfig()} at the top level and keeps only the changed keys,
     * on top of the existing compact-JSON + gzip + base64 encoding.
     */
    public static String exportJson() {
        Gson gson = new Gson();
        com.google.gson.JsonObject full = gson.toJsonTree(INSTANCE).getAsJsonObject();
        com.google.gson.JsonObject defaults = gson.toJsonTree(new SBAdditionsConfig()).getAsJsonObject();
        com.google.gson.JsonObject diff = new com.google.gson.JsonObject();
        for (String key : full.keySet()) {
            if (!full.get(key).equals(defaults.get(key))) diff.add(key, full.get(key));
        }
        String json = diff.toString();
        try {
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            try (java.util.zip.GZIPOutputStream gz = new java.util.zip.GZIPOutputStream(baos)) {
                gz.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            return java.util.Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (IOException e) {
            return json; // compression failed for some reason — fall back to plain JSON
        }
    }

    /**
     * Loads a config from a string produced by {@link #exportJson()} (gzip+base64 diff-against-
     * defaults JSON), or plain/full JSON (older exports, or a hand-edited/uncompressed paste) —
     * tries gzip+base64 first and falls back to treating the text as JSON directly if that
     * fails. The parsed JSON is overlaid onto a fresh default config (a no-op for older full
     * exports, since every field is already present) before replacing the current settings and
     * persisting them. Returns null on success, or an error message otherwise.
     */
    public static String importJson(String data) {
        String json = data.trim();
        try {
            byte[] compressed = java.util.Base64.getDecoder().decode(json);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            try (java.util.zip.GZIPInputStream gis = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(compressed))) {
                gis.transferTo(out);
            }
            json = out.toString(java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            // Not a gzip+base64 blob — assume it's already plain JSON.
        }
        SBAdditionsConfig loaded;
        try {
            Gson gson = new Gson();
            com.google.gson.JsonObject diff = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            com.google.gson.JsonObject merged = gson.toJsonTree(new SBAdditionsConfig()).getAsJsonObject();
            for (String key : diff.keySet()) merged.add(key, diff.get(key));
            loaded = gson.fromJson(merged, SBAdditionsConfig.class);
        } catch (Exception e) {
            return "Not valid JSON: " + e.getMessage();
        }
        if (loaded == null) return "Empty or invalid config JSON.";
        INSTANCE = loaded;
        save();
        return null;
    }

    // ── Synced from SSBUX (2026-12-27) ──
    public boolean blockHighlightColorize = false;
    public int     blockHighlightColorizeAlpha = 255;
    public boolean blockHighlightColorizeVivid = true; // push named/pastel colors to their pure, saturated version
    public boolean mobHitboxChargedCreepers = true;
    public String  mobHitboxColorAnim = "off";
    public java.util.List<String> mobHitboxCycleColors = new java.util.ArrayList<>(java.util.Arrays.asList("red", "gold", "yellow", "green", "aqua", "light_purple"));
    public double  mobHitboxCycleSeconds = 1.0;
    public double  mobHitboxRgbSpeed = 0.25;
    public java.util.List<String> mobGroups = new java.util.ArrayList<>(java.util.Arrays.asList(
        "undead zombie|skeleton|wither_skeleton|zombie_villager|husk|stray|drowned"));
    public int     angryMobWarningArrowAlphaMin      = 60; // 0-255, alpha at max range when enabled
    public boolean angryMobWarningArrowDistanceAlpha = false;
    public boolean angryMobWarningArrowDistanceSize  = false;
    public boolean angryMobWarningArrowIgnorePitch   = false;
    public boolean angryMobWarningArrowLayerByDistance = false;
    public float   angryMobWarningArrowSize          = 1.0f; // static size multiplier, independent of distance
    public float   angryMobWarningArrowSizeMin       = 0.5f; // size multiplier at max range when enabled
    public boolean angryMobWarningWorldIconEnabled = false;
    public float   angryMobWarningWorldIconScale    = 1.0f;
    public boolean attackableIndicatorChargedCreeperVisible = true;  // charged aura renders while invisible
    public boolean attackableIndicatorGearVisible           = true;  // armor/held items render on invisible mobs
    public boolean attackableIndicatorGlowingVisible        = true;  // glowing outline renders while invisible
    public int     attackableIndicatorX = -1;
    public int     attackableIndicatorY = -1;
    public boolean creeperWarningIncludeInvisible    = false;
    public int     statusToastX = -1;
    public int     statusToastY = -1;
    public int     teleportGuardHudX = -1;
    public int     teleportGuardHudY = -1;
    public boolean teleportGuardSuppressOnJoin       = true;
    public String  hudClockTimezone = "";
    public int     hudColorNest    = 0xFFAA00;
    public float   hudTpsScale     = 1.0f;
    public boolean invisPlayerHideNakedNames = true;
}
