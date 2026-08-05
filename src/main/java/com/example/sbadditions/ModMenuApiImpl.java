package com.example.sbadditions;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.Arrays;

public class ModMenuApiImpl implements ModMenuApi {

    // Holds whatever's currently typed/pasted into the "Paste Config to Import" field for the
    // duration of one screen visit — applied once in setSavingRunnable (after every other
    // entry's own setSaveConsumer has already run) rather than immediately, since importJson()
    // replaces SBAdditionsConfig.INSTANCE wholesale and doing that mid-save would orphan any
    // other edits made in the same visit. Importing therefore overwrites the whole config,
    // including any other changes made on the same screen visit — the tooltip says so.
    private static String pendingImportText = "";

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> {
            SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;

            ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Text.literal("SB Utilities"))
                .setSavingRunnable(() -> {
                    if (!pendingImportText.isBlank()) {
                        String toImport = pendingImportText;
                        pendingImportText = "";
                        String err = SBAdditionsConfig.importJson(toImport);
                        var mc = net.minecraft.client.MinecraftClient.getInstance();
                        if (mc.player != null) {
                            mc.player.sendMessage(Text.literal(err != null
                                ? "[Config] Import failed: " + err
                                : "[Config] Imported config from the text field."), false);
                        }
                        return; // importJson() already called save() internally
                    }
                    SBAdditionsConfig.save();
                });

            ConfigEntryBuilder eb = builder.entryBuilder();

            // ── General ───────────────────────────────────────────────────────
            ConfigCategory general = builder.getOrCreateCategory(Text.literal("General"));

            general.addEntry(eb.startTextDescription(Text.literal(
                "Export: run /ssbu config export in chat to copy your whole config (changes-only, " +
                "compressed) to the clipboard — there's no way to select/copy long text out of a ModMenu " +
                "field, so export has to stay a chat command.\n\n" +
                "See /ssbu help for every other command.")).build());

            general.addEntry(eb.startTextField(Text.literal("Paste Config to Import"), pendingImportText)
                .setDefaultValue("")
                .setTooltip(Text.literal("Paste an exported config string here, then click Save at the bottom of\nthis screen to apply it. This REPLACES your whole config, so any other\nchanges made on this screen in the same visit get overwritten too —\nimport first, then come back and tweak things afterward. Use the reset\narrow to clear this field without importing anything."))
                .setSaveConsumer(v -> pendingImportText = v == null ? "" : v)
                .build());

            general.addEntry(eb.startBooleanToggle(Text.literal("Mute Weak Hit Sound"), cfg.muteWeakHitSound)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Silences vanilla's \"weak hit\" swing sound. SkyBlock's combat is its\nown custom system — the client still plays this purely from vanilla's\nlocal attack-cooldown timing, which has nothing to do with your real\nSkyBlock damage, so fast-clicking just makes it spam constantly."))
                .setSaveConsumer(v -> cfg.muteWeakHitSound = v)
                .build());

            // ── Block Groups ──────────────────────────────────────────────────
            ConfigCategory groups = builder.getOrCreateCategory(Text.literal("Block Groups"));

            groups.addEntry(eb.startStrList(Text.literal("Groups"), new ArrayList<>(cfg.blockGroups))
                .setDefaultValue(new ArrayList<>(Arrays.asList(
                    "mithril 0 mithril|gray_wool|cyan_terracotta|light_blue_wool",
                    "mithril_all 0 mithril|gray_wool|cyan_terracotta|light_blue_wool",
                    "titanium 0 polished_diorite")))
                .setTooltip(Text.literal("Named groups of block patterns, usable by name everywhere a block\npattern is accepted (No Break, No Interact, Tool Swap rules) — define\n\"mithril\" once instead of redefining its reskinned-block aliases in\nevery feature separately.\n\nFormat: name weight pattern1|pattern2|...\nweight isn't used by any SSBU feature yet.\n\nExamples:\n  mithril 0 mithril|gray_wool|cyan_terracotta|light_blue_wool\n  titanium 0 polished_diorite\n\nUse /ssbu group add <name> <weight> <patterns> to add from chat."))
                .setSaveConsumer(v -> cfg.blockGroups = new ArrayList<>(v))
                .build());

            // ── Block Highlight ──────────────────────────────────────────────
            ConfigCategory highlight = builder.getOrCreateCategory(Text.literal("Block Highlight"));

