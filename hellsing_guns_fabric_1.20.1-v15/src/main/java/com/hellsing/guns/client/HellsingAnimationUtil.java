package com.hellsing.guns.client;

import com.hellsing.guns.item.HellsingGunItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.math.MathHelper;

import java.util.WeakHashMap;

/**
 * Client-only 60/144/240 FPS animation smoothing & procedural spline utilities (v15).
 * - Deduplicates both reload & inspect progress updates to once per rendered frame via
 *   beginFrame(nowNanos) so guns, pentagrams, and arms share identical phase-locked values.
 * - Continuous soft-deadband phase lock eliminates 20 Hz server tick stepping.
 * - Mirage Akimbo P2020s-faithful 10.0s inspect spline (v15):
 *   * Starts & ends at TRUE camera-space idle coordinates (zero start/end jump).
 *   * Flat tilted 360° turntable spin on open palm using camera-space camTiltX.
 *   * Pure side-profile vertical backflip toss (yaw=450°, roll=0°, zero rear-butt shot).
 *   * Double symmetric pop & slide press-check synced to 4.05s-4.85s.
 *   * Pure visual cross-screen swap throw (Jackal arcs left->right, Casull ducks low right->left).
 *   * Hard whip-hide off-screen + cull window (0.842..0.940) verified off-screen up to FOV 110°.
 */
public final class HellsingAnimationUtil {
    public static final float INSPECT_HIDE_START = 0.842f;
    public static final float INSPECT_HIDE_END = 0.940f;
    public static final float INSPECT_SWAP_POINT = 0.578f;

    private static final class SmoothState {
        float progress = -1.0f;
        long lastNanos = 0L;
        long lastFrameId = 0L;
        int lastTotalTicks = 0;
        Item lastItem = null;
    }

    private static final class EntityArmStates {
        final SmoothState right = new SmoothState();
        final SmoothState left = new SmoothState();
    }

    public static final class PentagramState {
        public final float alpha;
        public final float scale;
        public final float swayDeg;

        public PentagramState(float alpha, float scale, float swayDeg) {
            this.alpha = alpha;
            this.scale = scale;
            this.swayDeg = swayDeg;
        }
    }

    /**
     * First-person camera-space inspect keyframe pose (zero per-frame heap allocation).
     * Canonical orientation assumes HERO starts on VISUAL LEFT (mirrored automatically by
     * mirrorX = !heroStartsLeft when HERO starts on visual right / single-hand right).
     * Components: [t, cx, cy, cz, yawDeg, pitchDeg, rollDeg, scale, armAttach, camTiltXDeg]
     */
    public static final class InspectPose {
        public float cx, cy, cz;
        public float yawDeg, pitchDeg, rollDeg;
        public float scale;
        public float armAttach;
        public float camTiltXDeg;
    }

