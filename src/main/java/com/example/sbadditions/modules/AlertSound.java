package com.example.sbadditions.modules;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;

/**
 * Shared alert-sound engine for every feature that plays a notification sound (Teleport Guard,
 * Mining Stall Detection, Menu Throttle Detection, ...) — every one of them can independently be
 * set to a volume, optionally forced to bypass Minecraft's own in-game volume sliders entirely, and
 * optionally pointed at a custom sound file on disk instead of the feature's normal vanilla sound.
 * <p>
 * "Bypass Minecraft's sliders" uses {@code javax.sound.sampled} directly — a completely separate
 * audio path from Minecraft's own sound engine (Master/Blocks/etc. volume categories never apply to
 * it), so it's only ever subject to the OS's own output volume. Three sources feed that path, in
 * priority order: a built-in Minecraft sound event id (e.g. {@code block.note_block.bell} — the
 * same "Sound File" field doubles as this if the text resolves to a real registered sound instead
 * of a filesystem path; its actual .ogg asset is pulled straight out of the resource manager and
 * decoded the same way a custom OGG file would be, so it's still genuinely routed through the
 * override path, not Minecraft's own engine), a user-supplied file — WAV/AU/AIFF via {@code
 * javax.sound.sampled} directly, or OGG via LWJGL's bundled STB Vorbis decoder (already on the
 * classpath — Minecraft itself uses it for every vanilla sound — so this needed no new dependency;
 * MP3 is still NOT supported, since neither of those already-available decoders reads it and
 * bundling a third-party MP3 codec just for this felt like overkill) — or, if none of those apply,
 * or it fails to load, a short synthesized two-tone beep generated in-memory, so the override path
 * never depends on a bundled asset at all.
 */
public class AlertSound {

    private AlertSound() {}

    /**
     * @param overrideVolume when true, bypasses Minecraft's own sound engine/volume sliders (via
     *                        javax.sound.sampled) instead of a normal {@code player.playSound} call
     * @param volumePercent   0-200ish (100 = normal/unity gain, 200 = double amplitude, 0 = silent).
     *                        Applies to BOTH paths: it's Minecraft's own volume argument on the
     *                        normal path, and a decibel gain adjustment (via the Clip's
     *                        MASTER_GAIN control) on the override path — javax.sound.sampled has no
     *                        volume argument of its own, so without this the override path used to
     *                        just always play at the source audio's own unadjusted level regardless
     *                        of what the slider said.
     * @param customFile      optional path to a custom sound file; only used when overrideVolume is on
     * @param fallbackVanillaSound this feature's normal sound, used whenever overrideVolume is off
     * @param logTag          short tag (e.g. "Teleport Guard") used in any failure chat message
     */
    public static void play(boolean overrideVolume, int volumePercent, String customFile,
                             SoundEvent fallbackVanillaSound, String logTag) {
        playInternal(overrideVolume, volumePercent, customFile, fallbackVanillaSound, logTag, null);
    }