            highlight.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.blockHighlightEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Fills a translucent colored overlay on the exposed faces (a face\ntouching an actual air block) of matched blocks nearby. Depth-tested —\nstays hidden behind walls/terrain like anything else in the world,\nnever drawn through solid blocks. Fully buried matches are skipped\nentirely to keep it cheap on large veins. Numpad 2 toggles this too."))
                .setSaveConsumer(v -> cfg.blockHighlightEnabled = v)
                .build());

            highlight.addEntry(eb.startStrList(Text.literal("Blocks"), new ArrayList<>(cfg.blockHighlightBlocks))
                .setDefaultValue(new ArrayList<>(Arrays.asList(
                    "stained_glass", "mithril", "minecraft:prismarine",
                    "minecraft:prismarine_bricks", "minecraft:cyan_terracotta", "minecraft:gray_wool")))
                .setTooltip(Text.literal("Block patterns to highlight (registry ID, display name, or a Block\nGroups name)."))
                .setSaveConsumer(v -> cfg.blockHighlightBlocks = new ArrayList<>(v))
                .build());

            highlight.addEntry(eb.startIntSlider(Text.literal("Scan Radius"), cfg.blockHighlightScanRadius, 4, 64)
                .setDefaultValue(24)
                .setTooltip(Text.literal("How far around you to scan for matching blocks."))
                .setSaveConsumer(v -> cfg.blockHighlightScanRadius = v)
                .build());

            highlight.addEntry(eb.startIntSlider(Text.literal("Scan Interval (ticks)"), cfg.blockHighlightScanInterval, 1, 100)
                .setDefaultValue(10)
                .setTooltip(Text.literal("How often to rescan for matching blocks. Lower = more up to date,\nhigher = less overhead."))
                .setSaveConsumer(v -> cfg.blockHighlightScanInterval = Math.max(1, v))
                .build());

            highlight.addEntry(eb.startColorField(Text.literal("Color"),
                    (cfg.blockHighlightColorR << 16) | (cfg.blockHighlightColorG << 8) | cfg.blockHighlightColorB)
                .setDefaultValue(0xFF6400)
                .setTooltip(Text.literal("Overlay color."))
                .setSaveConsumer(v -> {
                    cfg.blockHighlightColorR = (v >> 16) & 0xFF;
                    cfg.blockHighlightColorG = (v >> 8) & 0xFF;
                    cfg.blockHighlightColorB = v & 0xFF;
                })
                .build());

            highlight.addEntry(eb.startIntSlider(Text.literal("Alpha"), cfg.blockHighlightAlpha, 0, 255)
                .setDefaultValue(90)
                .setTooltip(Text.literal("Overlay opacity — this fill IS the whole visual (no wireframe), so a\nbit more visible than a typical subtle-fill default."))
                .setSaveConsumer(v -> cfg.blockHighlightAlpha = v)
                .build());

            // ── Mob Hitbox ────────────────────────────────────────────────────
            ConfigCategory mobHitbox = builder.getOrCreateCategory(Text.literal("Mob Hitbox"));

            mobHitbox.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.mobHitboxEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Draws a normal depth-tested wireframe box around matched entities —\nhidden behind walls/terrain like anything else in the world, never\ndrawn through solid blocks. Just makes a mob's actual hitbox visible\nat a glance, not a way to see something you couldn't otherwise. Empty\npattern list by default (does nothing until populated)."))
                .setSaveConsumer(v -> cfg.mobHitboxEnabled = v)
                .build());

            mobHitbox.addEntry(eb.startStrList(Text.literal("Patterns"), new ArrayList<>(cfg.mobHitboxPatterns))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Text.literal("Entity type name, display name, or custom name substring\n(underscores = spaces). Also checks any nearby (2.5 block) entity's\ncustom name as a fallback, since SkyBlock mobs often carry their\nvisible name on a separate invisible ArmorStand rather than the mob's\nown name component."))
                .setSaveConsumer(v -> cfg.mobHitboxPatterns = new ArrayList<>(v))
                .build());

            mobHitbox.addEntry(eb.startDoubleField(Text.literal("Range"), cfg.mobHitboxRange)
                .setDefaultValue(32.0)
                .setTooltip(Text.literal("How far away a matching entity can be and still get a hitbox."))
                .setSaveConsumer(v -> cfg.mobHitboxRange = Math.max(1.0, v))
                .build());

            mobHitbox.addEntry(eb.startColorField(Text.literal("Color"),
                    (cfg.mobHitboxColorR << 16) | (cfg.mobHitboxColorG << 8) | cfg.mobHitboxColorB)
                .setDefaultValue(0x00DCFF)
                .setTooltip(Text.literal("Wireframe color."))
                .setSaveConsumer(v -> {
                    cfg.mobHitboxColorR = (v >> 16) & 0xFF;
                    cfg.mobHitboxColorG = (v >> 8) & 0xFF;
                    cfg.mobHitboxColorB = v & 0xFF;
                })
                .build());

            mobHitbox.addEntry(eb.startIntSlider(Text.literal("Alpha"), cfg.mobHitboxColorA, 0, 255)
                .setDefaultValue(255)
                .setTooltip(Text.literal("Wireframe opacity."))
                .setSaveConsumer(v -> cfg.mobHitboxColorA = v)
                .build());

            mobHitbox.addEntry(eb.startFloatField(Text.literal("Line Width"), cfg.mobHitboxLineWidth)
                .setDefaultValue(2.0f)
                .setTooltip(Text.literal("Thickness of the wireframe lines."))
                .setSaveConsumer(v -> cfg.mobHitboxLineWidth = Math.max(0.5f, v))
                .build());

            mobHitbox.addEntry(eb.startBooleanToggle(Text.literal("Exact Match"), cfg.mobHitboxExactMatch)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Patterns must match the FULL name exactly instead of matching\nanywhere inside it."))
                .setSaveConsumer(v -> cfg.mobHitboxExactMatch = v)
                .build());

            mobHitbox.addEntry(eb.startIntSlider(Text.literal("Max Rendered"), cfg.mobHitboxMaxRendered, 0, 1000)
                .setDefaultValue(300)
                .setTooltip(Text.literal("Hard cap on how many boxes get drawn per frame, closest first. 0 = no\ncap at all."))
                .setSaveConsumer(v -> cfg.mobHitboxMaxRendered = Math.max(0, v))
                .build());

            // ── Wind HUD ──────────────────────────────────────────────────────
            ConfigCategory wind = builder.getOrCreateCategory(Text.literal("Wind HUD"));

            wind.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.windEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Master switch for wind auto-aim. Keybind toggles this. Does not affect\nthe HUD display."))
                .setSaveConsumer(v -> cfg.windEnabled = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Text.literal("Show HUD"), cfg.windHudEnabled)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Show directional arrows at screen edges for the wind compass."))
                .setSaveConsumer(v -> cfg.windHudEnabled = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Text.literal("Auto-Aim"), cfg.windAutoAim)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Automatically rotate camera toward the wind direction (when not dark\ngreen = centred)."))
                .setSaveConsumer(v -> cfg.windAutoAim = v)
                .build());

            wind.addEntry(eb.startDoubleField(Text.literal("Auto-Aim Speed"), cfg.windAutoSpeed)
                .setDefaultValue(1.5)
                .setTooltip(Text.literal("Degrees per tick per unit of offset. Higher = snappier."))
                .setSaveConsumer(v -> cfg.windAutoSpeed = Math.max(0.1, Math.min(10.0, v)))
                .build());

            wind.addEntry(eb.startBooleanToggle(Text.literal("Invert Direction"), cfg.windInvert)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Flip left/right if the arrows point the wrong way."))
                .setSaveConsumer(v -> cfg.windInvert = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Text.literal("Only When Crouching"), cfg.windOnlyCrouching)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Auto-aim only activates while sneaking (Shift)."))
                .setSaveConsumer(v -> cfg.windOnlyCrouching = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Text.literal("Only When Breaking"), cfg.windOnlyBreaking)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Auto-aim only activates while left-click (mining) is held."))
                .setSaveConsumer(v -> cfg.windOnlyBreaking = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Text.literal("Arrow Auto-Aim (‹ ›)"), cfg.windArrowAutoAim)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Constant-speed aim correction using scoreboard arrow direction. Works\nindependently of Auto-Aim."))
                .setSaveConsumer(v -> cfg.windArrowAutoAim = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Text.literal("Arrow Auto-Aim Only When Crouching"), cfg.windArrowOnlyCrouching)
                .setDefaultValue(false)
                .setSaveConsumer(v -> cfg.windArrowOnlyCrouching = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Text.literal("Arrow Auto-Aim Only When Breaking"), cfg.windArrowOnlyBreaking)
                .setDefaultValue(false)
                .setSaveConsumer(v -> cfg.windArrowOnlyBreaking = v)
                .build());

            // ── TPS / Ping HUD ────────────────────────────────────────────────
            ConfigCategory hud = builder.getOrCreateCategory(Text.literal("HUD"));

            hud.addEntry(eb.startBooleanToggle(Text.literal("TPS & Ping HUD"), cfg.hudTpsEnabled)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Show server TPS and your ping. Drag it while no screen is open."))
                .setSaveConsumer(v -> cfg.hudTpsEnabled = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Text.literal("FPS"), cfg.hudFpsEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Show current FPS in the HUD."))
                .setSaveConsumer(v -> cfg.hudFpsEnabled = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Text.literal("IRL Clock"), cfg.hudClockEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Show real-world time in the HUD."))
                .setSaveConsumer(v -> cfg.hudClockEnabled = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Text.literal("12-Hour Clock"), cfg.hudClock12Hour)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Show the clock in 12-hour format (hh:mm:ss AM/PM) instead of 24-hour."))
                .setSaveConsumer(v -> cfg.hudClock12Hour = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Text.literal("HUD Edit Mode (drag with mouse)"), cfg.hudEditMode)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Turn this on, close the menu, then click-and-drag any HUD element to\nreposition it — a banner shows at the top of the screen while it's\nactive as a reminder. Off by default so a normal left-click during\ngameplay can never accidentally drag a HUD. Also toggleable in-game\nwith the HUD Edit Mode keybind."))
                .setSaveConsumer(v -> cfg.hudEditMode = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Text.literal("Show Border When Unlocked"), cfg.hudBorderEnabled)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Draw a colored border around the HUD when it is unlocked and draggable."))
                .setSaveConsumer(v -> cfg.hudBorderEnabled = v)
                .build());

            hud.addEntry(eb.startColorField(Text.literal("Border Color"), cfg.hudBorderColor)
                .setDefaultValue(0xFFFFFF)
                .setTooltip(Text.literal("Color of the HUD border shown when the HUD is unlocked."))
                .setSaveConsumer(v -> cfg.hudBorderColor = v)
                .build());

            hud.addEntry(eb.startIntSlider(Text.literal("HUD Text Alpha"), cfg.hudAlpha, 0, 255)
                .setDefaultValue(255)
                .setTooltip(Text.literal("Transparency of all HUD text. 255 = fully opaque, 0 = invisible."))
                .setSaveConsumer(v -> cfg.hudAlpha = v)
                .build());

            hud.addEntry(eb.startIntSlider(Text.literal("Ping Update Interval (ticks)"), cfg.hudPingIntervalTicks, 5, 200)
                .setDefaultValue(40)
                .setTooltip(Text.literal("How often the ping shown in the HUD is re-measured (20 ticks = 1\nsecond). Lower = more up-to-date but sends more ping requests."))
                .setSaveConsumer(v -> cfg.hudPingIntervalTicks = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Text.literal("Held Item HUD"), cfg.heldItemHudEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Draws the currently-held item near the crosshair with the same\nwhite top-down cooldown wipe vanilla draws over hotbar slots\n(SkyBlock items like the Artisanal/Runaan's Bow use this same vanilla\ncooldown system for their ability) — readable without glancing down\nat the hotbar. Drag it while HUD Edit Mode is on."))
                .setSaveConsumer(v -> cfg.heldItemHudEnabled = v)
                .build());

            hud.addEntry(eb.startFloatField(Text.literal("Held Item HUD Scale"), cfg.heldItemHudScale)
                .setDefaultValue(2.0f)
                .setTooltip(Text.literal("Size multiplier for the Held Item HUD. 1.0 = native 16px item size."))
                .setSaveConsumer(v -> cfg.heldItemHudScale = Math.max(0.25f, v))
                .build());

            hud.addEntry(eb.startBooleanToggle(Text.literal("Cooldown Timers HUD"), cfg.cooldownTimersHudEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Separate widget listing EVERY item currently on a vanilla cooldown\n(not just the held one) with its remaining time, e.g. \"Runaan's Bow:\n2.3s\" — picks up whatever's actually on cooldown automatically, no\nwatch list needed. Drag it while HUD Edit Mode is on."))
                .setSaveConsumer(v -> cfg.cooldownTimersHudEnabled = v)
                .build());

            hud.addEntry(eb.startFloatField(Text.literal("Cooldown Timers HUD Scale"), cfg.cooldownTimersHudScale)
                .setDefaultValue(1.0f)
                .setTooltip(Text.literal("Size multiplier for the Cooldown Timers HUD. 1.0 = normal size."))
                .setSaveConsumer(v -> cfg.cooldownTimersHudScale = Math.max(0.25f, v))
                .build());

            hud.addEntry(eb.startColorField(Text.literal("Good Color"), cfg.hudColorGood)
                .setDefaultValue(0x55FF55)
                .setTooltip(Text.literal("Color for good TPS (≥18) and low ping (<80ms)."))
                .setSaveConsumer(v -> cfg.hudColorGood = v)
                .build());

            hud.addEntry(eb.startColorField(Text.literal("Warn Color"), cfg.hudColorWarn)
                .setDefaultValue(0xFFFF55)
                .setTooltip(Text.literal("Color for medium TPS (14–18) and medium ping (80–150ms)."))
                .setSaveConsumer(v -> cfg.hudColorWarn = v)
                .build());

            hud.addEntry(eb.startColorField(Text.literal("Bad Color"), cfg.hudColorBad)
                .setDefaultValue(0xFF5555)
                .setTooltip(Text.literal("Color for bad TPS (<14) and high ping (>150ms)."))
                .setSaveConsumer(v -> cfg.hudColorBad = v)
                .build());

            hud.addEntry(eb.startColorField(Text.literal("Unknown Ping Color"), cfg.hudColorUnknown)
                .setDefaultValue(0xAAAAAA)
                .setTooltip(Text.literal("Color shown when ping is unavailable."))
                .setSaveConsumer(v -> cfg.hudColorUnknown = v)
                .build());

            hud.addEntry(eb.startIntField(Text.literal("HUD X"), cfg.hudTpsX)
                .setDefaultValue(5)
                .setTooltip(Text.literal("Horizontal position (drag in-game to reposition)."))
                .setSaveConsumer(v -> cfg.hudTpsX = Math.max(0, v))
                .build());

            hud.addEntry(eb.startIntField(Text.literal("HUD Y"), cfg.hudTpsY)
                .setDefaultValue(5)
                .setTooltip(Text.literal("Vertical position (drag in-game to reposition)."))
                .setSaveConsumer(v -> cfg.hudTpsY = Math.max(0, v))
                .build());

            // ── Menu Throttle Detection ──────────────────────────────────────
            ConfigCategory throttle = builder.getOrCreateCategory(Text.literal("Menu Throttle"));

            throttle.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.menuThrottleDetectionEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Detects Hypixel's \"This menu has been throttled! Please slow down\"\nchat message. This is a server-side rate limit — a mod can't make\nmenus update faster, so this only reacts to it (alert + optional\nauto-close) instead of leaving you looking at a frozen, unresponsive\nmenu."))
                .setSaveConsumer(v -> cfg.menuThrottleDetectionEnabled = v)
                .build());

            throttle.addEntry(eb.startBooleanToggle(Text.literal("Auto-Close Menu"), cfg.menuThrottleAutoClose)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Automatically close the current menu when a throttle is detected,\ninstead of leaving it open and unresponsive."))
                .setSaveConsumer(v -> cfg.menuThrottleAutoClose = v)
                .build());

            throttle.addEntry(eb.startBooleanToggle(Text.literal("Sound"), cfg.menuThrottleSound)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Play a short sound when a throttle is detected."))
                .setSaveConsumer(v -> cfg.menuThrottleSound = v)
                .build());

            throttle.addEntry(eb.startIntSlider(Text.literal("Sound Volume (%)"), cfg.menuThrottleSoundVolumePercent, 0, 200)
                .setDefaultValue(60)
                .setTooltip(Text.literal("100 = normal, 200 = double amplitude. Applies whether Sound Volume\nOverride below is on or off."))
                .setSaveConsumer(v -> cfg.menuThrottleSoundVolumePercent = v)
                .build());

            throttle.addEntry(eb.startBooleanToggle(Text.literal("Sound Volume Override"), cfg.menuThrottleSoundOverrideVolume)
                .setDefaultValue(false)
                .setTooltip(Text.literal("ON: plays through a separate audio path entirely, bypassing\nMinecraft's own volume sliders — only your OS's output volume\napplies. Also enables Custom Sound File below.\nOFF: normal in-game sound, respects your Minecraft volume settings."))
                .setSaveConsumer(v -> cfg.menuThrottleSoundOverrideVolume = v)
                .build());

            throttle.addEntry(eb.startTextField(Text.literal("Custom Sound File"), cfg.menuThrottleSoundFile)
                .setDefaultValue("")
                .setTooltip(Text.literal("Only used when Sound Volume Override is ON. Full path to a sound file\non your PC (WAV/AU/AIFF — not MP3). Leave empty for the built-in beep."))
                .setSaveConsumer(v -> cfg.menuThrottleSoundFile = v)
                .build());

            throttle.addEntry(eb.startDoubleField(Text.literal("Cooldown (seconds)"), cfg.menuThrottleCooldownSec)
                .setDefaultValue(5.0)
                .setTooltip(Text.literal("How long to treat the menu as still throttled after detecting it —\napproximate, Hypixel doesn't publicly document the actual cooldown."))
                .setSaveConsumer(v -> cfg.menuThrottleCooldownSec = Math.max(0.5, v))
                .build());

            // ── Teleport/Camera Test Guard ──────────────────────────────
            ConfigCategory teleportGuard = builder.getOrCreateCategory(Text.literal("Teleport/Camera Test Guard"));

            teleportGuard.addEntry(eb.startTextDescription(Text.literal(
                "Hypixel staff (and anti-cheat generally) sometimes test a suspected macro/killaura " +
                "user by forcibly snapping their camera or position — a real player notices and reacts; " +
                "a bot on autopilot keeps going, which is the tell that gets people banned. That snap " +
                "arrives over the exact same packet as an ordinary teleport or respawn, so there's no " +
                "way to tell a real check apart from a normal one — this treats every server-forced " +
                "reposition as \"better safe than sorry.\"")).build());

            teleportGuard.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.teleportGuardEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Whenever the server forcibly sets your position/look, briefly force off\nevery feature listed below and alert you, so a manual check catches\nyou looking normal rather than mid-autopilot."))
                .setSaveConsumer(v -> cfg.teleportGuardEnabled = v)
                .build());

            teleportGuard.addEntry(eb.startIntSlider(Text.literal("Pause Duration (ticks)"), cfg.teleportGuardPauseTicks, 20, 400)
                .setDefaultValue(100)
                .setTooltip(Text.literal("How long automation stays force-disabled after a reposition (20 ticks\n= 1 second). Retriggers/extends if another reposition happens before\nthis runs out, so a series of checks keeps everything paused throughout."))
                .setSaveConsumer(v -> cfg.teleportGuardPauseTicks = v)
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Text.literal("Alert"), cfg.teleportGuardAlert)
                .setDefaultValue(true)
                .setTooltip(Text.literal("A flashing on-screen \"UR BEING MACRO CHECKED\" title/subtitle, a\nbanner for the whole pause duration, and a chat message —\ndeliberately hard to miss, since the point is making sure you\nactually notice."))
                .setSaveConsumer(v -> cfg.teleportGuardAlert = v)
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Text.literal("Alert Sound"), cfg.teleportGuardSound)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Plays a local-only alert bell (never broadcast to the server or other\nplayers) the instant a reposition happens."))
                .setSaveConsumer(v -> cfg.teleportGuardSound = v)
                .build());

            teleportGuard.addEntry(eb.startIntSlider(Text.literal("Sound Volume (%)"), cfg.teleportGuardSoundVolumePercent, 0, 200)
                .setDefaultValue(100)
                .setTooltip(Text.literal("100 = normal, 200 = double amplitude. Applies whether Sound Volume\nOverride below is on or off — on the normal path this is Minecraft's\nown volume argument; on the override path it's a decibel gain\napplied directly to the audio."))
                .setSaveConsumer(v -> cfg.teleportGuardSoundVolumePercent = v)
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Text.literal("Sound Volume Override"), cfg.teleportGuardSoundOverrideVolume)
                .setDefaultValue(true)
                .setTooltip(Text.literal("ON (default): plays through a separate audio path entirely,\nbypassing Minecraft's own volume sliders (Master/Blocks/etc.) — only\nyour OS's output volume applies, so this alert stays as attention-\ngrabbing as possible regardless of your in-game audio settings. Also\nenables Custom Sound File below.\nOFF: normal in-game sound, respects your Minecraft volume settings."))
                .setSaveConsumer(v -> cfg.teleportGuardSoundOverrideVolume = v)
                .build());

            teleportGuard.addEntry(eb.startTextField(Text.literal("Custom Sound File"), cfg.teleportGuardSoundFile)
                .setDefaultValue("")
                .setTooltip(Text.literal("Only used when Sound Volume Override is ON. Full path to a sound file\non your PC (WAV/AU/AIFF — not MP3). Leave empty for the built-in beep.\nInvalid/missing files silently fall back to the built-in beep."))
                .setSaveConsumer(v -> cfg.teleportGuardSoundFile = v)
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Text.literal("Suppress After Recent Action"), cfg.teleportGuardSuppressAfterAction)
                .setDefaultValue(true)
                .setTooltip(Text.literal("SkyBlock abilities (Ender Pearl, Aspect of the End, Wither Impact,\nwarp scrolls, ...) reposition you over the exact same packet a real\nstaff check uses. ON skips triggering if you recently right-clicked\na held item matching the list below — deliberately scoped to a\nspecific item, NOT any right-click/attack at all, since ordinary\nmining/combat has nothing to do with teleporting and shouldn't be\nable to suppress a real check."))
                .setSaveConsumer(v -> cfg.teleportGuardSuppressAfterAction = v)
                .build());

            teleportGuard.addEntry(eb.startStrList(Text.literal("Action Item Patterns"), new java.util.ArrayList<>(cfg.teleportGuardActionItemPatterns))
                .setDefaultValue(new java.util.ArrayList<>(java.util.Arrays.asList(
                    "ender pearl", "aspect of the end", "wither impact", "spirit leap", "rift prism",
                    "warp scroll", "personal teleporter", "portable ender chest", "grappling hook")))
                .setTooltip(Text.literal("Held-item name patterns (case-insensitive substring) that count as a\nself-triggered teleport ability for Suppress After Recent Action\nabove. Add your own if a teleport item you use isn't already listed."))
                .setSaveConsumer(v -> cfg.teleportGuardActionItemPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startStrList(Text.literal("Action Command Patterns"), new java.util.ArrayList<>(cfg.teleportGuardActionCommandPatterns))
                .setDefaultValue(new java.util.ArrayList<>(java.util.Arrays.asList("warp")))
                .setTooltip(Text.literal("Typed-command patterns (case-insensitive substring, no leading\nslash) that count as a self-triggered teleport — covers island warp\ncommands and similar, which right-clicking an item can't catch."))
                .setSaveConsumer(v -> cfg.teleportGuardActionCommandPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startStrList(Text.literal("Action NPC Patterns"), new java.util.ArrayList<>(cfg.teleportGuardActionNpcPatterns))
                .setDefaultValue(new java.util.ArrayList<>())
                .setTooltip(Text.literal("NPC name patterns (case-insensitive substring) that count as a\nself-triggered teleport when right-clicked — covers fast-travel NPCs\nand similar, which right-clicking a held item can't catch. Empty by\ndefault (no generic name every server/area shares) — add the\nspecific NPC's name once you hit a false positive from it."))
                .setSaveConsumer(v -> cfg.teleportGuardActionNpcPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Text.literal("Suppress On Teleport Pad"), cfg.teleportGuardSuppressOnPad)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Teleport pads (Crystal Hollows/Dwarven Mines fast travel, private\nisland warp pads, ...) are walked onto, not right-clicked, so the\naction-item check above can't catch them. ON skips triggering if you\nwere standing on a block matching Pad Block Patterns below."))
                .setSaveConsumer(v -> cfg.teleportGuardSuppressOnPad = v)
                .build());

            teleportGuard.addEntry(eb.startStrList(Text.literal("Pad Block Patterns"), new java.util.ArrayList<>(cfg.teleportGuardPadBlockPatterns))
                .setDefaultValue(new java.util.ArrayList<>(java.util.Arrays.asList("end_portal_frame")))
                .setTooltip(Text.literal("Block name/id patterns (case-insensitive) that count as a teleport\npad's surface for Suppress On Teleport Pad above. Defaults to\nend_portal_frame — Hypixel commonly builds pads from that block, just\nreskinned. Add more if a specific pad uses something else (F3 + look\nat the block to find its id)."))
                .setSaveConsumer(v -> cfg.teleportGuardPadBlockPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Text.literal("Suppress On Bedrock"), cfg.teleportGuardSuppressOnBedrock)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Some farming setups use a bedrock floor/platform. OFF by default —\nbedrock is common enough elsewhere (world borders, spawn platforms,\nobsidian generators) that blanket-matching it isn't always wanted.\nUses the same arrival-based suppression as pad blocks, so idling on\nbedrock doesn't create a permanent blind spot against a real check."))
                .setSaveConsumer(v -> cfg.teleportGuardSuppressOnBedrock = v)
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Text.literal("Warn On Mining Island"), cfg.teleportGuardWarnOnMiningIsland)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Nags once per arrival if Teleport Guard isn't live and you've just\nentered a mining island — matched against the sidebar scoreboard\ntext, same as Tool Swap's area filter."))
                .setSaveConsumer(v -> cfg.teleportGuardWarnOnMiningIsland = v)
                .build());

            teleportGuard.addEntry(eb.startStrList(Text.literal("Mining Island Patterns"), new java.util.ArrayList<>(cfg.teleportGuardMiningIslandPatterns))
                .setDefaultValue(new java.util.ArrayList<>(java.util.Arrays.asList(
                    "gold mine", "deep caverns", "dwarven mines", "crystal hollows", "mining islands", "glacite")))
                .setTooltip(Text.literal("Sidebar text patterns (case-insensitive) that count as being on a\nmining island for Warn On Mining Island above."))
                .setSaveConsumer(v -> cfg.teleportGuardMiningIslandPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Text.literal("Warn On Farming Island"), cfg.teleportGuardWarnOnFarmingIsland)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Nags once per arrival if Teleport Guard isn't live and you've just\nentered a farming island (the Garden by default) — matched against\nthe sidebar scoreboard text."))
                .setSaveConsumer(v -> cfg.teleportGuardWarnOnFarmingIsland = v)
                .build());

            teleportGuard.addEntry(eb.startStrList(Text.literal("Farming Island Patterns"), new java.util.ArrayList<>(cfg.teleportGuardFarmingIslandPatterns))
                .setDefaultValue(new java.util.ArrayList<>(java.util.Arrays.asList("the garden")))
                .setTooltip(Text.literal("Sidebar text patterns (case-insensitive) that count as being on a\nfarming island for Warn On Farming Island above."))
                .setSaveConsumer(v -> cfg.teleportGuardFarmingIslandPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Text.literal("Only On Certain Islands"), cfg.teleportGuardOnlyOnCertainIslands)
                .setDefaultValue(false)
                .setTooltip(Text.literal("OFF (default): the guard is active everywhere once enabled above.\nON: the whole guard — suppression, alerts, force-disable, everything\n— only actually runs while you're on an island matching Active\nIsland Patterns below; anywhere else it behaves as if disabled.\nAn EMPTY pattern list is treated as no restriction (stays active\neverywhere), so turning this on alone can't silently disable\nprotection."))
                .setSaveConsumer(v -> cfg.teleportGuardOnlyOnCertainIslands = v)
                .build());

            teleportGuard.addEntry(eb.startStrList(Text.literal("Active Island Patterns"), new java.util.ArrayList<>(cfg.teleportGuardActiveIslandPatterns))
                .setDefaultValue(new java.util.ArrayList<>())
                .setTooltip(Text.literal("Sidebar text patterns (case-insensitive) the guard is restricted to\nwhen Only On Certain Islands above is ON. Empty = no restriction."))
                .setSaveConsumer(v -> cfg.teleportGuardActiveIslandPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startIntSlider(Text.literal("Suppression Window (ticks)"), cfg.teleportGuardSuppressWindowTicks, 1, 200)
                .setDefaultValue(4)
                .setTooltip(Text.literal("How long after a matching right-click/pad a reposition still counts\nas self-triggered (20 ticks = 1 second) — does NOT apply to respawn,\nsee Respawn Suppression Window below. Kept tight by default — the\nclick/pad detection is event-based now (not tick-polled), so this\nmainly just needs to cover the packet round-trip, not generous timing\nslack. Live-tested (SSBUX) down to 4 ticks (~0.2s) as the lowest value\nthat still reliably suppresses. Raise it if a slow-traveling ability\n(e.g. a far-thrown Ender Pearl) still slips through."))
                .setSaveConsumer(v -> cfg.teleportGuardSuppressWindowTicks = v)
                .build());

            teleportGuard.addEntry(eb.startIntSlider(Text.literal("Respawn Suppression Window (ticks)"), cfg.teleportGuardRespawnSuppressWindowTicks, 1, 400)
                .setDefaultValue(200)
                .setTooltip(Text.literal("How long after health hits 0 a reposition still counts as self-\ntriggered — armed from the moment of death itself (SkyBlock's custom\ncombat system means that's the only reliable signal), not just an\nactual respawn packet, so this needs to span the whole death screen\n-> respawn -> world-load sequence, not just the last leg of it."))
                .setSaveConsumer(v -> cfg.teleportGuardRespawnSuppressWindowTicks = v)
                .build());

            java.util.function.BiConsumer<String, String> teleportGuardDisableToggle = (label, key) ->
                teleportGuard.addEntry(eb.startBooleanToggle(Text.literal(label), cfg.teleportGuardForceDisableKeys.contains(key))
                    .setDefaultValue(false)
                    .setSaveConsumer(v -> {
                        if (v) { if (!cfg.teleportGuardForceDisableKeys.contains(key)) cfg.teleportGuardForceDisableKeys.add(key); }
                        else cfg.teleportGuardForceDisableKeys.remove(key);
                    })
                    .build());

            teleportGuardDisableToggle.accept("Tool Swap", "toolswap.enabled");
            teleportGuardDisableToggle.accept("Weapon Swap", "toolswap.weapon_enabled");
            teleportGuardDisableToggle.accept("Auto Deploy", "autodeploy.enabled");

            // ── No Break ──────────────────────────────────────────────────────
            ConfigCategory noBreak = builder.getOrCreateCategory(Text.literal("No Break"));

            noBreak.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.noBreakEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Prevent left-click mining of blocks not in your list. Toggle with the\n½ key."))
                .setSaveConsumer(v -> cfg.noBreakEnabled = v)
                .build());

            noBreak.addEntry(eb.startBooleanToggle(Text.literal("Whitelist Mode"), cfg.noBreakWhitelist)
                .setDefaultValue(true)
                .setTooltip(Text.literal("ON = only listed blocks can be broken.\nOFF = listed blocks cannot be broken (blacklist)."))
                .setSaveConsumer(v -> cfg.noBreakWhitelist = v)
                .build());

            noBreak.addEntry(eb.startStrList(Text.literal("Always-Protected Blocks"), new ArrayList<>(cfg.noBreakBlocks))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Text.literal("Blocks that can NEVER be broken regardless of what tool you hold.\nSubstring patterns matched against block registry IDs.\nAliases: mithril, titanium, gemstone\n\nExamples:\n  stained_glass\n  mithril\n  titanium\n  gemstone"))
                .setSaveConsumer(v -> cfg.noBreakBlocks = new ArrayList<>(v))
                .build());

            noBreak.addEntry(eb.startStrList(Text.literal("Per-Tool Rules"), new ArrayList<>(cfg.noBreakRules))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Text.literal("One rule per line. Two formats:\n\nNew: toolPattern W|B block1, block2, ...\n  W = whitelist: only protect the listed blocks when holding this tool\n    B = blacklist: protect ALL blocks EXCEPT the listed ones when\n  holding this tool\n\nLegacy: blockPattern toolPattern\n  (still works — protects that block when holding that tool)\n\nExamples:\n  Pickonimbus W stained_glass, prismarine, mithril\n  Drill B dirt, stone, gravel\n  mithril Pickonimbus"))
                .setSaveConsumer(v -> cfg.noBreakRules = new ArrayList<>(v))
                .build());

            // ── No Interact ───────────────────────────────────────────────────
            ConfigCategory noInt = builder.getOrCreateCategory(Text.literal("No Interact"));

            noInt.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.noInteractEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Prevent right-click interactions with blocks/entities/items."))
                .setSaveConsumer(v -> cfg.noInteractEnabled = v)
                .build());

            noInt.addEntry(eb.startBooleanToggle(Text.literal("Block Use (Right-Click)"), cfg.noInteractPreventUse)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Prevent right-clicking blocks not in the list (chests, buttons, etc.)."))
                .setSaveConsumer(v -> cfg.noInteractPreventUse = v)
                .build());

            noInt.addEntry(eb.startBooleanToggle(Text.literal("Prevent Ability (All Right-Click)"), cfg.noInteractPreventAbility)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Cancel ALL right-click actions while holding a matching tool — block\nuse, entity interact, and item use (pickaxe abilities etc.). Ignores\nblock list; use Tool Filter to control which tools trigger this."))
                .setSaveConsumer(v -> cfg.noInteractPreventAbility = v)
                .build());

            noInt.addEntry(eb.startBooleanToggle(Text.literal("Whitelist Mode"), cfg.noInteractWhitelist)
                .setDefaultValue(true)
                .setTooltip(Text.literal("ON = only listed blocks can be right-clicked.\nOFF = listed blocks cannot be right-clicked (blacklist)."))
                .setSaveConsumer(v -> cfg.noInteractWhitelist = v)
                .build());

            noInt.addEntry(eb.startStrList(Text.literal("Always-Blocked Blocks"), new ArrayList<>(cfg.noInteractBlocks))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Text.literal("Blocks that can NEVER be right-clicked regardless of what tool you hold.\nSubstring patterns matched against block registry IDs.\nAliases: mithril, titanium, gemstone\n\nExamples:\n  chest\n  button\n  mithril"))
                .setSaveConsumer(v -> cfg.noInteractBlocks = new ArrayList<>(v))
                .build());

            noInt.addEntry(eb.startStrList(Text.literal("Per-Tool Rules"), new ArrayList<>(cfg.noInteractRules))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Text.literal("One rule per line. Two formats:\n\nNew: toolPattern W|B block1, block2, ...\n    W = whitelist: only block right-click on the listed blocks when\n  holding this tool\n    B = blacklist: block right-click on ALL blocks EXCEPT the listed\n  ones\n\nLegacy: blockPattern toolPattern\n  (still works)\n\nExamples:\n  Pickonimbus W chest, crafting_table\n  chest Pickonimbus"))
                .setSaveConsumer(v -> cfg.noInteractRules = new ArrayList<>(v))
                .build());

            // ── Tool Swap ─────────────────────────────────────────────────────
            ConfigCategory swap = builder.getOrCreateCategory(Text.literal("Tool Swap"));

            swap.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.toolSwapEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Automatically switch to the right tool when looking at a matching block.\nBind a key to toggle on/off. Also toggleable via /ssbu toolswap."))
                .setSaveConsumer(v -> cfg.toolSwapEnabled = v)
                .build());

            swap.addEntry(eb.startBooleanToggle(Text.literal("Prevent Swap on Weapon"), cfg.toolSwapPreventOnWeapon)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Do not swap while holding a sword, bow, crossbow, or trident.\nUseful to avoid accidentally swapping off a weapon mid-combat."))
                .setSaveConsumer(v -> cfg.toolSwapPreventOnWeapon = v)
                .build());

            swap.addEntry(eb.startBooleanToggle(Text.literal("Wildcard Matching"), cfg.toolSwapWildcard)
                .setDefaultValue(true)
                .setTooltip(Text.literal("ON = patterns match any substring of the block/item ID or display name.\nOFF = exact match required (namespace optional for minecraft: items)."))
                .setSaveConsumer(v -> cfg.toolSwapWildcard = v)
                .build());

            swap.addEntry(eb.startBooleanToggle(Text.literal("Only When Breaking"), cfg.toolSwapOnlyBreaking)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Only swap while left-click (mining) is held."))
                .setSaveConsumer(v -> cfg.toolSwapOnlyBreaking = v)
                .build());

            swap.addEntry(eb.startBooleanToggle(Text.literal("Only When Crouching"), cfg.toolSwapOnlyCrouching)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Only swap while sneaking (Shift)."))
                .setSaveConsumer(v -> cfg.toolSwapOnlyCrouching = v)
                .build());

            swap.addEntry(eb.startBooleanToggle(Text.literal("Pause Mining on Swap"), cfg.toolSwapPauseMining)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Cancel block-break progress for 1 tick when a tool swap occurs.\nPrevents accidentally chipping a block with the wrong tool right as\nyou swap."))
                .setSaveConsumer(v -> cfg.toolSwapPauseMining = v)
                .build());

            swap.addEntry(eb.startStrList(Text.literal("Swap Rules"), new ArrayList<>(cfg.toolSwapRules))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Text.literal("One rule per line:  <block_pattern> <tool_pattern> [area_filter]\n\nBlock aliases:\n  mithril  → gray wool + cyan terracotta + light blue wool\n  titanium → polished diorite\n  gemstone → matches all gemstone blocks by name\n\nExamples:\n  mithril mithril_pickaxe\n  titanium drill\n  gemstone drill\n  mithril mithril_pickaxe mines_of_divan\n\nPatterns are case-insensitive substrings. Underscores = spaces."))
                .setSaveConsumer(v -> cfg.toolSwapRules = new ArrayList<>(v))
                .build());

            swap.addEntry(eb.startBooleanToggle(Text.literal("Pickobulus Override"), cfg.toolSwapPickobulusOverride)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Only affects Tool Swap Rules whose tool token exactly matches\nPickobulus Pattern below (e.g. \"gemstone pickobulus\") — for those\nrules only, while a Pickobulus in your hotbar is off cooldown, ignore\nOnly When Breaking/Crouching, and look out to Pickobulus Range instead\nof normal reach. This does NOT make any block swap to Pickobulus on\nits own — you need a rule that targets it. Detects \"ready\" via\nvanilla's item cooldown display; if Pickobulus doesn't use that, this\nwill always read ready."))
                .setSaveConsumer(v -> cfg.toolSwapPickobulusOverride = v)
                .build());

            swap.addEntry(eb.startTextField(Text.literal("Pickobulus Pattern"), cfg.toolSwapPickobulusPattern)
                .setDefaultValue("pickobulus")
                .setTooltip(Text.literal("Item pattern used to find Pickobulus in your hotbar, and to identify\nwhich Tool Swap Rules target it (the rule's tool token must match this\nexactly)."))
                .setSaveConsumer(v -> cfg.toolSwapPickobulusPattern = v)
                .build());

            swap.addEntry(eb.startDoubleField(Text.literal("Pickobulus Range"), cfg.toolSwapPickobulusRange)
                .setDefaultValue(18.0)
                .setTooltip(Text.literal("How far to look for a matching block when the Pickobulus override is\nactive."))
                .setSaveConsumer(v -> cfg.toolSwapPickobulusRange = Math.max(1.0, v))
                .build());

            // ── Mining Stall Detection ───────────────────────────────────────
            ConfigCategory stall = builder.getOrCreateCategory(Text.literal("Mining Stall Detection"));

            stall.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.miningStallDetectionEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("While attack is continuously held on the same block, if it hasn't\nactually broken after a while, briefly abort mining instead of\ngrinding indefinitely. Releasing attack (or aiming elsewhere) resets\nit — it never fires right after a fresh press."))
                .setSaveConsumer(v -> cfg.miningStallDetectionEnabled = v)
                .build());

            stall.addEntry(eb.startIntSlider(Text.literal("Stall Detect Ticks"), cfg.miningStallTicks, 1, 200)
                .setDefaultValue(40)
                .setTooltip(Text.literal("Ticks (20/sec) of holding attack on the same block without it\nbreaking before it's considered stalled."))
                .setSaveConsumer(v -> cfg.miningStallTicks = Math.max(1, v))
                .build());

            stall.addEntry(eb.startIntSlider(Text.literal("Stall Pause Ticks"), cfg.miningStallPauseTicks, 1, 100)
                .setDefaultValue(10)
                .setTooltip(Text.literal("How long to suppress mining after a stall is detected."))
                .setSaveConsumer(v -> cfg.miningStallPauseTicks = Math.max(1, v))
                .build());

            stall.addEntry(eb.startBooleanToggle(Text.literal("Stall Sound"), cfg.miningStallSound)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Play a short sound when a mining stall is detected."))
                .setSaveConsumer(v -> cfg.miningStallSound = v)
                .build());

            stall.addEntry(eb.startIntSlider(Text.literal("Stall Sound Volume (%)"), cfg.miningStallSoundVolumePercent, 0, 200)
                .setDefaultValue(60)
                .setTooltip(Text.literal("100 = normal, 200 = double amplitude. Applies whether Stall Sound\nVolume Override below is on or off."))
                .setSaveConsumer(v -> cfg.miningStallSoundVolumePercent = v)
                .build());

            stall.addEntry(eb.startBooleanToggle(Text.literal("Stall Sound Volume Override"), cfg.miningStallSoundOverrideVolume)
                .setDefaultValue(false)
                .setTooltip(Text.literal("ON: plays through a separate audio path entirely, bypassing\nMinecraft's own volume sliders — only your OS's output volume\napplies. Also enables Stall Custom Sound File below.\nOFF: normal in-game sound, respects your Minecraft volume settings."))
                .setSaveConsumer(v -> cfg.miningStallSoundOverrideVolume = v)
                .build());

            stall.addEntry(eb.startTextField(Text.literal("Stall Custom Sound File"), cfg.miningStallSoundFile)
                .setDefaultValue("")
                .setTooltip(Text.literal("Only used when Stall Sound Volume Override is ON. Full path to a\nsound file on your PC (WAV/AU/AIFF — not MP3). Leave empty for the\nbuilt-in beep."))
                .setSaveConsumer(v -> cfg.miningStallSoundFile = v)
                .build());

            stall.addEntry(eb.startBooleanToggle(Text.literal("Stall Counter"), cfg.miningStallCounter)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Show an action bar message with a running count each time a stall is\ndetected."))
                .setSaveConsumer(v -> cfg.miningStallCounter = v)
                .build());

            stall.addEntry(eb.startBooleanToggle(Text.literal("Stall Counter HUD"), cfg.miningStallHudEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Show a small always-on HUD box with the running stall count, instead\nof (or alongside) the action bar message. Turn on HUD Edit Mode (in\nthe HUD category) to drag it."))
                .setSaveConsumer(v -> cfg.miningStallHudEnabled = v)
                .build());

            stall.addEntry(eb.startStrList(Text.literal("Stall Per-Block Ticks"), new ArrayList<>(cfg.miningStallBlockOverrides))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Text.literal("Some blocks legitimately take longer to actually break than others\n(harder blocks, deliberately-slower tools) — override the global\nStall Detect Ticks for specific blocks instead of triggering too\nearly on all of them.\n\nFormat: blockPattern ticks (first match wins, falls back to Stall\nDetect Ticks otherwise)\n\nExamples:\n  obsidian 100\n  mithril 60"))
                .setSaveConsumer(v -> cfg.miningStallBlockOverrides = new ArrayList<>(v))
                .build());

            stall.addEntry(eb.startStrList(Text.literal("Stall Ignore Blocks"), new ArrayList<>(cfg.miningStallIgnoreBlocks))
                .setDefaultValue(new ArrayList<>(Arrays.asList("torch")))
                .setTooltip(Text.literal("Blocks stall detection never watches at all, regardless of any\nthreshold — for blocks that aren't really \"mined\" for progress but\ncan still get held-left-click aimed at them for a long time as part\nof normal, intentional gameplay (e.g. torches during the Crystal\nHollows Puzzler's memory puzzle). Defaults to torch."))
                .setSaveConsumer(v -> cfg.miningStallIgnoreBlocks = new ArrayList<>(v))
                .build());

            // ── Creeper Warning ───────────────────────────────────────────────
            ConfigCategory creeperWarning = builder.getOrCreateCategory(Text.literal("Creeper Warning"));

            creeperWarning.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.creeperWarningEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Warns (sound + optional chat message) the first time a Creeper comes\nwithin range — useful in mining spots (e.g. the gunpowder-heavy\nmines) where one can silently walk up next to you. Warns once per\ncreeper; it can warn again about the same one if it leaves range and\ncomes back."))
                .setSaveConsumer(v -> cfg.creeperWarningEnabled = v)
                .build());

            creeperWarning.addEntry(eb.startDoubleField(Text.literal("Warning Range"), cfg.creeperWarningRange)
                .setDefaultValue(10.0)
                .setTooltip(Text.literal("Blocks. A Creeper within this distance of you triggers the warning."))
                .setSaveConsumer(v -> cfg.creeperWarningRange = Math.max(1.0, v))
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Text.literal("Chat Alert"), cfg.creeperWarningAlert)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Show a chat message when a Creeper triggers the warning, in addition\nto the sound."))
                .setSaveConsumer(v -> cfg.creeperWarningAlert = v)
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Text.literal("Warning Sound"), cfg.creeperWarningSound)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Play a sound when a Creeper triggers the warning."))
                .setSaveConsumer(v -> cfg.creeperWarningSound = v)
                .build());

            creeperWarning.addEntry(eb.startIntSlider(Text.literal("Warning Sound Volume (%)"), cfg.creeperWarningSoundVolumePercent, 0, 200)
                .setDefaultValue(100)
                .setTooltip(Text.literal("100 = normal, 200 = double amplitude. Applies whether Warning Sound\nVolume Override below is on or off."))
                .setSaveConsumer(v -> cfg.creeperWarningSoundVolumePercent = v)
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Text.literal("Warning Sound Volume Override"), cfg.creeperWarningSoundOverrideVolume)
                .setDefaultValue(false)
                .setTooltip(Text.literal("ON: plays through a separate audio path entirely, bypassing\nMinecraft's own volume sliders — only your OS's output volume\napplies. Also enables Warning Custom Sound File below.\nOFF: normal in-game sound, respects your Minecraft volume settings."))
                .setSaveConsumer(v -> cfg.creeperWarningSoundOverrideVolume = v)
                .build());

            creeperWarning.addEntry(eb.startTextField(Text.literal("Warning Custom Sound File"), cfg.creeperWarningSoundFile)
                .setDefaultValue("")
                .setTooltip(Text.literal("Only used when Warning Sound Volume Override is ON. Full path to a\nsound file on your PC (WAV/AU/AIFF — not MP3). Leave empty for the\nbuilt-in beep."))
                .setSaveConsumer(v -> cfg.creeperWarningSoundFile = v)
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Text.literal("Directional Sound"), cfg.creeperWarningDirectionalSound)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Plays the warning sound AT the creeper's actual position through\nMinecraft's own sound engine (real stereo pan/falloff toward it)\ninstead of a flat non-positional sound. Only possible while Warning\nSound Volume Override above is off — no effect while that's on."))
                .setSaveConsumer(v -> cfg.creeperWarningDirectionalSound = v)
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Text.literal("Require Ignited"), cfg.creeperWarningRequireIgnited)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Only warns once a creeper's fuse has actually started (a real,\nclient-synced flag, not a heuristic) — i.e. it's already close enough\nand already noticed you, seconds from exploding. Off by default\n(plain proximity)."))
                .setSaveConsumer(v -> cfg.creeperWarningRequireIgnited = v)
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Text.literal("Require Facing"), cfg.creeperWarningRequireFacing)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Only warns while a creeper is facing toward you (held for Facing\nTicks below) — Creepers don't expose a synced AI-target flag, so this\napproximates \"actively engaging me\" instead of just \"nearby\"."))
                .setSaveConsumer(v -> cfg.creeperWarningRequireFacing = v)
                .build());

            creeperWarning.addEntry(eb.startDoubleField(Text.literal("Facing Angle"), cfg.creeperWarningFacingAngleDegrees)
                .setDefaultValue(45.0)
                .setTooltip(Text.literal("How many degrees off-center still counts as \"facing you\", when\nRequire Facing above is on."))
                .setSaveConsumer(v -> cfg.creeperWarningFacingAngleDegrees = Math.max(0.0, Math.min(180.0, v)))
                .build());

            creeperWarning.addEntry(eb.startIntSlider(Text.literal("Facing Ticks"), cfg.creeperWarningFacingTicks, 0, 60)
                .setDefaultValue(10)
                .setTooltip(Text.literal("How many consecutive ticks the facing angle must hold before it\ncounts, when Require Facing above is on."))
                .setSaveConsumer(v -> cfg.creeperWarningFacingTicks = Math.max(0, v))
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Text.literal("Direction Arrow"), cfg.creeperWarningArrowEnabled)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Draws a small smoothly-rotating arrow around the crosshair pointing\ntoward every currently-matching creeper — accounts for looking\nup/down as well as left/right, not just a flat compass."))
                .setSaveConsumer(v -> cfg.creeperWarningArrowEnabled = v)
                .build());

            creeperWarning.addEntry(eb.startIntSlider(Text.literal("Direction Arrow Radius"), cfg.creeperWarningArrowRadius, 10, 200)
                .setDefaultValue(60)
                .setTooltip(Text.literal("Distance in pixels from the center of the screen the arrows are\ndrawn at."))
                .setSaveConsumer(v -> cfg.creeperWarningArrowRadius = v)
                .build());

            // ── Angry Mob Warning ────────────────────────────────────────────
            ConfigCategory angryMob = builder.getOrCreateCategory(Text.literal("Angry Mob Warning"));

            angryMob.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.angryMobWarningEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Same idea as Creeper Warning, generalized to ANY hostile mob type\n(zombies, skeletons, spiders, endermen, ...) — warns (sound + optional\nchat) the first time one starts targeting you, and draws a small\ndirectional arrow around the crosshair for every one currently doing\nso."))
                .setSaveConsumer(v -> cfg.angryMobWarningEnabled = v)
                .build());

            angryMob.addEntry(eb.startDoubleField(Text.literal("Warning Range"), cfg.angryMobWarningRange)
                .setDefaultValue(16.0)
                .setTooltip(Text.literal("Blocks. A targeting mob within this distance of you triggers the\nwarning and shows a directional arrow."))
                .setSaveConsumer(v -> cfg.angryMobWarningRange = Math.max(1.0, v))
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Text.literal("Chat Alert"), cfg.angryMobWarningAlert)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Show a chat message when a mob triggers the warning, in addition to\nthe sound."))
                .setSaveConsumer(v -> cfg.angryMobWarningAlert = v)
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Text.literal("Warning Sound"), cfg.angryMobWarningSound)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Play a sound when a mob triggers the warning."))
                .setSaveConsumer(v -> cfg.angryMobWarningSound = v)
                .build());

            angryMob.addEntry(eb.startIntSlider(Text.literal("Warning Sound Volume (%)"), cfg.angryMobWarningSoundVolumePercent, 0, 200)
                .setDefaultValue(100)
                .setTooltip(Text.literal("100 = normal, 200 = double amplitude. Applies whether Warning Sound\nVolume Override below is on or off."))
                .setSaveConsumer(v -> cfg.angryMobWarningSoundVolumePercent = v)
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Text.literal("Warning Sound Volume Override"), cfg.angryMobWarningSoundOverrideVolume)
                .setDefaultValue(false)
                .setTooltip(Text.literal("ON: plays through a separate audio path entirely, bypassing\nMinecraft's own volume sliders — only your OS's output volume\napplies. Also enables Warning Custom Sound File below.\nOFF: normal in-game sound, respects your Minecraft volume settings."))
                .setSaveConsumer(v -> cfg.angryMobWarningSoundOverrideVolume = v)
                .build());

            angryMob.addEntry(eb.startTextField(Text.literal("Warning Custom Sound File"), cfg.angryMobWarningSoundFile)
                .setDefaultValue("")
                .setTooltip(Text.literal("Only used when Warning Sound Volume Override is ON. Full path to a\nsound file on your PC (WAV/AU/AIFF — not MP3). Leave empty for the\nbuilt-in beep."))
                .setSaveConsumer(v -> cfg.angryMobWarningSoundFile = v)
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Text.literal("Directional Sound"), cfg.angryMobWarningDirectionalSound)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Plays the warning sound AT the mob's actual position through\nMinecraft's own sound engine (real stereo pan/falloff toward it)\ninstead of a flat non-positional sound. Only possible while Warning\nSound Volume Override above is off — no effect while that's on."))
                .setSaveConsumer(v -> cfg.angryMobWarningDirectionalSound = v)
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Text.literal("Direction Arrow"), cfg.angryMobWarningArrowEnabled)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Draws a small smoothly-rotating arrow around the crosshair pointing\ntoward every currently-targeting mob — accounts for looking up/down\nas well as left/right, not just a flat compass."))
                .setSaveConsumer(v -> cfg.angryMobWarningArrowEnabled = v)
                .build());

            angryMob.addEntry(eb.startIntSlider(Text.literal("Direction Arrow Radius"), cfg.angryMobWarningArrowRadius, 10, 200)
                .setDefaultValue(60)
                .setTooltip(Text.literal("Distance in pixels from the center of the screen the arrows are\ndrawn at."))
                .setSaveConsumer(v -> cfg.angryMobWarningArrowRadius = v)
                .build());

            angryMob.addEntry(eb.startDoubleField(Text.literal("Facing Angle"), cfg.angryMobWarningFacingAngleDegrees)
                .setDefaultValue(45.0)
                .setTooltip(Text.literal("How many degrees off-center still counts as \"facing you\", for mob\ntypes with no synced anger state (i.e. not Wolf/Bee/Zombified\nPiglin/Polar Bear)."))
                .setSaveConsumer(v -> cfg.angryMobWarningFacingAngleDegrees = Math.max(0.0, Math.min(180.0, v)))
                .build());

            angryMob.addEntry(eb.startIntSlider(Text.literal("Facing Ticks"), cfg.angryMobWarningFacingTicks, 0, 60)
                .setDefaultValue(10)
                .setTooltip(Text.literal("How many consecutive ticks the facing angle must hold before it\ncounts — filters out a momentary glance while wandering."))
                .setSaveConsumer(v -> cfg.angryMobWarningFacingTicks = Math.max(0, v))
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Text.literal("Exclude Invisible"), cfg.angryMobWarningExcludeInvisible)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Custom SkyBlock mobs are sometimes an invisible base entity with the\nreal visual appearance handled separately — warning about something\nthat isn't visibly there at all reads as a false positive even when\nthe underlying entity is technically real."))
                .setSaveConsumer(v -> cfg.angryMobWarningExcludeInvisible = v)
                .build());

            // ── Weapon Swap ───────────────────────────────────────────────────
            ConfigCategory weaponSwap = builder.getOrCreateCategory(Text.literal("Weapon Swap"));

            weaponSwap.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.toolSwapWeaponEnabled)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Automatically switch to the matching weapon when looking at a matching\nentity.\nToggle with the Numpad 0 key (rebindable in Controls)."))
                .setSaveConsumer(v -> cfg.toolSwapWeaponEnabled = v)
                .build());

            weaponSwap.addEntry(eb.startBooleanToggle(Text.literal("Wildcard Matching"), cfg.toolSwapWildcard)
                .setDefaultValue(true)
                .setTooltip(Text.literal("ON = entity and weapon patterns match any substring.\nOFF = exact match required.\nShared with Tool Swap wildcard setting."))
                .setSaveConsumer(v -> cfg.toolSwapWildcard = v)
                .build());

            weaponSwap.addEntry(eb.startBooleanToggle(Text.literal("Only When Breaking"), cfg.toolSwapWeaponOnlyBreaking)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Only swap weapons while left-click (attacking) is held."))
                .setSaveConsumer(v -> cfg.toolSwapWeaponOnlyBreaking = v)
                .build());

            weaponSwap.addEntry(eb.startBooleanToggle(Text.literal("Only When Crouching"), cfg.toolSwapWeaponOnlyCrouching)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Only swap weapons while sneaking (Shift)."))
                .setSaveConsumer(v -> cfg.toolSwapWeaponOnlyCrouching = v)
                .build());

            weaponSwap.addEntry(eb.startBooleanToggle(Text.literal("Attack on Swap"), cfg.weaponSwapAttackOnSwap)
                .setDefaultValue(false)
                .setTooltip(Text.literal("When a weapon swap fires: block the in-progress attack with the old item,\nthen attack once with the new weapon on the next tick."))
                .setSaveConsumer(v -> cfg.weaponSwapAttackOnSwap = v)
                .build());

            weaponSwap.addEntry(eb.startStrList(Text.literal("Weapon Rules"), new ArrayList<>(cfg.toolSwapWeaponRules))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Text.literal("One rule per line:  <entity_pattern> <weapon_pattern>\n\nEntity aliases:\n  monsters / hostile / hostiles → HostileEntity\n  angry / targeting_me          → mob targeting you\n  mobs / all_mobs / all         → any MobEntity\n  (anything else)               → substring of entity type/display name\n\nExamples:\n  hostile sword\n  targeting_me axe\n  zombie Reaper\n  monsters Reaper_Scythe\n\nPatterns are case-insensitive. Underscores = spaces."))
                .setSaveConsumer(v -> cfg.toolSwapWeaponRules = new ArrayList<>(v))
                .build());

            // ── Material Goals ───────────────────────────────────────────────
            ConfigCategory goals = builder.getOrCreateCategory(Text.literal("Material Goals"));

            goals.addEntry(eb.startBooleanToggle(Text.literal("Exclude Higher Tiers"), cfg.materialGoalsExcludeHigherTiers)
                .setDefaultValue(true)
                .setTooltip(Text.literal("A goal only counts material at or below its own target tier — e.g.\na goal targeting plain Enchanted Redstone ignores Enchanted Redstone\nBlocks you're holding. SkyBlock material conversion only goes UP\n(raw -> enchanted -> enchanted block), never back down, so a higher\ntier can't actually be turned into units of a lower-tier goal.\nTurning this off restores the old behavior (every tier of a chain\npooled together)."))
                .setSaveConsumer(v -> cfg.materialGoalsExcludeHigherTiers = v)
                .build());

            goals.addEntry(eb.startBooleanToggle(Text.literal("Suppress Purchases"), cfg.materialGoalsSuppressPurchases)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Briefly ignores inventory increases right after a detected Bazaar/\nAuction House purchase confirmation screen, so buying material\ndoesn't get miscounted as goal progress."))
                .setSaveConsumer(v -> cfg.materialGoalsSuppressPurchases = v)
                .build());

            goals.addEntry(eb.startBooleanToggle(Text.literal("Sack Tracking (default for new goals)"), cfg.materialGoalsSackTracking)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Read item counts off the Sack GUI whenever you open it and cache them,\nso goal progress includes what's in your sacks (not just your\ninventory). Sacks aren't otherwise readable by the client.\n\nThis is only the default applied when a goal is created — each goal\nstores its own copy from then on, toggleable per-goal with /ssbu goal\nsack <index> <true|false> without affecting other goals."))
                .setSaveConsumer(v -> cfg.materialGoalsSackTracking = v)
                .build());

            goals.addEntry(eb.startBooleanToggle(Text.literal("Show Raw Amounts"), cfg.materialGoalsShowRaw)
                .setDefaultValue(true)
                .setTooltip(Text.literal("When available, also show progress converted down to the base (raw)\ntier alongside the goal's own tier."))
                .setSaveConsumer(v -> cfg.materialGoalsShowRaw = v)
                .build());

            goals.addEntry(eb.startBooleanToggle(Text.literal("Show Goals HUD"), cfg.materialGoalsHudEnabled)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Always-on progress bars for your active goals, so you don't have to\nopen the Goal screen just to check them. Drag it while no screen is\nopen (respects the HUD lock setting)."))
                .setSaveConsumer(v -> cfg.materialGoalsHudEnabled = v)
                .build());

            goals.addEntry(eb.startFloatField(Text.literal("Goals HUD Scale"), cfg.materialGoalsHudScale)
                .setDefaultValue(1.0f)
                .setTooltip(Text.literal("Size multiplier for the Goals HUD (position is set by dragging it\nin-game). 1.0 = normal size."))
                .setSaveConsumer(v -> cfg.materialGoalsHudScale = Math.max(0.25f, Math.min(4.0f, v)))
                .build());

            goals.addEntry(eb.startStrList(Text.literal("Material Chains"), new ArrayList<>(cfg.materialChains))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Text.literal("Conversion chains used by /ssbu goal and the Goal screen (Numpad 6 by\ndefault).\nFormat: chainId tier0:pattern:1 tier1:pattern:ratioFromPrevTier ...\nThe pattern matches the item's display name (case-insensitive,\nunderscores = spaces).\nExample:\n    mithril raw:mithril:1 enchanted:enchanted_mithril:160\n  refined:refined_mithril:160"))
                .setSaveConsumer(v -> cfg.materialChains = new ArrayList<>(v))
                .build());

            goals.addEntry(eb.startStrList(Text.literal("Active Goals"), new ArrayList<>(cfg.materialGoals))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Text.literal("Format: chainId tierId targetAmount [baselineBase] [sackTracking],\ne.g. \"mithril enchanted 16\".\nbaselineBase (base/tier0 units) is subtracted from your current total\nbefore showing progress —\nset by /ssbu goal need so a goal starts at 0 and only counts material\ncollected after it was\nadded, ignoring what you already had. Omit it for an absolute target.\nsackTracking (true/false) overrides the global Sack Tracking default\nfor just this goal.\nEasier to manage via /ssbu goal add/need/quick/remove/sack/clear/list\nor the Goal screen."))
                .setSaveConsumer(v -> cfg.materialGoals = new ArrayList<>(v))
                .build());

            // ── Deploy Helper ────────────────────────────────────────────────
            ConfigCategory deployHelper = builder.getOrCreateCategory(Text.literal("Deploy Helper"));

            deployHelper.addEntry(eb.startTextDescription(Text.literal(
                "Never touches your hotbar or uses/places anything itself. It just tracks the same "
                + "duration timer Auto Deploy does and reminds you (sound + HUD countdown) when it's "
                + "time to redeploy an item yourself.")).build());

            deployHelper.addEntry(eb.startBooleanToggle(Text.literal("Enabled"), cfg.deployHelperEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Toggle with Numpad 3 in-game. Starts tracking a rule once it sees the\nitem either used manually or already held in your hotbar while enabled."))
                .setSaveConsumer(v -> cfg.deployHelperEnabled = v)
                .build());

            deployHelper.addEntry(eb.startStrList(Text.literal("Rules"), new ArrayList<>(cfg.deployHelperRules))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Text.literal("One rule per line. Format: itemPattern durationSeconds [bufferSeconds]\n\nitemPattern     — item display name or registry ID substring.\nUnderscores = spaces.\ndurationSeconds — how long the item's effect lasts before it needs\nre-using.\nbufferSeconds   — how early to remind you, before the effect actually\nends (default 3).\n\nExamples:\n  mithril_lantern 300 5\n  healing_wand 20 3"))
                .setSaveConsumer(v -> cfg.deployHelperRules = new ArrayList<>(v))
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Text.literal("HUD"), cfg.deployHelperHudEnabled)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Show a countdown for each tracked rule. Drag it while no screen is\nopen (respects the HUD lock setting)."))
                .setSaveConsumer(v -> cfg.deployHelperHudEnabled = v)
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Text.literal("Alert Toast"), cfg.deployHelperAlert)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Show an on-screen toast the moment a rule is due for redeploy."))
                .setSaveConsumer(v -> cfg.deployHelperAlert = v)
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Text.literal("Sound"), cfg.deployHelperSound)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Play a sound the moment a rule is due for redeploy. Rings once per\ndue window — it won't nag every tick, only again after you've\nactually redeployed and the timer restarts."))
                .setSaveConsumer(v -> cfg.deployHelperSound = v)
                .build());

            deployHelper.addEntry(eb.startIntSlider(Text.literal("Sound Volume (%)"), cfg.deployHelperSoundVolumePercent, 0, 200)
                .setDefaultValue(100)
                .setTooltip(Text.literal("100 = normal, 200 = double amplitude. Applies whether Sound Volume\nOverride below is on or off."))
                .setSaveConsumer(v -> cfg.deployHelperSoundVolumePercent = v)
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Text.literal("Sound Volume Override"), cfg.deployHelperSoundOverrideVolume)
                .setDefaultValue(false)
                .setTooltip(Text.literal("ON: plays through a separate audio path entirely, bypassing\nMinecraft's own volume sliders — only your OS's output volume\napplies. Also enables Custom Sound File below.\nOFF: normal in-game sound, respects your Minecraft volume settings."))
                .setSaveConsumer(v -> cfg.deployHelperSoundOverrideVolume = v)
                .build());

            deployHelper.addEntry(eb.startTextField(Text.literal("Custom Sound File"), cfg.deployHelperSoundFile)
                .setDefaultValue("")
                .setTooltip(Text.literal("Only used when Sound Volume Override is ON. Full path to a sound file\non your PC (WAV/AU/AIFF — not MP3). Leave empty for the built-in\nnotification ping."))
                .setSaveConsumer(v -> cfg.deployHelperSoundFile = v)
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Text.literal("Reset Timer On Toggle"), cfg.deployHelperResetTimerOnToggle)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Resets every rule's timer to 0 elapsed whenever Deploy Helper is\nturned on or off. Without this, time keeps passing while it's off, so\nre-enabling later could immediately nag instead of starting a fresh\nfull wait."))
                .setSaveConsumer(v -> cfg.deployHelperResetTimerOnToggle = v)
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Text.literal("Reset Timer On Server Swap"), cfg.deployHelperResetTimerOnIslandChange)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Resets every rule's timer to 0 elapsed when you arrive on a new\nisland, since a timer tracked on the island you just left is stale —\neach island is a genuinely separate backend server. Server swap is\ndetected via Minecraft's own level-loading screen closing, after\nServer Swap Delay below."))
                .setSaveConsumer(v -> cfg.deployHelperResetTimerOnIslandChange = v)
                .build());

            deployHelper.addEntry(eb.startIntSlider(Text.literal("Server Swap Delay (ticks)"), cfg.deployHelperServerSwapDelayTicks, 0, 200)
                .setDefaultValue(20)
                .setTooltip(Text.literal("How long after the level-loading screen closes before actually\nresetting — chunks/entities/hotbar state aren't necessarily settled\nyet the instant it closes. Only matters if Reset Timer On Server Swap\nabove is on."))
                .setSaveConsumer(v -> cfg.deployHelperServerSwapDelayTicks = Math.max(0, v))
                .build());

            // ── Experience Bottles ──────────────────────────────────────────────
            ConfigCategory expBottles = builder.getOrCreateCategory(Text.literal("Experience Bottles"));

            expBottles.addEntry(eb.startBooleanToggle(Text.literal("Auto-Throw Experience Bottles"), cfg.autoThrowExpBottlesEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("While holding right-click on a matching Experience Bottle (see the\npatterns list below), re-throws it every few ticks instead of\nneeding a fresh click per throw (vanilla only throws once per click).\nInterval is randomized between the two values below, re-rolled after\nevery throw."))
                .setSaveConsumer(v -> cfg.autoThrowExpBottlesEnabled = v)
                .build());

            expBottles.addEntry(eb.startStrList(Text.literal("Exp Bottle Patterns"), new ArrayList<>(cfg.autoThrowExpBottlesPatterns))
                .setDefaultValue(new ArrayList<>(Arrays.asList("experience_bottle")))
                .setTooltip(Text.literal("EXACT held-item display name (not a substring, unlike other pattern\nlists) that counts as a throwable bottle. Defaults to just the plain\nExperience Bottle — SkyBlock's Grand/Titanic/Colossal tiers all\ncontain \"Experience Bottle\" in their own name too, so add those\nexplicitly (e.g. \"grand_experience_bottle\") if you also want them\nincluded."))
                .setSaveConsumer(v -> cfg.autoThrowExpBottlesPatterns = new ArrayList<>(v))
                .build());

            expBottles.addEntry(eb.startIntSlider(Text.literal("Exp Bottle Min Ticks"), cfg.autoThrowExpBottlesMinTicks, 1, 20)
                .setDefaultValue(2)
                .setTooltip(Text.literal("Fastest allowed gap between throws (20 ticks = 1 second)."))
                .setSaveConsumer(v -> cfg.autoThrowExpBottlesMinTicks = v)
                .build());

            expBottles.addEntry(eb.startIntSlider(Text.literal("Exp Bottle Max Ticks"), cfg.autoThrowExpBottlesMaxTicks, 1, 20)
                .setDefaultValue(4)
                .setTooltip(Text.literal("Slowest allowed gap between throws — each throw picks a random delay\nbetween Min and Max Ticks, so consecutive throws aren't perfectly\nevenly spaced."))
                .setSaveConsumer(v -> cfg.autoThrowExpBottlesMaxTicks = v)
                .build());

            // ── Automation ────────────────────────────────────────────────────
            ConfigCategory auto = builder.getOrCreateCategory(Text.literal("Automation"));

            auto.addEntry(eb.startBooleanToggle(Text.literal("Auto Deploy"), cfg.autoDeployEnabled)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Automatically re-use an item shortly before its active duration runs\nout (e.g. Mithril Lantern, Healing Wand), so the effect never lapses.\nToggle with Numpad 1 in-game.\nStarts tracking a rule once it sees the item either used manually or\nalready held in your hotbar while enabled."))
                .setSaveConsumer(v -> cfg.autoDeployEnabled = v)
                .build());

            auto.addEntry(eb.startStrList(Text.literal("Auto Deploy Rules"), new ArrayList<>(cfg.autoDeployRules))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Text.literal("One rule per line. Format: itemPattern durationSeconds [bufferSeconds]\n[place]\n\nitemPattern    — item display name or registry ID substring.\nUnderscores = spaces.\ndurationSeconds — how long the item's effect lasts before it needs\nre-using.\nbufferSeconds  — how early to re-use it before the effect actually\nends (default 3).\nplace          — add this for deployables that must be aimed at a\nsurface to place\n                                  (e.g. Mithril Lantern), instead of\n                 just right-clicked in the air.\n                                  Uses whatever block you're looking\n                 at, or the ground at your feet.\n\nExamples:\n  mithril_lantern 300 5 place\n  healing_wand 20 3"))
                .setSaveConsumer(v -> cfg.autoDeployRules = new ArrayList<>(v))
                .build());

            auto.addEntry(eb.startBooleanToggle(Text.literal("Auto Deploy HUD"), cfg.autoDeployHudEnabled)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Show a countdown for each tracked Auto Deploy rule. Drag it while no\nscreen is open (respects the HUD lock setting)."))
                .setSaveConsumer(v -> cfg.autoDeployHudEnabled = v)
                .build());

            auto.addEntry(eb.startBooleanToggle(Text.literal("Auto Deploy World Detection"), cfg.autoDeployWorldDetection)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Optional: for \"place\" rules, scan the world for the actual placed\nentity instead of only trusting the timer. Minecraft doesn't expose\ntrue placer/owner info to the client, so \"yours\" is approximated as a\nmatching entity near where you last placed one — shown on the HUD, and\nused to redeploy immediately if yours disappears early instead of\nwaiting on the timer. \"Nearby\" count/distance shown otherwise is the\nclosest match as a rough stand-in for \"strongest in range\" — there's\nno confirmed way to read a real duration off someone else's placed\nentity."))
                .setSaveConsumer(v -> cfg.autoDeployWorldDetection = v)
                .build());

            auto.addEntry(eb.startDoubleField(Text.literal("Auto Deploy World Range"), cfg.autoDeployWorldRange)
                .setDefaultValue(16.0)
                .setTooltip(Text.literal("How far to scan for placed deployable entities when World Detection is on."))
                .setSaveConsumer(v -> cfg.autoDeployWorldRange = Math.max(1.0, v))
                .build());

            auto.addEntry(eb.startBooleanToggle(Text.literal("Auto Deploy Reset Timer On Toggle"), cfg.autoDeployResetTimerOnToggle)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Resets every rule's timer to 0 elapsed whenever Auto Deploy is turned\non or off (keybind, this menu, or /ssba cfg — any of them). Without\nthis, time keeps passing while it's off, so re-enabling later can\nimmediately redeploy instead of starting a fresh full wait."))
                .setSaveConsumer(v -> cfg.autoDeployResetTimerOnToggle = v)
                .build());

            auto.addEntry(eb.startBooleanToggle(Text.literal("Auto Deploy Reset Timer On Server Swap"), cfg.autoDeployResetTimerOnIslandChange)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Resets every rule's timer to 0 elapsed when you arrive on a new\nisland, since a timer tracked on the island you just left is stale —\neach island is a genuinely separate backend server. Server swap is\ndetected via Minecraft's own level-loading screen closing, after\nServer Swap Delay below."))
                .setSaveConsumer(v -> cfg.autoDeployResetTimerOnIslandChange = v)
                .build());

            auto.addEntry(eb.startBooleanToggle(Text.literal("Auto Deploy Fire On Server Swap"), cfg.autoDeployFireOnIslandChange)
                .setDefaultValue(false)
                .setTooltip(Text.literal("Same server-swap detection as above, but instead of (or alongside)\njust resetting the wait timer, immediately attempts a real redeploy —\nfor deployables you want back down right away rather than after the\nusual duration/buffer wait."))
                .setSaveConsumer(v -> cfg.autoDeployFireOnIslandChange = v)
                .build());

            auto.addEntry(eb.startIntSlider(Text.literal("Auto Deploy Server Swap Delay (ticks)"), cfg.autoDeployServerSwapDelayTicks, 0, 200)
                .setDefaultValue(20)
                .setTooltip(Text.literal("How long after the level-loading screen closes before actually\nresetting/firing — chunks, entities, and hotbar state aren't\nnecessarily settled yet the instant it closes. Only matters if Reset\nTimer On Server Swap or Fire On Server Swap above is on."))
                .setSaveConsumer(v -> cfg.autoDeployServerSwapDelayTicks = Math.max(0, v))
                .build());

            auto.addEntry(eb.startIntSlider(Text.literal("Auto Deploy Swap Delay (ticks)"), cfg.autoDeploySwapDelayTicks, 0, 40)
                .setDefaultValue(6)
                .setTooltip(Text.literal("How long to just be holding the deployable before actually using/\nplacing it, once a redeploy starts. 0 = instant (the old behavior) —\ndoing the whole swap-use-swap-back sequence in a single tick reads as\nan obvious automated action, so this defaults to a small delay instead."))
                .setSaveConsumer(v -> cfg.autoDeploySwapDelayTicks = Math.max(0, v))
                .build());

            auto.addEntry(eb.startIntSlider(Text.literal("Auto Deploy Swap-Back Delay (ticks)"), cfg.autoDeploySwapBackDelayTicks, 0, 40)
                .setDefaultValue(6)
                .setTooltip(Text.literal("How long to keep holding the deployable after using/placing it,\nbefore switching back to whatever was selected before."))
                .setSaveConsumer(v -> cfg.autoDeploySwapBackDelayTicks = Math.max(0, v))
                .build());

            // ── Invisible Players ─────────────────────────────────────────────
            ConfigCategory invisEsp = builder.getOrCreateCategory(Text.literal("Invisible Players"));

            invisEsp.addEntry(eb.startBooleanToggle(Text.literal("Force Show Name Tag"), cfg.invisPlayerShowNameTag)
                .setDefaultValue(true)
                .setTooltip(Text.literal("Render the name tag of players with the vanilla Invisible flag set\n(e.g. Potion of Invisibility) instead of hiding it, the same way\nvanilla already shows nametags of invisible teammates — just without\nneeding to be on their team."))
                .setSaveConsumer(v -> cfg.invisPlayerShowNameTag = v)
                .build());

            return builder.build();
        };
    }
}
