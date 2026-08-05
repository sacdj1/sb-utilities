package com.example.sbadditions.modules;

import com.example.sbadditions.SBAdditionsConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Block Highlight — deliberately NOT called "ESP": a translucent colored overlay fills only the
 * EXPOSED faces (a face touching an actual air block) of matched blocks, rendered with a normal
 * depth test so it's hidden behind walls/terrain like anything else in the world, never drawn
 * through solid blocks. Fully buried matches (all 6 neighbours solid, nothing exposed) are skipped
 * during the scan entirely — not just hidden visually — so a large deep vein doesn't cost render
 * time for blocks you could never actually see anyway.
 */
public class BlockHighlight {

    private record Target(BlockPos pos, boolean nx, boolean px, boolean ny, boolean py, boolean nz, boolean pz) {}

    private static KeyBinding toggleKey;
    private static volatile List<Target> targets = new ArrayList<>();
    private static volatile List<Target> pendingTargets = null;
    private static Thread scanThread = null;
    private static int ticksSinceScan = 0;

    public static void init() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.sb-additions.block-highlight",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_KP_2,
            new KeyBinding.Category(Identifier.of("sb-additions", "category"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(BlockHighlight::onTick);
        WorldRenderEvents.AFTER_ENTITIES.register(BlockHighlight::onRender);
    }

    private static void onTick(MinecraftClient mc) {
        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        while (toggleKey.wasPressed()) {
            cfg.blockHighlightEnabled = !cfg.blockHighlightEnabled;
            SBAdditionsConfig.save();
            if (mc.player != null)
                mc.player.sendMessage(Text.literal(
                    "[Block Highlight] " + (cfg.blockHighlightEnabled ? "ON" : "OFF")), true);
        }

        List<Target> ready = pendingTargets;
        if (ready != null) {
            targets = ready;
            pendingTargets = null;
        }

        if (!cfg.blockHighlightEnabled) { targets = new ArrayList<>(); return; }
        if (mc.player == null || mc.world == null) { targets = new ArrayList<>(); return; }
        if (++ticksSinceScan < cfg.blockHighlightScanInterval) return;
        ticksSinceScan = 0;

        if (scanThread != null && scanThread.isAlive()) return;

        final BlockPos center = mc.player.getBlockPos();
        final int r = cfg.blockHighlightScanRadius;
        final net.minecraft.world.World world = mc.world;
        final List<String> patterns = new ArrayList<>(cfg.blockHighlightBlocks);

        scanThread = new Thread(() -> {
            List<Target> found = new ArrayList<>();
            try {
                Set<BlockPos> matched = new HashSet<>();
                for (int dx = -r; dx <= r; dx++) {
                    for (int dy = -r; dy <= r; dy++) {
                        for (int dz = -r; dz <= r; dz++) {
                            BlockPos pos = center.add(dx, dy, dz);
                            Block b = world.getBlockState(pos).getBlock();
                            String id = net.minecraft.registry.Registries.BLOCK.getId(b).toString();
                            String name = b.getName().getString().toLowerCase();
                            for (String pattern : patterns) {
                                if (pattern == null || pattern.isBlank()) continue;
                                if (SBAdditionsConfig.matchesBlock(id, name, pattern)) {
                                    matched.add(pos.toImmutable());
                                    break;
                                }
                            }
                        }
                    }
                }
                for (BlockPos pos : matched) {
                    boolean nx = isAir(world, pos.add(-1, 0, 0));
                    boolean px = isAir(world, pos.add( 1, 0, 0));
                    boolean ny = isAir(world, pos.add( 0,-1, 0));
                    boolean py = isAir(world, pos.add( 0, 1, 0));
                    boolean nz = isAir(world, pos.add( 0, 0,-1));
                    boolean pz = isAir(world, pos.add( 0, 0, 1));
                    // "Exposed" means an air block is touching a side — skip entirely if none are.
                    if (!(nx || px || ny || py || nz || pz)) continue;
                    found.add(new Target(pos, nx, px, ny, py, nz, pz));
                }
            } catch (Exception ignored) {
                // world may be unloaded mid-scan; keep whatever we collected
            }
            pendingTargets = found;
        }, "block-highlight-scan");
        scanThread.setDaemon(true);
        scanThread.start();
    }

    private static boolean isAir(net.minecraft.world.World world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        return state.isAir();
    }

    private static void onRender(WorldRenderContext ctx) {
        List<Target> snapshot = targets;
        if (snapshot.isEmpty()) return;

        SBAdditionsConfig cfg = SBAdditionsConfig.INSTANCE;
        MinecraftClient mc = MinecraftClient.getInstance();
        VertexConsumerProvider.Immediate consumers = mc.getBufferBuilders().getEntityVertexConsumers();
        Vec3d cam = ctx.gameRenderer().getCamera().getCameraPos();

        MatrixStack matrices = new MatrixStack();
        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer buf = consumers.getBuffer(EspRenderer.highlightLayer());

        int r = cfg.blockHighlightColorR, g = cfg.blockHighlightColorG, b = cfg.blockHighlightColorB;
        int a = cfg.blockHighlightAlpha;

        for (Target t : snapshot) {
            float x = (float) (t.pos().getX() - cam.x);
            float y = (float) (t.pos().getY() - cam.y);
            float z = (float) (t.pos().getZ() - cam.z);

            if (t.ny()) EspRenderer.quad(buf, entry, x,y,z, x+1,y,z, x+1,y,z+1, x,y,z+1, r,g,b,a);
            if (t.py()) EspRenderer.quad(buf, entry, x,y+1,z, x+1,y+1,z, x+1,y+1,z+1, x,y+1,z+1, r,g,b,a);
            if (t.nz()) EspRenderer.quad(buf, entry, x,y,z, x+1,y,z, x+1,y+1,z, x,y+1,z, r,g,b,a);
            if (t.pz()) EspRenderer.quad(buf, entry, x,y,z+1, x+1,y,z+1, x+1,y+1,z+1, x,y+1,z+1, r,g,b,a);
            if (t.nx()) EspRenderer.quad(buf, entry, x,y,z, x,y,z+1, x,y+1,z+1, x,y+1,z, r,g,b,a);
            if (t.px()) EspRenderer.quad(buf, entry, x+1,y,z, x+1,y,z+1, x+1,y+1,z+1, x+1,y+1,z, r,g,b,a);
        }

        consumers.draw(EspRenderer.highlightLayer());
    }
}
