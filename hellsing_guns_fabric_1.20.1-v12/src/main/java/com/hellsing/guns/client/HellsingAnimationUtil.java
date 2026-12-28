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
 * Client-only 60/144/240 FPS animation smoothing & procedural spline utilities (v11).
 * - Deduplicates both reload & inspect progress updates to once per rendered frame via
 *   beginFrame(nowNanos) so guns, pentagrams, and arms share identical phase-locked values.
 * - Continuous soft-deadband phase lock eliminates 20 Hz server tick stepping.
 * - Provides C2-continuous quintic keyframes for the 10.0s Mirage Akimbo-inspired inspect
 *   choreography timed precisely to Alucard's Jackal monologue (9.985s).
 */
public final class HellsingAnimationUtil {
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
     * Canonical orientation assumes hero gun is on VISUAL LEFT (mirrored automatically by
     * heroSide = heroIsLeft ? 1 : -1 when hero is on visual right / single-hand right).
     * Components: [t, cx, cy, cz, yawDeg, pitchDeg, rollDeg, scale, armAttach(0=palm/free, 1=grip)]
     */
    public static final class InspectPose {
        public float cx, cy, cz;
        public float yawDeg, pitchDeg, rollDeg;
        public float scale;
        public float armAttach;
    }

    // Mirage Akimbo-inspired HERO gun track (Jackal in dual-wield, or lone gun in single-wield):
    // 0.00-0.25 ("39 cm long, weighing 16 kg"): lift -> lay flat horizontal -> full 360 flat palm spin
    // 0.25-0.55 ("with 13mm armor-piercing rounds"): vertical toss backflip -> catch -> slide press-check
    // 0.55-0.81 ("The Jackal! This weapon is perfect, Walter!"): throw across center -> broadside showcase
    // 0.81-0.93: tuck off-screen -> Mirage empty-hands beat
    // 0.93-1.00: pop back seamlessly into idle grip
    private static final float[][] HERO_INSPECT_KFS = {
        {0.00f, -0.40f, -0.24f, -0.84f,    0.0f,   0.0f,   0.0f, 0.58f, 1.0f},
        {0.06f, -0.34f, -0.17f, -0.84f,  -20.0f,  12.0f,  16.0f, 0.58f, 1.0f},
        {0.10f, -0.26f, -0.08f, -0.90f,  -85.0f,  -4.0f,  78.0f, 0.54f, 0.0f},
        {0.21f, -0.25f, -0.07f, -0.90f, -445.0f,  -4.0f,  78.0f, 0.54f, 0.0f},
        {0.25f, -0.29f, -0.16f, -0.84f, -450.0f,  14.0f,  12.0f, 0.56f, 0.5f},
        {0.32f, -0.26f,  0.22f, -0.96f, -360.0f, 180.0f,   4.0f, 0.54f, 0.0f},
        {0.39f, -0.33f, -0.22f, -0.80f, -360.0f, 360.0f,   0.0f, 0.58f, 0.8f},
        {0.45f, -0.26f, -0.10f, -0.78f, -334.0f, 352.0f,  15.0f, 0.59f, 1.0f},
        {0.50f, -0.28f, -0.13f, -0.80f, -334.0f, 360.0f,   8.0f, 0.58f, 1.0f},
        {0.55f, -0.36f, -0.08f, -0.86f, -296.0f, 346.0f,  46.0f, 0.56f, 0.2f},
        {0.61f, -0.02f,  0.03f, -1.00f, -396.0f, 330.0f, 160.0f, 0.54f, 0.0f},
        {0.66f,  0.00f,  0.00f, -0.86f, -448.0f, 366.0f,   8.0f, 0.58f, 0.0f},
        {0.75f,  0.00f,  0.02f, -0.80f, -444.0f, 363.0f,  12.0f, 0.59f, 0.0f},
        {0.81f, -0.08f, -0.06f, -0.84f, -432.0f, 356.0f,  20.0f, 0.58f, 0.4f},
        {0.86f, -0.96f, -0.58f, -0.60f, -460.0f, 380.0f, -60.0f, 0.54f, 0.0f},
        {0.92f, -0.98f, -0.60f, -0.58f, -460.0f, 380.0f, -60.0f, 0.54f, 0.0f},
        {0.96f, -0.46f, -0.28f, -0.80f, -366.0f, 368.0f,  10.0f, 0.58f, 0.6f},
        {1.00f, -0.40f, -0.24f, -0.84f, -360.0f, 360.0f,   0.0f, 0.58f, 1.0f},
    };