    private static final float[][] HERO_INSPECT_KFS = {
        {0.000f, -0.485f, -0.257f, -1.161f,    0.0f,    0.0f,    0.0f, 0.58f, 1.00f,    0.0f},
        {0.045f, -0.340f, -0.145f, -1.010f,   45.0f,    0.0f,   52.0f, 0.49f, 0.45f,    9.0f},
        {0.075f, -0.290f, -0.110f, -0.980f,   90.0f,    0.0f,   84.0f, 0.45f, 0.00f,   14.0f},
        {0.120f, -0.285f, -0.085f, -0.970f,  210.0f,    0.0f,   84.0f, 0.45f, 0.00f,   15.0f},
        {0.165f, -0.290f, -0.095f, -0.975f,  330.0f,    0.0f,   84.0f, 0.45f, 0.00f,   15.0f},
        {0.215f, -0.305f, -0.120f, -0.990f,  450.0f,    0.0f,   84.0f, 0.45f, 0.00f,   13.0f},
        {0.245f, -0.310f, -0.055f, -1.000f,  450.0f,   34.0f,    0.0f, 0.44f, 0.00f,    0.0f},
        {0.290f, -0.330f, +0.145f, -1.100f,  450.0f,  195.0f,    0.0f, 0.41f, 0.00f,    0.0f},
        {0.335f, -0.370f, -0.220f, -1.030f,  450.0f,  355.0f,    0.0f, 0.45f, 0.55f,    0.0f},
        {0.375f, -0.395f, -0.310f, -1.060f,  390.0f,  360.0f,   -8.0f, 0.47f, 1.00f,    0.0f},
        {0.420f, -0.340f, -0.165f, -1.000f,  334.0f,  376.0f,  -14.0f, 0.48f, 1.00f,    0.0f},
        {0.455f, -0.325f, -0.130f, -0.980f,  332.0f,  378.0f,  -16.0f, 0.49f, 1.00f,    0.0f},
        {0.495f, -0.340f, -0.165f, -1.000f,  336.0f,  372.0f,  -12.0f, 0.48f, 1.00f,    0.0f},
        {0.525f, -0.325f, -0.195f, -1.020f,  422.0f,  368.0f,   -4.0f, 0.46f, 0.55f,    0.0f},
        {0.558f, -0.155f, -0.055f, -1.025f,  444.0f,  394.0f,    5.0f, 0.45f, 0.00f,    0.0f},
        {0.578f, +0.000f, +0.045f, -1.020f,  446.0f,  412.0f,   10.0f, 0.45f, 0.00f,    0.0f},
        {0.598f, +0.115f, -0.005f, -0.985f,  445.0f,  402.0f,    3.0f, 0.47f, 0.00f,    0.0f},
        {0.635f, +0.200f, -0.068f, -0.930f,  443.0f,  388.0f,   -4.0f, 0.49f, 0.85f,    0.0f},
        {0.655f, +0.205f, -0.080f, -0.920f,  442.0f,  386.0f,   -4.0f, 0.49f, 1.00f,    0.0f},
        {0.730f, +0.185f, -0.050f, -0.900f,  438.0f,  384.0f,   -2.0f, 0.50f, 1.00f,    0.0f},
        {0.795f, +0.300f, -0.190f, -0.970f,  414.0f,  370.0f,    4.0f, 0.50f, 1.00f,    0.0f},
        {0.842f, +1.920f, -1.320f, -0.520f,  420.0f,  365.0f,   18.0f, 0.42f, 1.00f,    0.0f},
        {0.890f, -1.920f, -1.960f, -0.780f,  360.0f,  360.0f,    0.0f, 0.48f, 1.00f,    0.0f},
        {0.940f, -0.920f, -1.920f, -0.780f,  360.0f,  344.0f,   -6.0f, 0.54f, 1.00f,    0.0f},
        {0.974f, -0.470f, -0.222f, -1.140f,  360.0f,  365.0f,    2.0f, 0.59f, 1.00f,    0.0f},
        {1.000f, -0.485f, -0.257f, -1.161f,  360.0f,  360.0f,    0.0f, 0.58f, 1.00f,    0.0f},
    };

    private static final float[][] SUPPORT_INSPECT_KFS = {
        {0.000f, +0.485f, -0.251f, -1.116f,    0.0f,    0.0f,    0.0f, 0.62f, 1.00f,    0.0f},
        {0.065f, +0.540f, -0.355f, -1.120f,   14.0f,  -12.0f,  -12.0f, 0.59f, 1.00f,    0.0f},
        {0.215f, +0.550f, -0.370f, -1.130f,   16.0f,  -14.0f,  -14.0f, 0.59f, 1.00f,    0.0f},
        {0.335f, +0.490f, -0.300f, -1.090f,   12.0f,   -8.0f,  -10.0f, 0.60f, 1.00f,    0.0f},
        {0.375f, +0.415f, -0.315f, -1.060f,   22.0f,   -6.0f,    8.0f, 0.56f, 1.00f,    0.0f},
        {0.420f, +0.345f, -0.165f, -1.000f,   26.0f,   16.0f,   14.0f, 0.51f, 1.00f,    0.0f},
        {0.455f, +0.330f, -0.130f, -0.980f,   28.0f,   18.0f,   16.0f, 0.52f, 1.00f,    0.0f},
        {0.495f, +0.345f, -0.165f, -1.000f,   24.0f,   12.0f,   12.0f, 0.51f, 1.00f,    0.0f},
        {0.525f, +0.340f, -0.235f, -1.075f,   20.0f,    3.0f,   10.0f, 0.50f, 0.60f,    0.0f},
        {0.558f, +0.145f, -0.370f, -1.135f,    8.0f,   -3.0f,    6.0f, 0.49f, 0.00f,    0.0f},
        {0.578f, +0.000f, -0.450f, -1.160f,    0.0f,   -6.0f,    4.0f, 0.48f, 0.00f,    0.0f},
        {0.598f, -0.185f, -0.405f, -1.130f,  -14.0f,    4.0f,   -3.0f, 0.49f, 0.00f,    0.0f},
        {0.635f, -0.455f, -0.330f, -1.075f,  -32.0f,   15.0f,  -11.0f, 0.50f, 0.85f,    0.0f},
        {0.655f, -0.470f, -0.320f, -1.070f,  -34.0f,   16.0f,  -12.0f, 0.50f, 1.00f,    0.0f},
        {0.730f, -0.485f, -0.340f, -1.080f,  -36.0f,   14.0f,  -12.0f, 0.50f, 1.00f,    0.0f},
        {0.795f, -0.500f, -0.355f, -1.080f,  -32.0f,   10.0f,  -10.0f, 0.50f, 1.00f,    0.0f},
        {0.842f, -1.920f, -1.320f, -0.520f,  -40.0f,   -8.0f,  -18.0f, 0.46f, 1.00f,    0.0f},
        {0.890f, +1.920f, -1.960f, -0.780f,    0.0f,    0.0f,    0.0f, 0.52f, 1.00f,    0.0f},
        {0.940f, +0.920f, -1.920f, -0.780f,    0.0f,  -16.0f,    6.0f, 0.56f, 1.00f,    0.0f},
        {0.974f, +0.470f, -0.218f, -1.095f,    0.0f,    5.0f,   -2.0f, 0.63f, 1.00f,    0.0f},
        {1.000f, +0.485f, -0.251f, -1.116f,    0.0f,    0.0f,    0.0f, 0.62f, 1.00f,    0.0f},
    };

