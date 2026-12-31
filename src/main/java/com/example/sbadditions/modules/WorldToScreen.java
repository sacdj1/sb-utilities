package com.example.sbadditions.modules;
import com.example.sbadditions.SBAdditionsConfig;
import com.example.sbadditions.EspColor;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

/**
 * Projects a world-space point into 2D screen-pixel coordinates, for feeding real ESP content into
 * {@link WaylandLayerShellOverlay} (which only knows how to draw flat 2D rectangles, not 3D world
 * geometry — this is the piece that bridges the two).
 *
 * Builds the view rotation directly from {@link Camera#getRotation()} rather than {@code
 * ctx.matrices()} — confirmed live (boxes didn't respond to the player turning the camera at all)
 * and via bytecode inspection of {@code Camera.moveBy()} (which uses {@code
 * rotation.rotate(localVector)} to turn a LOCAL/camera-space movement into a WORLD-space one) that
 * {@code ctx.matrices()}'s stack is NOT the camera's view transform at this render hook — {@link
 * EntityEsp} never actually uses it for rotation either, it only translates vertices to be
 * camera-relative and lets the GPU's own already-bound view/projection uniforms do the actual
 * rotation at draw time, which works for GPU-submitted geometry but not for this class's own raw
 * CPU-side 2D projection math. Since {@code camera.getRotation()} transforms LOCAL space INTO
 * world space, the INVERSE (conjugate, since it's a unit quaternion) is what's needed to go the
 * other way, world space into view space.
 */
final class WorldToScreen {

    private WorldToScreen() {}

    record ScreenPoint(float x, float y, boolean visible) {}

    /** Projects one world-space point. {@code visible} is false when the point is behind the
     *  camera, or so far outside the actual field of view that the result would be meaningless
     *  (see the NDC margin check below). Returns coordinates in FRAMEBUFFER pixels (matching
     *  {@code Window.getFramebufferWidth/Height()}) — the same dimensions {@code
     *  getBasicProjectionMatrix} itself uses internally for its aspect ratio (confirmed via
     *  bytecode inspection), NOT {@code getWidth/getHeight()} (logical/window-manager pixels,
     *  which can differ under content scaling). The caller is responsible for converting the game
     *  window's own position into this same framebuffer-pixel space before adding it as an offset
     *  — see {@link CaptureHideOverlay#onWorldRenderForWayland}. */
    static ScreenPoint project(LevelRenderContext ctx, Minecraft mc, Vec3 worldPos) {
        Camera camera = ctx.gameRenderer().mainCamera();
        Vec3 cam = camera.position();

        Vector4f clip = new Vector4f(
            (float) (worldPos.x - cam.x),
            (float) (worldPos.y - cam.y),
            (float) (worldPos.z - cam.z),
            1.0f
        );

        Quaternionf invRotation = new Quaternionf(camera.rotation()).conjugate();
        Matrix4f view = new Matrix4f().rotation(invRotation);
        view.transform(clip);

        // The GAME's actual effective FOV for this frame — not the static settings-menu value.
        // Vanilla applies plenty on top of that base number (sprint FOV boost, Nausea's oscillating
        // warp, a scope/zoom item, or a separate zoom mod like Zoomify actively installed in this
        // modpack) — using the raw settings value here would misalign every projected point exactly
        // whenever any of those are active, since the GPU's real projection matrix (which every
        // other ESP feature automatically follows via LevelRenderEvents' own matrix stack) uses the
        // effective value, not the base one. 26.2 tracks this directly on Camera itself (recomputed
        // every tick via its own internal tickFov()), so the GameRendererInvoker accessor hack this
        // used in 26.1 (getFov() was private on GameRenderer there) is no longer needed at all.
        float fov = camera.getFov();

        // 26.2 removed GameRenderer.getBasicProjectionMatrix(float) — the projection matrix is now
        // built through the GPU-buffer-backed net.minecraft.client.renderer.Projection type instead
        // of handed back as a plain Matrix4f. Built directly here with the same near-plane convention
        // confirmed (via bytecode) for vanilla's own hand/HUD projection setup (0.05 near); zFar
        // widened well past any real render distance since this is pure CPU-side math, not an actual
        // GPU clip-space pass, so a generous far plane costs nothing.
        net.minecraft.client.renderer.Projection projection = new net.minecraft.client.renderer.Projection();
        projection.setupPerspective(0.05f, 4096f, fov, mc.getWindow().getWidth(), mc.getWindow().getHeight());
        Matrix4f proj = projection.getMatrix(new Matrix4f());
        proj.transform(clip);

        if (clip.w <= 0.0001f) return new ScreenPoint(0, 0, false);

        float ndcX = clip.x / clip.w;
        float ndcY = clip.y / clip.w;

        // A point can be technically "in front of" the camera (positive w) while still being way
        // outside the actual field of view — e.g. an entity standing off to the player's side. The
        // math for such a point is correct, but the result is meaningless as a screen position
        // (this is exactly what produced wildly large, off-window coordinates live: real entities,
        // just not ones actually visible in the current view). Vanilla rendering never has this
        // problem because the GPU's own clipping discards such geometry before it'd ever reach the
        // screen; doing this projection by hand on the CPU means that clipping has to be done
        // explicitly instead. A generous margin (not a strict ±1.0) still allows boxes that are
        // legitimately just partially off-screen near an edge to draw.
        float ndcMargin = 2.0f;
        if (Math.abs(ndcX) > ndcMargin || Math.abs(ndcY) > ndcMargin) {
            return new ScreenPoint(0, 0, false);
        }

        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();
        float screenX = (ndcX * 0.5f + 0.5f) * w;
        float screenY = (1.0f - (ndcY * 0.5f + 0.5f)) * h;

        return new ScreenPoint(screenX, screenY, true);
    }
}
