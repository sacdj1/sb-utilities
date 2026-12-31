package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import com.example.sbadditions.EspColor;
import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Block Highlight — deliberately NOT called "ESP": a translucent colored overlay fills only the
 * EXPOSED faces (a face touching an actual air block) of matched blocks, rendered with a normal
 * depth test so it's hidden behind walls/terrain like anything else in the world, never drawn
 * through solid blocks. Fully buried matches (all 6 neighbours solid, nothing exposed) are skipped
 * during the scan entirely — not just hidden visually — so a large deep vein doesn't cost render
 * time for blocks you could never actually see anyway.
 */
public class BlockHighlight {

    // Package-private (not private) — HighlightMeshModel reads the exposure flags directly, see
    // meshTargetFor() below. outlineColor is null (use the global Border Color) unless this
    // position's matched pattern gave its own via "Outlined" set mode — see buildPatterns.
    // flatColor is null (use the global Flat Color toggle) unless this pattern gave its own
    // "flat"/"notexture"/"noflat"/"texture" override — also buildPatterns. outlineCycle is null/empty
    // unless this pattern gave its own "outlineAnimated color1 color2 ..." list — takes precedence
    // over outlineColor for this pattern when present (a real color list beats a single static one).
    // emissiveLevel is null (use the global Emissive Level) unless this pattern gave its own
    // "glow0".."glow15" override — a real vanilla 0-15 block-light value used as a MINIMUM floor for
    // this block's rendered brightness (same mechanism vanilla's own glowstone/sea lantern luminance
    // uses), so it never gets darker than that but can still be brighter in direct light — see
    // HighlightMeshModel's packLight(). noOutline is true only when this pattern gave its own
    // "nooutline"/"noborder" override — forces NO border for this pattern's matches even when the
    // global Border toggle is on, the one direction the plain global-toggle/outlineColor combo above
    // couldn't already express (global on already means "everyone gets one unless told otherwise").
    record Target(BlockPos pos, int color, Integer outlineColor, Boolean flatColor, List<Integer> outlineCycle, Integer emissiveLevel, boolean noOutline, boolean nx, boolean px, boolean ny, boolean py, boolean nz, boolean pz, List<Integer> fillCycle) {}

    /** Scan-time match result for one Block type: its resolved fill color, plus optional per-pattern
     *  outline color, Flat Color, outline-cycle, Emissive Level, and No-Outline overrides (null/false
     *  = use the matching global setting / no per-pattern cycle). */
    record MatchResult(int color, Integer outlineColor, Boolean flatColor, List<Integer> outlineCycle, Integer emissiveLevel, boolean noOutline, List<Integer> fillCycle) {}

    /** One Blocks entry: pattern + its resolved fill color (the global Color, or a per-pattern
     *  override from a "pattern [color] [outlineColor] [flatFlag]" syntax line — see
     *  EspColor.parseColorToken) + an optional per-pattern outline/border color override ("Outlined"
     *  set mode) + an optional per-pattern Flat Color override ("flat"/"notexture" forces it on for
     *  just this pattern, "noflat"/"texture" forces it off, regardless of the global toggle) + an
     *  optional per-pattern outline color-CYCLE ("outlineAnimated color1 color2 ..." — see
     *  buildPatterns), which takes precedence over a plain outlineColor for that pattern when both
     *  are somehow present + an optional per-pattern Exact Match override ("exact" forces exact-name
     *  matching on for just this pattern, "substring"/"contains" forces it off, regardless of the
     *  global toggle — lets e.g. one broad substring pattern and one narrow exact one coexist in the
     *  same list) + an optional per-pattern Emissive Level override ("glow0".."glow15", case-
     *  insensitive — forces this pattern's minimum rendered brightness regardless of the global
     *  Emissive Level slider) + an optional per-pattern No Outline override ("nooutline"/"noborder" —
     *  forces this pattern's matches to never show a border, even while the global Border toggle is
     *  on; the global toggle alone only offers "everyone gets one," this is the one way to opt a
     *  specific pattern back out). Any override is null (or false, for noOutline) when not given,
     *  falling back to the matching global setting. exactMatch is not carried any further than
     *  matching itself (unlike flatColor/outlineColor/outlineCycle/emissiveLevel/noOutline, nothing
     *  downstream of "did this pattern match" needs to know which mode decided it). */
    private record BlockPattern(String pattern, Integer color, Integer outlineColor, Boolean flatColor, List<Integer> outlineCycle, Boolean exactMatch, Integer emissiveLevel, boolean noOutline, List<Integer> fillCycle) {}

    // Fallback "shape" for a plain full cube — used both when Respect Block Shape is off, and as
    // the fallback for the rare block whose outline shape is genuinely empty.
    private static final List<AABB> DEFAULT_BOX = List.of(new AABB(0, 0, 0, 1, 1, 1));

    private static KeyMapping toggleKey;
    private static volatile List<Target> targets = new ArrayList<>();
    private static volatile List<Target> pendingTargets = null;
    private static Thread scanThread = null;
    private static int ticksSinceScan = 0;

    // Mesh Mode's position -> Target lookup, read by HighlightMeshModel.emitQuads on Sodium's own
    // mesh-builder worker threads (potentially several, concurrently) — same volatile-reference-swap
    // pattern as targets/pendingTargets above, since only ever swapping the WHOLE map atomically (never
    // mutating one in place) is what makes concurrent lock-free reads from those threads safe. Stores
    // the full Target (not just its color) so the mesh model can reuse the SAME per-face exposure
    // flags (nx/px/ny/py/nz/pz) the classic overlay already relies on, instead of trusting the
    // cullTest predicate FRAPI passes into emitQuads to mean the same thing — cullTest's exact
    // semantics under Sodium's specific compatibility layer weren't reliably confirmable, and using
    // our own already-correct exposure data sidesteps that uncertainty entirely.
    private static volatile Map<BlockPos, Target> meshColors = Map.of();

    // Global Mode's by-block-TYPE match table (see blockHighlightGlobalMode) — position-agnostic,
    // so there's no scan thread, no radius, and no per-position tracking at all involved in keeping
    // this current. Rebuilt only when the resolved pattern list actually changes (see
    // syncGlobalMatches), not on any per-tick/per-scan cadence.
    private static volatile Map<Block, MatchResult> globalMatches = Map.of();
    private static List<BlockPattern> lastGlobalPatterns = null;
    // Reference (not content) comparison against targets to detect "did anything actually change since
    // the last time we synced Mesh Mode's copy" — targets is itself always a freshly-allocated list on
    // every mutation (scan swap-in, removeMinedBlock, pruneMinedBlocks), so a cheap != check reliably
    // catches every change without needing a deep diff just to know whether one is needed at all.
    private static List<Target> lastMeshSourceTargets = null;

    public static void init() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.sb-additions.block-highlight",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_2,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("sb-additions", "category"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(BlockHighlight::onTick);
        LevelRenderEvents.COLLECT_SUBMITS.register(BlockHighlight::onRender);
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register(
            (world, player, pos, state, blockEntity) -> {
                if (SBAdditionsConfig.INSTANCE.blockHighlightRemoveMinedBlocks) removeMinedBlock(pos);
            });