    private static final SmoothState FP_RIGHT = new SmoothState();
    private static final SmoothState FP_LEFT = new SmoothState();
    private static final WeakHashMap<LivingEntity, EntityArmStates> TP_STATES = new WeakHashMap<>();

    private static final SmoothState FP_INSPECT_RIGHT = new SmoothState();
    private static final SmoothState FP_INSPECT_LEFT = new SmoothState();
    private static final WeakHashMap<LivingEntity, EntityArmStates> TP_INSPECT_STATES = new WeakHashMap<>();

    private static long currentFrameId = 1L;
    private static long currentFrameNanos = 0L;

    private HellsingAnimationUtil() {}

    public static void beginFrame(long nowNanos) {
        currentFrameId++;
        if (currentFrameId == 0L) {
            currentFrameId = 1L;
        }
        currentFrameNanos = nowNanos;
    }

    public static float getSmoothFirstPersonProgress(boolean isLeftModel, ItemStack stack) {
        return updateSmoothState(isLeftModel ? FP_LEFT : FP_RIGHT, stack, false);
    }

    public static float getSmoothThirdPersonProgress(LivingEntity entity, Arm arm, ItemStack stack) {
        if (entity == null) {
            float tickDelta = MinecraftClient.getInstance().getTickDelta();
            return HellsingGunItem.getReloadProgress(stack, tickDelta);
        }
        EntityArmStates pair = TP_STATES.computeIfAbsent(entity, e -> new EntityArmStates());
        return updateSmoothState(arm == Arm.LEFT ? pair.left : pair.right, stack, false);
    }

    public static float getSmoothFirstPersonInspectProgress(boolean isLeftModel, ItemStack stack) {
        return updateSmoothState(isLeftModel ? FP_INSPECT_LEFT : FP_INSPECT_RIGHT, stack, true);
    }

    public static float getSmoothThirdPersonInspectProgress(LivingEntity entity, Arm arm, ItemStack stack) {
        if (entity == null) {
            float tickDelta = MinecraftClient.getInstance().getTickDelta();
            return HellsingGunItem.getInspectProgress(stack, tickDelta);
        }
        EntityArmStates pair = TP_INSPECT_STATES.computeIfAbsent(entity, e -> new EntityArmStates());
        return updateSmoothState(arm == Arm.LEFT ? pair.left : pair.right, stack, true);
    }

