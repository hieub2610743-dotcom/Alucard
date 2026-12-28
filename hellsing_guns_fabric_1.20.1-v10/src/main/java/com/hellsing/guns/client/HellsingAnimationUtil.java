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
 * Client-only 60/144/240 FPS animation smoothing utilities (v9).
 * - Deduplicates progress updates to once per rendered frame via beginFrame(nowNanos)
 *   so gun renderers, pentagram overlays, and third-person arm poses always share
 *   the exact same phase-locked value with zero double-stepping.
 * - Replaces the old binary 20 Hz gain toggle with a continuous soft-deadband phase lock.
 * - Preserves exact progress while paused and resets cleanly on gun/duration swaps.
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

    private static final SmoothState FP_RIGHT = new SmoothState();
    private static final SmoothState FP_LEFT = new SmoothState();
    private static final WeakHashMap<LivingEntity, EntityArmStates> TP_STATES = new WeakHashMap<>();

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

    /**
     * Smooths first-person reload progress independently of the 20 Hz server NBT sync rate.
     */
    public static float getSmoothFirstPersonProgress(boolean isLeftModel, ItemStack stack) {
        return updateSmoothState(isLeftModel ? FP_LEFT : FP_RIGHT, stack);
    }

    /**
     * Smooths third-person reload progress per entity & per arm (safe for multiplayer).
     */
    public static float getSmoothThirdPersonProgress(LivingEntity entity, Arm arm, ItemStack stack) {
        if (entity == null) {
            float tickDelta = MinecraftClient.getInstance().getTickDelta();
            return HellsingGunItem.getReloadProgress(stack, tickDelta);
        }
        EntityArmStates pair = TP_STATES.computeIfAbsent(entity, e -> new EntityArmStates());
        return updateSmoothState(arm == Arm.LEFT ? pair.left : pair.right, stack);
    }

    private static float updateSmoothState(SmoothState state, ItemStack stack) {
        boolean reloading = HellsingGunItem.isReloading(stack);
        if (!reloading) {
            state.progress = -1.0f;
            state.lastNanos = (currentFrameNanos != 0L) ? currentFrameNanos : System.nanoTime();
            state.lastFrameId = currentFrameId;
            state.lastTotalTicks = 0;
            state.lastItem = null;
            return -1.0f;
        }

        Item currentItem = stack.getItem();
        int totalTicks = HellsingGunItem.getReloadTotalTicks(stack);
        int remainingTicks = HellsingGunItem.getReloadRemainingTicks(stack);
        float raw = MathHelper.clamp((float) (totalTicks - remainingTicks) / (float) totalTicks, 0.0f, 1.0f);

        // Return cached value only when same gun & compatible progress within the exact same render frame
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

        // Freeze progress exactly while paused so it never drifts toward the anchor
        if (client.isPaused()
            && state.progress >= 0.0f
            && state.lastTotalTicks == totalTicks
            && state.lastItem == currentItem
            && Math.abs(raw - state.progress) <= 0.15f) {
            state.lastNanos = now;
            state.lastFrameId = currentFrameId;
            return state.progress;
        }

        float dt;
        if (state.lastNanos == 0L || client.isPaused()) {
            dt = 0.0f;
        } else {
            dt = MathHelper.clamp((now - state.lastNanos) / 1_000_000_000.0f, 0.0f, 0.10f);
        }
        state.lastNanos = now;
        state.lastFrameId = currentFrameId;

        // First frame of a reload cycle, item swap, duration change (single <-> dual), or large progress jump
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
            // Pull back smoothly after heavy lag spikes / server stalls
            next = predicted + err * Math.min(1.0f, dt * 6.0f);
        } else {
            // Continuous soft deadband eliminates 20 Hz gain-switching micro-jitter
            float deadbandErr = Math.copySign(Math.max(0.0f, Math.abs(err) - 0.012f), err);
            next = predicted + deadbandErr * Math.min(1.0f, dt * 2.2f);
        }
        state.progress = MathHelper.clamp(next, 0.0f, 1.0f);
        return state.progress;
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

    /**
     * Staggered Inverted Cross blend strictly clamped to [0..1] (safe for slerp, scale, arms & bone damping):
     * - Dual Jackal (vertical rear pillar): enters first (0.00..0.24), exits last (0.76..0.97)
     * - Dual Casull (horizontal front bar): enters slightly after (0.04..0.28), exits first (0.72..0.94)
     * - Single gun: 0.00..0.24 in, 0.72..0.94 out
     * Both guns reach strict 0.0 before server NBT clears at 1.00 -> zero exit snap!
     */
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

    /**
     * Crisp decaying lock-in impulse right as each gun lands into the Inverted Cross pose.
     * Guaranteed continuous to 0 at both endpoints (no jump).
     */
    public static float computeLockImpulse(float progress, boolean isJackal, boolean isDual) {
        float lockP = (isDual && !isJackal) ? 0.27f : 0.23f;
        float u = (progress - lockP) / 0.14f;
        if (u <= 0.0f || u >= 1.0f) {
            return 0.0f;
        }
        return (float) (Math.exp(-5.0 * u) * Math.sin(u * 2.0 * Math.PI) * (1.0 - u));
    }

    /**
     * Gentle breathing envelope [0..1] during the ritual hold phase so the cross feels alive
     * without breaking its razor-sharp vertical/horizontal silhouette.
     */
    public static float computeHoldEnvelope(float progress) {
        if (progress <= 0.26f || progress >= 0.76f) {
            return 0.0f;
        }
        return smootherstep((progress - 0.26f) / 0.07f)
            * (1.0f - smootherstep((progress - 0.69f) / 0.07f));
    }

    /**
     * Shared smooth bloom/pulse/fade envelope for both first-person and third-person red Inverted Pentagrams.
     */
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
