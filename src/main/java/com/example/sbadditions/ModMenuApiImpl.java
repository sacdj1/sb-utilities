package com.example.sbadditions;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.network.chat.Component;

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
                .setTitle(Component.literal("SB Utilities"))
                .setSavingRunnable(() -> {
                    if (!pendingImportText.isBlank()) {
                        String toImport = pendingImportText;
                        pendingImportText = "";
                        String err = SBAdditionsConfig.importJson(toImport);
                        var mc = net.minecraft.client.Minecraft.getInstance();
                        if (mc.player != null) {
                            mc.player.sendSystemMessage(Component.literal(err != null
                                ? "[Config] Import failed: " + err
                                : "[Config] Imported config from the text field."));
                        }
                        return; // importJson() already called save() internally
                    }
                    SBAdditionsConfig.save();
                });

            ConfigEntryBuilder eb = builder.entryBuilder();

            // ── General ───────────────────────────────────────────────────────
            ConfigCategory general = builder.getOrCreateCategory(Component.literal("General"));

            general.addEntry(eb.startTextDescription(Component.literal(
                "Export: run /ssbu config export in chat to copy your whole config (changes-only, " +
                "compressed) to the clipboard — there's no way to select/copy long text out of a ModMenu " +
                "field, so export has to stay a chat command.\n\n" +
                "See /ssbu help for every other command.")).build());

            general.addEntry(eb.startTextField(Component.literal("Paste Config to Import"), pendingImportText)
                .setDefaultValue("")
                .setTooltip(Component.literal("Paste an exported config string here, then click Save at the bottom of\nthis screen to apply it. This REPLACES your whole config, so any other\nchanges made on this screen in the same visit get overwritten too —\nimport first, then come back and tweak things afterward. Use the reset\narrow to clear this field without importing anything."))
                .setSaveConsumer(v -> pendingImportText = v == null ? "" : v)
                .build());

            general.addEntry(eb.startBooleanToggle(Component.literal("Mute Weak Hit Sound"), cfg.muteWeakHitSound)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Silences vanilla's \"weak hit\" swing sound. SkyBlock's combat is its\nown custom system — the client still plays this purely from vanilla's\nlocal attack-cooldown timing, which has nothing to do with your real\nSkyBlock damage, so fast-clicking just makes it spam constantly."))
                .setSaveConsumer(v -> cfg.muteWeakHitSound = v)
                .build());

            general.addEntry(eb.startDoubleField(Component.literal("Status Toast Duration (seconds)"), cfg.statusToastSeconds)
                .setDefaultValue(3.0)
                .setMin(0.1).setMax(30.0)
                .setTooltip(Component.literal("How long the brief on-screen banner (Deploy Helper's redeploy alert, Menu Throttle\nDetection, Mining Stall Detection, ...) stays up — every feature that\nuses it shares this one duration."))
                .setSaveConsumer(v -> cfg.statusToastSeconds = Math.max(0.1, Math.min(30.0, v)))
                .build());

            general.addEntry(eb.startBooleanToggle(Component.literal("Scrollable Tooltips"), cfg.scrollableTooltipsEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Lets the mouse wheel scroll a hovered item's tooltip when it has more\nlines than fit on screen, instead of the tooltip just running off the\nedge. Only changes anything for tooltips that are actually too tall\nto fit — turn off if you'd rather the mouse wheel do something else\nwhile hovering an item."))
                .setSaveConsumer(v -> cfg.scrollableTooltipsEnabled = v)
                .build());

            general.addEntry(eb.startBooleanToggle(Component.literal("Scroll Tooltips By Removing Lines"), cfg.scrollableTooltipsRemoveLines)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Only matters if Scrollable Tooltips above is on. Default mode slides\nthe whole tooltip up so lines that ran off the bottom come into view —\nnothing is ever hidden. Turning this on switches to the old mode\ninstead: scrolling drops lines off the top one at a time."))
                .setSaveConsumer(v -> cfg.scrollableTooltipsRemoveLines = v)
                .build());

            general.addEntry(eb.startBooleanToggle(Component.literal("Center Crosshair"), cfg.centerCrosshairEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Vanilla positions the crosshair using integer math, which truncates\naway the fractional half-pixel that would put it at the screen's true\nmathematical center — small but visible, and shifts with window\nsize/GUI scale. This redraws it at the exact true center instead."))
                .setSaveConsumer(v -> cfg.centerCrosshairEnabled = v)
                .build());

            // ── Mob Groups ──
            ConfigCategory mobGroupsCat = builder.getOrCreateCategory(Component.literal("Mob Groups"));
            mobGroupsCat.addEntry(eb.startStrList(Component.literal("Groups"), new java.util.ArrayList<>(cfg.mobGroups))
                .setDefaultValue(new java.util.ArrayList<>(java.util.Arrays.asList(
                    "undead zombie|skeleton|wither_skeleton|zombie_villager|husk|stray|drowned")))
                .setTooltip(Component.literal("Named groups of mob patterns, usable by name anywhere a mob pattern\nis accepted (kill goals) — define \"undead\" once\ninstead of listing every mob in each feature.\n\nFormat: name pattern1|pattern2|...\n(patterns match the mob's type, display name, or nearby nametag,\nsame as anywhere else; underscores = spaces)\n\nExamples:\n  undead zombie|skeleton|wither_skeleton\n  dwarves goblin|ice_walker|treasure_hoarder\n\nThen e.g. \"/ssbu mob add undead gold\" or a kill_undead goal.\nUse /ssbu mobgroup add <name> <pattern1|pattern2|...> from chat."))
                .setSaveConsumer(v -> cfg.mobGroups = new java.util.ArrayList<>(v))
                .build());

            // ── Block Groups ──────────────────────────────────────────────────
            ConfigCategory groups = builder.getOrCreateCategory(Component.literal("Block Groups"));

            groups.addEntry(eb.startStrList(Component.literal("Groups"), new ArrayList<>(cfg.blockGroups))
                .setDefaultValue(new ArrayList<>(Arrays.asList(
                    "mithril 0 mithril|gray_wool|cyan_terracotta|light_blue_wool",
                    "mithril_all 0 mithril|gray_wool|cyan_terracotta|light_blue_wool",
                    "titanium 0 polished_diorite")))
                .setTooltip(Component.literal("Named groups of block patterns, usable by name everywhere a block\npattern is accepted (No Break, No Interact, Tool Swap rules) — define\n\"mithril\" once instead of redefining its reskinned-block aliases in\nevery feature separately.\n\nFormat: name weight pattern1|pattern2|...\nweight isn't used by any SSBU feature yet.\n\nExamples:\n  mithril 0 mithril|gray_wool|cyan_terracotta|light_blue_wool\n  titanium 0 polished_diorite\n\nUse /ssbu group add <name> <weight> <patterns> to add from chat."))
                .setSaveConsumer(v -> cfg.blockGroups = new ArrayList<>(v))
                .build());

            // ── Block Highlight ──────────────────────────────────────────────
            ConfigCategory highlight = builder.getOrCreateCategory(Component.literal("Block Highlight"));

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.blockHighlightEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Fills a translucent colored overlay on the exposed faces (a face\ntouching an actual air block) of matched blocks nearby. Depth-tested —\nstays hidden behind walls/terrain like anything else in the world,\nnever drawn through solid blocks. Fully buried matches are skipped\nentirely to keep it cheap on large veins. Numpad 2 toggles this too."))
                .setSaveConsumer(v -> cfg.blockHighlightEnabled = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Colorize"), cfg.blockHighlightColorize)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Recolors the highlighted blocks like GIMP's Colorize: the block's own\ntexture is turned greyscale (keeping its detail) and tinted in the\nhighlight color. Takes over from the normal fill and Mesh Mode while on."))
                .setSaveConsumer(v -> cfg.blockHighlightColorize = v)
                .build());
            highlight.addEntry(eb.startBooleanToggle(Component.literal("Colorize Vivid Colors"), cfg.blockHighlightColorizeVivid)
                .setDefaultValue(true)
                .setTooltip(Component.literal("ON: colors are pushed to their pure, fully saturated version before\nrecoloring (Minecraft's named colors like green/red are pale pastels,\nwhich look weak on blocks). OFF: the exact color as given."))
                .setSaveConsumer(v -> cfg.blockHighlightColorizeVivid = v)
                .build());
            highlight.addEntry(eb.startIntSlider(Component.literal("Colorize Opacity"), cfg.blockHighlightColorizeAlpha, 0, 255)
                .setDefaultValue(255)
                .setSaveConsumer(v -> cfg.blockHighlightColorizeAlpha = v)
                .build());

            highlight.addEntry(eb.startStrList(Component.literal("Blocks"), new ArrayList<>(cfg.blockHighlightBlocks))
                .setDefaultValue(new ArrayList<>(Arrays.asList(
                    "stained_glass", "mithril", "minecraft:prismarine",
                    "minecraft:prismarine_bricks", "minecraft:cyan_terracotta", "minecraft:gray_wool")))
                .setTooltip(Component.literal("Block patterns to highlight (registry ID, display name, or a Block\nGroups name). Add a trailing color (name or hex, e.g. \"mithril gold\"\nor \"mithril #FFD700\") to override the global Color just for that\npattern. An 8-digit hex (\"mithril #FFD700A0\", RRGGBBAA) also overrides\nthe global Alpha just for that pattern — a plain 6-digit/named color\nstill just uses the global Alpha. Add a SECOND trailing color\n(\"mithril gold #000000\") to additionally override the global Border\nColor for that pattern too (\"Outlined\") — bulk-editable via /ssbu\nblock set outlined pattern1 fill1 outline1 pattern2 ...\nEach pattern can also end with flat/notexture or noflat/texture to\noverride the global Flat Color toggle just for it, mixed freely with\nevery other pattern's own choice (e.g. \"mithril gold #000000 flat\").\nReplace a single outline color with \"outlineAnimated color1 color2\n...\" (2+ colors) for a per-pattern animated outline cycle instead of\na static one — real-time animated in the normal overlay, a static\n(per-block) pick from the list in Mesh Mode, same as every other\nanimation here. Add \"exact\" or \"substring\"/\"contains\" to override the\nglobal Exact Match toggle just for that pattern. Add \"glow0\" through\n\"glow15\" to override the global Emissive Level just for that pattern\n(Mesh Mode only; also addable one at a time via /ssbu block add color\n<pattern> <color> glowN or /ssbu block add outlined <pattern> <fill>\n<outline> glowN). Add \"nooutline\"/\"noborder\" to force NO border for\njust that pattern, even while the global Border toggle is on for\neveryone else."))
                .setSaveConsumer(v -> cfg.blockHighlightBlocks = new ArrayList<>(v))
                .build());

            highlight.addEntry(eb.startIntSlider(Component.literal("Scan Radius"), cfg.blockHighlightScanRadius, 4, 64)
                .setDefaultValue(24)
                .setTooltip(Component.literal("How far around you to scan for matching blocks. Ignored while\nGlobal Mode below is on."))
                .setSaveConsumer(v -> cfg.blockHighlightScanRadius = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Square Radius"), cfg.blockHighlightSquareRadius)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Off (default): the scan volume is a sphere — positions farther than\nScan Radius in straight-line distance are skipped, roughly half the\npositions of the equivalent cube. On restores the old cube-shaped\nscan (every position within Scan Radius on EACH axis, including the\ncorners well past the sphere's edge)."))
                .setSaveConsumer(v -> cfg.blockHighlightSquareRadius = v)
                .build());

            // Unlimited Scan Radius removed — used render/view distance as the scan radius directly,
            // and at a high render distance that's easily enough positions per scan (CUBE-scaling)
            // to hang the client for real, not just a theoretical performance cliff. Global Mode
            // below is the actual fix for "cover everything, don't limit by radius" — zero scan cost
            // regardless of render distance, since there's no scan at all.
            highlight.addEntry(eb.startBooleanToggle(Component.literal("Global Mode (No Scan)"), cfg.blockHighlightGlobalMode)
                .setDefaultValue(true)
                .setTooltip(Component.literal("On by default: skips scanning/radius entirely — every loaded block\nwhose TYPE matches a Blocks pattern gets tinted, everywhere,\nregardless of distance, with no scan thread and no per-position\ntracking at all (the match is computed once per pattern-list change,\nnot per position/tick) — no measurable performance cost even\ncovering every matching block. Forces Mesh Mode on while active.\nBorder works here too (computed live per block from its neighbours\nrather than precomputed by a scan). Tradeoff: Scan Radius/Square\nRadius/View Cone Filter/Remove Mined Blocks all stop applying. Also\nno ANIMATION of any kind (RGB Mode, Color Cycle, Striped Border) —\nlike the rest of Mesh Mode, this is computed once and only changes\nwhen the pattern list itself changes, not per-frame; a true animated\ntexture (cycling frames, like a resource pack's own animated blocks)\nisn't implemented. Turn off to go back to the scan-radius system."))
                .setSaveConsumer(v -> cfg.blockHighlightGlobalMode = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Respect Block Shape"), cfg.blockHighlightRespectBlockShape)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Follows the block's own actual collision shape instead of always\ndrawing a full 1x1x1 cube — a lever, hopper, bed, etc. highlights as\nits real thin/short/angled shape instead of a full block. Normal\noverlay only (fill + border); costs one extra world lookup per\nhighlighted block per frame there. Mesh Mode's FILL already always\nfollows the real shape regardless of this toggle (it tints the\nblock's own actual quads, whatever shape those are); Mesh Mode's\nBORDER instead just skips itself entirely for any non-full-cube\nblock (slab, stair, ...) rather than drawing a full-cube-shaped frame\nthat wouldn't match."))
                .setSaveConsumer(v -> cfg.blockHighlightRespectBlockShape = v)
                .build());

            highlight.addEntry(eb.startIntSlider(Component.literal("Scan Interval (ticks)"), cfg.blockHighlightScanInterval, 1, 100)
                .setDefaultValue(2)
                .setTooltip(Component.literal("Minimum ticks between scan STARTS, not a fixed cadence — a scan that\nfinishes faster than this starts its successor immediately instead of\nwaiting out the rest of an unneeded window. Lower = more up to date,\nhigher = less overhead."))
                .setSaveConsumer(v -> cfg.blockHighlightScanInterval = Math.max(1, v))
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("View Cone Filter"), cfg.blockHighlightViewConeFilter)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Skips scanning positions well outside where you're currently looking\n— a real scan-cost win, but OFF by default because under Mesh Mode it\nmakes the matched set itself change just from turning your camera,\nand every such change forces a real chunk mesh rebuild there. Safe to\nturn on if your Scan Radius is small enough that the extra rebuilds\naren't a problem; always safe under the normal (non-Mesh) overlay."))
                .setSaveConsumer(v -> cfg.blockHighlightViewConeFilter = v)
                .build());

            highlight.addEntry(eb.startDoubleField(Component.literal("View Cone Margin (degrees)"), cfg.blockHighlightViewConeMarginDegrees)
                .setDefaultValue(40.0)
                .setMin(0.0).setMax(179.0)
                .setTooltip(Component.literal("Only used while View Cone Filter above is on. Extra degrees added\nbeyond your actual FOV before a block counts as outside the cone —\nraise this if blocks visibly pop in right as they enter view instead\nof already being ready by the time they're on screen."))
                .setSaveConsumer(v -> cfg.blockHighlightViewConeMarginDegrees = Math.max(0.0, Math.min(179.0, v)))
                .build());

            highlight.addEntry(eb.startColorField(Component.literal("Color"),
                    (cfg.blockHighlightColorR << 16) | (cfg.blockHighlightColorG << 8) | cfg.blockHighlightColorB)
                .setDefaultValue(0xFF6400)
                .setTooltip(Component.literal("Default overlay color, used by any pattern in Blocks that doesn't\nhave its own trailing color override."))
                .setSaveConsumer(v -> {
                    cfg.blockHighlightColorR = (v >> 16) & 0xFF;
                    cfg.blockHighlightColorG = (v >> 8) & 0xFF;
                    cfg.blockHighlightColorB = v & 0xFF;
                })
                .build());

            highlight.addEntry(eb.startIntSlider(Component.literal("Alpha"), cfg.blockHighlightAlpha, 0, 255)
                .setDefaultValue(90)
                .setTooltip(Component.literal("Normal overlay: opacity of the flat fill. Mesh Mode (only while Flat\nColor below is off): strength of the tint blended into the block's\nown rendered color (0 = no tint, 255 = full flat color) — higher\nmeans more of the highlight color and less of the original showing\nthrough. Ignored by Mesh Mode's own fill while Flat Color is on\n(always full strength there); still controls the normal overlay and\nthe border either way."))
                .setSaveConsumer(v -> cfg.blockHighlightAlpha = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Flat Color"), cfg.blockHighlightFlatColor)
                .setDefaultValue(true)
                .setTooltip(Component.literal("On (default): Mesh Mode's fill replaces the block's own texture with\na flat solid color — reads like a real texture swap (\"resource-pack\nstyle\") rather than a tint. Off: blends the color toward the block's\nactual texture at Alpha's strength instead (0 = pure original\ntexture, 255 = fully flat — same math, just under your control via\nthe slider instead of always maxed). Computed live per-pixel at\nrender time either way, not baked into a separate texture, so this\ncosts nothing extra. Mesh Mode only; the normal overlay is unaffected."))
                .setSaveConsumer(v -> cfg.blockHighlightFlatColor = v)
                .build());

            highlight.addEntry(eb.startIntSlider(Component.literal("Emissive Level"), cfg.blockHighlightEmissiveLevel, 0, 15)
                .setDefaultValue(0)
                .setTooltip(Component.literal("0 (default, off): no effect. 1-15: a real vanilla block-light level\nused as a MINIMUM brightness floor for the highlighted fill — the\nsame mechanism glowstone/sea lanterns use, so it never renders\ndarker than this regardless of the block's actual local lighting\n(dark cave, night, shadow, ...), but can still render brighter in\ndirect light. Per-pattern override: add \"glow0\" through \"glow15\" as\na trailing word on a Blocks entry to set just that pattern's level,\nindependent of this global default. Mesh Mode only."))
                .setSaveConsumer(v -> cfg.blockHighlightEmissiveLevel = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Remove Mined Blocks"), cfg.blockHighlightRemoveMinedBlocks)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Drops a block from the highlight the instant you mine it, instead of\nwaiting up to Scan Interval ticks for the next periodic rescan."))
                .setSaveConsumer(v -> cfg.blockHighlightRemoveMinedBlocks = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Tint Mode"), cfg.blockHighlightTintMode)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Blends the overlay onto the block's actual rendered color instead of\na flat translucent fill on top of it — reads more like a texture tint.\nStill plain LevelRenderEvents geometry either way (not baked into the\nchunk mesh), so this has no interaction with Sodium. Ignored while\nMesh Mode below is on."))
                .setSaveConsumer(v -> cfg.blockHighlightTintMode = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Mesh Mode"), cfg.blockHighlightMeshMode)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Bakes the highlight directly into the chunk mesh instead of drawing\na separate overlay every frame — goes through Sodium's own mesh build\nand culling like any other block face, which is what actually makes\nlarge scan radii feel real-time. Touches real terrain rendering\n(forces affected chunk sections to rebuild when the highlighted set\nchanges), so if anything looks wrong — missing geometry, a chunk that\nwon't update — turn this back off; the normal overlay above is\nunaffected and always available as a fallback."))
                .setSaveConsumer(v -> cfg.blockHighlightMeshMode = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Exact Match"), cfg.blockHighlightExactMatch)
                .setDefaultValue(true)
                .setTooltip(Component.literal("On (default): the full display name/registry id must match exactly,\nno partial matching — \"stone\" only matches Stone, not Cobblestone/\nSandstone/Stone Bricks/etc. Off: a pattern matches anywhere inside a\nblock's display name, and as a \"_pattern\" registry-id suffix — e.g.\n\"blue_stained_glass\" also matches Blue Stained Glass Pane."))
                .setSaveConsumer(v -> cfg.blockHighlightExactMatch = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Border"), cfg.blockHighlightBorderEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Draws a thin border around each highlighted face in its own color,\ndistinct from the fill. Works in both the normal overlay and Mesh\nMode."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderEnabled = v)
                .build());

            highlight.addEntry(eb.startDoubleField(Component.literal("Border Width"), cfg.blockHighlightBorderWidth)
                .setDefaultValue(1.0 / 16.0)
                .setMin(0.0).setMax(0.49)
                .setTooltip(Component.literal("Fraction of a block face's width. Default (1/16 = 0.0625) matches\n\"1 pixel\" on a 16x16 texture."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderWidth = v)
                .build());

            highlight.addEntry(eb.startColorField(Component.literal("Border Color"),
                    (cfg.blockHighlightBorderColorR << 16) | (cfg.blockHighlightBorderColorG << 8) | cfg.blockHighlightBorderColorB)
                .setDefaultValue(0xFFFFFF)
                .setTooltip(Component.literal("Border color, used while Border above is on."))
                .setSaveConsumer(v -> {
                    cfg.blockHighlightBorderColorR = (v >> 16) & 0xFF;
                    cfg.blockHighlightBorderColorG = (v >> 8) & 0xFF;
                    cfg.blockHighlightBorderColorB = v & 0xFF;
                })
                .build());

            highlight.addEntry(eb.startIntSlider(Component.literal("Border Alpha"), cfg.blockHighlightBorderAlpha, 0, 255)
                .setDefaultValue(255)
                .setTooltip(Component.literal("Border opacity — independent of the fill's own Alpha slider."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderAlpha = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Border Striped"), cfg.blockHighlightBorderStriped)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Caution-tape style — alternates between Border Color and Border\nColor 2 in segments along the border instead of one solid color."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderStriped = v)
                .build());

            highlight.addEntry(eb.startColorField(Component.literal("Border Color 2"),
                    (cfg.blockHighlightBorderColor2R << 16) | (cfg.blockHighlightBorderColor2G << 8) | cfg.blockHighlightBorderColor2B)
                .setDefaultValue(0x000000)
                .setTooltip(Component.literal("Second stripe color, used while Border Striped above is on. Default\ncolors (white + black) plus striping reads as caution tape; set Border\nColor to yellow yourself if that's specifically the look you want."))
                .setSaveConsumer(v -> {
                    cfg.blockHighlightBorderColor2R = (v >> 16) & 0xFF;
                    cfg.blockHighlightBorderColor2G = (v >> 8) & 0xFF;
                    cfg.blockHighlightBorderColor2B = v & 0xFF;
                })
                .build());

            highlight.addEntry(eb.startIntSlider(Component.literal("Border Color 2 Alpha"), cfg.blockHighlightBorderColor2Alpha, 0, 255)
                .setDefaultValue(255)
                .setTooltip(Component.literal("Opacity of Border Color 2's stripes."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderColor2Alpha = v)
                .build());

            highlight.addEntry(eb.startDoubleField(Component.literal("Border Stripe Segment Length"), cfg.blockHighlightBorderStripeSegmentLength)
                .setDefaultValue(0.1)
                .setMin(0.01).setMax(1.0)
                .setTooltip(Component.literal("World-space length (in blocks) of each stripe segment. Only used\nwhile Border Striped above is on."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderStripeSegmentLength = Math.max(0.01, v))
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Border Stripe Animated"), cfg.blockHighlightBorderStripeAnimated)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Scrolls the stripe pattern over time. Normal overlay only — Mesh\nMode's border is baked once per chunk rebuild, so its stripes are\nalways static regardless of this toggle (animating them would mean\nrebuilding the chunk mesh continuously just for the scroll)."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderStripeAnimated = v)
                .build());

            highlight.addEntry(eb.startDoubleField(Component.literal("Border Stripe Speed"), cfg.blockHighlightBorderStripeSpeed)
                .setDefaultValue(1.0)
                .setTooltip(Component.literal("How fast the stripe pattern scrolls (blocks/sec of apparent motion).\nOnly used while Border Stripe Animated above is on."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderStripeSpeed = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Color Cycle"), cfg.blockHighlightColorCycleEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Cycles each highlighted block's color through Color Cycle Colors over\ntime instead of a fixed color — each block runs on its own offset\n(derived from its position) so they're not all synced to the same\nphase. Overrides both the global Color and any per-pattern color\noverride while on."))
                .setSaveConsumer(v -> cfg.blockHighlightColorCycleEnabled = v)
                .build());

            highlight.addEntry(eb.startStrList(Component.literal("Color Cycle Colors"), new ArrayList<>(cfg.blockHighlightColorCycleColors))
                .setDefaultValue(new ArrayList<>(Arrays.asList("red", "gold", "yellow", "lime", "aqua", "light_purple")))
                .setTooltip(Component.literal("Colors (name or hex) to cycle through, in order, looping. Only used\nwhile Color Cycle is on. An 8-digit hex entry (RRGGBBAA) also cycles\nthat step's alpha along with its color; a plain 6-digit/named entry\njust uses the global Alpha for that step."))
                .setSaveConsumer(v -> cfg.blockHighlightColorCycleColors = new ArrayList<>(v))
                .build());

            highlight.addEntry(eb.startDoubleField(Component.literal("Color Cycle Seconds"), cfg.blockHighlightColorCycleSeconds)
                .setDefaultValue(1.5)
                .setTooltip(Component.literal("Seconds to fade from one color to the next in the cycle."))
                .setSaveConsumer(v -> cfg.blockHighlightColorCycleSeconds = Math.max(0.05, v))
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("RGB Mode (Fill)"), cfg.blockHighlightRgbMode)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Smooth full-spectrum rainbow instead of a fixed color or Color\nCycle's list — each block runs on its own hue offset (derived from\nits position) so they're not all the same color at once. Overrides\nColor Cycle while on. Animated in the normal overlay; a static (fixed\nper block) rainbow in Mesh Mode, since that's baked once per chunk\nrebuild — animating it there would mean rebuilding continuously."))
                .setSaveConsumer(v -> cfg.blockHighlightRgbMode = v)
                .build());

            highlight.addEntry(eb.startDoubleField(Component.literal("RGB Mode Speed (Fill)"), cfg.blockHighlightRgbSpeed)
                .setDefaultValue(0.2)
                .setTooltip(Component.literal("Full hue rotations per second. Normal overlay only (Mesh Mode's RGB\nMode is always static — see its own tooltip)."))
                .setSaveConsumer(v -> cfg.blockHighlightRgbSpeed = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("RGB Mode (Border)"), cfg.blockHighlightBorderRgbMode)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Same rainbow effect as RGB Mode (Fill) above, applied to the border\ninstead — independent toggle, so you can animate one without the\nother. Overrides Border Color and Border Striped while on."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderRgbMode = v)
                .build());

            highlight.addEntry(eb.startDoubleField(Component.literal("RGB Mode Speed (Border)"), cfg.blockHighlightBorderRgbSpeed)
                .setDefaultValue(0.2)
                .setTooltip(Component.literal("Full hue rotations per second. Normal overlay only, same as RGB Mode\nSpeed (Fill)."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderRgbSpeed = v)
                .build());

            highlight.addEntry(eb.startBooleanToggle(Component.literal("Border Color Cycle"), cfg.blockHighlightBorderColorCycleEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Border's own Color Cycle — same idea as Color Cycle above (a\nconfigurable list, not the full rainbow RGB Mode is), just for the\nborder with its own independent list/speed. Two colors gives a\nback-and-forth pulse; more cycles through all of them in order.\nOverrides Border Color and any per-pattern outline color while on.\nAnimated in the normal overlay; a static (fixed per block) pick from\nthe list in Mesh Mode, same reasoning as RGB Mode's own Mesh Mode\nbehavior."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderColorCycleEnabled = v)
                .build());

            highlight.addEntry(eb.startStrList(Component.literal("Border Color Cycle Colors"), new ArrayList<>(cfg.blockHighlightBorderColorCycleColors))
                .setDefaultValue(new ArrayList<>(Arrays.asList("white", "black")))
                .setTooltip(Component.literal("Colors (name or hex) to cycle through, in order, looping. Only used\nwhile Border Color Cycle is on. An 8-digit hex entry (RRGGBBAA) also\ncycles that step's alpha along with its color; a plain 6-digit/named\nentry just uses Border Alpha for that step."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderColorCycleColors = new ArrayList<>(v))
                .build());

            highlight.addEntry(eb.startDoubleField(Component.literal("Border Color Cycle Seconds"), cfg.blockHighlightBorderColorCycleSeconds)
                .setDefaultValue(1.5)
                .setTooltip(Component.literal("Seconds to fade from one color to the next in the cycle."))
                .setSaveConsumer(v -> cfg.blockHighlightBorderColorCycleSeconds = Math.max(0.05, v))
                .build());

            // ── Wind HUD ──────────────────────────────────────────────────────
            ConfigCategory wind = builder.getOrCreateCategory(Component.literal("Wind HUD"));

            wind.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.windEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Master switch for wind auto-aim. Keybind toggles this. Does not affect\nthe HUD display."))
                .setSaveConsumer(v -> cfg.windEnabled = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Component.literal("Show HUD"), cfg.windHudEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Show directional arrows at screen edges for the wind compass."))
                .setSaveConsumer(v -> cfg.windHudEnabled = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Component.literal("Aligned Dot: Show As Component"), cfg.windDotUseText)
                .setDefaultValue(false)
                .setTooltip(Component.literal("The small marker shown once you're already aligned with the wind (no\narrows needed). Off draws a plain square (default). On draws the Component\nfield below as a label instead."))
                .setSaveConsumer(v -> cfg.windDotUseText = v)
                .build());

            wind.addEntry(eb.startTextField(Component.literal("Aligned Dot: Component"), cfg.windDotText)
                .setDefaultValue("🞖")
                .setTooltip(Component.literal("Only used when Aligned Dot: Show As Component above is on."))
                .setSaveConsumer(v -> cfg.windDotText = v == null || v.isBlank() ? "🞖" : v)
                .build());

            wind.addEntry(eb.startFloatField(Component.literal("Aligned Dot: Component Scale"), cfg.windDotTextScale)
                .setDefaultValue(1.0f)
                .setTooltip(Component.literal("Only used when Aligned Dot: Show As Component above is on."))
                .setSaveConsumer(v -> cfg.windDotTextScale = Math.max(0.25f, v))
                .build());

            wind.addEntry(eb.startIntSlider(Component.literal("Aligned Dot: Size"), cfg.windDotSize, 2, 20)
                .setDefaultValue(4)
                .setTooltip(Component.literal("Only used when Aligned Dot: Show As Component above is off (square size)."))
                .setSaveConsumer(v -> cfg.windDotSize = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Component.literal("Aligned Dot: Match Crosshair Offset"), cfg.windDotMatchCrosshair)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Positions the aligned dot using the same sub-pixel-precise true\nscreen center as the Center Crosshair general setting, instead of\nthis HUD's own (slightly offset) position."))
                .setSaveConsumer(v -> cfg.windDotMatchCrosshair = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Component.literal("Auto-Aim"), cfg.windAutoAim)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Automatically rotate camera toward the wind direction (when not dark\ngreen = centred)."))
                .setSaveConsumer(v -> cfg.windAutoAim = v)
                .build());

            wind.addEntry(eb.startDoubleField(Component.literal("Auto-Aim Speed"), cfg.windAutoSpeed)
                .setDefaultValue(1.5)
                .setTooltip(Component.literal("Degrees per tick per unit of offset. Higher = snappier."))
                .setSaveConsumer(v -> cfg.windAutoSpeed = Math.max(0.1, Math.min(10.0, v)))
                .build());

            wind.addEntry(eb.startBooleanToggle(Component.literal("Invert Direction"), cfg.windInvert)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Flip left/right if the arrows point the wrong way."))
                .setSaveConsumer(v -> cfg.windInvert = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Component.literal("Only When Crouching"), cfg.windOnlyCrouching)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Auto-aim only activates while sneaking (Shift)."))
                .setSaveConsumer(v -> cfg.windOnlyCrouching = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Component.literal("Only When Breaking"), cfg.windOnlyBreaking)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Auto-aim only activates while left-click (mining) is held."))
                .setSaveConsumer(v -> cfg.windOnlyBreaking = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Component.literal("Arrow Auto-Aim (‹ ›)"), cfg.windArrowAutoAim)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Constant-speed aim correction using scoreboard arrow direction. Works\nindependently of Auto-Aim."))
                .setSaveConsumer(v -> cfg.windArrowAutoAim = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Component.literal("Arrow Auto-Aim Only When Crouching"), cfg.windArrowOnlyCrouching)
                .setDefaultValue(false)
                .setSaveConsumer(v -> cfg.windArrowOnlyCrouching = v)
                .build());

            wind.addEntry(eb.startBooleanToggle(Component.literal("Arrow Auto-Aim Only When Breaking"), cfg.windArrowOnlyBreaking)
                .setDefaultValue(false)
                .setSaveConsumer(v -> cfg.windArrowOnlyBreaking = v)
                .build());

            // ── TPS / Ping HUD ────────────────────────────────────────────────
            ConfigCategory hud = builder.getOrCreateCategory(Component.literal("HUD"));

            hud.addEntry(eb.startBooleanToggle(Component.literal("TPS & Ping HUD"), cfg.hudTpsEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Show server TPS and your ping. Drag it while no screen is open."))
                .setSaveConsumer(v -> cfg.hudTpsEnabled = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Component.literal("FPS"), cfg.hudFpsEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Show current FPS in the HUD."))
                .setSaveConsumer(v -> cfg.hudFpsEnabled = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Component.literal("IRL Clock"), cfg.hudClockEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Show real-world time in the HUD."))
                .setSaveConsumer(v -> cfg.hudClockEnabled = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Component.literal("12-Hour Clock"), cfg.hudClock12Hour)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Show the clock in 12-hour format (hh:mm:ss AM/PM) instead of 24-hour."))
                .setSaveConsumer(v -> cfg.hudClock12Hour = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Component.literal("HUD Edit Mode (drag with mouse)"), cfg.hudEditMode)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Turn this on, close the menu, then click-and-drag any HUD element to\nreposition it — a banner shows at the top of the screen while it's\nactive as a reminder. Off by default so a normal left-click during\ngameplay can never accidentally drag a HUD. Also toggleable in-game\nwith the HUD Edit Mode keybind."))
                .setSaveConsumer(v -> cfg.hudEditMode = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Component.literal("Show Border When Unlocked"), cfg.hudBorderEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Draw a colored border around the HUD when it is unlocked and draggable."))
                .setSaveConsumer(v -> cfg.hudBorderEnabled = v)
                .build());

            hud.addEntry(eb.startColorField(Component.literal("Border Color"), cfg.hudBorderColor)
                .setDefaultValue(0xFFFFFF)
                .setTooltip(Component.literal("Color of the HUD border shown when the HUD is unlocked."))
                .setSaveConsumer(v -> cfg.hudBorderColor = v)
                .build());

            hud.addEntry(eb.startIntSlider(Component.literal("HUD Component Alpha"), cfg.hudAlpha, 0, 255)
                .setDefaultValue(255)
                .setTooltip(Component.literal("Transparency of all HUD text. 255 = fully opaque, 0 = invisible."))
                .setSaveConsumer(v -> cfg.hudAlpha = v)
                .build());

            hud.addEntry(eb.startIntSlider(Component.literal("Ping Update Interval (ticks)"), cfg.hudPingIntervalTicks, 5, 200)
                .setDefaultValue(40)
                .setTooltip(Component.literal("How often the ping shown in the HUD is re-measured (20 ticks = 1\nsecond). Lower = more up-to-date but sends more ping requests."))
                .setSaveConsumer(v -> cfg.hudPingIntervalTicks = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Component.literal("Held Item HUD"), cfg.heldItemHudEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Draws the currently-held item near the crosshair with the same\nwhite top-down cooldown wipe vanilla draws over hotbar slots\n(SkyBlock items like the Artisanal/Runaan's Bow use this same vanilla\ncooldown system for their ability) — readable without glancing down\nat the hotbar. Drag it while HUD Edit Mode is on."))
                .setSaveConsumer(v -> cfg.heldItemHudEnabled = v)
                .build());

            hud.addEntry(eb.startFloatField(Component.literal("Held Item HUD Scale"), cfg.heldItemHudScale)
                .setDefaultValue(2.0f)
                .setTooltip(Component.literal("Size multiplier for the Held Item HUD. 1.0 = native 16px item size."))
                .setSaveConsumer(v -> cfg.heldItemHudScale = Math.max(0.25f, v))
                .build());

            hud.addEntry(eb.startBooleanToggle(Component.literal("Cooldown Timers HUD"), cfg.cooldownTimersHudEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Separate widget listing EVERY item currently on a vanilla cooldown\n(not just the held one) with its remaining time, e.g. \"Runaan's Bow:\n2.3s\" — picks up whatever's actually on cooldown automatically, no\nwatch list needed. Drag it while HUD Edit Mode is on."))
                .setSaveConsumer(v -> cfg.cooldownTimersHudEnabled = v)
                .build());

            hud.addEntry(eb.startFloatField(Component.literal("Cooldown Timers HUD Scale"), cfg.cooldownTimersHudScale)
                .setDefaultValue(1.0f)
                .setTooltip(Component.literal("Size multiplier for the Cooldown Timers HUD. 1.0 = normal size."))
                .setSaveConsumer(v -> cfg.cooldownTimersHudScale = Math.max(0.25f, v))
                .build());

            hud.addEntry(eb.startBooleanToggle(Component.literal("Cooldown Icons HUD"), cfg.cooldownIconsHudEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Same wipe-overlay idea as Held Item HUD, but as a row of icons for\nEVERY item currently on cooldown across the whole hotbar (see Include\nInventory below to extend that to the rest of your inventory too) —\nnot just whatever's currently held. Drag it while HUD Edit Mode is on."))
                .setSaveConsumer(v -> cfg.cooldownIconsHudEnabled = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Component.literal("Cooldown Icons HUD: Include Container"), cfg.cooldownIconsHudIncludeInventory)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Off scans only the hotbar (9 slots). On also scans the rest of your\ninventory for on-cooldown items."))
                .setSaveConsumer(v -> cfg.cooldownIconsHudIncludeInventory = v)
                .build());

            hud.addEntry(eb.startBooleanToggle(Component.literal("Cooldown Icons HUD: Show Time"), cfg.cooldownIconsHudShowTime)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Draws remaining seconds under each icon."))
                .setSaveConsumer(v -> cfg.cooldownIconsHudShowTime = v)
                .build());

            hud.addEntry(eb.startFloatField(Component.literal("Cooldown Icons HUD Scale"), cfg.cooldownIconsHudScale)
                .setDefaultValue(1.5f)
                .setTooltip(Component.literal("Size multiplier for the Cooldown Icons HUD. 1.0 = native 16px item size."))
                .setSaveConsumer(v -> cfg.cooldownIconsHudScale = Math.max(0.25f, v))
                .build());

            hud.addEntry(eb.startColorField(Component.literal("Good Color"), cfg.hudColorGood)
                .setDefaultValue(0x55FF55)
                .setTooltip(Component.literal("Color for good TPS (≥18) and low ping (<80ms)."))
                .setSaveConsumer(v -> cfg.hudColorGood = v)
                .build());

            hud.addEntry(eb.startColorField(Component.literal("Warn Color"), cfg.hudColorWarn)
                .setDefaultValue(0xFFFF55)
                .setTooltip(Component.literal("Color for medium TPS (14–18) and medium ping (80–150ms)."))
                .setSaveConsumer(v -> cfg.hudColorWarn = v)
                .build());

            hud.addEntry(eb.startColorField(Component.literal("Bad Color"), cfg.hudColorBad)
                .setDefaultValue(0xFF5555)
                .setTooltip(Component.literal("Color for bad TPS (<14) and high ping (>150ms)."))
                .setSaveConsumer(v -> cfg.hudColorBad = v)
                .build());

            hud.addEntry(eb.startColorField(Component.literal("Unknown Ping Color"), cfg.hudColorUnknown)
                .setDefaultValue(0xAAAAAA)
                .setTooltip(Component.literal("Color shown when ping is unavailable."))
                .setSaveConsumer(v -> cfg.hudColorUnknown = v)
                .build());

            hud.addEntry(eb.startIntField(Component.literal("HUD X"), cfg.hudTpsX)
                .setDefaultValue(5)
                .setTooltip(Component.literal("Horizontal position (drag in-game to reposition)."))
                .setSaveConsumer(v -> cfg.hudTpsX = Math.max(0, v))
                .build());

            hud.addEntry(eb.startIntField(Component.literal("HUD Y"), cfg.hudTpsY)
                .setDefaultValue(5)
                .setTooltip(Component.literal("Vertical position (drag in-game to reposition)."))
                .setSaveConsumer(v -> cfg.hudTpsY = Math.max(0, v))
                .build());
            hud.addEntry(eb.startFloatField(Component.literal("TPS HUD Scale"), cfg.hudTpsScale)
                .setDefaultValue(1.0f)
                .setTooltip(Component.literal("Size multiplier for the TPS/Ping HUD. 1.0 = normal size."))
                .setSaveConsumer(v -> cfg.hudTpsScale = Math.max(0.25f, Math.min(4.0f, v)))
                .build());

            hud.addEntry(eb.startTextField(Component.literal("Clock Timezone Override"), cfg.hudClockTimezone)
                .setDefaultValue("")
                .setTooltip(Component.literal("Leave empty to trust the JVM's own auto-detected timezone. Some\nlaunchers' bundled Java runtimes get this wrong — confirmed:\nPrismLauncher's \"java-runtime-delta\" resolves to UTC regardless of\nyour real timezone, throwing the clock off by however many hours you\nare from UTC. If the clock looks wrong, type your IANA zone id here\n(e.g. \"Europe/Copenhagen\", \"America/New_York\") to pin it correctly.\nInvalid values are ignored (falls back to auto-detected)."))
                .setSaveConsumer(v -> cfg.hudClockTimezone = v)
                .build());


            // ── Menu Throttle Detection ──────────────────────────────────────
            ConfigCategory throttle = builder.getOrCreateCategory(Component.literal("Menu Throttle"));

            throttle.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.menuThrottleDetectionEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Detects Hypixel's \"This menu has been throttled! Please slow down\"\nchat message. This is a server-side rate limit — a mod can't make\nmenus update faster, so this only reacts to it (alert + optional\nauto-close) instead of leaving you looking at a frozen, unresponsive\nmenu."))
                .setSaveConsumer(v -> cfg.menuThrottleDetectionEnabled = v)
                .build());

            throttle.addEntry(eb.startBooleanToggle(Component.literal("Auto-Close Menu"), cfg.menuThrottleAutoClose)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Automatically close the current menu when a throttle is detected,\ninstead of leaving it open and unresponsive."))
                .setSaveConsumer(v -> cfg.menuThrottleAutoClose = v)
                .build());

            throttle.addEntry(eb.startBooleanToggle(Component.literal("Sound"), cfg.menuThrottleSound)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Play a short sound when a throttle is detected."))
                .setSaveConsumer(v -> cfg.menuThrottleSound = v)
                .build());

            throttle.addEntry(eb.startIntSlider(Component.literal("Sound Volume (%)"), cfg.menuThrottleSoundVolumePercent, 0, 200)
                .setDefaultValue(60)
                .setTooltip(Component.literal("100 = normal, 200 = double amplitude. Applies whether Sound Volume\nOverride below is on or off."))
                .setSaveConsumer(v -> cfg.menuThrottleSoundVolumePercent = v)
                .build());

            throttle.addEntry(eb.startBooleanToggle(Component.literal("Sound Volume Override"), cfg.menuThrottleSoundOverrideVolume)
                .setDefaultValue(false)
                .setTooltip(Component.literal("ON: plays through a separate audio path entirely, bypassing\nMinecraft's own volume sliders — only your OS's output volume\napplies. Also enables Custom Sound File below.\nOFF: normal in-game sound, respects your Minecraft volume settings."))
                .setSaveConsumer(v -> cfg.menuThrottleSoundOverrideVolume = v)
                .build());

            throttle.addEntry(eb.startTextField(Component.literal("Custom Sound File"), cfg.menuThrottleSoundFile)
                .setDefaultValue("")
                .setTooltip(Component.literal("Only used when Sound Volume Override is ON. Full path to a sound file\non your PC (WAV/AU/AIFF — not MP3). Leave empty for the built-in beep."))
                .setSaveConsumer(v -> cfg.menuThrottleSoundFile = v)
                .build());

            throttle.addEntry(eb.startDoubleField(Component.literal("Cooldown (seconds)"), cfg.menuThrottleCooldownSec)
                .setDefaultValue(5.0)
                .setTooltip(Component.literal("How long to treat the menu as still throttled after detecting it —\napproximate, Hypixel doesn't publicly document the actual cooldown."))
                .setSaveConsumer(v -> cfg.menuThrottleCooldownSec = Math.max(0.5, v))
                .build());

            // ── Teleport/Camera Test Guard ──────────────────────────────
            ConfigCategory teleportGuard = builder.getOrCreateCategory(Component.literal("Teleport/Camera Test Guard"));

            teleportGuard.addEntry(eb.startTextDescription(Component.literal(
                "Hypixel staff (and anti-cheat generally) sometimes test a suspected macro/killaura " +
                "user by forcibly snapping their camera or position — a real player notices and reacts; " +
                "a bot on autopilot keeps going, which is the tell that gets people banned. That snap " +
                "arrives over the exact same packet as an ordinary teleport or respawn, so there's no " +
                "way to tell a real check apart from a normal one — this treats every server-forced " +
                "reposition as \"better safe than sorry.\"")).build());

            teleportGuard.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.teleportGuardEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Whenever the server forcibly sets your position/look, briefly force off\nevery feature listed below and alert you, so a manual check catches\nyou looking normal rather than mid-autopilot."))
                .setSaveConsumer(v -> cfg.teleportGuardEnabled = v)
                .build());

            teleportGuard.addEntry(eb.startIntSlider(Component.literal("Pause Duration (ticks)"), cfg.teleportGuardPauseTicks, 20, 400)
                .setDefaultValue(100)
                .setTooltip(Component.literal("How long automation stays force-disabled after a reposition (20 ticks\n= 1 second). Retriggers/extends if another reposition happens before\nthis runs out, so a series of checks keeps everything paused throughout."))
                .setSaveConsumer(v -> cfg.teleportGuardPauseTicks = v)
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Component.literal("Alert"), cfg.teleportGuardAlert)
                .setDefaultValue(true)
                .setTooltip(Component.literal("A flashing on-screen \"UR BEING MACRO CHECKED\" title/subtitle, a\nbanner for the whole pause duration, and a chat message —\ndeliberately hard to miss, since the point is making sure you\nactually notice."))
                .setSaveConsumer(v -> cfg.teleportGuardAlert = v)
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Component.literal("Alert Sound"), cfg.teleportGuardSound)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Plays a local-only alert bell (never broadcast to the server or other\nplayers) the instant a reposition happens."))
                .setSaveConsumer(v -> cfg.teleportGuardSound = v)
                .build());

            teleportGuard.addEntry(eb.startIntSlider(Component.literal("Sound Volume (%)"), cfg.teleportGuardSoundVolumePercent, 0, 200)
                .setDefaultValue(100)
                .setTooltip(Component.literal("100 = normal, 200 = double amplitude. Applies whether Sound Volume\nOverride below is on or off — on the normal path this is Minecraft's\nown volume argument; on the override path it's a decibel gain\napplied directly to the audio."))
                .setSaveConsumer(v -> cfg.teleportGuardSoundVolumePercent = v)
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Component.literal("Sound Volume Override"), cfg.teleportGuardSoundOverrideVolume)
                .setDefaultValue(true)
                .setTooltip(Component.literal("ON (default): plays through a separate audio path entirely,\nbypassing Minecraft's own volume sliders (Master/Blocks/etc.) — only\nyour OS's output volume applies, so this alert stays as attention-\ngrabbing as possible regardless of your in-game audio settings. Also\nenables Custom Sound File below.\nOFF: normal in-game sound, respects your Minecraft volume settings."))
                .setSaveConsumer(v -> cfg.teleportGuardSoundOverrideVolume = v)
                .build());

            teleportGuard.addEntry(eb.startTextField(Component.literal("Custom Sound File"), cfg.teleportGuardSoundFile)
                .setDefaultValue("")
                .setTooltip(Component.literal("Only used when Sound Volume Override is ON. Full path to a sound file\non your PC (WAV/AU/AIFF — not MP3). Leave empty for the built-in beep.\nInvalid/missing files silently fall back to the built-in beep."))
                .setSaveConsumer(v -> cfg.teleportGuardSoundFile = v)
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Component.literal("Suppress After Recent Action"), cfg.teleportGuardSuppressAfterAction)
                .setDefaultValue(true)
                .setTooltip(Component.literal("SkyBlock abilities (Ender Pearl, Aspect of the End, Wither Impact,\nwarp scrolls, ...) reposition you over the exact same packet a real\nstaff check uses. ON skips triggering if you recently right-clicked\na held item matching the list below — deliberately scoped to a\nspecific item, NOT any right-click/attack at all, since ordinary\nmining/combat has nothing to do with teleporting and shouldn't be\nable to suppress a real check."))
                .setSaveConsumer(v -> cfg.teleportGuardSuppressAfterAction = v)
                .build());

            teleportGuard.addEntry(eb.startStrList(Component.literal("Action Item Patterns"), new java.util.ArrayList<>(cfg.teleportGuardActionItemPatterns))
                .setDefaultValue(new java.util.ArrayList<>(java.util.Arrays.asList(
                    "ender pearl", "aspect of the end", "wither impact", "spirit leap", "rift prism",
                    "warp scroll", "personal teleporter", "portable ender chest", "grappling hook")))
                .setTooltip(Component.literal("Held-item name patterns (case-insensitive substring) that count as a\nself-triggered teleport ability for Suppress After Recent Action\nabove. Add your own if a teleport item you use isn't already listed."))
                .setSaveConsumer(v -> cfg.teleportGuardActionItemPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startStrList(Component.literal("Action Command Patterns"), new java.util.ArrayList<>(cfg.teleportGuardActionCommandPatterns))
                .setDefaultValue(new java.util.ArrayList<>(java.util.Arrays.asList("warp")))
                .setTooltip(Component.literal("Typed-command patterns (case-insensitive substring, no leading\nslash) that count as a self-triggered teleport — covers island warp\ncommands and similar, which right-clicking an item can't catch."))
                .setSaveConsumer(v -> cfg.teleportGuardActionCommandPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startStrList(Component.literal("Action NPC Patterns"), new java.util.ArrayList<>(cfg.teleportGuardActionNpcPatterns))
                .setDefaultValue(new java.util.ArrayList<>())
                .setTooltip(Component.literal("NPC name patterns (case-insensitive substring) that count as a\nself-triggered teleport when right-clicked — covers fast-travel NPCs\nand similar, which right-clicking a held item can't catch. Empty by\ndefault (no generic name every server/area shares) — add the\nspecific NPC's name once you hit a false positive from it."))
                .setSaveConsumer(v -> cfg.teleportGuardActionNpcPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Component.literal("Suppress On Teleport Pad"), cfg.teleportGuardSuppressOnPad)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Teleport pads (Crystal Hollows/Dwarven Mines fast travel, private\nisland warp pads, ...) are walked onto, not right-clicked, so the\naction-item check above can't catch them. ON skips triggering if you\nwere standing on a block matching Pad Block Patterns below."))
                .setSaveConsumer(v -> cfg.teleportGuardSuppressOnPad = v)
                .build());

            teleportGuard.addEntry(eb.startStrList(Component.literal("Pad Block Patterns"), new java.util.ArrayList<>(cfg.teleportGuardPadBlockPatterns))
                .setDefaultValue(new java.util.ArrayList<>(java.util.Arrays.asList("end_portal_frame")))
                .setTooltip(Component.literal("Block name/id patterns (case-insensitive) that count as a teleport\npad's surface for Suppress On Teleport Pad above. Defaults to\nend_portal_frame — Hypixel commonly builds pads from that block, just\nreskinned. Add more if a specific pad uses something else (F3 + look\nat the block to find its id)."))
                .setSaveConsumer(v -> cfg.teleportGuardPadBlockPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Component.literal("Suppress On Bedrock"), cfg.teleportGuardSuppressOnBedrock)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Some farming setups use a bedrock floor/platform. OFF by default —\nbedrock is common enough elsewhere (world borders, spawn platforms,\nobsidian generators) that blanket-matching it isn't always wanted.\nUses the same arrival-based suppression as pad blocks, so idling on\nbedrock doesn't create a permanent blind spot against a real check."))
                .setSaveConsumer(v -> cfg.teleportGuardSuppressOnBedrock = v)
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Component.literal("Warn On Mining Island"), cfg.teleportGuardWarnOnMiningIsland)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Nags once per arrival if Teleport Guard isn't live and you've just\nentered a mining island — matched against the sidebar scoreboard\ntext, same as Tool Swap's area filter."))
                .setSaveConsumer(v -> cfg.teleportGuardWarnOnMiningIsland = v)
                .build());

            teleportGuard.addEntry(eb.startStrList(Component.literal("Mining Island Patterns"), new java.util.ArrayList<>(cfg.teleportGuardMiningIslandPatterns))
                .setDefaultValue(new java.util.ArrayList<>(java.util.Arrays.asList(
                    "gold mine", "deep caverns", "dwarven mines", "crystal hollows", "mining islands", "glacite")))
                .setTooltip(Component.literal("Sidebar text patterns (case-insensitive) that count as being on a\nmining island for Warn On Mining Island above."))
                .setSaveConsumer(v -> cfg.teleportGuardMiningIslandPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Component.literal("Warn On Farming Island"), cfg.teleportGuardWarnOnFarmingIsland)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Nags once per arrival if Teleport Guard isn't live and you've just\nentered a farming island (the Garden by default) — matched against\nthe sidebar scoreboard text."))
                .setSaveConsumer(v -> cfg.teleportGuardWarnOnFarmingIsland = v)
                .build());

            teleportGuard.addEntry(eb.startStrList(Component.literal("Farming Island Patterns"), new java.util.ArrayList<>(cfg.teleportGuardFarmingIslandPatterns))
                .setDefaultValue(new java.util.ArrayList<>(java.util.Arrays.asList("the garden")))
                .setTooltip(Component.literal("Sidebar text patterns (case-insensitive) that count as being on a\nfarming island for Warn On Farming Island above."))
                .setSaveConsumer(v -> cfg.teleportGuardFarmingIslandPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startBooleanToggle(Component.literal("Only On Certain Islands"), cfg.teleportGuardOnlyOnCertainIslands)
                .setDefaultValue(false)
                .setTooltip(Component.literal("OFF (default): the guard is active everywhere once enabled above.\nON: the whole guard — suppression, alerts, force-disable, everything\n— only actually runs while you're on an island matching Active\nIsland Patterns below; anywhere else it behaves as if disabled.\nAn EMPTY pattern list is treated as no restriction (stays active\neverywhere), so turning this on alone can't silently disable\nprotection."))
                .setSaveConsumer(v -> cfg.teleportGuardOnlyOnCertainIslands = v)
                .build());

            teleportGuard.addEntry(eb.startStrList(Component.literal("Active Island Patterns"), new java.util.ArrayList<>(cfg.teleportGuardActiveIslandPatterns))
                .setDefaultValue(new java.util.ArrayList<>())
                .setTooltip(Component.literal("Sidebar text patterns (case-insensitive) the guard is restricted to\nwhen Only On Certain Islands above is ON. Empty = no restriction."))
                .setSaveConsumer(v -> cfg.teleportGuardActiveIslandPatterns = new java.util.ArrayList<>(v))
                .build());

            teleportGuard.addEntry(eb.startIntSlider(Component.literal("Suppression Window (ticks)"), cfg.teleportGuardSuppressWindowTicks, 1, 200)
                .setDefaultValue(4)
                .setTooltip(Component.literal("How long after a matching right-click/pad a reposition still counts\nas self-triggered (20 ticks = 1 second) — does NOT apply to respawn,\nsee Respawn Suppression Window below. Kept tight by default — the\nclick/pad detection is event-based now (not tick-polled), so this\nmainly just needs to cover the packet round-trip, not generous timing\nslack. Live-tested (SSBUX) down to 4 ticks (~0.2s) as the lowest value\nthat still reliably suppresses. Raise it if a slow-traveling ability\n(e.g. a far-thrown Ender Pearl) still slips through."))
                .setSaveConsumer(v -> cfg.teleportGuardSuppressWindowTicks = v)
                .build());

            teleportGuard.addEntry(eb.startIntSlider(Component.literal("Respawn Suppression Window (ticks)"), cfg.teleportGuardRespawnSuppressWindowTicks, 1, 400)
                .setDefaultValue(200)
                .setTooltip(Component.literal("How long after health hits 0 a reposition still counts as self-\ntriggered — armed from the moment of death itself (SkyBlock's custom\ncombat system means that's the only reliable signal), not just an\nactual respawn packet, so this needs to span the whole death screen\n-> respawn -> world-load sequence, not just the last leg of it."))
                .setSaveConsumer(v -> cfg.teleportGuardRespawnSuppressWindowTicks = v)
                .build());

            teleportGuard.addEntry(eb.startIntSlider(Component.literal("Focus-Regain Suppression Window (ticks)"), cfg.teleportGuardFocusSuppressWindowTicks, 1, 400)
                .setDefaultValue(100)
                .setTooltip(Component.literal("How long after alt-tabbing back into the game a reposition still\ncounts as self-triggered movement-desync correction, not a staff\ncheck. Also auto-extends for up to 2s past the alt-tab itself if you\nmove the mouse in that window — the correction is usually provoked\nby that first look movement, not the focus event alone, so a too-\ntight window here was still false-triggering on \"tab back in, then\nmove the mouse a moment later.\""))
                .setSaveConsumer(v -> cfg.teleportGuardFocusSuppressWindowTicks = v)
                .build());
            teleportGuard.addEntry(eb.startBooleanToggle(Component.literal("Suppress On Join"), cfg.teleportGuardSuppressOnJoin)
                .setDefaultValue(true)
                .setTooltip(Component.literal("OFF: every reposition triggers the guard, including the ordinary one\nright after joining/rejoining a server (or Hypixel's lobby<->game\ntransitions) — noisier, but catches the edge case of a real staff\ncheck landing in that same window (e.g. an admin teleporting you to\na different world moments after you connect).\nON (default): skips triggering right after a (re)join, since that's\nfar more often just the ordinary spawn-in than a real check."))
                .setSaveConsumer(v -> cfg.teleportGuardSuppressOnJoin = v)
                .build());


            java.util.function.BiConsumer<String, String> teleportGuardDisableToggle = (label, key) ->
                teleportGuard.addEntry(eb.startBooleanToggle(Component.literal(label), cfg.teleportGuardForceDisableKeys.contains(key))
                    .setDefaultValue(false)
                    .setSaveConsumer(v -> {
                        if (v) { if (!cfg.teleportGuardForceDisableKeys.contains(key)) cfg.teleportGuardForceDisableKeys.add(key); }
                        else cfg.teleportGuardForceDisableKeys.remove(key);
                    })
                    .build());

            teleportGuardDisableToggle.accept("Tool Swap", "toolswap.enabled");
            teleportGuardDisableToggle.accept("Weapon Swap", "toolswap.weapon_enabled");

            // ── No Break ──────────────────────────────────────────────────────
            ConfigCategory noBreak = builder.getOrCreateCategory(Component.literal("No Break"));

            noBreak.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.noBreakEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Prevent left-click mining of blocks not in your list. Toggle with the\n½ key."))
                .setSaveConsumer(v -> cfg.noBreakEnabled = v)
                .build());

            noBreak.addEntry(eb.startBooleanToggle(Component.literal("Whitelist Mode"), cfg.noBreakWhitelist)
                .setDefaultValue(true)
                .setTooltip(Component.literal("ON = only listed blocks can be broken.\nOFF = listed blocks cannot be broken (blacklist)."))
                .setSaveConsumer(v -> cfg.noBreakWhitelist = v)
                .build());

            noBreak.addEntry(eb.startStrList(Component.literal("Always-Protected Blocks"), new ArrayList<>(cfg.noBreakBlocks))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Component.literal("Blocks that can NEVER be broken regardless of what tool you hold.\nSubstring patterns matched against block registry IDs.\nAliases: mithril, titanium, gemstone\n\nExamples:\n  stained_glass\n  mithril\n  titanium\n  gemstone"))
                .setSaveConsumer(v -> cfg.noBreakBlocks = new ArrayList<>(v))
                .build());

            noBreak.addEntry(eb.startStrList(Component.literal("Per-Tool Rules"), new ArrayList<>(cfg.noBreakRules))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Component.literal("One rule per line. Two formats:\n\nNew: toolPattern W|B block1, block2, ...\n  W = whitelist: only protect the listed blocks when holding this tool\n    B = blacklist: protect ALL blocks EXCEPT the listed ones when\n  holding this tool\n\nLegacy: blockPattern toolPattern\n  (still works — protects that block when holding that tool)\n\nExamples:\n  Pickonimbus W stained_glass, prismarine, mithril\n  Drill B dirt, stone, gravel\n  mithril Pickonimbus"))
                .setSaveConsumer(v -> cfg.noBreakRules = new ArrayList<>(v))
                .build());

            // ── No Interact ───────────────────────────────────────────────────
            ConfigCategory noInt = builder.getOrCreateCategory(Component.literal("No Interact"));

            noInt.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.noInteractEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Prevent right-click interactions with blocks/entities/items."))
                .setSaveConsumer(v -> cfg.noInteractEnabled = v)
                .build());

            noInt.addEntry(eb.startBooleanToggle(Component.literal("Block Use (Right-Click)"), cfg.noInteractPreventUse)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Prevent right-clicking blocks not in the list (chests, buttons, etc.)."))
                .setSaveConsumer(v -> cfg.noInteractPreventUse = v)
                .build());

            noInt.addEntry(eb.startBooleanToggle(Component.literal("Prevent Ability (All Right-Click)"), cfg.noInteractPreventAbility)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Cancel ALL right-click actions while holding a matching tool — block\nuse, entity interact, and item use (pickaxe abilities etc.). Ignores\nblock list; use Tool Filter to control which tools trigger this."))
                .setSaveConsumer(v -> cfg.noInteractPreventAbility = v)
                .build());

            noInt.addEntry(eb.startBooleanToggle(Component.literal("Whitelist Mode"), cfg.noInteractWhitelist)
                .setDefaultValue(true)
                .setTooltip(Component.literal("ON = only listed blocks can be right-clicked.\nOFF = listed blocks cannot be right-clicked (blacklist)."))
                .setSaveConsumer(v -> cfg.noInteractWhitelist = v)
                .build());

            noInt.addEntry(eb.startStrList(Component.literal("Always-Blocked Blocks"), new ArrayList<>(cfg.noInteractBlocks))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Component.literal("Blocks that can NEVER be right-clicked regardless of what tool you hold.\nSubstring patterns matched against block registry IDs.\nAliases: mithril, titanium, gemstone\n\nExamples:\n  chest\n  button\n  mithril"))
                .setSaveConsumer(v -> cfg.noInteractBlocks = new ArrayList<>(v))
                .build());

            noInt.addEntry(eb.startStrList(Component.literal("Per-Tool Rules"), new ArrayList<>(cfg.noInteractRules))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Component.literal("One rule per line. Two formats:\n\nNew: toolPattern W|B block1, block2, ...\n    W = whitelist: only block right-click on the listed blocks when\n  holding this tool\n    B = blacklist: block right-click on ALL blocks EXCEPT the listed\n  ones\n\nLegacy: blockPattern toolPattern\n  (still works)\n\nExamples:\n  Pickonimbus W chest, crafting_table\n  chest Pickonimbus"))
                .setSaveConsumer(v -> cfg.noInteractRules = new ArrayList<>(v))
                .build());

            // ── Tool Swap ─────────────────────────────────────────────────────
            ConfigCategory swap = builder.getOrCreateCategory(Component.literal("Tool Swap"));

            swap.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.toolSwapEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Automatically switch to the right tool when looking at a matching block.\nBind a key to toggle on/off. Also toggleable via /ssbu toolswap."))
                .setSaveConsumer(v -> cfg.toolSwapEnabled = v)
                .build());

            swap.addEntry(eb.startBooleanToggle(Component.literal("Prevent Swap on Weapon"), cfg.toolSwapPreventOnWeapon)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Do not swap while holding a sword, bow, crossbow, or trident.\nUseful to avoid accidentally swapping off a weapon mid-combat."))
                .setSaveConsumer(v -> cfg.toolSwapPreventOnWeapon = v)
                .build());

            swap.addEntry(eb.startBooleanToggle(Component.literal("Wildcard Matching"), cfg.toolSwapWildcard)
                .setDefaultValue(true)
                .setTooltip(Component.literal("ON = patterns match any substring of the block/item ID or display name.\nOFF = exact match required (namespace optional for minecraft: items)."))
                .setSaveConsumer(v -> cfg.toolSwapWildcard = v)
                .build());

            swap.addEntry(eb.startBooleanToggle(Component.literal("Only When Breaking"), cfg.toolSwapOnlyBreaking)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Only swap while left-click (mining) is held."))
                .setSaveConsumer(v -> cfg.toolSwapOnlyBreaking = v)
                .build());

            swap.addEntry(eb.startBooleanToggle(Component.literal("Only When Crouching"), cfg.toolSwapOnlyCrouching)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Only swap while sneaking (Shift)."))
                .setSaveConsumer(v -> cfg.toolSwapOnlyCrouching = v)
                .build());

            swap.addEntry(eb.startBooleanToggle(Component.literal("Pause Mining on Swap"), cfg.toolSwapPauseMining)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Cancel block-break progress for 1 tick when a tool swap occurs.\nPrevents accidentally chipping a block with the wrong tool right as\nyou swap."))
                .setSaveConsumer(v -> cfg.toolSwapPauseMining = v)
                .build());

            swap.addEntry(eb.startStrList(Component.literal("Swap Rules"), new ArrayList<>(cfg.toolSwapRules))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Component.literal("One rule per line:  <block_pattern> <tool_pattern> [area_filter]\n\nBlock aliases:\n  mithril  → gray wool + cyan terracotta + light blue wool\n  titanium → polished diorite\n  gemstone → matches all gemstone blocks by name\n\nExamples:\n  mithril mithril_pickaxe\n  titanium drill\n  gemstone drill\n  mithril mithril_pickaxe mines_of_divan\n\nPatterns are case-insensitive substrings. Underscores = spaces."))
                .setSaveConsumer(v -> cfg.toolSwapRules = new ArrayList<>(v))
                .build());

            swap.addEntry(eb.startBooleanToggle(Component.literal("Pickobulus Override"), cfg.toolSwapPickobulusOverride)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Only affects Tool Swap Rules whose tool token exactly matches\nPickobulus Pattern below (e.g. \"gemstone pickobulus\") — for those\nrules only, while a Pickobulus in your hotbar is off cooldown, ignore\nOnly When Breaking/Crouching, and look out to Pickobulus Range instead\nof normal reach. This does NOT make any block swap to Pickobulus on\nits own — you need a rule that targets it. Detects \"ready\" via\nvanilla's item cooldown display; if Pickobulus doesn't use that, this\nwill always read ready."))
                .setSaveConsumer(v -> cfg.toolSwapPickobulusOverride = v)
                .build());

            swap.addEntry(eb.startTextField(Component.literal("Pickobulus Pattern"), cfg.toolSwapPickobulusPattern)
                .setDefaultValue("pickobulus")
                .setTooltip(Component.literal("Item pattern used to find Pickobulus in your hotbar, and to identify\nwhich Tool Swap Rules target it (the rule's tool token must match this\nexactly)."))
                .setSaveConsumer(v -> cfg.toolSwapPickobulusPattern = v)
                .build());

            swap.addEntry(eb.startDoubleField(Component.literal("Pickobulus Range"), cfg.toolSwapPickobulusRange)
                .setDefaultValue(18.0)
                .setTooltip(Component.literal("How far to look for a matching block when the Pickobulus override is\nactive."))
                .setSaveConsumer(v -> cfg.toolSwapPickobulusRange = Math.max(1.0, v))
                .build());

            // ── Mining Stall Detection ───────────────────────────────────────
            ConfigCategory stall = builder.getOrCreateCategory(Component.literal("Mining Stall Detection"));

            stall.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.miningStallDetectionEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("While attack is continuously held on the same block, if it hasn't\nactually broken after a while, briefly abort mining instead of\ngrinding indefinitely. Releasing attack (or aiming elsewhere) resets\nit — it never fires right after a fresh press."))
                .setSaveConsumer(v -> cfg.miningStallDetectionEnabled = v)
                .build());

            stall.addEntry(eb.startIntSlider(Component.literal("Stall Detect Ticks"), cfg.miningStallTicks, 1, 200)
                .setDefaultValue(40)
                .setTooltip(Component.literal("Ticks (20/sec) of holding attack on the same block without it\nbreaking before it's considered stalled."))
                .setSaveConsumer(v -> cfg.miningStallTicks = Math.max(1, v))
                .build());

            stall.addEntry(eb.startIntSlider(Component.literal("Stall Pause Ticks"), cfg.miningStallPauseTicks, 1, 100)
                .setDefaultValue(10)
                .setTooltip(Component.literal("How long to suppress mining after a stall is detected."))
                .setSaveConsumer(v -> cfg.miningStallPauseTicks = Math.max(1, v))
                .build());

            stall.addEntry(eb.startBooleanToggle(Component.literal("Stall Sound"), cfg.miningStallSound)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Play a short sound when a mining stall is detected."))
                .setSaveConsumer(v -> cfg.miningStallSound = v)
                .build());

            stall.addEntry(eb.startIntSlider(Component.literal("Stall Sound Volume (%)"), cfg.miningStallSoundVolumePercent, 0, 200)
                .setDefaultValue(60)
                .setTooltip(Component.literal("100 = normal, 200 = double amplitude. Applies whether Stall Sound\nVolume Override below is on or off."))
                .setSaveConsumer(v -> cfg.miningStallSoundVolumePercent = v)
                .build());

            stall.addEntry(eb.startBooleanToggle(Component.literal("Stall Sound Volume Override"), cfg.miningStallSoundOverrideVolume)
                .setDefaultValue(false)
                .setTooltip(Component.literal("ON: plays through a separate audio path entirely, bypassing\nMinecraft's own volume sliders — only your OS's output volume\napplies. Also enables Stall Custom Sound File below.\nOFF: normal in-game sound, respects your Minecraft volume settings."))
                .setSaveConsumer(v -> cfg.miningStallSoundOverrideVolume = v)
                .build());

            stall.addEntry(eb.startTextField(Component.literal("Stall Custom Sound File"), cfg.miningStallSoundFile)
                .setDefaultValue("")
                .setTooltip(Component.literal("Only used when Stall Sound Volume Override is ON. Full path to a\nsound file on your PC (WAV/AU/AIFF — not MP3). Leave empty for the\nbuilt-in beep."))
                .setSaveConsumer(v -> cfg.miningStallSoundFile = v)
                .build());

            stall.addEntry(eb.startBooleanToggle(Component.literal("Stall Counter"), cfg.miningStallCounter)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Show an action bar message with a running count each time a stall is\ndetected."))
                .setSaveConsumer(v -> cfg.miningStallCounter = v)
                .build());

            stall.addEntry(eb.startBooleanToggle(Component.literal("Stall Counter HUD"), cfg.miningStallHudEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Show a small always-on HUD box with the running stall count, instead\nof (or alongside) the action bar message. Turn on HUD Edit Mode (in\nthe HUD category) to drag it."))
                .setSaveConsumer(v -> cfg.miningStallHudEnabled = v)
                .build());

            stall.addEntry(eb.startStrList(Component.literal("Stall Per-Block Ticks"), new ArrayList<>(cfg.miningStallBlockOverrides))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Component.literal("Some blocks legitimately take longer to actually break than others\n(harder blocks, deliberately-slower tools) — override the global\nStall Detect Ticks for specific blocks instead of triggering too\nearly on all of them.\n\nFormat: blockPattern ticks (first match wins, falls back to Stall\nDetect Ticks otherwise)\n\nExamples:\n  obsidian 100\n  mithril 60"))
                .setSaveConsumer(v -> cfg.miningStallBlockOverrides = new ArrayList<>(v))
                .build());

            stall.addEntry(eb.startStrList(Component.literal("Stall Ignore Blocks"), new ArrayList<>(cfg.miningStallIgnoreBlocks))
                .setDefaultValue(new ArrayList<>(Arrays.asList("torch")))
                .setTooltip(Component.literal("Blocks stall detection never watches at all, regardless of any\nthreshold — for blocks that aren't really \"mined\" for progress but\ncan still get held-left-click aimed at them for a long time as part\nof normal, intentional gameplay (e.g. torches during the Crystal\nHollows Puzzler's memory puzzle). Defaults to torch."))
                .setSaveConsumer(v -> cfg.miningStallIgnoreBlocks = new ArrayList<>(v))
                .build());

            // ── Creeper Warning ───────────────────────────────────────────────
            ConfigCategory creeperWarning = builder.getOrCreateCategory(Component.literal("Creeper Warning"));

            creeperWarning.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.creeperWarningEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Warns (sound + optional chat message) the first time a Creeper comes\nwithin range — useful in mining spots (e.g. the gunpowder-heavy\nmines) where one can silently walk up next to you. Warns once per\ncreeper; it can warn again about the same one if it leaves range and\ncomes back."))
                .setSaveConsumer(v -> cfg.creeperWarningEnabled = v)
                .build());

            creeperWarning.addEntry(eb.startDoubleField(Component.literal("Warning Range"), cfg.creeperWarningRange)
                .setDefaultValue(10.0)
                .setTooltip(Component.literal("Blocks. A Creeper within this distance of you triggers the warning."))
                .setSaveConsumer(v -> cfg.creeperWarningRange = Math.max(1.0, v))
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Component.literal("Chat Alert"), cfg.creeperWarningAlert)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Show a chat message when a Creeper triggers the warning, in addition\nto the sound."))
                .setSaveConsumer(v -> cfg.creeperWarningAlert = v)
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Component.literal("Warning Sound"), cfg.creeperWarningSound)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Play a sound when a Creeper triggers the warning."))
                .setSaveConsumer(v -> cfg.creeperWarningSound = v)
                .build());

            creeperWarning.addEntry(eb.startIntSlider(Component.literal("Warning Sound Volume (%)"), cfg.creeperWarningSoundVolumePercent, 0, 200)
                .setDefaultValue(100)
                .setTooltip(Component.literal("100 = normal, 200 = double amplitude. Applies whether Warning Sound\nVolume Override below is on or off."))
                .setSaveConsumer(v -> cfg.creeperWarningSoundVolumePercent = v)
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Component.literal("Warning Sound Volume Override"), cfg.creeperWarningSoundOverrideVolume)
                .setDefaultValue(false)
                .setTooltip(Component.literal("ON: plays through a separate audio path entirely, bypassing\nMinecraft's own volume sliders — only your OS's output volume\napplies. Also enables Warning Custom Sound File below.\nOFF: normal in-game sound, respects your Minecraft volume settings."))
                .setSaveConsumer(v -> cfg.creeperWarningSoundOverrideVolume = v)
                .build());

            creeperWarning.addEntry(eb.startTextField(Component.literal("Warning Custom Sound File"), cfg.creeperWarningSoundFile)
                .setDefaultValue("")
                .setTooltip(Component.literal("Only used when Warning Sound Volume Override is ON. Full path to a\nsound file on your PC (WAV/AU/AIFF — not MP3). Leave empty for the\nbuilt-in beep."))
                .setSaveConsumer(v -> cfg.creeperWarningSoundFile = v)
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Component.literal("Directional Sound"), cfg.creeperWarningDirectionalSound)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Plays the warning sound AT the creeper's actual position through\nMinecraft's own sound engine (real stereo pan/falloff toward it)\ninstead of a flat non-positional sound. Only possible while Warning\nSound Volume Override above is off — no effect while that's on."))
                .setSaveConsumer(v -> cfg.creeperWarningDirectionalSound = v)
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Component.literal("Require Ignited"), cfg.creeperWarningRequireIgnited)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Only warns once a creeper's fuse has actually started (a real,\nclient-synced flag, not a heuristic) — i.e. it's already close enough\nand already noticed you, seconds from exploding. Off by default\n(plain proximity)."))
                .setSaveConsumer(v -> cfg.creeperWarningRequireIgnited = v)
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Component.literal("Require Facing"), cfg.creeperWarningRequireFacing)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Only warns while a creeper is facing toward you (held for Facing\nTicks below) — Creepers don't expose a synced AI-target flag, so this\napproximates \"actively engaging me\" instead of just \"nearby\"."))
                .setSaveConsumer(v -> cfg.creeperWarningRequireFacing = v)
                .build());

            creeperWarning.addEntry(eb.startDoubleField(Component.literal("Facing Angle"), cfg.creeperWarningFacingAngleDegrees)
                .setDefaultValue(45.0)
                .setTooltip(Component.literal("How many degrees off-center still counts as \"facing you\", when\nRequire Facing above is on."))
                .setSaveConsumer(v -> cfg.creeperWarningFacingAngleDegrees = Math.max(0.0, Math.min(180.0, v)))
                .build());

            creeperWarning.addEntry(eb.startIntSlider(Component.literal("Facing Ticks"), cfg.creeperWarningFacingTicks, 0, 60)
                .setDefaultValue(10)
                .setTooltip(Component.literal("How many consecutive ticks the facing angle must hold before it\ncounts, when Require Facing above is on."))
                .setSaveConsumer(v -> cfg.creeperWarningFacingTicks = Math.max(0, v))
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Component.literal("Direction Arrow"), cfg.creeperWarningArrowEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Draws a small smoothly-rotating arrow around the crosshair pointing\ntoward every currently-matching creeper — see Pitch-Aware below for\nwhether it also accounts for looking up/down, not just left/right."))
                .setSaveConsumer(v -> cfg.creeperWarningArrowEnabled = v)
                .build());

            creeperWarning.addEntry(eb.startIntSlider(Component.literal("Direction Arrow Radius"), cfg.creeperWarningArrowRadius, 10, 200)
                .setDefaultValue(60)
                .setTooltip(Component.literal("Distance in pixels from the center of the screen the arrows are\ndrawn at."))
                .setSaveConsumer(v -> cfg.creeperWarningArrowRadius = v)
                .build());

            creeperWarning.addEntry(eb.startBooleanToggle(Component.literal("Direction Arrow Pitch-Aware"), cfg.creeperWarningArrowPitchAware)
                .setDefaultValue(true)
                .setTooltip(Component.literal("On (default): the arrow tilts up/down for a creeper above/below\nyour eye level, not just left/right for one to the side. Off: a\nsimpler \"flat compass\" that only ever points left/right, ignoring\nheight entirely — easier to read at a glance, less precise."))
                .setSaveConsumer(v -> cfg.creeperWarningArrowPitchAware = v)
                .build());
            creeperWarning.addEntry(eb.startBooleanToggle(Component.literal("Include Invisible"), cfg.creeperWarningIncludeInvisible)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Off (default) = only visible creepers warn — SkyBlock creepers are\nfrequently invisible-base entities with the real visual handled\nseparately, and warning about something not visibly there reads as a\nfalse positive. On re-includes invisible ones."))
                .setSaveConsumer(v -> cfg.creeperWarningIncludeInvisible = v)
                .build());


            // ── Angry Mob Warning ────────────────────────────────────────────
            ConfigCategory angryMob = builder.getOrCreateCategory(Component.literal("Angry Mob Warning"));

            angryMob.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.angryMobWarningEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Same idea as Creeper Warning, generalized to ANY hostile mob type\n(zombies, skeletons, spiders, endermen, ...) — warns (sound + optional\nchat) the first time one starts targeting you, and draws a small\ndirectional arrow around the crosshair for every one currently doing\nso."))
                .setSaveConsumer(v -> cfg.angryMobWarningEnabled = v)
                .build());

            angryMob.addEntry(eb.startDoubleField(Component.literal("Warning Range"), cfg.angryMobWarningRange)
                .setDefaultValue(16.0)
                .setTooltip(Component.literal("Blocks. A targeting mob within this distance of you triggers the\nwarning and shows a directional arrow."))
                .setSaveConsumer(v -> cfg.angryMobWarningRange = Math.max(1.0, v))
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Component.literal("Chat Alert"), cfg.angryMobWarningAlert)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Show a chat message when a mob triggers the warning, in addition to\nthe sound."))
                .setSaveConsumer(v -> cfg.angryMobWarningAlert = v)
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Component.literal("Warning Sound"), cfg.angryMobWarningSound)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Play a sound when a mob triggers the warning."))
                .setSaveConsumer(v -> cfg.angryMobWarningSound = v)
                .build());

            angryMob.addEntry(eb.startIntSlider(Component.literal("Warning Sound Volume (%)"), cfg.angryMobWarningSoundVolumePercent, 0, 200)
                .setDefaultValue(100)
                .setTooltip(Component.literal("100 = normal, 200 = double amplitude. Applies whether Warning Sound\nVolume Override below is on or off."))
                .setSaveConsumer(v -> cfg.angryMobWarningSoundVolumePercent = v)
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Component.literal("Warning Sound Volume Override"), cfg.angryMobWarningSoundOverrideVolume)
                .setDefaultValue(false)
                .setTooltip(Component.literal("ON: plays through a separate audio path entirely, bypassing\nMinecraft's own volume sliders — only your OS's output volume\napplies. Also enables Warning Custom Sound File below.\nOFF: normal in-game sound, respects your Minecraft volume settings."))
                .setSaveConsumer(v -> cfg.angryMobWarningSoundOverrideVolume = v)
                .build());

            angryMob.addEntry(eb.startTextField(Component.literal("Warning Custom Sound File"), cfg.angryMobWarningSoundFile)
                .setDefaultValue("")
                .setTooltip(Component.literal("Only used when Warning Sound Volume Override is ON. Full path to a\nsound file on your PC (WAV/AU/AIFF — not MP3). Leave empty for the\nbuilt-in beep."))
                .setSaveConsumer(v -> cfg.angryMobWarningSoundFile = v)
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Component.literal("Directional Sound"), cfg.angryMobWarningDirectionalSound)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Plays the warning sound AT the mob's actual position through\nMinecraft's own sound engine (real stereo pan/falloff toward it)\ninstead of a flat non-positional sound. Only possible while Warning\nSound Volume Override above is off — no effect while that's on."))
                .setSaveConsumer(v -> cfg.angryMobWarningDirectionalSound = v)
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Component.literal("Direction Arrow"), cfg.angryMobWarningArrowEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Draws a small smoothly-rotating arrow around the crosshair pointing\ntoward every currently-targeting mob — see Pitch-Aware below for\nwhether it also accounts for looking up/down, not just left/right."))
                .setSaveConsumer(v -> cfg.angryMobWarningArrowEnabled = v)
                .build());

            angryMob.addEntry(eb.startIntSlider(Component.literal("Direction Arrow Radius"), cfg.angryMobWarningArrowRadius, 10, 200)
                .setDefaultValue(60)
                .setTooltip(Component.literal("Distance in pixels from the center of the screen the arrows are\ndrawn at."))
                .setSaveConsumer(v -> cfg.angryMobWarningArrowRadius = v)
                .build());


            angryMob.addEntry(eb.startDoubleField(Component.literal("Facing Angle"), cfg.angryMobWarningFacingAngleDegrees)
                .setDefaultValue(45.0)
                .setTooltip(Component.literal("How many degrees off-center still counts as \"facing you\", for mob\ntypes with no synced anger state (i.e. not Wolf/Bee/Zombified\nPiglin/Polar Bear)."))
                .setSaveConsumer(v -> cfg.angryMobWarningFacingAngleDegrees = Math.max(0.0, Math.min(180.0, v)))
                .build());

            angryMob.addEntry(eb.startIntSlider(Component.literal("Facing Ticks"), cfg.angryMobWarningFacingTicks, 0, 60)
                .setDefaultValue(10)
                .setTooltip(Component.literal("How many consecutive ticks the facing angle must hold before it\ncounts — filters out a momentary glance while wandering."))
                .setSaveConsumer(v -> cfg.angryMobWarningFacingTicks = Math.max(0, v))
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Component.literal("Exclude Invisible"), cfg.angryMobWarningExcludeInvisible)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Custom SkyBlock mobs are sometimes an invisible base entity with the\nreal visual appearance handled separately — warning about something\nthat isn't visibly there at all reads as a false positive even when\nthe underlying entity is technically real."))
                .setSaveConsumer(v -> cfg.angryMobWarningExcludeInvisible = v)
                .build());
            angryMob.addEntry(eb.startBooleanToggle(Component.literal("World Icon"), cfg.angryMobWarningWorldIconEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Small \"⚠\" icon floating just above each currently-targeting mob's\nhead, projected from its actual world position — marks exactly WHICH\nnearby mob(s) triggered the warning at a glance. An addition\nalongside the direction arrows above, not a replacement — works\nindependently of whether Direction Arrow is on."))
                .setSaveConsumer(v -> cfg.angryMobWarningWorldIconEnabled = v)
                .build());

            angryMob.addEntry(eb.startFloatField(Component.literal("World Icon Scale"), cfg.angryMobWarningWorldIconScale)
                .setDefaultValue(1.0f)
                .setTooltip(Component.literal("Size multiplier for the World Icon. 1.0 = normal size."))
                .setSaveConsumer(v -> cfg.angryMobWarningWorldIconScale = Math.max(0.1f, v))
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Component.literal("Direction Arrow Pitch-Aware"), !cfg.angryMobWarningArrowIgnorePitch)
                .setDefaultValue(true)
                .setTooltip(Component.literal("On (default): the arrow accounts for both left/right AND up/down, so a\ntarget above or below your view tilts it. Off: a flat compass that only\nshows which way to turn left/right — simpler to read at a glance."))
                .setSaveConsumer(v -> cfg.angryMobWarningArrowIgnorePitch = !v)
                .build());

            angryMob.addEntry(eb.startFloatField(Component.literal("Arrow Size"), cfg.angryMobWarningArrowSize)
                .setDefaultValue(1.0f)
                .setTooltip(Component.literal("Static size multiplier for the arrows. 1.0 = original size. Still\napplies as the baseline even when Arrow Distance Size below is on."))
                .setSaveConsumer(v -> cfg.angryMobWarningArrowSize = Math.max(0.1f, v))
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Component.literal("Arrow Layer By Distance"), cfg.angryMobWarningArrowLayerByDistance)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Sorts draw order so closer targets' arrows are drawn LAST (on top)\nwhenever two overlap on screen, instead of an arbitrary one winning."))
                .setSaveConsumer(v -> cfg.angryMobWarningArrowLayerByDistance = v)
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Component.literal("Arrow Distance Alpha"), cfg.angryMobWarningArrowDistanceAlpha)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Closer targets' arrows draw fully opaque, farther ones fade toward\nArrow Alpha Min instead of always being solid."))
                .setSaveConsumer(v -> cfg.angryMobWarningArrowDistanceAlpha = v)
                .build());

            angryMob.addEntry(eb.startIntSlider(Component.literal("Arrow Alpha Min"), cfg.angryMobWarningArrowAlphaMin, 0, 255)
                .setDefaultValue(60)
                .setTooltip(Component.literal("Alpha at max range when Arrow Distance Alpha is on."))
                .setSaveConsumer(v -> cfg.angryMobWarningArrowAlphaMin = v)
                .build());

            angryMob.addEntry(eb.startBooleanToggle(Component.literal("Arrow Distance Size"), cfg.angryMobWarningArrowDistanceSize)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Closer targets' arrows draw bigger, farther ones shrink toward\nArrow Size Min — separate from (and layered on top of) the static\nArrow Size above."))
                .setSaveConsumer(v -> cfg.angryMobWarningArrowDistanceSize = v)
                .build());

            angryMob.addEntry(eb.startFloatField(Component.literal("Arrow Size Min"), cfg.angryMobWarningArrowSizeMin)
                .setDefaultValue(0.5f)
                .setTooltip(Component.literal("Size multiplier at max range when Arrow Distance Size is on."))
                .setSaveConsumer(v -> cfg.angryMobWarningArrowSizeMin = Math.max(0.05f, v))
                .build());


            // ── Weapon Swap ───────────────────────────────────────────────────
            ConfigCategory weaponSwap = builder.getOrCreateCategory(Component.literal("Weapon Swap"));

            weaponSwap.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.toolSwapWeaponEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Automatically switch to the matching weapon when looking at a matching\nentity.\nToggle with the Numpad 0 key (rebindable in Controls)."))
                .setSaveConsumer(v -> cfg.toolSwapWeaponEnabled = v)
                .build());

            weaponSwap.addEntry(eb.startBooleanToggle(Component.literal("Wildcard Matching"), cfg.toolSwapWildcard)
                .setDefaultValue(true)
                .setTooltip(Component.literal("ON = entity and weapon patterns match any substring.\nOFF = exact match required.\nShared with Tool Swap wildcard setting."))
                .setSaveConsumer(v -> cfg.toolSwapWildcard = v)
                .build());

            weaponSwap.addEntry(eb.startBooleanToggle(Component.literal("Only When Breaking"), cfg.toolSwapWeaponOnlyBreaking)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Only swap weapons while left-click (attacking) is held."))
                .setSaveConsumer(v -> cfg.toolSwapWeaponOnlyBreaking = v)
                .build());

            weaponSwap.addEntry(eb.startBooleanToggle(Component.literal("Only When Crouching"), cfg.toolSwapWeaponOnlyCrouching)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Only swap weapons while sneaking (Shift)."))
                .setSaveConsumer(v -> cfg.toolSwapWeaponOnlyCrouching = v)
                .build());

            weaponSwap.addEntry(eb.startBooleanToggle(Component.literal("Attack on Swap"), cfg.weaponSwapAttackOnSwap)
                .setDefaultValue(false)
                .setTooltip(Component.literal("When a weapon swap fires: block the in-progress attack with the old item,\nthen attack once with the new weapon on the next tick."))
                .setSaveConsumer(v -> cfg.weaponSwapAttackOnSwap = v)
                .build());

            weaponSwap.addEntry(eb.startStrList(Component.literal("Weapon Rules"), new ArrayList<>(cfg.toolSwapWeaponRules))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Component.literal("One rule per line:  <entity_pattern> <weapon_pattern>\n\nEntity aliases:\n  monsters / hostile / hostiles → Monster\n  angry / targeting_me          → mob targeting you\n  mobs / all_mobs / all         → any Mob\n  (anything else)               → substring of entity type/display name\n\nExamples:\n  hostile sword\n  targeting_me axe\n  zombie Reaper\n  monsters Reaper_Scythe\n\nPatterns are case-insensitive. Underscores = spaces."))
                .setSaveConsumer(v -> cfg.toolSwapWeaponRules = new ArrayList<>(v))
                .build());

            // ── Material Goals ───────────────────────────────────────────────
            ConfigCategory goals = builder.getOrCreateCategory(Component.literal("Material Goals"));

            goals.addEntry(eb.startBooleanToggle(Component.literal("Exclude Higher Tiers"), cfg.materialGoalsExcludeHigherTiers)
                .setDefaultValue(true)
                .setTooltip(Component.literal("A goal only counts material at or below its own target tier — e.g.\na goal targeting plain Enchanted Redstone ignores Enchanted Redstone\nBlocks you're holding. SkyBlock material conversion only goes UP\n(raw -> enchanted -> enchanted block), never back down, so a higher\ntier can't actually be turned into units of a lower-tier goal.\nTurning this off restores the old behavior (every tier of a chain\npooled together)."))
                .setSaveConsumer(v -> cfg.materialGoalsExcludeHigherTiers = v)
                .build());

            goals.addEntry(eb.startBooleanToggle(Component.literal("Suppress Purchases"), cfg.materialGoalsSuppressPurchases)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Briefly ignores inventory increases right after a detected Bazaar/\nAuction House purchase confirmation screen, so buying material\ndoesn't get miscounted as goal progress."))
                .setSaveConsumer(v -> cfg.materialGoalsSuppressPurchases = v)
                .build());

            goals.addEntry(eb.startBooleanToggle(Component.literal("Sack Tracking (default for new goals)"), cfg.materialGoalsSackTracking)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Read item counts off the Sack GUI whenever you open it and cache them,\nso goal progress includes what's in your sacks (not just your\ninventory). Sacks aren't otherwise readable by the client.\n\nThis is only the default applied when a goal is created — each goal\nstores its own copy from then on, toggleable per-goal with /ssbu goal\nsack <index> <true|false> without affecting other goals."))
                .setSaveConsumer(v -> cfg.materialGoalsSackTracking = v)
                .build());

            goals.addEntry(eb.startBooleanToggle(Component.literal("Show Raw Amounts"), cfg.materialGoalsShowRaw)
                .setDefaultValue(true)
                .setTooltip(Component.literal("When available, also show progress converted down to the base (raw)\ntier alongside the goal's own tier."))
                .setSaveConsumer(v -> cfg.materialGoalsShowRaw = v)
                .build());

            goals.addEntry(eb.startBooleanToggle(Component.literal("Show Goals HUD"), cfg.materialGoalsHudEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Always-on progress bars for your active goals, so you don't have to\nopen the Goal screen just to check them. Drag it while no screen is\nopen (respects the HUD lock setting)."))
                .setSaveConsumer(v -> cfg.materialGoalsHudEnabled = v)
                .build());

            goals.addEntry(eb.startFloatField(Component.literal("Goals HUD Scale"), cfg.materialGoalsHudScale)
                .setDefaultValue(1.0f)
                .setTooltip(Component.literal("Size multiplier for the Goals HUD (position is set by dragging it\nin-game). 1.0 = normal size."))
                .setSaveConsumer(v -> cfg.materialGoalsHudScale = Math.max(0.25f, Math.min(4.0f, v)))
                .build());

            goals.addEntry(eb.startStrList(Component.literal("Material Chains"), new ArrayList<>(cfg.materialChains))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Component.literal("Conversion chains used by /ssbu goal and the Goal screen (Numpad 6 by\ndefault).\nFormat: chainId tier0:pattern:1 tier1:pattern:ratioFromPrevTier ...\nThe pattern matches the item's display name (case-insensitive,\nunderscores = spaces).\nExample:\n    mithril raw:mithril:1 enchanted:enchanted_mithril:160\n  refined:refined_mithril:160"))
                .setSaveConsumer(v -> cfg.materialChains = new ArrayList<>(v))
                .build());

            goals.addEntry(eb.startStrList(Component.literal("Active Goals"), new ArrayList<>(cfg.materialGoals))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Component.literal("Format: chainId tierId targetAmount [baselineBase] [sackTracking],\ne.g. \"mithril enchanted 16\".\nbaselineBase (base/tier0 units) is subtracted from your current total\nbefore showing progress —\nset by /ssbu goal need so a goal starts at 0 and only counts material\ncollected after it was\nadded, ignoring what you already had. Omit it for an absolute target.\nsackTracking (true/false) overrides the global Sack Tracking default\nfor just this goal.\nEasier to manage via /ssbu goal add/need/quick/remove/sack/clear/list\nor the Goal screen."))
                .setSaveConsumer(v -> cfg.materialGoals = new ArrayList<>(v))
                .build());

            // ── Deploy Helper ────────────────────────────────────────────────
            ConfigCategory deployHelper = builder.getOrCreateCategory(Component.literal("Deploy Helper"));

            deployHelper.addEntry(eb.startTextDescription(Component.literal(
                "Never touches your hotbar or uses/places anything itself. It just tracks how long "
                + "until an item's effect runs out and reminds you (sound + HUD countdown) when it's "
                + "time to redeploy it yourself.")).build());

            deployHelper.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.deployHelperEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Toggle with Numpad 3 in-game. Starts tracking a rule once it sees the\nitem either used manually or already held in your hotbar while enabled."))
                .setSaveConsumer(v -> cfg.deployHelperEnabled = v)
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Component.literal("Auto Mode"), cfg.deployHelperAutoMode)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Finds deployables on its own — any item whose tooltip says\n\"Ability: Deploy\" or \"... DEPLOYABLE\" (Power Orbs, Flares, Mithril\nLantern, Umberella...) — and reads each one's duration straight from\nits tooltip. No rules needed. The countdown starts when you deploy it\n(right-click) and clears when you join a world or switch servers.\nManual rules still work alongside it and take priority for any item\nthey match."))
                .setSaveConsumer(v -> cfg.deployHelperAutoMode = v)
                .build());

            deployHelper.addEntry(eb.startDoubleField(Component.literal("Auto Mode Buffer (seconds)"), cfg.deployHelperAutoBufferSec)
                .setDefaultValue(3.0).setMin(0)
                .setTooltip(Component.literal("How early Auto Mode reminds you, before the effect actually ends."))
                .setSaveConsumer(v -> cfg.deployHelperAutoBufferSec = v)
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Component.literal("Auto Mode: Show Ready Items"), cfg.deployHelperAutoShowReady)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Also list deployables in your inventory that you haven't deployed\nyet in this world, with their duration."))
                .setSaveConsumer(v -> cfg.deployHelperAutoShowReady = v)
                .build());

            deployHelper.addEntry(eb.startStrList(Component.literal("Rules"), new ArrayList<>(cfg.deployHelperRules))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Component.literal("One rule per line. Format: itemPattern durationSeconds [bufferSeconds]\n\nitemPattern     — item display name or registry ID substring.\nUnderscores = spaces.\ndurationSeconds — how long the item's effect lasts before it needs\nre-using.\nbufferSeconds   — how early to remind you, before the effect actually\nends (default 3). Add a trailing \"t\" to give this in ticks (20/sec)\ninstead of seconds, e.g. \"5t\" = 5 ticks.\n\nExamples:\n  mithril_lantern 300 5\n  dwarven_lantern 300 5t\n  healing_wand 20 3"))
                .setSaveConsumer(v -> cfg.deployHelperRules = new ArrayList<>(v))
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Component.literal("HUD"), cfg.deployHelperHudEnabled)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Show a countdown for each tracked rule. Drag it while no screen is\nopen (respects the HUD lock setting)."))
                .setSaveConsumer(v -> cfg.deployHelperHudEnabled = v)
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Component.literal("Alert Toast"), cfg.deployHelperAlert)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Show an on-screen toast the moment a rule is due for redeploy."))
                .setSaveConsumer(v -> cfg.deployHelperAlert = v)
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Component.literal("Sound"), cfg.deployHelperSound)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Play a sound the moment a rule is due for redeploy. Rings once per\ndue window — it won't nag every tick, only again after you've\nactually redeployed and the timer restarts."))
                .setSaveConsumer(v -> cfg.deployHelperSound = v)
                .build());

            deployHelper.addEntry(eb.startIntSlider(Component.literal("Sound Volume (%)"), cfg.deployHelperSoundVolumePercent, 0, 200)
                .setDefaultValue(100)
                .setTooltip(Component.literal("100 = normal, 200 = double amplitude. Applies whether Sound Volume\nOverride below is on or off."))
                .setSaveConsumer(v -> cfg.deployHelperSoundVolumePercent = v)
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Component.literal("Sound Volume Override"), cfg.deployHelperSoundOverrideVolume)
                .setDefaultValue(false)
                .setTooltip(Component.literal("ON: plays through a separate audio path entirely, bypassing\nMinecraft's own volume sliders — only your OS's output volume\napplies. Also enables Custom Sound File below.\nOFF: normal in-game sound, respects your Minecraft volume settings."))
                .setSaveConsumer(v -> cfg.deployHelperSoundOverrideVolume = v)
                .build());

            deployHelper.addEntry(eb.startTextField(Component.literal("Custom Sound File"), cfg.deployHelperSoundFile)
                .setDefaultValue("")
                .setTooltip(Component.literal("Only used when Sound Volume Override is ON. Full path to a sound file\non your PC (WAV/AU/AIFF — not MP3). Leave empty for the built-in\nnotification ping."))
                .setSaveConsumer(v -> cfg.deployHelperSoundFile = v)
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Component.literal("Reset Timer On Toggle"), cfg.deployHelperResetTimerOnToggle)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Resets every rule's timer to 0 elapsed whenever Deploy Helper is\nturned on or off. Without this, time keeps passing while it's off, so\nre-enabling later could immediately nag instead of starting a fresh\nfull wait."))
                .setSaveConsumer(v -> cfg.deployHelperResetTimerOnToggle = v)
                .build());

            deployHelper.addEntry(eb.startBooleanToggle(Component.literal("Reset Timer On Server Swap"), cfg.deployHelperResetTimerOnIslandChange)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Resets every rule's timer to 0 elapsed when you arrive on a new\nisland, since a timer tracked on the island you just left is stale —\neach island is a genuinely separate backend server. Server swap is\ndetected via Minecraft's own level-loading screen closing, after\nServer Swap Delay below."))
                .setSaveConsumer(v -> cfg.deployHelperResetTimerOnIslandChange = v)
                .build());

            deployHelper.addEntry(eb.startIntSlider(Component.literal("Server Swap Delay (ticks)"), cfg.deployHelperServerSwapDelayTicks, 0, 200)
                .setDefaultValue(20)
                .setTooltip(Component.literal("How long after the level-loading screen closes before actually\nresetting — chunks/entities/hotbar state aren't necessarily settled\nyet the instant it closes. Only matters if Reset Timer On Server Swap\nabove is on."))
                .setSaveConsumer(v -> cfg.deployHelperServerSwapDelayTicks = Math.max(0, v))
                .build());

            // ── Optimal Mining Helper ────────────────────────────────────────
            ConfigCategory optimalMining = builder.getOrCreateCategory(Component.literal("Optimal Mining Helper"));

            optimalMining.addEntry(eb.startTextDescription(Component.literal(
                "Never touches your camera or your mining. It just picks whichever matching block "
                + "within range is the best one to mine next and draws a small marker on it — the "
                + "same priority-weighted targeting SSBUX's Aim Assist uses, minus the actual aiming.")).build());

            optimalMining.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.optimalMiningEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Toggle with Numpad 1 in-game."))
                .setSaveConsumer(v -> cfg.optimalMiningEnabled = v)
                .build());

            optimalMining.addEntry(eb.startDoubleField(Component.literal("Range"), cfg.optimalMiningRange)
                .setDefaultValue(4.5)
                .setMin(1.0)
                .setTooltip(Component.literal("How far away a matching block can be and still get picked."))
                .setSaveConsumer(v -> cfg.optimalMiningRange = Math.max(1.0, v))
                .build());

            optimalMining.addEntry(eb.startDoubleField(Component.literal("FOV"), cfg.optimalMiningFov)
                .setDefaultValue(30.0)
                .setMin(1.0).setMax(180.0)
                .setTooltip(Component.literal("How far off-center (degrees) a matching block can be and still get\npicked. Lower = only considers blocks close to where you're already\nlooking."))
                .setSaveConsumer(v -> cfg.optimalMiningFov = Math.max(1.0, Math.min(180.0, v)))
                .build());

            optimalMining.addEntry(eb.startStrList(Component.literal("Blocks"), new ArrayList<>(cfg.optimalMiningBlocks))
                .setDefaultValue(new ArrayList<>())
                .setTooltip(Component.literal("Block patterns to consider, one per line (registry ID or display\nname substring, underscores = spaces). Add a trailing priority\nnumber to prefer that pattern over plain (priority 0) matches, e.g.\n\"mithril 3\"."))
                .setSaveConsumer(v -> cfg.optimalMiningBlocks = new ArrayList<>(v))
                .build());

            optimalMining.addEntry(eb.startBooleanToggle(Component.literal("Target All Blocks"), cfg.optimalMiningTargetAll)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Overrides every toggle and pattern below — any non-air, non-fluid\nblock in range/FOV can be picked."))
                .setSaveConsumer(v -> cfg.optimalMiningTargetAll = v)
                .build());

            addOptimalMiningOreRow(optimalMining, eb, "Diamond",       () -> cfg.optimalMiningTargetDiamond,       v -> cfg.optimalMiningTargetDiamond = v,       () -> cfg.optimalMiningPriorityDiamond,       v -> cfg.optimalMiningPriorityDiamond = v);
            addOptimalMiningOreRow(optimalMining, eb, "Emerald",       () -> cfg.optimalMiningTargetEmerald,       v -> cfg.optimalMiningTargetEmerald = v,       () -> cfg.optimalMiningPriorityEmerald,       v -> cfg.optimalMiningPriorityEmerald = v);
            addOptimalMiningOreRow(optimalMining, eb, "Gold",          () -> cfg.optimalMiningTargetGold,          v -> cfg.optimalMiningTargetGold = v,          () -> cfg.optimalMiningPriorityGold,          v -> cfg.optimalMiningPriorityGold = v);
            addOptimalMiningOreRow(optimalMining, eb, "Iron",          () -> cfg.optimalMiningTargetIron,          v -> cfg.optimalMiningTargetIron = v,          () -> cfg.optimalMiningPriorityIron,          v -> cfg.optimalMiningPriorityIron = v);
            addOptimalMiningOreRow(optimalMining, eb, "Coal",          () -> cfg.optimalMiningTargetCoal,          v -> cfg.optimalMiningTargetCoal = v,          () -> cfg.optimalMiningPriorityCoal,          v -> cfg.optimalMiningPriorityCoal = v);
            addOptimalMiningOreRow(optimalMining, eb, "Lapis",         () -> cfg.optimalMiningTargetLapis,         v -> cfg.optimalMiningTargetLapis = v,         () -> cfg.optimalMiningPriorityLapis,         v -> cfg.optimalMiningPriorityLapis = v);
            addOptimalMiningOreRow(optimalMining, eb, "Redstone",      () -> cfg.optimalMiningTargetRedstone,      v -> cfg.optimalMiningTargetRedstone = v,      () -> cfg.optimalMiningPriorityRedstone,      v -> cfg.optimalMiningPriorityRedstone = v);
            addOptimalMiningOreRow(optimalMining, eb, "Ancient Debris", () -> cfg.optimalMiningTargetAncientDebris, v -> cfg.optimalMiningTargetAncientDebris = v, () -> cfg.optimalMiningPriorityAncientDebris, v -> cfg.optimalMiningPriorityAncientDebris = v);
            addOptimalMiningOreRow(optimalMining, eb, "Obsidian",      () -> cfg.optimalMiningTargetObsidian,      v -> cfg.optimalMiningTargetObsidian = v,      () -> cfg.optimalMiningPriorityObsidian,      v -> cfg.optimalMiningPriorityObsidian = v);

            optimalMining.addEntry(eb.startColorField(Component.literal("Marker Color"),
                    (cfg.optimalMiningColorR << 16) | (cfg.optimalMiningColorG << 8) | cfg.optimalMiningColorB)
                .setDefaultValue(0x00DCFF)
                .setTooltip(Component.literal("Marker outline color."))
                .setSaveConsumer(v -> {
                    cfg.optimalMiningColorR = (v >> 16) & 0xFF;
                    cfg.optimalMiningColorG = (v >> 8) & 0xFF;
                    cfg.optimalMiningColorB = v & 0xFF;
                })
                .build());

            optimalMining.addEntry(eb.startIntSlider(Component.literal("Marker Alpha"), cfg.optimalMiningAlpha, 0, 255)
                .setDefaultValue(255)
                .setTooltip(Component.literal("Marker outline opacity."))
                .setSaveConsumer(v -> cfg.optimalMiningAlpha = v)
                .build());

            optimalMining.addEntry(eb.startDoubleField(Component.literal("Marker Size"), cfg.optimalMiningMarkerSize)
                .setDefaultValue(0.35)
                .setMin(0.05).setMax(0.5)
                .setTooltip(Component.literal("Half-width (in blocks) of the marker square drawn on the target's\nface."))
                .setSaveConsumer(v -> cfg.optimalMiningMarkerSize = Math.max(0.05, Math.min(0.5, v)))
                .build());

            optimalMining.addEntry(eb.startFloatField(Component.literal("Marker Line Width"), cfg.optimalMiningLineWidth)
                .setDefaultValue(1.5f)
                .setTooltip(Component.literal("Thickness of the marker's outline."))
                .setSaveConsumer(v -> cfg.optimalMiningLineWidth = Math.max(0.5f, v))
                .build());

            // ── Attackable Indicator ─────────────────────────────────────────
            ConfigCategory attackable = builder.getOrCreateCategory(Component.literal("Attackable Indicator"));

            attackable.addEntry(eb.startTextDescription(Component.literal(
                "Never touches your aim or attack. Just draws a small marker under the crosshair "
                + "whenever whatever's under it right now is a live, attackable entity — the same one "
                + "vanilla itself would swing at.")).build());

            attackable.addEntry(eb.startBooleanToggle(Component.literal("Enabled"), cfg.attackableIndicatorEnabled)
                .setDefaultValue(true)
                .setSaveConsumer(v -> cfg.attackableIndicatorEnabled = v)
                .build());

            attackable.addEntry(eb.startBooleanToggle(Component.literal("[Debug] Show For Invisible Mobs"), cfg.attackableIndicatorShowInvisible)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Off by default: fully invisible entities never trigger the\nindicator, so it can't be used to detect invisible mobs/players that\nshouldn't be detectable at all. Charged creepers are always shown\nregardless — vanilla already reveals their glow outline while\ninvisible. Turn this on to go back to showing for every invisible\nattackable entity."))
                .setSaveConsumer(v -> cfg.attackableIndicatorShowInvisible = v)
                .build());

            attackable.addEntry(eb.startBooleanToggle(Component.literal("Show As Component"), cfg.attackableIndicatorUseText)
                .setDefaultValue(true)
                .setTooltip(Component.literal("On (default) draws the Component field below as a label. Off draws the\nsmall triangle instead."))
                .setSaveConsumer(v -> cfg.attackableIndicatorUseText = v)
                .build());

            attackable.addEntry(eb.startBooleanToggle(Component.literal("Match Crosshair Offset"), cfg.attackableIndicatorMatchCrosshair)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Positions using the same sub-pixel-precise true screen center as the\nCenter Crosshair general setting, instead of the window's own\nalready-rounded center — keeps this exactly lined up with the\ncrosshair even at window sizes/GUI scales where plain integer\ncentering lands a pixel off."))
                .setSaveConsumer(v -> cfg.attackableIndicatorMatchCrosshair = v)
                .build());

            attackable.addEntry(eb.startTextField(Component.literal("Component"), cfg.attackableIndicatorText)
                .setDefaultValue("🞖")
                .setTooltip(Component.literal("Only used when Show As Component above is on."))
                .setSaveConsumer(v -> cfg.attackableIndicatorText = v == null || v.isBlank() ? "🞖" : v)
                .build());

            attackable.addEntry(eb.startFloatField(Component.literal("Component Scale"), cfg.attackableIndicatorTextScale)
                .setDefaultValue(1.0f)
                .setTooltip(Component.literal("Only used when Show As Component above is on. Size multiplier for\nthe text label."))
                .setSaveConsumer(v -> cfg.attackableIndicatorTextScale = Math.max(0.25f, v))
                .build());

            attackable.addEntry(eb.startIntSlider(Component.literal("Size"), cfg.attackableIndicatorSize, 2, 20)
                .setDefaultValue(6)
                .setTooltip(Component.literal("Only used when Show As Component above is off (triangle size)."))
                .setSaveConsumer(v -> cfg.attackableIndicatorSize = v)
                .build());

            attackable.addEntry(eb.startIntSlider(Component.literal("Offset Below Crosshair"), cfg.attackableIndicatorOffsetY, 0, 40)
                .setDefaultValue(12)
                .setSaveConsumer(v -> cfg.attackableIndicatorOffsetY = v)
                .build());

            attackable.addEntry(eb.startColorField(Component.literal("Color"),
                    (cfg.attackableIndicatorColorR << 16) | (cfg.attackableIndicatorColorG << 8) | cfg.attackableIndicatorColorB)
                .setDefaultValue(0xFF3C3C)
                .setSaveConsumer(v -> {
                    cfg.attackableIndicatorColorR = (v >> 16) & 0xFF;
                    cfg.attackableIndicatorColorG = (v >> 8) & 0xFF;
                    cfg.attackableIndicatorColorB = v & 0xFF;
                })
                .build());

            attackable.addEntry(eb.startIntSlider(Component.literal("Alpha"), cfg.attackableIndicatorAlpha, 0, 255)
                .setDefaultValue(255)
                .setSaveConsumer(v -> cfg.attackableIndicatorAlpha = v)
                .build());
            attackable.addEntry(eb.startBooleanToggle(Component.literal("Charged Creeper Counts As Visible"), cfg.attackableIndicatorChargedCreeperVisible)
                .setDefaultValue(true)
                .setTooltip(Component.literal("A charged creeper's electric aura still shows while it's invisible.\nON: treat it as visible."))
                .setSaveConsumer(v -> cfg.attackableIndicatorChargedCreeperVisible = v)
                .build());

            attackable.addEntry(eb.startBooleanToggle(Component.literal("Glowing Counts As Visible"), cfg.attackableIndicatorGlowingVisible)
                .setDefaultValue(true)
                .setTooltip(Component.literal("A glowing outline (Glowing effect, spectral arrows, etc.) still shows\nwhile a mob is invisible. ON: treat it as visible."))
                .setSaveConsumer(v -> cfg.attackableIndicatorGlowingVisible = v)
                .build());

            attackable.addEntry(eb.startBooleanToggle(Component.literal("Visible Gear Counts As Visible"), cfg.attackableIndicatorGearVisible)
                .setDefaultValue(true)
                .setTooltip(Component.literal("An invisible mob wearing armor or holding an item still has that gear\ndrawn by vanilla, so you can see it anyway. ON: treat it as visible."))
                .setSaveConsumer(v -> cfg.attackableIndicatorGearVisible = v)
                .build());


            // ── Experience Bottles ──────────────────────────────────────────────
            ConfigCategory expBottles = builder.getOrCreateCategory(Component.literal("Experience Bottles"));

            expBottles.addEntry(eb.startBooleanToggle(Component.literal("Auto-Throw Experience Bottles"), cfg.autoThrowExpBottlesEnabled)
                .setDefaultValue(false)
                .setTooltip(Component.literal("While holding right-click on a matching Experience Bottle (see the\npatterns list below), re-throws it every few ticks instead of\nneeding a fresh click per throw (vanilla only throws once per click).\nInterval is randomized between the two values below, re-rolled after\nevery throw."))
                .setSaveConsumer(v -> cfg.autoThrowExpBottlesEnabled = v)
                .build());

            expBottles.addEntry(eb.startStrList(Component.literal("Exp Bottle Patterns"), new ArrayList<>(cfg.autoThrowExpBottlesPatterns))
                .setDefaultValue(new ArrayList<>(Arrays.asList("experience_bottle")))
                .setTooltip(Component.literal("EXACT held-item display name (not a substring, unlike other pattern\nlists) that counts as a throwable bottle. Defaults to just the plain\nExperience Bottle — SkyBlock's Grand/Titanic/Colossal tiers all\ncontain \"Experience Bottle\" in their own name too, so add those\nexplicitly (e.g. \"grand_experience_bottle\") if you also want them\nincluded."))
                .setSaveConsumer(v -> cfg.autoThrowExpBottlesPatterns = new ArrayList<>(v))
                .build());

            expBottles.addEntry(eb.startIntSlider(Component.literal("Exp Bottle Min Ticks"), cfg.autoThrowExpBottlesMinTicks, 1, 20)
                .setDefaultValue(2)
                .setTooltip(Component.literal("Fastest allowed gap between throws (20 ticks = 1 second)."))
                .setSaveConsumer(v -> cfg.autoThrowExpBottlesMinTicks = v)
                .build());

            expBottles.addEntry(eb.startIntSlider(Component.literal("Exp Bottle Max Ticks"), cfg.autoThrowExpBottlesMaxTicks, 1, 20)
                .setDefaultValue(4)
                .setTooltip(Component.literal("Slowest allowed gap between throws — each throw picks a random delay\nbetween Min and Max Ticks, so consecutive throws aren't perfectly\nevenly spaced."))
                .setSaveConsumer(v -> cfg.autoThrowExpBottlesMaxTicks = v)
                .build());

            // ── Invisible Players ─────────────────────────────────────────────
            ConfigCategory invisEsp = builder.getOrCreateCategory(Component.literal("Invisible Players"));

            invisEsp.addEntry(eb.startBooleanToggle(Component.literal("Force Show Name Tag"), cfg.invisPlayerShowNameTag)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Render the name tag of players with the vanilla Invisible flag set\n(e.g. Potion of Invisibility) instead of hiding it, the same way\nvanilla already shows nametags of invisible teammates — just without\nneeding to be on their team."))
                .setSaveConsumer(v -> cfg.invisPlayerShowNameTag = v)
                .build());
            invisEsp.addEntry(eb.startBooleanToggle(Component.literal("Hide Names Of Naked Invisible Players"), cfg.invisPlayerHideNakedNames)
                .setDefaultValue(true)
                .setTooltip(Component.literal("Force Show Name Tag (regular Invisible Players page) normally shows\nthe name of every invisible player. ON: an invisible player wearing no\narmor and holding nothing — fully invisible in vanilla — keeps their\nname hidden too."))
                .setSaveConsumer(v -> cfg.invisPlayerHideNakedNames = v)
                .build());


            return builder.build();
        };
    }

    /** One ore's "Target X" toggle + "X Priority" slider pair for Optimal Mining Helper — same
     *  shape repeated for every ore type, factored out rather than pasted nine times over. */
    private static void addOptimalMiningOreRow(ConfigCategory category, ConfigEntryBuilder eb, String label,
            java.util.function.Supplier<Boolean> targetGetter, java.util.function.Consumer<Boolean> targetSetter,
            java.util.function.Supplier<Integer> priorityGetter, java.util.function.Consumer<Integer> prioritySetter) {
        category.addEntry(eb.startBooleanToggle(Component.literal("Target " + label), targetGetter.get())
            .setDefaultValue(false)
            .setSaveConsumer(targetSetter::accept)
            .build());
        category.addEntry(eb.startIntSlider(Component.literal(label + " Priority"), priorityGetter.get(), 0, 10)
            .setDefaultValue(0)
            .setTooltip(Component.literal("Higher = preferred over other matches. Only matters while Target " + label + " above is on."))
            .setSaveConsumer(prioritySetter::accept)
            .build());
    }
}