    private static float updateSmoothState(SmoothState state, ItemStack stack, boolean isInspect) {
        boolean active = isInspect ? HellsingGunItem.isInspecting(stack) : HellsingGunItem.isReloading(stack);
        if (!active) {
            state.progress = -1.0f;
            state.lastNanos = (currentFrameNanos != 0L) ? currentFrameNanos : System.nanoTime();
            state.lastFrameId = currentFrameId;
            state.lastTotalTicks = 0;
            state.lastItem = null;
            return -1.0f;
        }

        Item currentItem = stack.getItem();
        int totalTicks = isInspect
            ? HellsingGunItem.getInspectTotalTicks(stack)
            : HellsingGunItem.getReloadTotalTicks(stack);
        int remainingTicks = isInspect
            ? HellsingGunItem.getInspectRemainingTicks(stack)
            : HellsingGunItem.getReloadRemainingTicks(stack);
        float raw = MathHelper.clamp((float) (totalTicks - remainingTicks) / (float) totalTicks, 0.0f, 1.0f);

        if (currentFrameNanos != 0L
            && state.lastFrameId == currentFrameId
            && state.progress >= 0.0f
            && state.lastTotalTicks == totalTicks
            && state.lastItem == currentItem
            && Math.abs(raw - state.progress) <= 0.15f) {
            return state.progress;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        long now = (currentFrameNanos != 0L) ? currentFrameNanos : System.nanoTime();

        if (client.isPaused()
            && state.progress >= 0.0f
            && state.lastTotalTicks == totalTicks
            && state.lastItem == currentItem
            && Math.abs(raw - state.progress) <= 0.15f) {
            state.lastNanos = now;
            state.lastFrameId = currentFrameId;
            return state.progress;
        }

        float dt = (state.lastNanos == 0L || client.isPaused())
            ? 0.0f
            : MathHelper.clamp((now - state.lastNanos) / 1_000_000_000.0f, 0.0f, 0.10f);
        state.lastNanos = now;
        state.lastFrameId = currentFrameId;

        if (state.progress < 0.0f
            || state.lastTotalTicks != totalTicks
            || state.lastItem != currentItem
            || Math.abs(raw - state.progress) > 0.15f) {
            state.progress = raw;
            state.lastTotalTicks = totalTicks;
            state.lastItem = currentItem;
            return raw;
        }
        state.lastTotalTicks = totalTicks;
        state.lastItem = currentItem;

        float durationSec = Math.max(0.25f, totalTicks / 20.0f);
        float predicted = state.progress + (dt / durationSec);
        float anchor = Math.min(1.0f, raw + 0.5f / (float) totalTicks);
        float err = anchor - predicted;

        float next;
        if (Math.abs(err) > 0.10f) {
            next = predicted + err * Math.min(1.0f, dt * 6.0f);
        } else {
            float deadbandErr = Math.copySign(Math.max(0.0f, Math.abs(err) - 0.008f), err);
            next = predicted + deadbandErr * Math.min(1.0f, dt * 2.4f);
        }
        state.progress = MathHelper.clamp(next, 0.0f, 1.0f);
        return state.progress;
    }

    /** Crisp entry (0..0.035) and springy idle settle (0.955..1.00) with zero lag. */
    public static float computeInspectBlend(float progress) {
        if (progress <= 0.0f || progress >= 1.0f) {
            return 0.0f;
        }
        if (progress < 0.035f) {
            return smootherstep(progress / 0.035f);
        }
        if (progress > 0.955f) {
            return 1.0f - smootherstep((progress - 0.955f) / 0.045f);
        }
        return 1.0f;
    }

    /** Returns true while both guns are completely off-screen during Mirage empty-hands beat. */
    public static boolean isInspectGunHidden(float progress) {
        return progress >= INSPECT_HIDE_START && progress <= INSPECT_HIDE_END;
    }

    /**
     * Evaluates the camera-space inspect spline at progress [0..1] into reusable `out`.
     * `mirrorX` = true mirrors X, yaw, and roll so right-hand hero setups mirror symmetrically.
     */
    public static void sampleInspectPose(float progress, boolean isHero, boolean mirrorX, InspectPose out) {
        float[][] kfs = isHero ? HERO_INSPECT_KFS : SUPPORT_INSPECT_KFS;
        float t = MathHelper.clamp(progress, 0.0f, 1.0f);
        float[] k0 = kfs[0];
        float[] k1 = kfs[kfs.length - 1];
        float u = 0.0f;

        if (t <= kfs[0][0]) {
            k1 = k0;
        } else if (t >= kfs[kfs.length - 1][0]) {
            k0 = k1;
        } else {
            for (int i = 0; i < kfs.length - 1; i++) {
                if (t >= kfs[i][0] && t <= kfs[i + 1][0]) {
                    k0 = kfs[i];
                    k1 = kfs[i + 1];
                    u = smootherstep((t - k0[0]) / Math.max(1.0e-5f, k1[0] - k0[0]));
                    break;
                }
            }
        }

        float sx = mirrorX ? -1.0f : 1.0f;
        out.cx = MathHelper.lerp(u, k0[1], k1[1]) * sx;
        out.cy = MathHelper.lerp(u, k0[2], k1[2]);
        out.cz = MathHelper.lerp(u, k0[3], k1[3]);
        out.yawDeg = MathHelper.lerp(u, k0[4], k1[4]) * sx;
        out.pitchDeg = MathHelper.lerp(u, k0[5], k1[5]);
        out.rollDeg = MathHelper.lerp(u, k0[6], k1[6]) * sx;
        out.scale = MathHelper.lerp(u, k0[7], k1[7]);
        out.armAttach = MathHelper.lerp(u, k0[8], k1[8]);
        out.camTiltXDeg = MathHelper.lerp(u, k0[9], k1[9]);
    }

    /** Weight [0..1] for the Mirage empty-hands reveal beat strictly inside [0.842..0.940]. */
    public static float computeEmptyHandsBeat(float progress) {
        if (progress <= INSPECT_HIDE_START || progress >= INSPECT_HIDE_END) {
            return 0.0f;
        }
        if (progress < 0.868f) {
            return smootherstep((progress - INSPECT_HIDE_START) / 0.026f);
        }
        if (progress > 0.914f) {
            return 1.0f - smootherstep((progress - 0.914f) / 0.026f);
        }
        return 1.0f;
    }

    /** C2-continuous quintic smootherstep (zero velocity and acceleration at 0 and 1). */
    public static float smootherstep(float x) {
        x = MathHelper.clamp(x, 0.0f, 1.0f);
        return x * x * x * (x * (x * 6.0f - 15.0f) + 10.0f);
    }

    public static float easeOutCubic(float x) {
        x = MathHelper.clamp(x, 0.0f, 1.0f);
        float inv = 1.0f - x;
        return 1.0f - inv * inv * inv;
    }

    public static float easeInCubic(float x) {
        x = MathHelper.clamp(x, 0.0f, 1.0f);
        return x * x * x;
    }

    public static float computeCrossBlend(float progress, boolean isJackal, boolean isDual) {
        if (progress < 0.0f) {
            return 0.0f;
        }
        float inStart = (isDual && !isJackal) ? 0.04f : 0.00f;
        float inEnd = (isDual && !isJackal) ? 0.28f : 0.24f;
        float outStart = (isDual && isJackal) ? 0.76f : 0.72f;
        float outEnd = (isDual && isJackal) ? 0.97f : 0.94f;

        if (progress <= inStart) {
            return 0.0f;
        }
        if (progress < inEnd) {
            return smootherstep((progress - inStart) / (inEnd - inStart));
        }
        if (progress <= outStart) {
            return 1.0f;
        }
        if (progress < outEnd) {
            return 1.0f - smootherstep((progress - outStart) / (outEnd - outStart));
        }
        return 0.0f;
    }

    public static float computeLockImpulse(float progress, boolean isJackal, boolean isDual) {
        float lockP = (isDual && !isJackal) ? 0.27f : 0.23f;
        float u = (progress - lockP) / 0.14f;
        if (u <= 0.0f || u >= 1.0f) {
            return 0.0f;
        }
        return (float) (Math.exp(-5.0 * u) * Math.sin(u * 2.0 * Math.PI) * (1.0 - u));
    }

    public static float computeHoldEnvelope(float progress) {
        if (progress <= 0.26f || progress >= 0.76f) {
            return 0.0f;
        }
        return smootherstep((progress - 0.26f) / 0.07f)
            * (1.0f - smootherstep((progress - 0.69f) / 0.07f));
    }

    public static PentagramState computePentagramState(float progress, boolean isThirdPerson) {
        if (progress < 0.18f || progress > 0.88f) {
            return null;
        }
        float baseScale = isThirdPerson ? 0.72f : 0.94f;
        float minScale = isThirdPerson ? 0.18f : 0.24f;
        float pulseAmp = isThirdPerson ? 0.025f : 0.032f;

        float alphaF;
        float scaleF;
        if (progress < 0.30f) {
            float t = (progress - 0.18f) / 0.12f;
            alphaF = smootherstep(t) * 0.96f;
            scaleF = minScale + (baseScale - minScale) * easeOutCubic(t);
        } else if (progress > 0.76f) {
            float t = 1.0f - (progress - 0.76f) / 0.12f;
            alphaF = smootherstep(t) * 0.96f;
            scaleF = baseScale * Math.max(0.08f, easeInCubic(t));
        } else {
            alphaF = 0.96f;
            float pulseEnv = smootherstep((progress - 0.30f) / 0.05f)
                * (1.0f - smootherstep((progress - 0.71f) / 0.05f));
            float pulse = MathHelper.sin((progress - 0.30f) * 26.0f) * pulseAmp * pulseEnv;
            scaleF = baseScale + pulse;
        }

        float swayEnv = smootherstep((progress - 0.18f) / 0.10f)
            * (1.0f - smootherstep((progress - 0.78f) / 0.10f));
        float swayDeg = MathHelper.sin((progress - 0.18f) * 9.5f) * 2.2f * swayEnv;
        return new PentagramState(alphaF, scaleF, swayDeg);
    }
}