        // Wraps EVERY block's baked model, globally, so Mesh Mode can bake highlight quads straight
        // into the chunk mesh for whichever positions are currently highlighted — see
        // HighlightMeshModel for why this is what actually makes Mesh Mode real-time (Sodium's own
        // mesh build does the culling, not a per-frame CPU scan). Registered unconditionally
        // (regardless of whether Mesh Mode is even on) since re-registering model modifiers can't
        // happen mid-session — the wrapper itself is a no-op beyond one map lookup when the mode is
        // off or a position isn't highlighted, so there's no cost to always having it in place.
        ModelLoadingPlugin.register(ctx -> {
            HighlightMeshModel.invalidateFlatWhiteSprite();
            ctx.modifyBlockModelAfterBake()
                .register(ModelModifier.WRAP_PHASE, (original, modCtx) -> new HighlightMeshModel(original));
        });
    }

    /** Mesh Mode's per-position lookup — null if Mesh Mode is off or this position isn't currently
     *  highlighted. Called from HighlightMeshModel on Sodium's mesh-builder threads. */
    static Target meshTargetFor(BlockPos pos) {
        return meshColors.get(pos);
    }

    /** Global Mode's by-block-TYPE lookup — null if Global Mode is off or this block type doesn't
     *  match any pattern. Called from HighlightMeshModel on Sodium's mesh-builder threads, same as
     *  meshTargetFor above. */
    static MatchResult globalMatchFor(Block block) {
        return globalMatches.get(block);
    }

    /** Rebuilds Global Mode's by-block-TYPE match table — O(number of registered block types), not
     *  O(scanned volume), and only actually redone when the resolved pattern list changed since
     *  last call (cheap no-op the overwhelming majority of ticks). Forces a full world-renderer
     *  reload on an actual change so already-baked chunk sections pick up the new match set instead
     *  of keeping whatever they last baked. */
    private static List<Object> lastGlobalKey = null;

    private static void syncGlobalMatches(Minecraft mc, SBAdditionsConfig cfg) {
        List<BlockPattern> patterns = buildPatterns(cfg);
        int defaultColor = (cfg.blockHighlightAlpha << 24) | (cfg.blockHighlightColorR << 16) | (cfg.blockHighlightColorG << 8) | cfg.blockHighlightColorB;
        // Rebuild when anything that changes how matched blocks look changes — not just the Blocks
        // list: the page's Color/Alpha/Flat Color/Emissive sliders used to do nothing in Global
        // Mode because only a pattern change ever triggered the chunk refresh.
        List<Object> key = List.of(patterns, defaultColor, cfg.blockHighlightFlatColor, cfg.blockHighlightEmissiveLevel,
            cfg.blockHighlightExactMatch, cfg.blockHighlightRgbMode, cfg.blockHighlightBorderEnabled);
        if (key.equals(lastGlobalKey)) return;
        lastGlobalKey = key;
        lastGlobalPatterns = patterns;

        Map<Block, MatchResult> found = new HashMap<>();
        for (Block b : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            if (b instanceof net.minecraft.world.level.block.AirBlock) continue; // can never be a visible match
            String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).toString();
            String name = b.getName().getString().toLowerCase();
            for (BlockPattern bp : patterns) {
                if (bp.pattern().isBlank()) continue;
                if (SBAdditionsConfig.matchesBlock(id, name, bp.pattern(), bp.exactMatch() != null ? bp.exactMatch() : cfg.blockHighlightExactMatch)) {
                    found.put(b, new MatchResult(bp.color() != null ? bp.color() : defaultColor, bp.outlineColor(), bp.flatColor(), bp.outlineCycle(), bp.emissiveLevel(), bp.noOutline(), bp.fillCycle()));
                    break;
                }
            }
        }
        globalMatches = found;
        if (mc.level != null) mc.levelRenderer.invalidateCompiledGeometry(mc.level, mc.options, mc.gameRenderer.mainCamera(), mc.getBlockColors());
    }

    /** Global Mode bakes its highlights straight into the chunk meshes, so just no longer
     *  updating them (feature turned off, or Global Mode turned off) left every already-baked
     *  highlight on screen until those chunks happened to rebuild. Empties the match table and
     *  forces one full chunk rebuild; a no-op when there's nothing baked. */
    private static void clearGlobalMatches(Minecraft mc) {
        lastGlobalKey = null; // so turning it back on re-bakes even with identical settings
        if (globalMatches.isEmpty()) return;
        globalMatches = Map.of();
        if (mc.level != null) mc.levelRenderer.invalidateCompiledGeometry(mc.level, mc.options, mc.gameRenderer.mainCamera(), mc.getBlockColors());
    }

    /** Drops a just-mined block from the highlight immediately instead of waiting for the next
     *  periodic scan — swaps in a filtered copy rather than mutating in place, same volatile-
     *  reference-swap pattern the scan thread itself uses, since the render thread reads
     *  {@code targets} concurrently. */
    private static void removeMinedBlock(BlockPos pos) {
        List<Target> current = targets;
        if (current.stream().anyMatch(t -> t.pos().equals(pos))) {
            List<Target> filtered = new ArrayList<>(current.size());
            for (Target t : current) if (!t.pos().equals(pos)) filtered.add(t);
            targets = filtered;
        }
        List<Target> pending = pendingTargets;
        if (pending != null && pending.stream().anyMatch(t -> t.pos().equals(pos))) {
            List<Target> filtered = new ArrayList<>(pending.size());
            for (Target t : pending) if (!t.pos().equals(pos)) filtered.add(t);
            pendingTargets = filtered;
        }
    }

    /** Ground-truth backstop for removeMinedBlock() above — every tick, drops any matched position
     *  that no longer actually matches (mined into air, OR changed into some other unmatched block —
     *  see stillMatches), regardless of whether/when the client's own break-completion event fired
     *  for it (SkyBlock's server-authoritative mining with custom speed/hardness can lag that
     *  client-predicted event). Lazy copy-on-write: only allocates a new list when something actually
     *  needs removing. */
    private static void pruneMinedBlocks(net.minecraft.world.level.Level world, List<BlockPattern> patterns) {
        List<Target> current = targets;
        List<Target> filtered = null;
        for (int i = 0; i < current.size(); i++) {
            Target t = current.get(i);
            if (!stillMatches(world, t.pos(), patterns)) {
                if (filtered == null) filtered = new ArrayList<>(current.subList(0, i));
            } else if (filtered != null) {
                filtered.add(t);
            }
        }
        if (filtered != null) targets = filtered;
    }

    /** Keeps Mesh Mode's position->color map in sync with targets, and reschedules a chunk mesh
     *  rebuild for exactly the positions whose highlight state actually changed (newly added,
     *  removed, or recolored) — everything else's mesh already reflects the current state and is
     *  left alone, so toggling one block doesn't force a rebuild of the whole highlighted set. A
     *  no-op (skips straight past the diff) whenever targets hasn't actually changed since last
     *  call, and whenever Mesh Mode has never had anything to bake (the common case — it defaults
     *  off), so this costs essentially nothing while unused. */
    private static void syncMeshIfChanged(Minecraft mc, SBAdditionsConfig cfg) {
        List<Target> current = targets;
        if (current == lastMeshSourceTargets) return;
        lastMeshSourceTargets = current;

        Map<BlockPos, Target> oldMesh = meshColors;
        Map<BlockPos, Target> newMesh;
        if (cfg.blockHighlightMeshMode && !cfg.blockHighlightColorize) { // Colorize takes over from Mesh Mode
            newMesh = new HashMap<>(current.size());
            for (Target t : current) newMesh.put(t.pos(), t);
        } else {
            newMesh = Map.of();
        }
        meshColors = newMesh;
        if (oldMesh.isEmpty() && newMesh.isEmpty()) return;
        if (mc.level == null) return; // nothing loaded to schedule a rebuild against (e.g. just disconnected)

        for (Map.Entry<BlockPos, Target> e : newMesh.entrySet()) {
            if (!e.getValue().equals(oldMesh.get(e.getKey()))) scheduleMeshRebuild(mc, e.getKey());
        }
        for (BlockPos pos : oldMesh.keySet()) {
            if (!newMesh.containsKey(pos)) scheduleMeshRebuild(mc, pos);
        }
    }

    /** Forces the chunk section containing {@code pos} to rebuild its mesh — the same mechanism
     *  vanilla uses internally when a real block state changes, just triggered manually here since
     *  nothing about the block itself is actually changing, only what HighlightMeshModel will bake
     *  into it next time it's asked. */
    private static void scheduleMeshRebuild(Minecraft mc, BlockPos pos) {
        // 26.2's setSectionRangeDirty takes SECTION coordinates (it loops setSectionDirty over the
        // range) — passing raw block coords dirtied a section thousands of blocks away, so Mesh
        // Mode highlights never rebuilt (stale highlights, clearing/turning off did nothing).
        int sx = net.minecraft.core.SectionPos.blockToSectionCoord(pos.getX());
        int sy = net.minecraft.core.SectionPos.blockToSectionCoord(pos.getY());
        int sz = net.minecraft.core.SectionPos.blockToSectionCoord(pos.getZ());
        mc.level.setSectionRangeDirty(sx, sy, sz, sx, sy, sz);
    }

    /** "pattern [color] [outlineColor] [flatFlag]" per entry, or "pattern [color] [flatFlag]
     *  outlineAnimated color1 color2 ..." for an animated outline instead of a static one. The
     *  "outlineAnimated" keyword (case-insensitive), if present anywhere in the line, is stripped
     *  first along with every token after it — those trailing tokens (2 or more required, or the
     *  keyword is ignored as if it were never there) become that pattern's own outline color CYCLE,
     *  same idea as the global Border Color Cycle but scoped to just this pattern and overriding a
     *  plain outlineColor for it. Everything before the keyword then parses exactly as it would
     *  without one. A trailing keyword token — "flat"/"notexture" (force Flat Color ON) or
     *  "noflat"/"texture" (force it OFF), case-insensitive — overrides the global Flat Color toggle
     *  just for that pattern, independent of every other pattern's own choice; stripped next so it
     *  can combine freely with either of the color forms below on the same line. Likewise a trailing
     *  "glow0".."glow15" token overrides the global Emissive Level just for that pattern (see
     *  packLight() in HighlightMeshModel). A single trailing color token overrides the global Color
     *  just for that pattern (unchanged from before). A
     *  SECOND trailing color token — i.e. the last two tokens BOTH parse as colors — additionally
     *  overrides the global Border Color just for that pattern too ("Outlined" set mode: {@code
     *  /ssbu blockhighlight set outlined pattern1 fillColor1 outlineColor1 pattern2 fillColor2
     *  outlineColor2 ...}). Either color token can carry its own alpha (8 hex digits, RRGGBBAA — see
     *  EspColor.parseColorTokenARGB); without one each just inherits the matching global Alpha /
     *  Border Alpha slider. Cheap enough (just parsing a handful of config lines) to rebuild every
     *  tick wherever it's needed, rather than caching — shared by the scan itself and the
     *  ground-truth removal check below, so both always see the exact same current pattern list. */
    private static List<BlockPattern> buildPatterns(SBAdditionsConfig cfg) {
        List<BlockPattern> patterns = new ArrayList<>();
        for (String line : cfg.blockHighlightBlocks) {
            if (line == null || line.isBlank()) continue;
            String trimmed = line.trim();
            String[] parts = trimmed.split("\\s+");
            List<Integer> outlineCycle = null;
            for (int i = 0; i < parts.length; i++) {
                if (!parts[i].equalsIgnoreCase("outlineAnimated")) continue;
                List<Integer> cyc = new ArrayList<>();
                for (int j = i + 1; j < parts.length; j++) {
                    Integer c = EspColor.parseColorTokenARGB(parts[j], cfg.blockHighlightBorderAlpha);
                    if (c != null) cyc.add(c);
                }
                if (cyc.size() >= 2) {
                    outlineCycle = cyc;
                    parts = java.util.Arrays.copyOf(parts, i);
                    trimmed = String.join(" ", parts);
                }
                break;
            }
            // Per-pattern FILL cycle: "fillAnimated color1 color2 ..." (or "cycle ...") — mirrors the
            // border's outlineAnimated. The fill fades between these colors (each
            // with its own alpha), same timing as the global Color Cycle. Stripped like outlineAnimated.
            List<Integer> fillCycle = null;
            for (int i = 0; i < parts.length; i++) {
                if (!parts[i].equalsIgnoreCase("fillAnimated") && !parts[i].equalsIgnoreCase("cycle")) continue;
                List<Integer> cyc = new ArrayList<>();
                int j = i + 1;
                for (; j < parts.length; j++) {
                    Integer c = EspColor.parseColorTokenARGB(parts[j], cfg.blockHighlightAlpha);
                    if (c == null) break;
                    cyc.add(c);
                }
                if (cyc.size() >= 2) {
                    fillCycle = cyc;
                    String[] rest = new String[parts.length - (j - i)];
                    System.arraycopy(parts, 0, rest, 0, i);
                    System.arraycopy(parts, j, rest, i, parts.length - j);
                    parts = rest;
                    trimmed = String.join(" ", parts);
                }
                break;
            }
            // Trailing flag keywords — flat/noflat and exact/substring — can appear in either order,
            // so this strips them in a loop rather than checking one fixed position each.
            Boolean flatColor = null;
            Boolean exactMatch = null;
            Integer emissiveLevel = null;
            boolean noOutline = false;
            while (parts.length >= 2) {
                String lastLower = parts[parts.length - 1].toLowerCase();
                Integer glow = emissiveLevel == null ? parseGlowKeyword(lastLower) : null;
                boolean consumed = true;
                if (flatColor == null && (lastLower.equals("flat") || lastLower.equals("notexture"))) flatColor = Boolean.TRUE;
                else if (flatColor == null && (lastLower.equals("noflat") || lastLower.equals("texture"))) flatColor = Boolean.FALSE;
                else if (exactMatch == null && lastLower.equals("exact")) exactMatch = Boolean.TRUE;
                else if (exactMatch == null && (lastLower.equals("substring") || lastLower.equals("contains"))) exactMatch = Boolean.FALSE;
                else if (glow != null) emissiveLevel = glow;
                else if (!noOutline && (lastLower.equals("nooutline") || lastLower.equals("noborder"))) noOutline = true;
                else consumed = false;
                if (!consumed) break;
                parts = java.util.Arrays.copyOf(parts, parts.length - 1);
                trimmed = String.join(" ", parts);
            }
            String pattern = trimmed;
            Integer color = null;
            Integer outlineColor = null;
            if (parts.length >= 3) {
                Integer lastAsColor = EspColor.parseColorTokenARGB(parts[parts.length - 1], cfg.blockHighlightBorderAlpha);
                Integer secondLastAsColor = EspColor.parseColorTokenARGB(parts[parts.length - 2], cfg.blockHighlightAlpha);
                if (lastAsColor != null && secondLastAsColor != null) {
                    outlineColor = lastAsColor;
                    color = secondLastAsColor;
                    pattern = String.join(" ", java.util.Arrays.copyOf(parts, parts.length - 2));
                }
            }
            if (color == null && parts.length >= 2) {
                Integer parsed = EspColor.parseColorTokenARGB(parts[parts.length - 1], cfg.blockHighlightAlpha);
                if (parsed != null) {
                    color = parsed;
                    pattern = trimmed.substring(0, trimmed.lastIndexOf(parts[parts.length - 1])).trim();
                }
            }
            patterns.add(new BlockPattern(pattern, color != null ? color : (fillCycle != null ? fillCycle.get(0) : null), outlineColor, flatColor, outlineCycle, exactMatch, emissiveLevel, noOutline, fillCycle));
        }
        return patterns;
    }

    /** Parses a "glow0".."glow15" keyword token (case-insensitive, caller lower-cases first) into
     *  its 0-15 level, or null if it isn't one. */
    private static Integer parseGlowKeyword(String lastLower) {
        if (!lastLower.startsWith("glow") || lastLower.length() <= 4) return null;
        try {
            int level = Integer.parseInt(lastLower.substring(4));
            return (level >= 0 && level <= 15) ? level : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Whether the block CURRENTLY at {@code pos} still matches any configured pattern — the real
     *  ground-truth removal check. Deliberately not just "is it air": some SkyBlock mining doesn't
     *  actually leave air behind at all (certain ore veins get replaced with plain stone, bedrock-
     *  looking filler, etc. instead of a true air gap), so an air-only check missed those entirely
     *  and left a highlight glued to a block that had already changed into something unmatched. */
    private static boolean stillMatches(net.minecraft.world.level.Level world, BlockPos pos, List<BlockPattern> patterns) {
        BlockState state = world.getBlockState(pos);
        if (state.isAir()) return false;
        Block b = state.getBlock();
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).toString();
        String name = b.getName().getString().toLowerCase();
        for (BlockPattern bp : patterns) {
            if (bp.pattern().isBlank()) continue;
            boolean exact = bp.exactMatch() != null ? bp.exactMatch() : SBAdditionsConfig.INSTANCE.blockHighlightExactMatch;
            if (SBAdditionsConfig.matchesBlock(id, name, bp.pattern(), exact)) return true;
        }
        return false;
    }

    private static void onTick(Minecraft mc) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        while (toggleKey.consumeClick()) {
            cfg.blockHighlightEnabled = !cfg.blockHighlightEnabled;
            SBAdditionsConfig.save();
            if (mc.player != null)
                mc.player.sendOverlayMessage(Component.literal(
                    "[Block Highlight] " + (cfg.blockHighlightEnabled ? "ON" : "OFF")));
        }

        // Re-validated against ground truth right here, before it's ever visible — a scan can take
        // long enough (large radius) that a block mined partway through gets caught mid-scan, which
        // would otherwise resurrect an already-pruned block the instant it's swapped in.
        List<Target> ready = pendingTargets;
        if (ready != null) {
            if (cfg.blockHighlightRemoveMinedBlocks && mc.level != null) {
                net.minecraft.world.level.Level w = mc.level;
                List<BlockPattern> revalidatePatterns = buildPatterns(cfg);
                List<Target> revalidated = new ArrayList<>(ready.size());
                for (Target t : ready) if (stillMatches(w, t.pos(), revalidatePatterns)) revalidated.add(t);
                ready = revalidated;
            }
            targets = ready;
            pendingTargets = null;
        }

        if (!cfg.blockHighlightEnabled) { targets = new ArrayList<>(); clearGlobalMatches(mc); syncMeshIfChanged(mc, cfg); return; }
        if (mc.player == null || mc.level == null) { targets = new ArrayList<>(); clearGlobalMatches(mc); syncMeshIfChanged(mc, cfg); return; }

        // Global Mode bypasses position scanning entirely — see syncGlobalMatches. No position-based
        // targets exist in this mode at all, so nothing else below (scan thread, mesh sync, prune)
        // applies.
        if (cfg.blockHighlightGlobalMode) {
            if (!targets.isEmpty()) targets = new ArrayList<>();
            meshColors = Map.of();
            syncGlobalMatches(mc, cfg);
            return;
        }
        clearGlobalMatches(mc); // Global Mode just turned off — un-bake its highlights

        // Checked every tick (not gated by scanInterval below) — see pruneMinedBlocks above.
        if (cfg.blockHighlightRemoveMinedBlocks) pruneMinedBlocks(mc.level, buildPatterns(cfg));

        // Covers every way targets can have changed since the last check: this tick's scan swap-in
        // above, pruneMinedBlocks just now, or a removeMinedBlock() block-break event that fired
        // between ticks — all of them replace targets with a freshly-allocated list, so the cheap
        // reference check inside catches all three without needing three separate call sites.
        syncMeshIfChanged(mc, cfg);

        // Checked in THIS order deliberately: bail immediately if a scan is still running (never
        // stack scans), then apply scanInterval as a minimum gap between scan STARTS — not a fixed
        // cadence. A scan that finishes faster than scanInterval starts its successor right away
        // instead of waiting out the rest of a fixed window it didn't need; only a scan that's
        // still genuinely running blocks the next one. This is what actually determines how
        // "realtime" this feels — previously the fixed-cadence version could sit idle for most of
        // its window even when a scan completed almost instantly.
        if (scanThread != null && scanThread.isAlive()) return;
        if (++ticksSinceScan < cfg.blockHighlightScanInterval) return;
        ticksSinceScan = 0;

        final BlockPos center = mc.player.blockPosition();
        final int r = cfg.blockHighlightScanRadius;
        final net.minecraft.world.level.Level world = mc.level;
        final int defaultColor = (cfg.blockHighlightAlpha << 24) | (cfg.blockHighlightColorR << 16) | (cfg.blockHighlightColorG << 8) | cfg.blockHighlightColorB;
        final boolean squareRadius = cfg.blockHighlightSquareRadius;

        // Coarse "can't possibly be visible" pre-filter: skip positions well outside the player's
        // view cone before touching chunk/block data for them at all — the cheapest check available
        // per position, and the volume is dominated by blocks behind/beside the player that were
        // never going to render regardless of what they are. Deliberately generous (wide margin,
        // near-field exemption) since this only needs to rule out blocks that truly cannot be seen —
        // false positives just cost a bit of wasted work, false negatives would mean a real visible
        // match silently never highlighting.
        // Skipped entirely in Mesh Mode — see the meshMode check at the actual filter below for why:
        // it turns "which positions are matched" into something that changes just from turning the
        // camera, and Mesh Mode reacts to every such change with a real chunk mesh rebuild.
        final Vec3 eyePos = mc.player.getEyePosition(1.0f);
        final Vec3 look = mc.player.getViewVector(1.0f);
        final double fovHalfDeg = (mc.options.fov().get() / 2.0) + cfg.blockHighlightViewConeMarginDegrees;
        final double cosHalfFov = Math.cos(Math.toRadians(Math.min(fovHalfDeg, 179.0)));
        final double nearFieldDistSq = 6.0 * 6.0; // always considered regardless of angle
        final boolean viewConeFilter = cfg.blockHighlightViewConeFilter;

        final List<BlockPattern> patterns = buildPatterns(cfg);

        scanThread = new Thread(() -> {
            List<Target> found = new ArrayList<>();
            try {
                java.util.Map<BlockPos, MatchResult> matched = new java.util.HashMap<>();
                // Per-unique-Block-type cache for this scan — matching only ever depends on the
                // block's own identity (registry id/name), never its position, so redoing the same
                // string comparisons for every occurrence of the same common block (stone, dirt,
                // deepslate, ...) across a huge volume was the actual bottleneck, not the volume
                // size itself. Colors are now full packed ARGB, so every 32-bit value (including -1,
                // opaque white) is a legitimate color — "no match" has to be tracked via containsKey
                // instead of a magic sentinel value, unlike the old RGB-only version of this cache. A
                // real block registry only has on the order of ~1000 distinct types, so this cache
                // stays small regardless of how many positions get scanned.
                java.util.Map<Block, MatchResult> blockMatchCache = new java.util.HashMap<>();
                final int rSq = r * r;
                for (int dx = -r; dx <= r; dx++) {
                    for (int dy = -r; dy <= r; dy++) {
                        for (int dz = -r; dz <= r; dz++) {
                            // Sphere, not cube, by default — a straight-line-distance check against
                            // the configured radius, skipping the corner regions a cube scan would
                            // otherwise cover for no reason (roughly half the volume of the
                            // equivalent cube). Square Radius restores the old cube-shaped scan.
                            if (!squareRadius && (dx * dx + dy * dy + dz * dz) > rSq) continue;
                            BlockPos pos = center.offset(dx, dy, dz);
                            double bx = (pos.getX() + 0.5) - eyePos.x;
                            double by = (pos.getY() + 0.5) - eyePos.y;
                            double bz = (pos.getZ() + 0.5) - eyePos.z;
                            double distSq = bx * bx + by * by + bz * bz;
                            // Off by default under Mesh Mode — see blockHighlightViewConeFilter's own
                            // comment for why (turns camera movement into chunk mesh rebuilds there).
                            // Opt-in, not tied to Mesh Mode directly, since a small enough scan radius
                            // makes that cost tolerable and this is still a real scan-cost win either way.
                            if (viewConeFilter && distSq > nearFieldDistSq) {
                                double dist = Math.sqrt(distSq);
                                double dot = (bx * look.x + by * look.y + bz * look.z) / dist;
                                if (dot < cosHalfFov) continue; // well outside the view cone — can't possibly be visible
                            }
                            BlockState state = world.getBlockState(pos);
                            if (state.isAir()) continue; // can never match — skip before any string work at all
                            Block b = state.getBlock();
                            MatchResult cached;
                            if (blockMatchCache.containsKey(b)) {
                                cached = blockMatchCache.get(b);
                            } else {
                                cached = null; // stays null if nothing below matches — a real "no match" now
                                String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).toString();
                                String name = b.getName().getString().toLowerCase();
                                for (BlockPattern bp : patterns) {
                                    if (bp.pattern().isBlank()) continue;
                                    if (SBAdditionsConfig.matchesBlock(id, name, bp.pattern(), bp.exactMatch() != null ? bp.exactMatch() : cfg.blockHighlightExactMatch)) {
                                        cached = new MatchResult(bp.color() != null ? bp.color() : defaultColor, bp.outlineColor(), bp.flatColor(), bp.outlineCycle(), bp.emissiveLevel(), bp.noOutline(), bp.fillCycle());
                                        break;
                                    }
                                }
                                blockMatchCache.put(b, cached);
                            }
                            if (cached != null) matched.put(pos.immutable(), cached);
                        }
                    }
                }
                for (var e : matched.entrySet()) {
                    BlockPos pos = e.getKey();
                    BlockState selfState = world.getBlockState(pos);
                    boolean nx = isExposedThrough(world, selfState, pos.offset(-1, 0, 0), Direction.WEST);
                    boolean px = isExposedThrough(world, selfState, pos.offset( 1, 0, 0), Direction.EAST);
                    boolean ny = isExposedThrough(world, selfState, pos.offset( 0,-1, 0), Direction.DOWN);
                    boolean py = isExposedThrough(world, selfState, pos.offset( 0, 1, 0), Direction.UP);
                    boolean nz = isExposedThrough(world, selfState, pos.offset( 0, 0,-1), Direction.NORTH);
                    boolean pz = isExposedThrough(world, selfState, pos.offset( 0, 0, 1), Direction.SOUTH);
                    // "Exposed" means at least one side isn't fully hidden by a solid neighbour —
                    // skip entirely if none are.
                    if (!(nx || px || ny || py || nz || pz)) continue;
                    MatchResult mr = e.getValue();
                    found.add(new Target(pos, mr.color(), mr.outlineColor(), mr.flatColor(), mr.outlineCycle(), mr.emissiveLevel(), mr.noOutline(), nx, px, ny, py, nz, pz, mr.fillCycle()));
                }
            } catch (Exception ignored) {
                // world may be unloaded mid-scan; keep whatever we collected
            }
            pendingTargets = found;
        }, "block-highlight-scan");
        scanThread.setDaemon(true);
        // Below-normal priority — this now runs back-to-back as fast as it can (see the scanInterval
        // comment above), which on lower core-count machines was starving Sodium's own chunk-mesh
        // build threads of CPU time for long enough to look like "chunks stop loading" even though
        // this thread never touches chunk building itself. Deprioritizing it costs a little scan
        // throughput under heavy contention but keeps it from ever winning a core over rendering.
        scanThread.setPriority(Thread.MIN_PRIORITY);
        scanThread.start();
    }

    /** A face is actually exposed (visibly not hidden) whenever vanilla's own face-culling check
     *  (the exact static helper the real chunk mesher calls, {@link Block#shouldDrawSide}) says this
     *  face would actually render — not just when the neighbour is literal air. Correctly treats
     *  glass, slabs, stairs, fences, leaves, carpets, signs, etc. as exposed too, instead of only
     *  bare air — a plain air-only check was over-culling faces that are clearly visible in-game.
     *  Faces against a genuinely solid neighbour (matched or not) still stay hidden, same as before.
     *  Previously used {@code !state.isOpaqueFullCube()} directly on the neighbour, which is a
     *  narrower, related-but-different check (only correct for actual full-cube shapes) — switched
     *  to the real vanilla helper to remove any doubt, after a Global Mode variant of this same idea
     *  (in HighlightMeshModel) turned out to be using a WRONG substitute method entirely
     *  ({@code canOcclude()}, a model-optimization flag, not an "is this see-through" check) that
     *  always evaluated false and silently produced zero exposed faces. */
    private static boolean isExposedThrough(net.minecraft.world.level.Level world, BlockState selfState, BlockPos neighborPos, Direction dir) {
        BlockState neighborState = world.getBlockState(neighborPos);
        return Block.shouldRenderFace(selfState, neighborState, dir);
    }

    private static void onRender(LevelRenderContext ctx) {
        List<Target> snapshot = targets;
        if (snapshot.isEmpty()) return;

        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        // Mesh Mode bakes highlight quads straight into the chunk mesh (see HighlightMeshModel /
        // syncMeshIfChanged) — drawing this separate overlay on top of that too would double them up.
        if (cfg.blockHighlightMeshMode && !cfg.blockHighlightColorize) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = ctx.gameRenderer().mainCamera().position();

        // Colorize takes over from the normal fill (and from Mesh Mode): the real block, greyscaled
        // and recolored in its highlight color, hidden behind walls. See ColorizeRenderer.
        if (cfg.blockHighlightColorize && mc.level != null) {
            java.util.Set<net.minecraft.core.BlockPos> group = new java.util.HashSet<>();
            for (Target t : snapshot) group.add(t.pos());
            ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(), com.example.sbadditions.modules.ColorizeRenderer.layer(false), (entry, buf) -> {
                for (Target t : snapshot) {
                    int rgb = cfg.blockHighlightColorizeVivid ? com.example.sbadditions.modules.ColorizeRenderer.vivid(t.color()) : t.color();
                    com.example.sbadditions.modules.ColorizeRenderer.emit(buf, entry, mc.level, t.pos(), cam,
                        (cfg.blockHighlightColorizeAlpha << 24) | (rgb & 0xFFFFFF), group);
                }
            });
            return;
        }

        net.minecraft.client.renderer.rendertype.RenderType layer = cfg.blockHighlightTintMode
            ? EspRenderer.tintLayer() : EspRenderer.highlightLayer();

        // Parsed once per frame (not per-target) — each block's own position still gives it a
        // distinct, stable phase offset within the shared cycle below. Each entry can carry its own
        // alpha (RRGGBBAA) same as a per-pattern color — falls back to the global Alpha slider for
        // plain 6-digit/named entries, same as before.
        List<Integer> cycleColors = null;
        if (cfg.blockHighlightColorCycleEnabled && !cfg.blockHighlightColorCycleColors.isEmpty()) {
            cycleColors = new ArrayList<>(cfg.blockHighlightColorCycleColors.size());
            for (String token : cfg.blockHighlightColorCycleColors) {
                Integer parsed = com.example.sbadditions.EspColor.parseColorTokenARGB(token, cfg.blockHighlightAlpha);
                if (parsed != null) cycleColors.add(parsed);
            }
            if (cycleColors.isEmpty()) cycleColors = null;
        }
        double cycleSeconds = Math.max(0.05, cfg.blockHighlightColorCycleSeconds);
        double nowSeconds = System.nanoTime() / 1_000_000_000.0;

        // Border's own Color Cycle — same idea and same parsing as the fill's above, independent
        // enable/list/speed so the two don't have to match.
        List<Integer> borderCycleColors = null;
        if (cfg.blockHighlightBorderColorCycleEnabled && !cfg.blockHighlightBorderColorCycleColors.isEmpty()) {
            borderCycleColors = new ArrayList<>(cfg.blockHighlightBorderColorCycleColors.size());
            for (String token : cfg.blockHighlightBorderColorCycleColors) {
                Integer parsed = com.example.sbadditions.EspColor.parseColorTokenARGB(token, cfg.blockHighlightBorderAlpha);
                if (parsed != null) borderCycleColors.add(parsed);
            }
            if (borderCycleColors.isEmpty()) borderCycleColors = null;
        }
        double borderCycleSeconds = Math.max(0.05, cfg.blockHighlightBorderColorCycleSeconds);

        // Global default — a specific target can still get a border even with this off, via its own
        // per-pattern outline color (see thisBorder below).
        boolean border = cfg.blockHighlightBorderEnabled;
        int bA = cfg.blockHighlightBorderAlpha;
        float bw = (float) Math.max(0.0, Math.min(0.49, cfg.blockHighlightBorderWidth));
        int b2R = cfg.blockHighlightBorderColor2R, b2G = cfg.blockHighlightBorderColor2G, b2B = cfg.blockHighlightBorderColor2B;
        int b2A = cfg.blockHighlightBorderColor2Alpha;
        float segLen = (float) Math.max(0.01, cfg.blockHighlightBorderStripeSegmentLength);
        // Phase is a segment-index offset, not a raw time value — scrolls exactly one stripe's worth
        // per (segLen / speed) seconds regardless of how long or short each segment is configured.
        float stripePhase = cfg.blockHighlightBorderStripeAnimated
            ? (float) ((nowSeconds * cfg.blockHighlightBorderStripeSpeed) / segLen) : 0f;

        boolean fillRgb = cfg.blockHighlightRgbMode;
        double fillRgbSpeed = cfg.blockHighlightRgbSpeed;
        boolean borderRgb = cfg.blockHighlightBorderRgbMode;
        double borderRgbSpeed = cfg.blockHighlightBorderRgbSpeed;
        // RGB Mode or Border Color Cycle take precedence over Striped when either is also on — each
        // is already its own distinct look, alternating Striped on top would just muddy them rather
        // than combine cleanly.
        boolean stripes = cfg.blockHighlightBorderStriped && !borderRgb && borderCycleColors == null;
        boolean respectShape = cfg.blockHighlightRespectBlockShape;
        List<Integer> cycleColorsF = cycleColors;
        List<Integer> borderCycleColorsF = borderCycleColors;

        net.minecraft.client.renderer.SubmitNodeCollector.CustomGeometryRenderer drawAll = (entry, buf) -> {
        for (Target t : snapshot) {
            int color = t.color();
            if (t.fillCycle() != null && t.fillCycle().size() >= 2 && !fillRgb) {
                // This pattern's own "cycle" colors — same timing/phase math as the global cycle.
                List<Integer> own = t.fillCycle();
                int n = own.size();
                double phase = (t.pos().hashCode() & 0xFFFF) / 65536.0;
                double cyclePos = (nowSeconds / cycleSeconds + phase * n) % n;
                if (cyclePos < 0) cyclePos += n;
                int idx0 = (int) Math.floor(cyclePos) % n;
                color = com.example.sbadditions.EspColor.lerpColor(own.get(idx0), own.get((idx0 + 1) % n), cyclePos - Math.floor(cyclePos));
            } else if (cycleColorsF != null && !fillRgb) {
                int n = cycleColorsF.size();
                // Stable per-block phase offset derived from its position, so different blocks
                // aren't all cycling in lockstep — a purely time-based color would look identical
                // across every highlighted block at once otherwise.
                double phase = (t.pos().hashCode() & 0xFFFF) / 65536.0;
                double cyclePos = (nowSeconds / cycleSeconds + phase * n) % n;
                if (cyclePos < 0) cyclePos += n;
                int idx0 = (int) Math.floor(cyclePos) % n;
                int idx1 = (idx0 + 1) % n;
                double frac = cyclePos - Math.floor(cyclePos);
                color = com.example.sbadditions.EspColor.lerpColor(cycleColorsF.get(idx0), cycleColorsF.get(idx1), frac);
            }
            // Alpha comes from the color itself now (per-pattern/per-cycle-color override, or the
            // global Alpha slider baked in as the default when a token didn't specify its own) —
            // no longer a single value applied uniformly to every target regardless of its color.
            int a = (color >>> 24) & 0xFF, r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
            if (fillRgb) {
                // Same per-position phase trick Color Cycle uses, applied to hue instead of a list
                // index — every highlighted block gets its own point on the rainbow, animated at a
                // shared speed rather than all flashing the same color in lockstep.
                double phase = (t.pos().hashCode() & 0xFFFF) / 65536.0;
                float hue = (float) frac1(nowSeconds * fillRgbSpeed + phase);
                int rgb = java.awt.Color.HSBtoRGB(hue, 1f, 1f);
                r = (rgb >> 16) & 0xFF; g = (rgb >> 8) & 0xFF; b = rgb & 0xFF;
            }

            // A pattern's own "Outlined" set-mode color (static OR animated) is itself a per-pattern
            // request for a border, independent of the global Border toggle — otherwise "set outlined
            // pattern fill outline" would silently do nothing unless Border was ALSO separately turned
            // on, which isn't obvious from the command name alone. A pattern's own "nooutline" is the
            // opposite override, and wins outright — lets one pattern opt back out even while the
            // global Border toggle is on for everyone else.
            boolean thisBorder = !t.noOutline() && (border || t.outlineColor() != null || (t.outlineCycle() != null && !t.outlineCycle().isEmpty()));
            int bR, bG, bB, bAThis = bA;
            if (borderRgb) {
                // RGB Mode is a blanket "everything rainbow" effect — takes precedence over
                // everything else below, same as it does over the per-pattern FILL color above.
                double phase = (t.pos().hashCode() & 0xFFFF) / 65536.0;
                float hue = (float) frac1(nowSeconds * borderRgbSpeed + phase + 0.5); // offset from the fill's own hue so they don't just match
                int rgb = java.awt.Color.HSBtoRGB(hue, 1f, 1f);
                bR = (rgb >> 16) & 0xFF; bG = (rgb >> 8) & 0xFF; bB = rgb & 0xFF;
            } else if (borderCycleColorsF != null) {
                // Border Color Cycle — same per-position phase trick as the fill's Color Cycle,
                // just with the border's own independent list/speed. Overrides a per-pattern outline
                // color the same way the fill's Color Cycle already overrides a per-pattern fill
                // color, for consistency between the two.
                int n = borderCycleColorsF.size();
                double phase = (t.pos().hashCode() & 0xFFFF) / 65536.0;
                double cyclePos = (nowSeconds / borderCycleSeconds + phase * n) % n;
                if (cyclePos < 0) cyclePos += n;
                int idx0 = (int) Math.floor(cyclePos) % n;
                int idx1 = (idx0 + 1) % n;
                double frac = cyclePos - Math.floor(cyclePos);
                int bc = com.example.sbadditions.EspColor.lerpColor(borderCycleColorsF.get(idx0), borderCycleColorsF.get(idx1), frac);
                bAThis = (bc >>> 24) & 0xFF; bR = (bc >> 16) & 0xFF; bG = (bc >> 8) & 0xFF; bB = bc & 0xFF;
            } else if (t.outlineCycle() != null && !t.outlineCycle().isEmpty()) {
                // A pattern's own "outlineAnimated" list — real time-based animation (unlike Mesh
                // Mode's static pick from the same kind of list), same phase trick as the global
                // Border Color Cycle above, just reusing that global cycle's speed setting rather
                // than adding a whole separate per-pattern speed knob for it.
                List<Integer> cyc = t.outlineCycle();
                int n = cyc.size();
                double phase = (t.pos().hashCode() & 0xFFFF) / 65536.0;
                double cyclePos = (nowSeconds / borderCycleSeconds + phase * n) % n;
                if (cyclePos < 0) cyclePos += n;
                int idx0 = (int) Math.floor(cyclePos) % n;
                int idx1 = (idx0 + 1) % n;
                double frac = cyclePos - Math.floor(cyclePos);
                int bc = com.example.sbadditions.EspColor.lerpColor(cyc.get(idx0), cyc.get(idx1), frac);
                bAThis = (bc >>> 24) & 0xFF; bR = (bc >> 16) & 0xFF; bG = (bc >> 8) & 0xFF; bB = bc & 0xFF;
            } else if (t.outlineColor() != null) {
                // "Outlined" set mode — a pattern's own second color overrides the global Border
                // Color (and its own alpha, if given, overrides Border Alpha too) just for blocks
                // matching that pattern.
                int oc = t.outlineColor();
                bAThis = (oc >>> 24) & 0xFF; bR = (oc >> 16) & 0xFF; bG = (oc >> 8) & 0xFF; bB = oc & 0xFF;
            } else {
                bR = cfg.blockHighlightBorderColorR; bG = cfg.blockHighlightBorderColorG; bB = cfg.blockHighlightBorderColorB;
            }

            float x = (float) (t.pos().getX() - cam.x);
            float y = (float) (t.pos().getY() - cam.y);
            float z = (float) (t.pos().getZ() - cam.z);

            // Off by default: follows the block's own actual collision shape (a lever, hopper, bed,
            // ...) instead of always assuming a full 1x1x1 cube. Exposure (which of the 6 directions
            // to draw at all) still comes from the whole-block neighbour check computed during the
            // scan — real per-sub-box occlusion within the shape would need re-checking geometry
            // against the world at render time, every frame, for comparatively little visual benefit
            // over reusing the already-correct whole-block gating.
            List<AABB> boxes = DEFAULT_BOX;
            if (respectShape) {
                var shape = mc.level.getBlockState(t.pos()).getShape(mc.level, t.pos());
                if (!shape.isEmpty()) boxes = shape.toAabbs();
            }

            // Inflated a hair (see EspRenderer.EDGE_EPS) so the fill never sits at the exact same
            // depth as the real block face behind it — otherwise this depth-tested pass z-fights
            // against the world's own geometry and flickers.
            float eps = EspRenderer.EDGE_EPS;
            for (AABB box : boxes) {
                float x0 = x + (float) box.minX - eps, y0 = y + (float) box.minY - eps, z0 = z + (float) box.minZ - eps;
                float x1 = x + (float) box.maxX + eps, y1 = y + (float) box.maxY + eps, z1 = z + (float) box.maxZ + eps;

                if (t.ny()) drawFace(buf, entry, x0,y0,z0, x1,y0,z0, x1,y0,z1, x0,y0,z1, r,g,b,a, thisBorder, bR,bG,bB,bAThis, bw, stripes, b2R,b2G,b2B,b2A, segLen, stripePhase);
                if (t.py()) drawFace(buf, entry, x0,y1,z0, x1,y1,z0, x1,y1,z1, x0,y1,z1, r,g,b,a, thisBorder, bR,bG,bB,bAThis, bw, stripes, b2R,b2G,b2B,b2A, segLen, stripePhase);
                if (t.nz()) drawFace(buf, entry, x0,y0,z0, x1,y0,z0, x1,y1,z0, x0,y1,z0, r,g,b,a, thisBorder, bR,bG,bB,bAThis, bw, stripes, b2R,b2G,b2B,b2A, segLen, stripePhase);
                if (t.pz()) drawFace(buf, entry, x0,y0,z1, x1,y0,z1, x1,y1,z1, x0,y1,z1, r,g,b,a, thisBorder, bR,bG,bB,bAThis, bw, stripes, b2R,b2G,b2B,b2A, segLen, stripePhase);
                if (t.nx()) drawFace(buf, entry, x0,y0,z0, x0,y0,z1, x0,y1,z1, x0,y1,z0, r,g,b,a, thisBorder, bR,bG,bB,bAThis, bw, stripes, b2R,b2G,b2B,b2A, segLen, stripePhase);
                if (t.px()) drawFace(buf, entry, x1,y0,z0, x1,y0,z1, x1,y1,z1, x1,y1,z0, r,g,b,a, thisBorder, bR,bG,bB,bAThis, bw, stripes, b2R,b2G,b2B,b2A, segLen, stripePhase);
            }
        }

        };
        if (cfg.blockHighlightTintMode) {
            // Tint Mode's blend ADDS color (so black/dark colors add nothing). That's only meant for
            // the fill: draw the fill on the tint layer and the border on the normal translucent
            // layer, so a black (or any dark) border actually shows.
            ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(), layer, (entry, buf) -> {
                renderPass = 1; try { drawAll.render(entry, buf); } finally { renderPass = 0; }
            });
            ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(), EspRenderer.highlightLayer(), (entry, buf) -> {
                renderPass = 2; try { drawAll.render(entry, buf); } finally { renderPass = 0; }
            });
        } else {
            ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(), layer, drawAll);
        }
    }

    /** Draws one face either as a single plain fill quad (border off — the common case, zero extra
     *  cost), or as an inset fill quad plus 4 border strip quads forming a frame around it. Works for
     *  any axis-aligned quad regardless of which of the 6 cube faces it is: since c0/c2 and c1/c3 are
     *  each a rectangle's diagonal pair, lerping one corner toward its diagonal opposite by the border
     *  fraction gives exactly the correspondingly-inset corner — no per-direction special-casing
     *  needed. Each border strip is either one solid quad, or (stripes on) subdivided into alternating
     *  segments along its length — same corner-lerp trick applied along the strip's own long edge. */
    private static int renderPass = 0;

    private static void drawFace(VertexConsumer buf, PoseStack.Pose entry,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float x2, float y2, float z2, float x3, float y3, float z3,
            int fillR, int fillG, int fillB, int fillA,
            boolean border, int outR, int outG, int outB, int outA, float bw,
            boolean stripes, int out2R, int out2G, int out2B, int out2A, float segLen, float phase) {
        // Tint Mode split (see onRender): pass 1 = fill only, pass 2 = border only.
        if (renderPass == 1) {
            outA = 0; out2A = 0;
            // The tint blend (vanilla OVERLAY: src.rgb * src.rgb + dst) ignores alpha entirely, so a
            // color's alpha did nothing in Tint Mode. Pre-scale rgb by sqrt(alpha) so the blended
            // result is rgb^2 * alpha: identical to before at full alpha, fades properly below it.
            float s = (float) Math.sqrt(Math.max(0, Math.min(255, fillA)) / 255.0);
            fillR = Math.round(fillR * s); fillG = Math.round(fillG * s); fillB = Math.round(fillB * s);
        }
        else if (renderPass == 2) { fillA = 0; }
        if (!border) {
            EspRenderer.quad(buf, entry, x0,y0,z0, x1,y1,z1, x2,y2,z2, x3,y3,z3, fillR,fillG,fillB,fillA);
            return;
        }
        float ix0 = lerp(x0,x2,bw), iy0 = lerp(y0,y2,bw), iz0 = lerp(z0,z2,bw);
        float ix1 = lerp(x1,x3,bw), iy1 = lerp(y1,y3,bw), iz1 = lerp(z1,z3,bw);
        float ix2 = lerp(x2,x0,bw), iy2 = lerp(y2,y0,bw), iz2 = lerp(z2,z0,bw);
        float ix3 = lerp(x3,x1,bw), iy3 = lerp(y3,y1,bw), iz3 = lerp(z3,z1,bw);

        if (stripes) {
            drawStripedStrip(buf, entry, x0,y0,z0, x1,y1,z1, ix1,iy1,iz1, ix0,iy0,iz0, outR,outG,outB,outA, out2R,out2G,out2B,out2A, segLen, phase);
            drawStripedStrip(buf, entry, x1,y1,z1, x2,y2,z2, ix2,iy2,iz2, ix1,iy1,iz1, outR,outG,outB,outA, out2R,out2G,out2B,out2A, segLen, phase);
            drawStripedStrip(buf, entry, x2,y2,z2, x3,y3,z3, ix3,iy3,iz3, ix2,iy2,iz2, outR,outG,outB,outA, out2R,out2G,out2B,out2A, segLen, phase);
            drawStripedStrip(buf, entry, x3,y3,z3, x0,y0,z0, ix0,iy0,iz0, ix3,iy3,iz3, outR,outG,outB,outA, out2R,out2G,out2B,out2A, segLen, phase);
        } else {
            EspRenderer.quad(buf, entry, x0,y0,z0, x1,y1,z1, ix1,iy1,iz1, ix0,iy0,iz0, outR,outG,outB,outA);
            EspRenderer.quad(buf, entry, x1,y1,z1, x2,y2,z2, ix2,iy2,iz2, ix1,iy1,iz1, outR,outG,outB,outA);
            EspRenderer.quad(buf, entry, x2,y2,z2, x3,y3,z3, ix3,iy3,iz3, ix2,iy2,iz2, outR,outG,outB,outA);
            EspRenderer.quad(buf, entry, x3,y3,z3, x0,y0,z0, ix0,iy0,iz0, ix3,iy3,iz3, outR,outG,outB,outA);
        }

        EspRenderer.quad(buf, entry, ix0,iy0,iz0, ix1,iy1,iz1, ix2,iy2,iz2, ix3,iy3,iz3, fillR,fillG,fillB,fillA);
    }

    /** One border strip (outerA->outerB is the strip's long outer edge, innerA/innerB the matching
     *  inset edge) subdivided along its length into alternating-color segments — caution-tape style.
     *  {@code phase} is a segment-index offset (not raw time), so scrolling stays a consistent speed
     *  regardless of segment length; it's simply 0 for a static (non-animated, e.g. Mesh Mode) strip. */
    private static void drawStripedStrip(VertexConsumer buf, PoseStack.Pose entry,
            float oaX, float oaY, float oaZ, float obX, float obY, float obZ,
            float ibX, float ibY, float ibZ, float iaX, float iaY, float iaZ,
            int color1R, int color1G, int color1B, int color1A,
            int color2R, int color2G, int color2B, int color2A,
            float segLen, float phase) {
        float dx = obX - oaX, dy = obY - oaY, dz = obZ - oaZ;
        float len = (float) Math.sqrt(dx*dx + dy*dy + dz*dz);
        int segments = Math.max(1, Math.round(len / segLen));
        for (int i = 0; i < segments; i++) {
            float t0 = (float) i / segments, t1 = (float) (i + 1) / segments;
            float p0oX = lerp(oaX,obX,t0), p0oY = lerp(oaY,obY,t0), p0oZ = lerp(oaZ,obZ,t0);
            float p1oX = lerp(oaX,obX,t1), p1oY = lerp(oaY,obY,t1), p1oZ = lerp(oaZ,obZ,t1);
            float p0iX = lerp(iaX,ibX,t0), p0iY = lerp(iaY,ibY,t0), p0iZ = lerp(iaZ,ibZ,t0);
            float p1iX = lerp(iaX,ibX,t1), p1iY = lerp(iaY,ibY,t1), p1iZ = lerp(iaZ,ibZ,t1);
            boolean colorOne = Math.floorMod(i + Math.round(phase), 2) == 0;
            int r = colorOne ? color1R : color2R, g = colorOne ? color1G : color2G;
            int b = colorOne ? color1B : color2B, a = colorOne ? color1A : color2A;
            EspRenderer.quad(buf, entry, p0oX,p0oY,p0oZ, p1oX,p1oY,p1oZ, p1iX,p1iY,p1iZ, p0iX,p0iY,p0iZ, r,g,b,a);
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** Fractional part of {@code v}, always in [0, 1) regardless of sign — used for wrapping the
     *  RGB Mode hue, where plain {@code % 1.0} could otherwise return a negative result. */
    private static double frac1(double v) {
        double f = v % 1.0;
        return f < 0 ? f + 1.0 : f;
    }
}
