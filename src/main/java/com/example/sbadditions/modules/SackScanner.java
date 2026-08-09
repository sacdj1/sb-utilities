package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.network.chat.Component;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sacks aren't otherwise readable by the client — the server only sends their contents while the
 * Sack GUI is open. This watches for that GUI and reads item counts off it into
 * {@link SBAdditionsConfig#materialSackBase}, the same technique used by other SkyBlock QoL mods
 * (e.g. SkyHanni's SackDisplay) to show sack contents outside the sack menu.
 */
public class SackScanner {

    // Matches "Stored: 1,234" style lore lines used across most Hypixel storage GUIs.
    private static final Pattern STORED_PATTERN = Pattern.compile("(?i)stored:\\s*([\\d,]+)");

    private static int lastSyncId   = -1;
    private static int lastSlotHash = 0;

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(SackScanner::onTick);
    }

    /** Forces the next scan (if a sack screen happens to be open) to treat it as brand new, re-reading every slot instead of relying on the hash-change skip. */
    public static void forceRescan() {
        lastSyncId   = -1;
        lastSlotHash = 0;
    }

    private static void onTick(Minecraft mc) {
        if (!SBAdditionsConfig.INSTANCE.materialGoalsSackTracking) return;
        if (mc.player == null || !(mc.screen instanceof AbstractContainerScreen<?> screen)) {
            lastSyncId   = -1;
            lastSlotHash = 0;
            return;
        }
        if (!looksLikeSackScreen(screen.getTitle())) return;

        AbstractContainerMenu handler = screen.getScreenHandler();
        if (handler.containerId != lastSyncId) {
            lastSyncId   = handler.containerId;
            lastSlotHash = 0;
        }

        int hash = 0;
        for (int i = 0; i < handler.slots.size(); i++) {
            var slot = handler.slots.get(i);
            if (slot.container == mc.player.getInventory()) continue;
            hash = hash * 31 + slot.getItem().hashCode();
        }
        if (hash == lastSlotHash) return;
        lastSlotHash = hash;

        Map<String, MaterialChains.Chain> chains = MaterialChains.parseAll(SBAdditionsConfig.INSTANCE.materialChains);
        // Sum every matched slot's contribution PER TIER across the whole screen first (see
        // MaterialChains.sackKey for why per-tier, not per-chain): a single combined sack screen
        // (e.g. "Enchanted Mining Sack") commonly shows MULTIPLE TIERS of the SAME chain as separate
        // slots (Enchanted Redstone AND Enchanted Redstone Block both belong to the "redstone"
        // chain) — summing here catches that instead of the last-matched slot silently overwriting
        // whatever an earlier slot in the same screen already contributed. Keying the actual
        // materialSackBase writes per TIER additionally means this screen only ever updates ITS
        // tiers, without discarding whatever a separate screen (e.g. the plain "X Sack" for the raw
        // tier) already told us.
        Map<String, Double> scanTotals = new java.util.LinkedHashMap<>();
        for (int i = 0; i < handler.slots.size(); i++) {
            var slot = handler.slots.get(i);
            if (slot.container == mc.player.getInventory()) continue;
            ItemStack stack = slot.getItem();
            if (stack.isEmpty()) continue;

            MaterialChains.Match match = MaterialChains.matchItem(chains, stack);
            if (match == null) continue;

            long count = parseStoredCount(stack);
            if (count < 0) continue; // no readable count on this slot — leave the cached value alone

            double base = MaterialChains.toBase(match.chain(), match.tier().id(), count);
            scanTotals.merge(MaterialChains.sackKey(match), base, Double::sum);
        }

        boolean changed = false;
        for (var e : scanTotals.entrySet()) {
            Double prev = SBAdditionsConfig.INSTANCE.materialSackBase.get(e.getKey());
            if (prev == null || Math.abs(prev - e.getValue()) > 0.5) {
                SBAdditionsConfig.INSTANCE.materialSackBase.put(e.getKey(), e.getValue());
                changed = true;
            }
        }
        if (changed) SBAdditionsConfig.save();
    }

    static boolean looksLikeSackScreen(Component title) {
        String t = MaterialChains.stripCodes(title.getString()).toLowerCase();
        if (t.equals("sack of sacks") || t.equals("sacks")) return false;
        return t.contains("sack");
    }

    /** Reads the "Stored: N" style count off an item's lore/name, or -1 if none is present. */
    private static long parseStoredCount(ItemStack stack) {
        Matcher m = STORED_PATTERN.matcher(MaterialChains.stripCodes(stack.getHoverName().getString()));
        if (m.find()) return parseLong(m.group(1));

        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            for (Component line : lore.lines()) {
                Matcher lm = STORED_PATTERN.matcher(MaterialChains.stripCodes(line.getString()));
                if (lm.find()) return parseLong(lm.group(1));
            }
        }
        return -1;
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s.replace(",", ""));
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
