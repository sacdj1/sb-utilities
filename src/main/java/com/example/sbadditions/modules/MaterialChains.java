package com.example.sbadditions.modules;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parses {@code materialChains} config lines into tiered unit-conversion chains
 * (e.g. raw mithril → enchanted mithril → refined mithril, each a multiple of the last)
 * and does the ratio math + item-name matching the goal tracker needs.
 */
public final class MaterialChains {
    private MaterialChains() {}

    /** One tier within a chain, e.g. "enchanted" matching pattern "enchanted_mithril" at 160x the previous tier. */
    public record Tier(String id, String pattern, long ratioFromPrev, double cumulativeToBase) {}

    public record Chain(String id, List<Tier> tiers) {
        public Tier tier(String tierId) {
            for (Tier t : tiers) if (t.id().equalsIgnoreCase(tierId)) return t;
            return null;
        }
    }

    /** Parses all configured chains fresh each call — cheap, and always reflects the latest config edits. */
    public static Map<String, Chain> parseAll(List<String> raw) {
        Map<String, Chain> out = new LinkedHashMap<>();
        for (String line : raw) {
            Chain c = parseLine(line);
            if (c != null) out.put(c.id(), c);
        }
        return out;
    }

    private static Chain parseLine(String line) {
        if (line == null || line.isBlank()) return null;
        String[] tokens = line.trim().split("\\s+");
        if (tokens.length < 2) return null;
        String chainId = tokens[0];
        List<Tier> tiers = new ArrayList<>();
        double cumulative = 1.0;
        for (int i = 1; i < tokens.length; i++) {
            String[] parts = tokens[i].split(":");
            if (parts.length < 3) continue;
            String tierId = parts[0];
            String pattern = parts[1];
            long ratio;
            try {
                ratio = Long.parseLong(parts[2]);
            } catch (NumberFormatException e) {
                continue;
            }
            if (i > 1) cumulative *= ratio; // tier0's own ratio token (always 1) doesn't multiply in
            tiers.add(new Tier(tierId, pattern, ratio, cumulative));
        }
        if (tiers.isEmpty()) return null;
        return new Chain(chainId, tiers);
    }

    /** Converts an amount at {@code tier} up/down to base (tier0) units. */
    public static double toBase(Chain chain, String tierId, double amount) {
        Tier t = chain.tier(tierId);
        if (t == null) return amount;
        return amount * t.cumulativeToBase();
    }

    /** Converts a base-unit amount down into the given tier's units (may be fractional). */
    public static double fromBase(Chain chain, String tierId, double baseAmount) {
        Tier t = chain.tier(tierId);
        if (t == null) return baseAmount;
        return baseAmount / t.cumulativeToBase();
    }

    /** Finds which tier (if any) of any chain an item stack's display name matches. */
    public record Match(Chain chain, Tier tier) {}

    public static Match matchItem(Map<String, Chain> chains, ItemStack stack) {
        if (stack.isEmpty()) return null;
        String displayName = stripCodes(stack.getHoverName().getString()).toLowerCase();
        for (Chain chain : chains.values()) {
            // Highest tier first: some raw-tier names (e.g. "Wheat") are a plain substring of
            // their own enchanted name ("Enchanted Wheat"), which would otherwise miscategorize
            // an enchanted item as raw since contains() is order-insensitive on its own — the
            // more specific (higher-tier) pattern needs first refusal.
            List<Tier> tiers = chain.tiers();
            for (int i = tiers.size() - 1; i >= 0; i--) {
                Tier tier = tiers.get(i);
                String norm = tier.pattern().toLowerCase().replace('_', ' ');
                if (displayName.contains(norm)) return new Match(chain, tier);
            }
        }
        return null;
    }

    public static String stripCodes(String s) {
        return s.replaceAll("§.", "");
    }

    /**
     * Composite key for {@code SBAdditionsConfig#materialSackBase}, identifying one specific TIER's
     * sack contribution rather than a whole chain. Necessary because Hypixel splits sacks by tier
     * group across separate screens — a plain "X Sack" holds the raw tier, while a separate
     * "Enchanted X Sack" holds the enchanted and enchanted-block tiers — so a chain's total sack
     * amount can only be known by adding up contributions from however many of those screens
     * you've actually visited. Keying per-tier (rather than per-chain, overwritten wholesale by
     * whichever screen was scanned last) means opening one sack screen can never discard what
     * another screen already told us about a different tier of the same chain.
     */
    public static String sackKey(Match match) {
        return sackKey(match.chain(), match.tier());
    }

    /** Same composite key as {@link #sackKey(Match)}, built directly from a chain/tier pair instead
     *  of a {@link Match} — for callers (e.g. per-tier inventory/container scanning) that already
     *  know both. */
    public static String sackKey(Chain chain, Tier tier) {
        return chain.id() + "@" + tier.id();
    }

    /** Sums every known tier's sack contribution for a chain (see {@link #sackKey}) into one base(tier0)-unit total. */
    public static double sackBaseForChain(Map<String, Double> materialSackBase, String chainId) {
        String prefix = chainId + "@";
        double total = 0;
        for (var e : materialSackBase.entrySet()) {
            if (e.getKey().startsWith(prefix)) total += e.getValue();
        }
        return total;
    }

    /**
     * Sums a chain's per-tier base(tier0)-unit contributions (keyed like {@link #sackKey}) for
     * every tier from raw up to and including {@code targetTierId} only — deliberately EXCLUDES any
     * tier above it. SkyBlock material conversion only goes one direction (raw -> enchanted ->
     * enchanted block, never back down), so holding a higher tier than whatever a goal is aiming
     * for doesn't actually give you usable units of the lower tier it targets, and shouldn't
     * inflate its progress.
     */
    public static double baseUpToTier(Map<String, Double> byTierMap, Chain chain, String targetTierId) {
        double total = 0;
        for (Tier t : chain.tiers()) {
            total += byTierMap.getOrDefault(sackKey(chain, t), 0.0);
            if (t.id().equalsIgnoreCase(targetTierId)) break;
        }
        return total;
    }
}
