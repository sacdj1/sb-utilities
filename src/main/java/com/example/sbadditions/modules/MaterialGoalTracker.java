package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.minecraft.client.MinecraftClient;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parses goal config lines and computes goal progress against {@link MaterialGainTracker}'s
 * gain-accumulator (see that class). {@link #scanInventoryBase} is also reused directly by
 * MaterialGainTracker itself to read live inventory contents each tick.
 */
public class MaterialGoalTracker {

    /**
     * {@code baselineBase} is a base(tier0)-unit snapshot taken when the goal was created via
     * {@code goal need}/{@code goal quick} — progress is then (current − baseline), so it starts
     * at 0 and only counts material gathered after the goal was set, ignoring whatever you
     * already had. {@code add}-created goals leave this at 0, so progress is just the plain
     * current total (unchanged prior behavior).
     * <p>
     * {@code sackTracking} is resolved from the global default at goal-creation time but stored
     * per-goal from then on, so it can be flipped for one goal without affecting others.
     */
    public record Goal(String chainId, String tierId, double targetAmount, double baselineBase, boolean sackTracking) {
        public String rawConfigLine() { return chainId + " " + tierId + " " + targetAmount + " " + baselineBase + " " + sackTracking; }
    }

    public record Progress(Goal goal, MaterialChains.Chain chain, MaterialChains.Tier tier,
                            double currentInTier, double targetInTier, double fraction) {}

    public static List<Goal> parseGoals(List<String> raw) {
        List<Goal> out = new ArrayList<>();
        for (String line : raw) {
            if (line == null || line.isBlank()) continue;
            String[] t = line.trim().split("\\s+");
            if (t.length < 3) continue;
            try {
                double baseline = t.length >= 4 ? Double.parseDouble(t[3]) : 0.0;
                boolean sackTracking = t.length >= 5 ? Boolean.parseBoolean(t[4]) : SBAdditionsConfig.INSTANCE.materialGoalsSackTracking;
                out.add(new Goal(t[0], t[1], Double.parseDouble(t[2]), baseline, sackTracking));
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    /**
     * Live inventory contents summed into base(tier0) units per chain id — including whatever's
     * currently held on the cursor while a screen is open. That matters for {@link MaterialGainTracker}'s
     * tick-diffing specifically: clicking/dragging a stack between slots (in ANY inventory screen,
     * not just sacks) briefly pulls it out of the 36 normal slots onto the cursor (a separate field,
     * not part of {@code mc.player.getInventory()}) before it lands in its new slot. Without
     * counting the cursor, that read as a momentary dip followed by the same amount "reappearing" —
     * which the gain-accumulator misread as a fresh gain, even though nothing was actually
     * collected. Harmless to include outside a screen too: the cursor stack is always empty then.
     */
    public static Map<String, Double> scanInventoryBase(MinecraftClient mc, Map<String, MaterialChains.Chain> chains) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (var e : scanInventoryBaseByTier(mc, chains).entrySet()) {
            String chainId = e.getKey().substring(0, e.getKey().indexOf('@'));
            out.merge(chainId, e.getValue(), Double::sum);
        }
        return out;
    }

    /**
     * Same scan as {@link #scanInventoryBase}, but keyed per-tier ({@code chainId@tierId}, same
     * composite key as {@link MaterialChains#sackKey}) instead of collapsed to one chain-level
     * total — needed to tell "raw material you could still craft up" apart from "a higher tier you
     * can't convert back down", which a goal targeting a lower tier shouldn't count (see
     * {@code materialGoalsExcludeHigherTiers}).
     */
    public static Map<String, Double> scanInventoryBaseByTier(MinecraftClient mc, Map<String, MaterialChains.Chain> chains) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (mc.player == null) return out;
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            var stack = inv.getStack(i);
            if (stack.isEmpty()) continue;
            MaterialChains.Match match = MaterialChains.matchItem(chains, stack);
            if (match == null) continue;
            double base = MaterialChains.toBase(match.chain(), match.tier().id(), stack.getCount());
            out.merge(MaterialChains.sackKey(match), base, Double::sum);
        }
        var cursorStack = mc.player.currentScreenHandler.getCursorStack();
        if (!cursorStack.isEmpty()) {
            MaterialChains.Match match = MaterialChains.matchItem(chains, cursorStack);
            if (match != null) {
                double base = MaterialChains.toBase(match.chain(), match.tier().id(), cursorStack.getCount());
                out.merge(MaterialChains.sackKey(match), base, Double::sum);
            }
        }
        return out;
    }

    /**
     * The current accumulated base(tier0)-unit total for one chain/tier/sackTracking combination —
     * shared by {@link #computeAll} (progress) and goal-creation commands (baseline capture), so a
     * freshly-created goal's baseline and its later progress are always computed the exact same way.
     * Respects {@code materialGoalsExcludeHigherTiers} — see {@link MaterialChains#baseUpToTier}.
     */
    public static double currentBase(SBAdditionsConfig cfg, MaterialChains.Chain chain, String tierId, boolean sackTracking) {
        // sackTracking=true reads the combined (inventory+sack+open container) ratchet — see
        // materialGoalsAccumulatedCombinedByTier's field doc for why this can't just be
        // materialGoalsAccumulatedNoSack + live sack total added on top (that double-counts every
        // sack/chest deposit or withdrawal). sackTracking=false is unaffected by any of that: it
        // only ever looks at inventory-only gains, which a storage transfer can't double-count on
        // its own.
        Map<String, Double> byTier = sackTracking
            ? cfg.materialGoalsAccumulatedCombinedByTier : cfg.materialGoalsAccumulatedNoSackByTier;
        if (cfg.materialGoalsExcludeHigherTiers) {
            // Only count tiers from raw up to and including the target tier — you can craft a lower
            // tier UP into this one, but SkyBlock has no way to convert a higher tier back DOWN, so
            // holding e.g. enchanted blocks doesn't help a goal targeting plain enchanted material
            // and shouldn't inflate its progress.
            return MaterialChains.baseUpToTier(byTier, chain, tierId);
        }
        return MaterialChains.sackBaseForChain(byTier, chain.id());
    }

    /**
     * Every configured goal's current progress, measured against the gain-accumulator
     * {@link MaterialGainTracker} maintains (monotonically-increasing net collection, not a live
     * inventory snapshot) — see that class for why. Converted to the goal's tier.
     */
    public static List<Progress> computeAll(MinecraftClient mc) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        Map<String, MaterialChains.Chain> chains = MaterialChains.parseAll(cfg.materialChains);

        List<Progress> out = new ArrayList<>();
        for (Goal goal : parseGoals(cfg.materialGoals)) {
            MaterialChains.Chain chain = chains.get(goal.chainId());
            if (chain == null) continue;
            MaterialChains.Tier tier = chain.tier(goal.tierId());
            if (tier == null) continue;

            double rawBase = currentBase(cfg, chain, tier.id(), goal.sackTracking());
            double base = Math.max(0.0, rawBase - goal.baselineBase());

            double currentInTier = MaterialChains.fromBase(chain, tier.id(), base);
            double fraction = goal.targetAmount() <= 0 ? 1.0
                    : Math.min(1.0, currentInTier / goal.targetAmount());
            out.add(new Progress(goal, chain, tier, currentInTier, goal.targetAmount(), fraction));
        }
        return out;
    }
}