    // Dual-wield SUPPORT gun track (Casull yields frame gracefully, tucks out for empty-hands beat)
    private static final float[][] SUPPORT_INSPECT_KFS = {
        {0.00f,  0.40f, -0.24f, -0.84f,  0.0f,   0.0f,   0.0f, 0.62f, 1.0f},
        {0.07f,  0.46f, -0.34f, -0.86f, 10.0f, -12.0f, -14.0f, 0.62f, 1.0f},
        {0.22f,  0.48f, -0.38f, -0.88f, 14.0f, -16.0f, -18.0f, 0.62f, 1.0f},
        {0.39f,  0.45f, -0.30f, -0.84f, 10.0f,  -8.0f, -12.0f, 0.62f, 1.0f},
        {0.45f,  0.37f, -0.18f, -0.80f, 20.0f,   6.0f, -14.0f, 0.62f, 1.0f},
        {0.55f,  0.46f, -0.32f, -0.84f, 12.0f, -10.0f, -16.0f, 0.62f, 1.0f},
        {0.64f,  0.54f, -0.50f, -0.82f, 22.0f, -26.0f, -24.0f, 0.60f, 1.0f},
        {0.80f,  0.54f, -0.50f, -0.82f, 22.0f, -26.0f, -24.0f, 0.60f, 1.0f},
        {0.86f,  0.96f, -0.58f, -0.60f, 45.0f, -30.0f,  55.0f, 0.58f, 0.0f},
        {0.92f,  0.98f, -0.60f, -0.58f, 45.0f, -30.0f,  55.0f, 0.58f, 0.0f},
        {0.96f,  0.46f, -0.28f, -0.80f,  8.0f,  -8.0f,  -8.0f, 0.62f, 0.6f},
        {1.00f,  0.40f, -0.24f, -0.84f,  0.0f,   0.0f,   0.0f, 0.62f, 1.0f},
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

    /**
     * Advances the global render-frame stamp once at GameRenderer.renderWorld HEAD
     * so every consumer within the same frame reads identical smoothed progress.
     */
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

        // Real-time monotonic prediction centered inside each 50 ms server tick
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

    /** Smooth blend weight [0..1] for entering/exiting Inspect without snapping idle matrices. */
    public static float computeInspectBlend(float progress) {
        if (progress <= 0.0f || progress >= 1.0f) {
            return 0.0f;
        }
        if (progress < 0.06f) {
            return smootherstep(progress / 0.06f);
        }
        if (progress > 0.94f) {
            return 1.0f - smootherstep((progress - 0.94f) / 0.06f);
        }
        return 1.0f;
    }

    /**
     * Evaluates the camera-space inspect spline at progress [0..1] into reusable `out`.
     * `mirrorX` = true mirrors X, yaw, and roll so right-hand guns mirror cleanly.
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
    }

    /** Weight [0..1] for the Mirage empty-hands reveal beat (0.83..0.95). */
    public static float computeEmptyHandsBeat(float progress) {
        if (progress <= 0.83f || progress >= 0.96f) {
            return 0.0f;
        }
        if (progress < 0.86f) {
            return smootherstep((progress - 0.83f) / 0.03f);
        }
        if (progress > 0.92f) {
            return 1.0f - smootherstep((progress - 0.92f) / 0.04f);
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
