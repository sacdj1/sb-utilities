package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Tracks genuine material GAINS over time (mining/farming/looting), separately from your current
 * inventory+sack totals — a monotonically-increasing accumulator that only grows when your holdings
 * increase, and (when enabled) ignores increases caused by buying from the Bazaar or Auction House
 * rather than actually collecting the material yourself.
 * <p>
 * This is what {@link MaterialGoalTracker} measures goal progress against instead of a raw
 * "current total minus baseline" snapshot — that raw-snapshot model let selling/depositing/trading
 * materials away silently ERASE goal progress (current total just went down), and let buying
 * materials falsely COUNT as goal progress. Modeled after how SkyHanni's item-profit trackers work
 * (inventory tick-diffing + a purchase-suppression window), adapted to this mod's simpler
 * architecture — this doesn't hook every click/packet the way SkyHanni's does, just the common
 * "Confirm Purchase"-style screens, so it's a best-effort improvement rather than exhaustive.
 */
public class MaterialGainTracker {

    private static Map<String, Double> lastInvOnly       = null;
    private static Map<String, Double> lastInvOnlyByTier = null;
    private static int purchaseSuppressTicks = 0;

    // Tracks whichever non-sack container screen (chest, ender chest, backpack, ...) is currently
    // open, so the very first tick a given screen session is seen can be treated as a pure reveal
    // (seed only, never credited as a gain) — see combinedByTier/accumulateCombinedGains. Sacks are
    // deliberately excluded here (SackScanner.looksLikeSackScreen) since they're already handled by
    // their own persistent, per-tier materialSackBase tracking; scanning them again here would
    // double-count the exact same contents through two different paths.
    private static int     lastContainerSyncId = -1;
    private static boolean containerJustOpened = false; // set fresh by combinedByTier() each tick

