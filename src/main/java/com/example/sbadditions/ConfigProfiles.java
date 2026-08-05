package com.example.sbadditions;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Multiple full snapshots of {@link SBAdditionsConfig}'s settings ("profiles" — e.g. a "Mining"
 * loadout vs a "Farming" loadout), stored as separate JSON files under config/sb-additions-profiles/,
 * so the whole setup can be swapped at once instead of re-toggling everything by hand.
 *
 * The live config file (sb-additions.json, read/written by {@link SBAdditionsConfig#load()}/
 * {@link SBAdditionsConfig#save()}) always holds whatever the ACTIVE profile's settings currently
 * are. Switching profiles first flushes the outgoing one's in-progress edits to its own file, then
 * loads the incoming one's file over {@link SBAdditionsConfig#INSTANCE} and re-saves the live file.
 */
public class ConfigProfiles {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path dir() {
        Path d = FabricLoader.getInstance().getConfigDir().resolve("sb-additions-profiles");
        try {
            Files.createDirectories(d);
        } catch (IOException ignored) {}
        return d;
    }

    private static Path fileFor(String name) {
        return dir().resolve(sanitize(name) + ".json");
    }

    /** Strips characters that aren't filesystem-safe; falls back to "profile" if that empties the name. */
    private static String sanitize(String name) {
        String s = name.trim().replaceAll("[^a-zA-Z0-9 _-]", "");
        return s.isEmpty() ? "profile" : s;
    }

    /** Call once at startup, right after {@link SBAdditionsConfig#load()}: if no profile files exist
     *  yet, snapshots the just-loaded live config as the first profile, so a fresh/upgrading
     *  install always has at least one profile to work with. */
    public static void ensureBootstrapped() {
        if (!list().isEmpty()) return;
        String name = SBAdditionsConfig.INSTANCE.activeProfileName;
        if (name == null || name.isBlank()) name = "Default";
        SBAdditionsConfig.INSTANCE.activeProfileName = sanitize(name);
        writeSnapshot(SBAdditionsConfig.INSTANCE.activeProfileName, SBAdditionsConfig.INSTANCE);
    }

    /** All known profile names, alphabetical. */
    public static List<String> list() {
        List<String> out = new ArrayList<>();
        try (var stream = Files.list(dir())) {
            stream.filter(p -> p.toString().endsWith(".json"))
                .forEach(p -> {
                    String n = p.getFileName().toString();
                    out.add(n.substring(0, n.length() - 5));
                });
        } catch (IOException ignored) {}
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    public static boolean exists(String name) {
        return Files.exists(fileFor(name));
    }

    private static void writeSnapshot(String name, SBAdditionsConfig cfg) {
        try (Writer w = Files.newBufferedWriter(fileFor(name))) {
            GSON.toJson(cfg, w);
        } catch (IOException e) {
            System.err.println("[sb-additions] Failed to save profile '" + name + "': " + e.getMessage());
        }
    }

    /** Overwrites the active profile's file with the current live settings — call before leaving
     *  it (switch away, rename, etc.) so in-progress edits aren't lost. */
    public static void saveActiveSnapshot() {
        writeSnapshot(SBAdditionsConfig.INSTANCE.activeProfileName, SBAdditionsConfig.INSTANCE);
    }

    /** Snapshots the current live settings as a brand-new profile, without switching to it. */
    public static boolean createFromCurrent(String name) {
        if (exists(name)) return false;
        writeSnapshot(sanitize(name), SBAdditionsConfig.INSTANCE);
        return true;
    }

    /** Creates a brand-new profile seeded with plain default settings (every field's own inline
     *  default, as if this were a fresh install) instead of a copy of whatever's currently active —
     *  for building a clean loadout from scratch rather than starting from — and having to manually
     *  undo — everything the current profile happens to have toggled. Doesn't touch the live config
     *  or switch to it. */
    public static boolean createDefault(String name) {
        if (exists(name)) return false;
        writeSnapshot(sanitize(name), new SBAdditionsConfig());
        return true;
    }

    /** Duplicates an existing profile's file under a new name, without switching to it. */
    public static boolean copy(String source, String dest) {
        if (!exists(source) || exists(dest)) return false;
        // The active profile's on-disk file may be stale relative to live edits — flush first so
        // the copy reflects what's actually currently in effect.
        if (sanitize(source).equalsIgnoreCase(SBAdditionsConfig.INSTANCE.activeProfileName)) saveActiveSnapshot();
        try {
            Files.copy(fileFor(source), fileFor(dest));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Renames a profile's file; if it's the currently active one, keeps {@code activeProfileName} in sync. */
    public static boolean rename(String oldName, String newName) {
        if (!exists(oldName) || exists(newName)) return false;
        boolean wasActive = sanitize(oldName).equalsIgnoreCase(SBAdditionsConfig.INSTANCE.activeProfileName);
        if (wasActive) saveActiveSnapshot();
        try {
            Files.move(fileFor(oldName), fileFor(newName));
        } catch (IOException e) {
            return false;
        }
        if (wasActive) {
            SBAdditionsConfig.INSTANCE.activeProfileName = sanitize(newName);
            SBAdditionsConfig.save();
        }
        return true;
    }

    /** Deletes a profile's file. Refuses to delete the currently active profile — switch away first. */
    public static boolean delete(String name) {
        if (!exists(name)) return false;
        if (sanitize(name).equalsIgnoreCase(SBAdditionsConfig.INSTANCE.activeProfileName)) return false;
        try {
            Files.delete(fileFor(name));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Switches the live config over to a different profile's settings. Returns null on success,
     *  or a user-facing error message otherwise. */
    public static String switchTo(String name) {
        if (!exists(name)) return "No profile named '" + name + "'.";
        String target = sanitize(name);
        if (target.equalsIgnoreCase(SBAdditionsConfig.INSTANCE.activeProfileName)) return "Already on '" + target + "'.";
        saveActiveSnapshot();
        try (Reader r = Files.newBufferedReader(fileFor(name))) {
            SBAdditionsConfig loaded = GSON.fromJson(r, SBAdditionsConfig.class);
            if (loaded == null) return "Profile '" + target + "' is empty or corrupt.";
            loaded.activeProfileName = target;
            SBAdditionsConfig.INSTANCE = loaded;
            SBAdditionsConfig.save();
            return null;
        } catch (IOException e) {
            return "Failed to read profile: " + e.getMessage();
        }
    }
}