    /**
     * Same as {@link #play} but positional — played AT the given world coordinates through
     * Minecraft's own sound engine (real stereo panning/distance falloff toward that direction),
     * instead of the flat non-positional "in your head" sound {@code player.playSound} always
     * produces. That path needs overrideVolume off (Minecraft's own engine has to be the one doing
     * the playback). When overrideVolume IS on, the override path can't get real 3D positioning
     * (raw OS audio has no spatial concept at all) but it CAN still fake left/right direction with a
     * manual stereo pan control on the Clip — computed from the target's angle relative to where the
     * player is facing — so Directional Sound isn't simply dropped just because a custom sound file
     * (which requires overrideVolume) is also in use.
     */
    public static void playPositional(boolean overrideVolume, int volumePercent, String customFile,
                                       SoundEvent fallbackVanillaSound, String logTag,
                                       boolean directional, double x, double y, double z) {
        if (!directional) {
            playInternal(overrideVolume, volumePercent, customFile, fallbackVanillaSound, logTag, null);
            return;
        }
        if (!overrideVolume) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.world != null) {
                mc.world.playSoundClient(x, y, z, fallbackVanillaSound, net.minecraft.sound.SoundCategory.PLAYERS,
                    volumePercent / 100f, 1.0f, true);
                return;
            }
        }
        playInternal(overrideVolume, volumePercent, customFile, fallbackVanillaSound, logTag, computePan(x, y, z));
    }

    /** Pan value in [-1, 1] (-1 = fully left, +1 = fully right, 0 = centered) derived from the
     *  target's yaw relative to the player's own facing — a crude but honest approximation given
     *  javax.sound.sampled's PAN control has no real 3D concept, just left/right balance. Directly
     *  behind/ahead both come out near 0, same limitation stereo panning always has without HRTF. */
    private static Double computePan(double x, double y, double z) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return null;
        double dx = x - mc.player.getX();
        double dz = z - mc.player.getZ();
        double yawToTarget = Math.toDegrees(Math.atan2(-dx, dz));
        double relativeYaw = net.minecraft.util.math.MathHelper.wrapDegrees(yawToTarget - mc.player.getYaw());
        return Math.max(-1.0, Math.min(1.0, relativeYaw / 90.0));
    }

    private static void playInternal(boolean overrideVolume, int volumePercent, String customFile,
                                      SoundEvent fallbackVanillaSound, String logTag, Double pan) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!overrideVolume) {
            if (mc.player != null) mc.player.playSound(fallbackVanillaSound, volumePercent / 100f, 1.0f);
            return;
        }

        String path = customFile == null ? "" : customFile.trim();
        if (!path.isEmpty()) {
            Identifier vanillaId = Identifier.tryParse(path.contains(":") ? path : "minecraft:" + path);
            if (vanillaId != null && Registries.SOUND_EVENT.get(vanillaId) != null) {
                try {
                    playVanillaSound(vanillaId, volumePercent, pan);
                    return;
                } catch (Throwable e) {
                    // Throwable, not just Exception — a missing/mismatched native library (e.g. STB
                    // Vorbis under this exact Fabric/Loom classpath) throws an Error subtype
                    // (UnsatisfiedLinkError etc.), not an Exception. Catching only Exception let that
                    // kind of failure escape uncaught with no chat warning at all — it looked like
                    // "nothing happens" instead of a reportable error.
                    warnOnce("[SSBU] " + logTag + " vanilla sound \"" + path + "\" couldn't be played ("
                        + describe(e) + ") — using the built-in beep instead.");
                    // fall through to the synthesized beep below
                }
            } else {
                try {
                    playFile(new File(path), volumePercent, pan);
                    return;
                } catch (Throwable e) {
                    warnOnce("[SSBU] " + logTag + " sound file couldn't be played (" + describe(e)
                        + ") — using the built-in beep instead. Check the path in ModMenu (WAV/AIFF/AU, OGG, "
                        + "or a Minecraft sound id like block.note_block.bell — MP3 isn't supported).");
                    // fall through to the synthesized beep below
                }
            }
        }

        try {
            playBeep(volumePercent, pan);
        } catch (Throwable e) {
            warnOnce("[SSBU] " + logTag + " alert sound failed entirely (" + describe(e) + ").");
        }
    }

    /** {@code Throwable#getMessage()} is often null for Errors (e.g. UnsatisfiedLinkError sometimes
     *  carries no message at all) — falls back to the class name so the chat warning is never just
     *  "(null)", which was useless for actually diagnosing what failed. */
    private static String describe(Throwable e) {
        String msg = e.getMessage();
        return (msg == null || msg.isBlank()) ? e.getClass().getSimpleName() : msg;
    }

    private static void playFile(File file, int volumePercent, Double pan) throws Exception {
        if (!file.isFile()) throw new java.io.FileNotFoundException(file.getName() + " not found");
        if (file.getName().toLowerCase().endsWith(".ogg")) {
            playOggFile(file, volumePercent, pan);
            return;
        }
        try (AudioInputStream in = AudioSystem.getAudioInputStream(file)) {
            Clip clip = AudioSystem.getClip();
            clip.open(in);
            applyGain(clip, volumePercent);
            applyPan(clip, pan);
            clip.addLineListener(ev -> {
                if (ev.getType() == javax.sound.sampled.LineEvent.Type.STOP) clip.close();
            });
            clip.start();
        }
    }

    /** javax.sound.sampled has no built-in OGG Vorbis decoder — LWJGL's STB Vorbis binding (already
     *  bundled with Minecraft itself, which uses it for every one of its own vanilla sounds) decodes
     *  the whole file to raw PCM in one call, which then plays through a normal Clip exactly like
     *  the WAV path above. */
    private static void playOggFile(File file, int volumePercent, Double pan) throws Exception {
        ShortBuffer pcm;
        int channels, sampleRate;
        try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
            IntBuffer channelsBuf = stack.mallocInt(1);
            IntBuffer sampleRateBuf = stack.mallocInt(1);
            pcm = org.lwjgl.stb.STBVorbis.stb_vorbis_decode_filename(
                file.getAbsolutePath(), channelsBuf, sampleRateBuf);
            if (pcm == null) {
                throw new java.io.IOException("couldn't decode " + file.getName() + " as OGG Vorbis");
            }
            channels = channelsBuf.get(0);
            sampleRate = sampleRateBuf.get(0);
        }
        try {
            playPcm(pcm, channels, sampleRate, volumePercent, pan);
        } finally {
            org.lwjgl.system.MemoryUtil.memFree(pcm);
        }
    }

    /** Same idea as {@link #playOggFile} but decoding OGG bytes already in memory — used for a
     *  built-in Minecraft sound event pulled straight out of the resource manager, which has no
     *  filesystem path of its own (it's just as likely to be sitting inside the game jar, or another
     *  resource pack, as a loose file on disk). */
    private static void playOggBytes(byte[] oggData, int volumePercent, Double pan) throws Exception {
        java.nio.ByteBuffer direct = org.lwjgl.system.MemoryUtil.memAlloc(oggData.length);
        direct.put(oggData).flip();
        ShortBuffer pcm;
        int channels, sampleRate;
        try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
            IntBuffer channelsBuf = stack.mallocInt(1);
            IntBuffer sampleRateBuf = stack.mallocInt(1);
            pcm = org.lwjgl.stb.STBVorbis.stb_vorbis_decode_memory(direct, channelsBuf, sampleRateBuf);
            if (pcm == null) throw new java.io.IOException("couldn't decode sound as OGG Vorbis");
            channels = channelsBuf.get(0);
            sampleRate = sampleRateBuf.get(0);
        } finally {
            org.lwjgl.system.MemoryUtil.memFree(direct);
        }
        try {
            playPcm(pcm, channels, sampleRate, volumePercent, pan);
        } finally {
            org.lwjgl.system.MemoryUtil.memFree(pcm);
        }
    }

    private static void playPcm(ShortBuffer pcm, int channels, int sampleRate, int volumePercent, Double pan) throws Exception {
        byte[] bytes = new byte[pcm.remaining() * 2];
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm);

        AudioFormat format = new AudioFormat(sampleRate, 16, channels, true, false);
        Clip clip = AudioSystem.getClip();
        clip.open(format, bytes, 0, bytes.length);
        applyGain(clip, volumePercent);
        applyPan(clip, pan);
        clip.addLineListener(ev -> {
            if (ev.getType() == javax.sound.sampled.LineEvent.Type.STOP) clip.close();
        });
        clip.start();
    }

    /** Resolves a registered Minecraft sound EVENT id (e.g. {@code minecraft:block.note_block.bell})
     *  to one of its actual weighted sound variants, pulls that variant's real .ogg asset straight
     *  out of the resource manager (works with resource-pack overrides too, same as any other
     *  vanilla sound), and plays it through the override path exactly like a user-supplied OGG file. */
    private static void playVanillaSound(Identifier eventId, int volumePercent, Double pan) throws Exception {
        MinecraftClient mc = MinecraftClient.getInstance();
        WeightedSoundSet set = mc.getSoundManager().get(eventId);
        if (set == null) throw new java.io.IOException("no sound registered for " + eventId);
        Sound sound = set.getSound(net.minecraft.util.math.random.Random.create());
        Identifier resourcePath = Sound.FINDER.toResourcePath(sound.getLocation());
        byte[] oggBytes;
        try (java.io.InputStream in = mc.getResourceManager().open(resourcePath)) {
            oggBytes = in.readAllBytes();
        }
        playOggBytes(oggBytes, volumePercent, pan);
    }

    /** Two short 1000Hz beeps with a brief gap — deliberately synthesized rather than bundled, so
     *  there's no asset file dependency at all for the default case. Mono, so unlike a stereo custom
     *  file this one can always actually be panned by Directional Sound. */
    private static void playBeep(int volumePercent, Double pan) throws Exception {
        float sampleRate = 44100f;
        AudioFormat format = new AudioFormat(sampleRate, 16, 1, true, false);
        byte[] pcm = generateDoubleBeep(sampleRate);

        Clip clip = AudioSystem.getClip();
        clip.open(format, pcm, 0, pcm.length);
        applyGain(clip, volumePercent);
        applyPan(clip, pan);
        clip.addLineListener(ev -> {
            if (ev.getType() == javax.sound.sampled.LineEvent.Type.STOP) clip.close();
        });
        clip.start();
    }

    /** Converts a linear 0-200-ish percent into decibels and applies it via the Clip's own gain
     *  control — javax.sound.sampled works in dB, not linear scale (0 dB = unity/100%, +6 dB is
     *  roughly double amplitude, so 200% comes out close to +6 dB). Silently does nothing if this
     *  particular audio line doesn't support gain control (some systems/formats don't) rather than
     *  fail the whole playback over a volume adjustment. */
    private static void applyGain(Clip clip, int volumePercent) {
        if (!clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) return;
        FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
        float linear = Math.max(0, volumePercent) / 100f;
        float dB = linear <= 0.0001f
            ? gain.getMinimum()
            : (float) (20.0 * Math.log10(linear));
        gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), dB)));
    }

    /** Silently does nothing if {@code pan} is null (non-directional call) or this line doesn't
     *  support a PAN control — notably, javax.sound.sampled generally only exposes PAN on MONO
     *  lines; a stereo custom sound file simply won't be panned (there's no vanilla-Java way to
     *  balance a pre-mixed stereo stream's channels), while the synthesized beep (always mono)
     *  always can be. */
    private static void applyPan(Clip clip, Double pan) {
        if (pan == null) return;
        if (!clip.isControlSupported(FloatControl.Type.PAN)) return;
        FloatControl panControl = (FloatControl) clip.getControl(FloatControl.Type.PAN);
        panControl.setValue((float) Math.max(-1.0, Math.min(1.0, pan)));
    }

    private static byte[] generateDoubleBeep(float sampleRate) {
        double toneSec  = 0.15;
        double gapSec   = 0.08;
        int toneSamples = (int) (sampleRate * toneSec);
        int gapSamples  = (int) (sampleRate * gapSec);
        int total       = toneSamples * 2 + gapSamples;
        byte[] pcm = new byte[total * 2]; // 16-bit mono = 2 bytes/sample

        double freq = 1000.0;
        double amplitude = 0.8 * Short.MAX_VALUE; // headroom to avoid clipping distortion
        int fadeSamples = (int) (sampleRate * 0.005); // 5ms fade to avoid audible click at start/stop

        int pos = 0;
        for (int tone = 0; tone < 2; tone++) {
            for (int i = 0; i < toneSamples; i++) {
                double t = i / sampleRate;
                double envelope = 1.0;
                if (i < fadeSamples) envelope = (double) i / fadeSamples;
                else if (i > toneSamples - fadeSamples) envelope = (double) (toneSamples - i) / fadeSamples;
                short sample = (short) (Math.sin(2 * Math.PI * freq * t) * amplitude * envelope);
                pcm[pos++] = (byte) (sample & 0xFF);
                pcm[pos++] = (byte) ((sample >> 8) & 0xFF);
            }
            if (tone == 0) {
                for (int i = 0; i < gapSamples; i++) {
                    pcm[pos++] = 0;
                    pcm[pos++] = 0;
                }
            }
        }
        return pcm;
    }

    // Keyed by the message itself (not a single shared timestamp) — a single shared cooldown meant
    // a Teleport Guard failure would silently suppress a completely unrelated Menu Throttle failure
    // (or even a retry of the SAME failure) for the next 30s, which looked like "sometimes nothing
    // happens" while actively debugging even though the same error was recurring every time.
    private static final java.util.Map<String, Long> lastWarnTick = new java.util.HashMap<>();

    private static void warnOnce(String msg) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        // Cheap de-dupe: a broken file path would otherwise re-warn every single trigger.
        long now = System.currentTimeMillis();
        Long last = lastWarnTick.get(msg);
        if (last != null && now - last < 30_000) return;
        lastWarnTick.put(msg, now);
        mc.player.sendMessage(Text.literal(msg).formatted(Formatting.RED), false);
    }
}