    // A single tick's gain shouldn't plausibly exceed this many base units — nothing you can
    // actually do in 1/20th of a second (mine one block, loot one drop, one sack-GUI slot update)
    // produces a jump this big. Sack-GUI screen transitions can briefly show stale/partial slot
    // data that SackScanner misreads as a real count change; without this clamp, a single glitched
    // frame gets added to the accumulator and (since gains never get subtracted back out) stays
    // corrupted forever. Generous on purpose — real bulk gains (AOE mining bursts, big sack
    // deposits) should still count; this only rejects genuinely implausible spikes.
    private static final double MAX_PLAUSIBLE_TICK_GAIN = 50_000.0;

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(MaterialGainTracker::onTick);
    }

    private static void onTick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;

        if (purchaseSuppressTicks > 0) purchaseSuppressTicks--;
        if (cfg.materialGoalsSuppressPurchases && looksLikePurchaseConfirmScreen(mc)) {
            purchaseSuppressTicks = cfg.materialGoalsPurchaseSuppressTicks;
        }

        Map<String, MaterialChains.Chain> chains = MaterialChains.parseAll(cfg.materialChains);
        Map<String, Double> invOnly       = MaterialGoalTracker.scanInventoryBase(mc, chains);
        Map<String, Double> invOnlyByTier = MaterialGoalTracker.scanInventoryBaseByTier(mc, chains);

        if (!cfg.materialGoalsAccumulatedSeeded) {
            // First run since this feature was added (or config reset) — seed from current
            // holdings instead of starting at 0, so existing goals' baselines (captured against the
            // old raw-total model) don't suddenly jump. The combined (sack-inclusive) ratchet below
            // doesn't need special-casing here: its own per-key "unseen = seed, don't diff" logic
            // already does the right thing on an empty accumulator.
            cfg.materialGoalsAccumulatedNoSack = new LinkedHashMap<>(invOnly);
            cfg.materialGoalsAccumulatedNoSackByTier = new LinkedHashMap<>(invOnlyByTier);
            cfg.materialGoalsAccumulatedSeeded = true;
            lastInvOnly       = invOnly;
            lastInvOnlyByTier = invOnlyByTier;
            accumulateCombinedGains(combinedByTier(mc, cfg, chains, invOnlyByTier), cfg.materialGoalsAccumulatedCombinedByTier, true);
            SBAdditionsConfig.save();
            return;
        }

        boolean changed = false;
        boolean suppressed = purchaseSuppressTicks > 0;
        if (lastInvOnly != null)
            changed |= accumulateGains(invOnly, lastInvOnly, cfg.materialGoalsAccumulatedNoSack, suppressed);
        if (lastInvOnlyByTier != null)
            changed |= accumulateGains(invOnlyByTier, lastInvOnlyByTier, cfg.materialGoalsAccumulatedNoSackByTier, suppressed);
        lastInvOnly       = invOnly;
        lastInvOnlyByTier = invOnlyByTier;

        Map<String, Double> combined = combinedByTier(mc, cfg, chains, invOnlyByTier);
        changed |= accumulateCombinedGains(combined, cfg.materialGoalsAccumulatedCombinedByTier, suppressed || containerJustOpened);
        if (changed) SBAdditionsConfig.save();
    }

    /**
     * Container + sack + (if a non-sack container screen is open — chest, ender chest, backpack,
     * ...) whatever's currently visible in it, per tier, summed fresh from source each tick — the
     * raw signal {@link #accumulateCombinedGains} diffs against. Not stored anywhere itself.
     * <p>
     * Including the open container's contents here is what stops a chest/backpack WITHDRAWAL from
     * inflating progress the same way a sack withdrawal used to: without it, taking material out of
     * a chest only shows up as an inventory increase (a fake "gain"), the exact double-count this
     * whole combined-diff model exists to prevent — see accumulateCombinedGains's own doc.
     * <p>
     * Also updates {@link #containerJustOpened} as a side effect (true only on the tick a NEW
     * container screen session is first observed, by syncId) — the caller passes that through as
     * extra suppression for that one tick, so opening a chest that happens to already hold some of
     * a material you're ALSO separately tracked as owning (e.g. from inventory mining) doesn't read
     * as a sudden reveal-gain the instant its contents become visible.
     */
    private static Map<String, Double> combinedByTier(Minecraft mc, SBAdditionsConfig cfg,
                                                        Map<String, MaterialChains.Chain> chains,
                                                        Map<String, Double> invOnlyByTier) {
        Map<String, Double> combined = new LinkedHashMap<>(invOnlyByTier);
        for (var e : cfg.materialSackBase.entrySet()) combined.merge(e.getKey(), e.getValue(), Double::sum);

        containerJustOpened = false;
        if (mc.gui.screen() instanceof AbstractContainerScreen<?> screen
                && !SackScanner.looksLikeSackScreen(screen.getTitle())) {
            var handler = screen.getMenu();
            if (handler.containerId != lastContainerSyncId) {
                lastContainerSyncId = handler.containerId;
                containerJustOpened = true;
            }
            for (int i = 0; i < handler.slots.size(); i++) {
                var slot = handler.slots.get(i);
                if (slot.container == mc.player.getInventory()) continue; // already counted via invOnlyByTier
                var stack = slot.getItem();
                if (stack.isEmpty()) continue;
                MaterialChains.Match match = MaterialChains.matchItem(chains, stack);
                if (match == null) continue;
                double base = MaterialChains.toBase(match.chain(), match.tier().id(), stack.getCount());
                combined.merge(MaterialChains.sackKey(match), base, Double::sum);
            }
        } else {
            lastContainerSyncId = -1;
        }
        return combined;
    }

    /** Adds any per-key increase from {@code prev} to {@code now} onto {@code accumulator}; decreases are ignored entirely. */
    private static boolean accumulateGains(Map<String, Double> now, Map<String, Double> prev, Map<String, Double> accumulator, boolean suppressed) {
        boolean changed = false;
        for (var e : now.entrySet()) {
            double gain = e.getValue() - prev.getOrDefault(e.getKey(), 0.0);
            if (gain <= 0.001 || suppressed) continue;
            if (rejectImplausible(gain, e.getKey())) continue;
            accumulator.merge(e.getKey(), gain, Double::sum);
            changed = true;
        }
        return changed;
    }

    /**
     * Diff-accumulates the SACK-INCLUSIVE combined (inventory + sack) per-tier total into a ratchet
     * — crediting only NET increases, never decreasing on a sale, and never double-crediting a
     * transfer between inventory and sack. The old model (inventory-only ratchet + live sack total
     * added on top) double-counted every sack deposit/withdrawal: moving material from inventory
     * into a sack (or back) changes WHERE it's reflected, and the old formula counted it via BOTH
     * sides at different times, permanently inflating progress on completely normal, frequent
     * SkyBlock behavior — not an edge case. Diffing the SUM instead means a pure transfer nets to
     * zero delta (moving owned material between containers isn't a gain), while genuine
     * mining/looting gains (which change the sum) still get credited normally, and selling/using
     * material (sum decreases) is still ignored so progress isn't erased.
     * <p>
     * A key not yet present in {@code accumulator} is SEEDED directly from its current value instead
     * of being diffed from an implicit zero — a tier's sack contents can jump from "totally unknown"
     * straight to a large real number the instant its sack screen is opened for the first time, and
     * diffing that from zero would misread the reveal itself as a huge fake gain, exactly the bug
     * this accumulator model exists to avoid.
     */
    private static boolean accumulateCombinedGains(Map<String, Double> now, Map<String, Double> accumulator, boolean suppressed) {
        boolean changed = false;
        for (var e : now.entrySet()) {
            String key = e.getKey();
            double nowVal = e.getValue();
            if (!accumulator.containsKey(key)) {
                accumulator.put(key, nowVal);
                changed = true;
                continue;
            }
            if (suppressed) continue;
            double gain = nowVal - accumulator.get(key);
            if (gain <= 0.001) continue;
            if (rejectImplausible(gain, key)) continue;
            accumulator.put(key, nowVal);
            changed = true;
        }
        return changed;
    }

    /** Almost certainly a scan glitch (e.g. a Sack GUI screen-transition frame with stale/partial
     *  slot data), not a real gain — reject it rather than let it corrupt the accumulator
     *  permanently. Chat feedback so this is visible if it happens, rather than silently discarding
     *  what looks like a real (if implausible) gain. Returns true if the gain was rejected. */
    private static boolean rejectImplausible(double gain, String key) {
        if (gain <= MAX_PLAUSIBLE_TICK_GAIN) return false;
        if (SBAdditionsConfig.INSTANCE.devModeEnabled) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null)
                mc.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "[Goals] Ignored an implausible " + (long) gain + "-unit jump in " + key
                    + " (likely a scan glitch, not a real gain)."));
        }
        return true;
    }

    /**
     * Bazaar/Auction House purchase-CONFIRMATION screens specifically — deliberately excludes
     * plain browsing/selection screens (e.g. a Bazaar item's "Buy Instantly" product page, which
     * you can sit on for a while without ever actually buying) since those would otherwise suppress
     * real gains for as long as they're open.
     */
    private static boolean looksLikePurchaseConfirmScreen(Minecraft mc) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) return false;
        String title = MaterialChains.stripCodes(screen.getTitle().getString()).toLowerCase();
        return title.contains("confirm purchase") || title.contains("create buy order");
    }
}
