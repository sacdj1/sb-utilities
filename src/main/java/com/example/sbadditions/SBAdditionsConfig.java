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

    // SkyBlock's combat is a custom RPG system, but the client still runs vanilla's own attack-
    // strength timing locally and plays entity.player.attack.weak whenever IT thinks your swing
    // wasn't fully charged — nothing to do with SkyBlock's real damage. Fast-clicking makes it
    // fire constantly, so muting it independently of the normal sound sliders is just noise
    // reduction — see WeakHitSoundMixin.java.
    public boolean muteWeakHitSound = false;

    // Wind HUD
    public boolean windEnabled            = false;
    public boolean windHudEnabled         = true;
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
    // Draggable HUD elements (Auto Deploy, Material Goals, TPS/Clock/FPS) only respond to mouse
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
    // Runaan's Bow use this same vanilla ItemCooldownManager for their ability cooldown), so it's
    // readable without glancing down at the hotbar. -1/-1 = not yet positioned; resolves to a
    // sensible spot just below the crosshair the first time it renders, then persists like any
    // other draggable HUD.
    public boolean heldItemHudEnabled = false;
    public int     heldItemHudX       = -1;
    public int     heldItemHudY       = -1;
    public float   heldItemHudScale   = 2.0f;

    // Cooldown Timers HUD — separate draggable widget listing EVERY item currently on a vanilla
    // cooldown (not just the held one) with its remaining time, e.g. "Runaan's Bow: 2.3s". Reads
    // ItemCooldownManager's internal entries directly (via reflection — it has no public
    // enumeration API) rather than needing a user-maintained watch list, so it picks up whatever's
    // actually on cooldown automatically.
    public boolean cooldownTimersHudEnabled = false;
    public int     cooldownTimersHudX       = -1;
    public int     cooldownTimersHudY       = -1;
    public float   cooldownTimersHudScale   = 1.0f;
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
    public String  teleportGuardSoundFile           = "";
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
        "toolswap.enabled", "toolswap.weapon_enabled", "autodeploy.enabled"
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
        String resolved = com.example.sbadditions.modules.BlockGroups.resolve(pattern);
        if (resolved.contains("|")) {
            for (String sub : resolved.split("\\|")) {
                // An empty segment (a leading/trailing "|", or "||" from a typo) must NOT reach
                // matchesBlockSingle — every string contains "", so it would silently match every
                // block in the game, turning one bad entry into "nothing can ever be broken" instead
                // of a clean no-op. Skipping blank segments here is what makes that impossible.
                String trimmed = sub.trim();
                if (trimmed.isEmpty()) continue;
                if (matchesBlockSingle(actualId, blockDisplayName, trimmed)) return true;
            }
            return false;
        }
        if (resolved.isBlank()) return false;
        return matchesBlockSingle(actualId, blockDisplayName, resolved);
    }

    private static boolean matchesBlockSingle(String actualId, String blockDisplayName, String pattern) {
        String lowerPat  = pattern.toLowerCase();
        String lowerName = lowerPat.replace('_', ' ');
        if (blockDisplayName.contains(lowerName)) return true;
        String fullPat = lowerPat.contains(":") ? lowerPat : "minecraft:" + lowerPat;
        if (actualId.toLowerCase().equals(fullPat)) return true;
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

    // Auto Deploy — re-use an item just before its active duration runs out (e.g. Mithril
    // Lantern, Healing Wand), keeping the effect continuously up without gaps.
    public boolean autoDeployEnabled = false;
    // One rule per line: "itemPattern durationSeconds [bufferSeconds] [place]"
    public List<String> autoDeployRules = new ArrayList<>();
    public boolean autoDeployHudEnabled = true;
    public int     autoDeployHudX       = 5;
    public int     autoDeployHudY       = 90;
    // Optional: scan the world for actually-placed deployables instead of only inferring
    // state from your hotbar. Minecraft doesn't expose true placer/owner attribution to the
    // client, so "yours" is approximated as the matching entity closest to where you last
    // placed one — not a certainty. "Strongest in range" is similarly approximated as
    // closest-to-you, since there's no confirmed way to read a remaining-duration value off
    // an arbitrary placed entity (yours or someone else's).
    public boolean autoDeployWorldDetection = false;
    public double  autoDeployWorldRange     = 16.0;
    // Toggling Auto Deploy off then back on later doesn't stop tickCounter from advancing in the
    // meantime — without this, a rule's tracked elapsed time keeps growing while disabled, so
    // re-enabling after a while could immediately fire (elapsed already past due) instead of
    // starting a fresh full window. ON resets every rule's timer to 0 elapsed on ANY on/off
    // transition (from the keybind, ModMenu, or /ssba cfg — all are caught the same way).
    public boolean autoDeployResetTimerOnToggle = true;
    // Deployables don't persist across islands, so a timer tracked on the island you just left is
    // stale the moment you arrive somewhere new. Server swap (each island is a genuinely separate
    // backend server) is detected via Minecraft's own level-loading screen closing — precise, not a
    // heuristic — still off by default just because it's a stronger behavior change than the plain
    // on/off reset above.
    public boolean autoDeployResetTimerOnIslandChange = false;
    // Same server-swap detection as above, but instead of (or alongside) just resetting the wait
    // timer, immediately attempts a real redeploy right away — for deployables you want back down
    // the moment you land, not after waiting out the usual duration/buffer window.
    public boolean autoDeployFireOnIslandChange = false;
    // How long after the level-loading screen closes before actually resetting/firing — chunks,
    // entities, and hotbar state aren't necessarily settled yet the instant it closes.
    public int autoDeployServerSwapDelayTicks = 20; // ~1s
    // A redeploy switches to the deployable's hotbar slot, then actually uses/places it, then
    // switches back to whatever was selected before — doing all three in the same tick reads as an
    // obvious instant automated swap. These two delays spread it across a few ticks instead: how
    // long to just be holding the deployable before actually using it, and how long to keep
    // holding it afterward before switching back. Defaults on (not 0) since instant swapping is the
    // more suspicious behavior, not the safer default.
    public int autoDeploySwapDelayTicks     = 6; // ~0.3s between switching to the item and using it
    public int autoDeploySwapBackDelayTicks = 6; // ~0.3s between using it and switching back

    // Deploy Helper — NOT automation: tracks the same "how long until item X's effect runs out"
    // timer Auto Deploy uses, but never touches your hotbar or uses/places anything. Just a sound +
    // countdown HUD reminding you it's time to redeploy it yourself — see DeployHelper.java.
    public boolean deployHelperEnabled = false;
    // One rule per line: "itemPattern durationSeconds [bufferSeconds]"
    public List<String> deployHelperRules = new ArrayList<>();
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
    // SkyBlock creepers still use the real vanilla CreeperEntity type under the hood, so this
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

    // Angry Mob Warning: generalizes Creeper Warning's proximity model to mobs actually
    // angry/targeting the player — Angerable mobs (Wolf, Bee, Zombified Piglin, Polar Bear) use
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
    public double  angryMobWarningFacingAngleDegrees  = 45.0;
    public int     angryMobWarningFacingTicks         = 10;
    public boolean angryMobWarningExcludeInvisible    = true;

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
    public int     blockHighlightScanInterval = 10; // ticks between rescans
    public int     blockHighlightColorR       = 255;
    public int     blockHighlightColorG       = 100;
    public int     blockHighlightColorB       = 0;
    public int     blockHighlightAlpha        = 90; // 0-255 — this IS the whole visual (no wireframe), so more visible than a typical "subtle fill" default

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
    public boolean mobHitboxExactMatch = false;
    public int     mobHitboxMaxRendered = 300; // 0 = uncapped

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
}
