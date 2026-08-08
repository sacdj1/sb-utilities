package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * Progress tracking for "Stat Goals" — the non-material-chain goal category (kill counts, and
 * whatever else gets added the same way later): a target against a single named counter in
 * {@link SBAdditionsConfig#statCounters}, fed by a dedicated tracker per stat (see
 * {@link KillTracker}). No tier/chain/sack concept at all, unlike Material Goals — just current vs
 * target.
 */
public class StatGoalTracker {

    public record Goal(String statKey, double targetAmount) {
        public String rawConfigLine() { return statKey + " " + targetAmount; }
    }

    public record Progress(Goal goal, double current, double fraction) {}

    public static List<Goal> parseGoals(List<String> raw) {
        List<Goal> out = new ArrayList<>();
        for (String line : raw) {
            if (line == null || line.isBlank()) continue;
            String[] t = line.trim().split("\\s+");
            if (t.length < 2) continue;
            try {
                out.add(new Goal(t[0].toLowerCase(), Double.parseDouble(t[1])));
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    /** Every configured stat goal's current progress — capped at 100%, same as Material Goals, so a
     *  completed goal just stays showing full rather than resetting or needing removal. */
    public static List<Progress> computeAll() {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        List<Progress> out = new ArrayList<>();
        for (Goal goal : parseGoals(cfg.statGoals)) {
            double current = cfg.statCounters.getOrDefault(goal.statKey(), 0.0);
            double fraction = goal.targetAmount() <= 0 ? 1.0 : Math.min(1.0, current / goal.targetAmount());
            out.add(new Progress(goal, current, fraction));
        }
        return out;
    }
}
