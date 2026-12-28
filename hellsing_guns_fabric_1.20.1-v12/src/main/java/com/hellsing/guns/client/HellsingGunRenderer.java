package com.hellsing.guns.client;

import com.hellsing.guns.HellsingGunsMod;
import com.hellsing.guns.item.HellsingGunItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.PlayerModelPart;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoItemRenderer;

/**
 * GeckoLib 4 Item Renderer for .454 Casull and 13mm Jackal (v11).
 * - First-person Reload: exact camera-space Inverted Cross matrices with real player arms.
 * - First-person Inspect (G key, 10.0s @ 60/144/240 FPS): Mirage Akimbo-inspired choreography
 *   (flat palm spin, vertical toss backflip, cross-screen throw, broadside Jackal showcase,
 *   Mirage empty-hands beat) synchronized to Alucard's Jackal monologue with real player arms.
 * - Third-person: body-space Inverted Cross & gentle inspect showcase + glowing pentagram.
 * - Zero per-frame scratch allocations (ThreadLocal Matrix/Vector/Quaternion/MatrixStack pools).
 */
public class HellsingGunRenderer extends GeoItemRenderer<HellsingGunItem> {
    private static final Identifier PENTAGRAM_TEX =
        new Identifier(HellsingGunsMod.MOD_ID, "textures/misc/hellsing_pentagram_red.png");

    // First-person real arm attachment point (matching grip_center)
    private static final float GRIP_PIV_X = 0.0f;
    private static final float GRIP_PIV_Y = 1.65f / 16.0f;
    private static final float GRIP_PIV_Z = 4.30f / 16.0f;

    // Balance-point pivots in GeckoLib local block coordinates (verified from geo.json bounds)
    private static final float CASULL_BAL_Y = 0.161f;
    private static final float CASULL_BAL_Z = -0.296f;
    private static final float JACKAL_BAL_Y = 0.163f;
    private static final float JACKAL_BAL_Z = -0.372f;

    private static final float ARM_ROT_Y_IDLE = 14.0f;
    private static final float ARM_ROT_X_IDLE = -72.0f;
    private static final float ARM_SCALE_W = 0.92f;
    private static final float ARM_SCALE_L_IDLE = 1.15f;

    private static final ThreadLocal<ThirdPersonCtx> TP_CTX = ThreadLocal.withInitial(ThirdPersonCtx::new);
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private static final class ThirdPersonCtx {
        boolean active = false;
        LivingEntity entity = null;
        Arm arm = null;
        final Matrix4f bodyPos = new Matrix4f();
        final Matrix3f bodyNrm = new Matrix3f();

        void set(LivingEntity entity, Arm arm, Matrix4f bodyPos, Matrix3f bodyNrm) {
            this.entity = entity;
            this.arm = arm;
            this.bodyPos.set(bodyPos);
            this.bodyNrm.set(bodyNrm);
            this.active = true;
        }

        void clear() {
            this.active = false;
            this.entity = null;
            this.arm = null;
        }
    }

    private static final class Scratch {
        final Matrix4f target = new Matrix4f();
        final Matrix4f local = new Matrix4f();
        final Matrix4f rot = new Matrix4f();
        final Matrix4f blended = new Matrix4f();
        final Matrix4f armTarget = new Matrix4f();
        final Vector3f t0 = new Vector3f();
        final Vector3f t1 = new Vector3f();
        final Vector3f s0 = new Vector3f();
        final Vector3f s1 = new Vector3f();
        final Quaternionf q0 = new Quaternionf();
        final Quaternionf q1 = new Quaternionf();
        final Quaternionf auxQ = new Quaternionf();
        final Quaternionf auxQ2 = new Quaternionf();
        final Vector3f gripLocal = new Vector3f();
        final Vector3f palmFv = new Vector3f();
        final Vector3f barrelFv = new Vector3f();
        final Vector3f upFv = new Vector3f();
        final Vector3f palmM = new Vector3f();
        final Vector3f xAx = new Vector3f();
        final Vector3f yAx = new Vector3f();
        final Vector3f zAx = new Vector3f();
        final Vector3f scaledGrip = new Vector3f();
        final Vector3f originM = new Vector3f();
        final MatrixStack starStack = new MatrixStack();
        final MatrixStack armStack = new MatrixStack();
        final HellsingAnimationUtil.InspectPose inspectPose = new HellsingAnimationUtil.InspectPose();
    }

    public static void setThirdPersonContext(LivingEntity entity, Arm arm, Matrix4f bodyPos, Matrix3f bodyNrm) {
        TP_CTX.get().set(entity, arm, bodyPos, bodyNrm);
    }

    public static void clearThirdPersonContext() {
        TP_CTX.get().clear();
    }

    private ModelTransformationMode currentMode = ModelTransformationMode.NONE;
    private boolean currentReloading = false;
    private boolean currentDualReload = false;
    private float currentReloadProgress = -1.0f;
    private boolean currentInspecting = false;
    private boolean currentDualInspect = false;
    private float currentInspectProgress = -1.0f;
    private float currentInspectBlend = 0.0f;
    private boolean currentIsHero = false;
    private boolean currentIsJackal = false;
    private float currentCrossBlend = 0.0f;
    private boolean capturedFrame = false;
    private final Matrix4f framePos = new Matrix4f();
    private final Matrix3f frameNrm = new Matrix3f();

    public HellsingGunRenderer() {
        super(new HellsingGunGeoModel());
    }

    @Override
    public void render(
        ItemStack stack,
        ModelTransformationMode transformType,
        MatrixStack poseStack,
        VertexConsumerProvider bufferSource,
        int packedLight,
        int packedOverlay
    ) {
        this.currentMode = transformType;
        this.currentReloading = HellsingGunItem.isReloading(stack);
        this.currentDualReload = HellsingGunItem.isDualReloading(stack);
        this.currentInspecting = !this.currentReloading && HellsingGunItem.isInspecting(stack);
        this.currentDualInspect = this.currentInspecting && HellsingGunItem.isDualInspecting(stack);
        this.currentIsJackal = (stack.getItem() instanceof HellsingGunItem g) && g.getGunType().isJackal;
        this.capturedFrame = false;

        boolean fpRight = (transformType == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND);
        boolean fpLeft = (transformType == ModelTransformationMode.FIRST_PERSON_LEFT_HAND);
        boolean tpRight = (transformType == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND);
        boolean tpLeft = (transformType == ModelTransformationMode.THIRD_PERSON_LEFT_HAND);
        ThirdPersonCtx tpCtx = TP_CTX.get();
        boolean hasTpCtx = tpCtx.active;

        // Smooth frame-rate-independent progress (60/144/240 FPS, deduplicated per frame)
        if (fpRight || fpLeft) {
            this.currentReloadProgress = HellsingAnimationUtil.getSmoothFirstPersonProgress(fpLeft, stack);
            this.currentInspectProgress = this.currentReloading
                ? -1.0f
                : HellsingAnimationUtil.getSmoothFirstPersonInspectProgress(fpLeft, stack);
        } else if ((tpRight || tpLeft) && hasTpCtx) {
            this.currentReloadProgress = HellsingAnimationUtil.getSmoothThirdPersonProgress(tpCtx.entity, tpCtx.arm, stack);
            this.currentInspectProgress = this.currentReloading
                ? -1.0f
                : HellsingAnimationUtil.getSmoothThirdPersonInspectProgress(tpCtx.entity, tpCtx.arm, stack);
        } else {
            float td = MinecraftClient.getInstance().getTickDelta();
            this.currentReloadProgress = HellsingGunItem.getReloadProgress(stack, td);
            this.currentInspectProgress = this.currentReloading ? -1.0f : HellsingGunItem.getInspectProgress(stack, td);
        }

        // Determine HERO gun for dual-wield inspect (Jackal is always hero when dual-wielding Casull+Jackal;
        // if holding two identical guns, visual left hand takes the hero role just like Mirage P2020s)
        boolean isHero = true;
        if (this.currentDualInspect) {
            if (fpRight || fpLeft) {
                AbstractClientPlayerEntity player = MinecraftClient.getInstance().player;
                if (player != null) {
                    ItemStack main = player.getMainHandStack();
                    ItemStack off = player.getOffHandStack();
                    boolean mainJ = (main.getItem() instanceof HellsingGunItem mg) && mg.getGunType().isJackal;
                    boolean offJ = (off.getItem() instanceof HellsingGunItem og) && og.getGunType().isJackal;
                    if (mainJ != offJ) {
                        isHero = this.currentIsJackal;
                    } else {
                        isHero = fpLeft;
                    }
                }
            } else if (hasTpCtx) {
                ItemStack main = tpCtx.entity.getMainHandStack();
                ItemStack off = tpCtx.entity.getOffHandStack();
                boolean mainJ = (main.getItem() instanceof HellsingGunItem mg) && mg.getGunType().isJackal;
                boolean offJ = (off.getItem() instanceof HellsingGunItem og) && og.getGunType().isJackal;
                if (mainJ != offJ) {
                    isHero = this.currentIsJackal;
                } else {
                    isHero = (tpCtx.arm == Arm.LEFT);
                }
            }
        }
        this.currentIsHero = isHero;

        float crossBlend = HellsingAnimationUtil.computeCrossBlend(
            this.currentReloadProgress, this.currentIsJackal, this.currentDualReload
        );
        float inspectBlend = (crossBlend <= 0.001f)
            ? HellsingAnimationUtil.computeInspectBlend(this.currentInspectProgress)
            : 0.0f;
        this.currentCrossBlend = crossBlend;
        this.currentInspectBlend = inspectBlend;
        Scratch sc = SCRATCH.get();

        poseStack.push();
        try {
            if ((fpRight || fpLeft) && crossBlend > 0.001f) {
                buildFirstPersonCrossMatrix(this.currentIsJackal, fpLeft, sc.target);
                blendPoseStackTo(
                    poseStack, sc.target, crossBlend,
                    this.currentReloadProgress, this.currentIsJackal, this.currentDualReload, true, fpLeft, sc
                );
            } else if ((fpRight || fpLeft) && inspectBlend > 0.001f) {
                // Mirror hero track if hero gun is held in the visual RIGHT hand (or dual-support if on LEFT)
                boolean mirrorX = isHero ? fpRight : fpLeft;
                HellsingAnimationUtil.sampleInspectPose(this.currentInspectProgress, isHero, mirrorX, sc.inspectPose);
                buildFirstPersonInspectMatrix(this.currentIsJackal, sc.inspectPose, sc.target);
                blendPoseStackSimple(poseStack, sc.target, inspectBlend, sc);
            } else if ((tpRight || tpLeft) && crossBlend > 0.001f && hasTpCtx) {
                boolean isLeftHand = (tpCtx.arm == Arm.LEFT);
                buildThirdPersonCrossMatrix(tpCtx.bodyPos, this.currentIsJackal, isLeftHand, sc, sc.target);
                blendPoseStackTo(
                    poseStack, sc.target, crossBlend,
                    this.currentReloadProgress, this.currentIsJackal, this.currentDualReload, false, isLeftHand, sc
                );
            } else if ((tpRight || tpLeft) && inspectBlend > 0.001f) {
                applyThirdPersonInspectTransform(
                    poseStack, this.currentInspectProgress, inspectBlend, isHero, tpRight || !tpLeft, sc
                );
            }

            super.render(stack, transformType, poseStack, bufferSource, packedLight, packedOverlay);

            if ((fpRight || fpLeft) && this.capturedFrame) {
                if (inspectBlend > 0.001f) {
                    renderRealPlayerArmInspect(
                        bufferSource, packedLight, fpLeft, this.currentInspectProgress,
                        inspectBlend, isHero, sc.inspectPose, this.framePos, this.frameNrm, sc
                    );
                } else {
                    renderRealPlayerArm(
                        bufferSource, packedLight, fpLeft, this.currentIsJackal,
                        crossBlend, this.framePos, this.frameNrm, sc
                    );
                }
            } else if ((tpRight || tpLeft) && this.currentReloading && hasTpCtx) {
                boolean shouldDrawStar = this.currentIsJackal || !this.currentDualReload;
                if (shouldDrawStar && this.currentReloadProgress >= 0.18f && this.currentReloadProgress <= 0.88f) {
                    renderThirdPersonPentagram(bufferSource, tpCtx, this.currentReloadProgress, sc);
                }
            }
        } finally {
            poseStack.pop();
            this.currentMode = ModelTransformationMode.NONE;
            this.currentReloading = false;
            this.currentDualReload = false;
            this.currentReloadProgress = -1.0f;
            this.currentInspecting = false;
            this.currentDualInspect = false;
            this.currentInspectProgress = -1.0f;
            this.currentInspectBlend = 0.0f;
            this.currentIsHero = false;
            this.currentIsJackal = false;
            this.currentCrossBlend = 0.0f;
            this.capturedFrame = false;
        }
    }

    @Override
    public void renderRecursively(
        MatrixStack poseStack,
        HellsingGunItem animatable,
        GeoBone bone,
        RenderLayer renderType,
        VertexConsumerProvider bufferSource,
        VertexConsumer buffer,
        boolean isReRender,
        float partialTick,
        int packedLight,
        int packedOverlay,
        float red,
        float green,
        float blue,
        float alpha
    ) {
        boolean isFirstPerson = this.currentMode == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND
            || this.currentMode == ModelTransformationMode.FIRST_PERSON_LEFT_HAND;
        boolean isThirdPerson = this.currentMode == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND
            || this.currentMode == ModelTransformationMode.THIRD_PERSON_LEFT_HAND;

        boolean dampBone = !isReRender && (isFirstPerson || isThirdPerson) && this.currentCrossBlend > 0.001f;
        float savedRotX = 0.0f, savedRotY = 0.0f, savedRotZ = 0.0f;
        float savedPosX = 0.0f, savedPosY = 0.0f, savedPosZ = 0.0f;
        float savedScaleX = 1.0f, savedScaleY = 1.0f, savedScaleZ = 1.0f;
        if (dampBone) {
            savedRotX = bone.getRotX();
            savedRotY = bone.getRotY();
            savedRotZ = bone.getRotZ();
            savedPosX = bone.getPosX();
            savedPosY = bone.getPosY();
            savedPosZ = bone.getPosZ();
            savedScaleX = bone.getScaleX();
            savedScaleY = bone.getScaleY();
            savedScaleZ = bone.getScaleZ();

            float keep = MathHelper.clamp(1.0f - this.currentCrossBlend, 0.0f, 1.0f);
            bone.setRotX(savedRotX * keep);
            bone.setRotY(savedRotY * keep);
            bone.setRotZ(savedRotZ * keep);
            bone.setPosX(savedPosX * keep);
            bone.setPosY(savedPosY * keep);
            bone.setPosZ(savedPosZ * keep);
            bone.setScaleX(MathHelper.lerp(this.currentCrossBlend, savedScaleX, 1.0f));
            bone.setScaleY(MathHelper.lerp(this.currentCrossBlend, savedScaleY, 1.0f));
            bone.setScaleZ(MathHelper.lerp(this.currentCrossBlend, savedScaleZ, 1.0f));
        }

        try {
            if (!isReRender && !this.capturedFrame && isFirstPerson && "frame".equals(bone.getName())) {
                MatrixStack.Entry entry = poseStack.peek();
                this.framePos.set(entry.getPositionMatrix());
                this.frameNrm.set(entry.getNormalMatrix());
                this.capturedFrame = true;
            }

            super.renderRecursively(
                poseStack, animatable, bone, renderType, bufferSource, buffer,
                isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha
            );
        } finally {
            if (dampBone) {
                bone.setRotX(savedRotX);
                bone.setRotY(savedRotY);
                bone.setRotZ(savedRotZ);
                bone.setPosX(savedPosX);
                bone.setPosY(savedPosY);
                bone.setPosZ(savedPosZ);
                bone.setScaleX(savedScaleX);
                bone.setScaleY(savedScaleY);
                bone.setScaleZ(savedScaleZ);
            }
        }
    }

    private static void buildFirstPersonCrossMatrix(boolean isJackal, boolean isLeftHand, Matrix4f out) {
        out.identity();
        if (isJackal) {
            float tx = isLeftHand ? -0.2023f : 0.2023f;
            out.translate(tx, -0.0875f, -1.1000f);
            out.rotateY((float) Math.toRadians(isLeftHand ? 90.0f : -90.0f));
            out.rotateX((float) Math.toRadians(90.0f));
            out.scale(0.56f);
        } else {
            float tx = isLeftHand ? -0.1837f : 0.1837f;
            out.translate(tx, -0.3437f, -0.9800f);
            out.rotateY((float) Math.toRadians(isLeftHand ? -90.0f : 90.0f));
            out.scale(0.62f);
        }
        out.translate(-0.5f, -0.51f, -0.5f);
    }

    private static void buildFirstPersonInspectMatrix(
        boolean isJackal, HellsingAnimationUtil.InspectPose pose, Matrix4f out
    ) {
        float balY = isJackal ? JACKAL_BAL_Y : CASULL_BAL_Y;
        float balZ = isJackal ? JACKAL_BAL_Z : CASULL_BAL_Z;
        out.identity()
            .translate(pose.cx, pose.cy, pose.cz)
            .rotateY((float) Math.toRadians(pose.yawDeg))
            .rotateX((float) Math.toRadians(pose.pitchDeg))
            .rotateZ((float) Math.toRadians(pose.rollDeg))
            .scale(pose.scale)
            .translate(0.0f, -balY, -balZ)
            .translate(-0.5f, -0.51f, -0.5f);
    }

    private static void blendPoseStackSimple(
        MatrixStack poseStack, Matrix4f targetMat, float blend, Scratch sc
    ) {
        MatrixStack.Entry entry = poseStack.peek();
        Matrix4f curMat = entry.getPositionMatrix();
        curMat.getTranslation(sc.t0);
        targetMat.getTranslation(sc.t1);
        curMat.getScale(sc.s0);
        targetMat.getScale(sc.s1);
        curMat.getNormalizedRotation(sc.q0).normalize();
        targetMat.getNormalizedRotation(sc.q1).normalize();

        if (sc.q0.dot(sc.q1) < 0.0f) {
            sc.q1.set(-sc.q1.x, -sc.q1.y, -sc.q1.z, -sc.q1.w);
        }

        sc.t0.lerp(sc.t1, blend);
        sc.s0.lerp(sc.s1, blend);
        sc.q0.slerp(sc.q1, blend);

        sc.blended.translationRotateScale(sc.t0, sc.q0, sc.s0);
        curMat.set(sc.blended);
        entry.getNormalMatrix().set(sc.q0);
    }

    private static void applyThirdPersonInspectTransform(
        MatrixStack poseStack, float progress, float blend, boolean isHero, boolean isRightHand, Scratch sc
    ) {
        float side = isRightHand ? 1.0f : -1.0f;
        float spin = isHero ? (progress * 720.0f * (progress < 0.45f ? 1.0f : 0.0f)) : 0.0f;
        float tilt = isHero ? MathHelper.sin(progress * MathHelper.PI * 2.0f) * 35.0f : 15.0f;
        float beat = HellsingAnimationUtil.computeEmptyHandsBeat(progress);
        float hideScale = MathHelper.lerp(beat, 1.0f, 0.01f);

        sc.auxQ.identity()
            .rotateY((float) Math.toRadians(side * tilt * blend))
            .rotateX((float) Math.toRadians(spin * blend));
        poseStack.translate(0.0f, 0.06f * blend, -0.05f * blend);
        poseStack.multiply(sc.auxQ);
        poseStack.scale(hideScale, hideScale, hideScale);
    }

    private static void buildThirdPersonCrossMatrix(
        Matrix4f bodyPos,
        boolean isJackal,
        boolean isLeftHand,
        Scratch sc,
        Matrix4f out
    ) {
        float gunScale = isJackal ? 0.58f : 0.62f;
        sc.gripLocal.set(0.0f, 1.0f / 16.0f, (isJackal ? 3.6f : 3.5f) / 16.0f);

        if (!isJackal && !isLeftHand) {
            sc.palmFv.set(-0.185f, -0.159f, 0.540f);
            sc.barrelFv.set(1.0f, 0.0f, 0.0f);
            sc.upFv.set(0.0f, 1.0f, 0.0f);
        } else if (isJackal && isLeftHand) {
            sc.palmFv.set(-0.022f, -0.058f, 0.415f);
            sc.barrelFv.set(0.0f, 1.0f, 0.0f);
            sc.upFv.set(1.0f, 0.0f, 0.0f);
        } else if (!isJackal) {
            sc.palmFv.set(0.185f, -0.159f, 0.540f);
            sc.barrelFv.set(-1.0f, 0.0f, 0.0f);
            sc.upFv.set(0.0f, 1.0f, 0.0f);
        } else {
            sc.palmFv.set(0.022f, -0.058f, 0.415f);
            sc.barrelFv.set(0.0f, 1.0f, 0.0f);
            sc.upFv.set(-1.0f, 0.0f, 0.0f);
        }

        sc.palmM.set(sc.palmFv.x, -sc.palmFv.y, -sc.palmFv.z);
        sc.zAx.set(-sc.barrelFv.x, sc.barrelFv.y, sc.barrelFv.z).normalize();
        sc.yAx.set(sc.upFv.x, -sc.upFv.y, -sc.upFv.z).normalize();
        sc.xAx.set(sc.yAx).cross(sc.zAx).normalize();
        sc.yAx.set(sc.zAx).cross(sc.xAx).normalize();

        sc.rot.set(
            sc.xAx.x, sc.xAx.y, sc.xAx.z, 0.0f,
            sc.yAx.x, sc.yAx.y, sc.yAx.z, 0.0f,
            sc.zAx.x, sc.zAx.y, sc.zAx.z, 0.0f,
            0.0f,     0.0f,     0.0f,     1.0f
        );

        sc.scaledGrip.set(sc.gripLocal).mul(gunScale);
        sc.rot.transformDirection(sc.scaledGrip);
        sc.originM.set(sc.palmM).sub(sc.scaledGrip);

        sc.local.identity()
            .translate(sc.originM)
            .mul(sc.rot)
            .scale(gunScale)
            .translate(-0.5f, -0.51f, -0.5f);

        out.set(bodyPos).mul(sc.local);
    }

    private static void blendPoseStackTo(
        MatrixStack poseStack,
        Matrix4f targetMat,
        float blend,
        float progress,
        boolean isJackal,
        boolean isDual,
        boolean isFirstPerson,
        boolean isLeftHand,
        Scratch sc
    ) {
        MatrixStack.Entry entry = poseStack.peek();
        Matrix4f idleMat = entry.getPositionMatrix();

        idleMat.getTranslation(sc.t0);
        targetMat.getTranslation(sc.t1);
        idleMat.getScale(sc.s0);
        targetMat.getScale(sc.s1);
        idleMat.getNormalizedRotation(sc.q0).normalize();
        targetMat.getNormalizedRotation(sc.q1).normalize();

        if (sc.q0.dot(sc.q1) < 0.0f) {
            sc.q1.set(-sc.q1.x, -sc.q1.y, -sc.q1.z, -sc.q1.w);
        }

        sc.t0.lerp(sc.t1, blend);
        sc.s0.lerp(sc.s1, blend);
        sc.q0.slerp(sc.q1, blend);

        if (isFirstPerson) {
            float arc = MathHelper.sin(blend * MathHelper.PI);
            float side = isLeftHand ? -1.0f : 1.0f;
            sc.t0.x += arc * side * 0.022f;
            sc.t0.y += arc * (isJackal ? 0.036f : 0.024f);
            sc.t0.z -= arc * 0.032f;
            float twistDeg = (isJackal ? -9.5f : 8.0f) * side * arc;
            sc.q0.rotateZ((float) Math.toRadians(twistDeg));

            float imp = HellsingAnimationUtil.computeLockImpulse(progress, isJackal, isDual);
            if (Math.abs(imp) > 0.0005f) {
                sc.t0.y -= imp * (isJackal ? 0.015f : 0.011f);
                sc.t0.z -= imp * 0.018f;
                sc.q0.rotateX((float) Math.toRadians(imp * (isJackal ? -1.6f : 1.2f)));
            }

            float holdEnv = HellsingAnimationUtil.computeHoldEnvelope(progress);
            if (holdEnv > 0.001f) {
                float phase = progress * 19.0f + (isJackal ? 0.0f : 0.45f);
                sc.t0.y += MathHelper.sin(phase) * 0.0055f * holdEnv;
                sc.t0.z += MathHelper.cos(phase * 0.7f) * 0.0030f * holdEnv;
            }
        } else {
            float arc = MathHelper.sin(blend * MathHelper.PI);
            sc.t0.y -= arc * 0.018f;
            float imp = HellsingAnimationUtil.computeLockImpulse(progress, isJackal, isDual);
            if (Math.abs(imp) > 0.0005f) {
                sc.t0.z += imp * 0.012f;
            }
            float holdEnv = HellsingAnimationUtil.computeHoldEnvelope(progress);
            if (holdEnv > 0.001f) {
                sc.t0.y += MathHelper.sin(progress * 19.0f) * 0.0035f * holdEnv;
            }
        }

        sc.blended.translationRotateScale(sc.t0, sc.q0, sc.s0);
        idleMat.set(sc.blended);
        entry.getNormalMatrix().set(sc.q0);
    }

    /**
     * Smoothly transitions the real Minecraft arm between grip attachment (during holds/idle)
     * and open-palm camera-space presentation (palm spin, vertical toss, showcase, empty hands).
     */
    private static void renderRealPlayerArmInspect(
        VertexConsumerProvider bufferSource,
        int packedLight,
        boolean isLeftModel,
        float progress,
        float inspectBlend,
        boolean isHero,
        HellsingAnimationUtil.InspectPose pose,
        Matrix4f bonePos,
        Matrix3f boneNrm,
        Scratch sc
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        AbstractClientPlayerEntity player = client.player;
        if (player == null) {
            return;
        }
        if (!(client.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerEntityRenderer playerRenderer)) {
            return;
        }

        PlayerEntityModel<AbstractClientPlayerEntity> model = playerRenderer.getModel();
        boolean isSlim = "slim".equals(player.getModel());
        Identifier skin = player.getSkinTexture();
        float side = isLeftModel ? -1.0f : 1.0f;
        float halfPx = isSlim ? 0.03125f : 0.0625f;
        float handCX = isLeftModel ? halfPx : -halfPx;

        // 1. Compute grip-attached arm matrix (same proven geometry as idle)
        MatrixStack gripStack = sc.armStack;
        gripStack.peek().getPositionMatrix().set(bonePos);
        gripStack.peek().getNormalMatrix().set(boneNrm);
        sc.auxQ.identity().rotateY((float) Math.toRadians(side * ARM_ROT_Y_IDLE));
        sc.auxQ2.identity().rotateX((float) Math.toRadians(ARM_ROT_X_IDLE));
        gripStack.translate(GRIP_PIV_X, GRIP_PIV_Y, GRIP_PIV_Z);
        gripStack.multiply(sc.auxQ);
        gripStack.multiply(sc.auxQ2);
        gripStack.scale(ARM_SCALE_W, ARM_SCALE_L_IDLE, ARM_SCALE_W);
        gripStack.translate(-handCX, -0.625f, 0.0f);

        // 2. Compute open-palm camera-space target arm matrix
        float emptyBeat = HellsingAnimationUtil.computeEmptyHandsBeat(progress);
        float tx, ty, tz, rx, ry, rz;
        if (emptyBeat > 0.001f) {
            // Mirage Akimbo empty-hands flourish: both palms open front-and-center!
            float bob = MathHelper.sin(progress * 32.0f) * 0.015f * emptyBeat;
            tx = side * MathHelper.lerp(emptyBeat, 0.36f, 0.25f);
            ty = MathHelper.lerp(emptyBeat, -0.44f, -0.22f) + bob;
            tz = MathHelper.lerp(emptyBeat, -0.76f, -0.68f);
            rx = MathHelper.lerp(emptyBeat, -64.0f, -52.0f);
            ry = side * MathHelper.lerp(emptyBeat, 18.0f, 10.0f);
            rz = side * MathHelper.lerp(emptyBeat, -8.0f, -26.0f);
        } else if (isHero) {
            // Open palm cradling underneath spinning/tossing Jackal, receding smoothly during showcase
            boolean showcasing = (progress >= 0.63f && progress <= 0.81f);
            float showcaseW = showcasing
                ? HellsingAnimationUtil.smootherstep(Math.min((progress - 0.63f) / 0.05f, (0.81f - progress) / 0.05f))
                : 0.0f;
            tx = MathHelper.lerp(showcaseW, side * 0.28f, side * 0.42f);
            ty = MathHelper.lerp(showcaseW, -0.34f, -0.48f);
            tz = MathHelper.lerp(showcaseW, -0.78f, -0.72f);
            rx = MathHelper.lerp(showcaseW, -76.0f, -58.0f);
            ry = side * MathHelper.lerp(showcaseW, 18.0f, 24.0f);
            rz = side * MathHelper.lerp(showcaseW, -16.0f, -6.0f);
        } else {
            // Support arm reaches slightly inward to cradle Jackal during broadside showcase
            boolean cradling = (progress >= 0.62f && progress <= 0.82f);
            float cradleW = cradling
                ? HellsingAnimationUtil.smootherstep(Math.min((progress - 0.62f) / 0.05f, (0.82f - progress) / 0.05f))
                : 0.0f;
            tx = MathHelper.lerp(cradleW, side * 0.38f, side * 0.14f);
            ty = MathHelper.lerp(cradleW, -0.42f, -0.26f);
            tz = MathHelper.lerp(cradleW, -0.78f, -0.76f);
            rx = MathHelper.lerp(cradleW, -68.0f, -72.0f);
            ry = side * MathHelper.lerp(cradleW, 14.0f, -18.0f);
            rz = side * MathHelper.lerp(cradleW, -8.0f, 22.0f);
        }

        sc.armTarget.identity()
            .translate(tx, ty, tz)
            .rotateY((float) Math.toRadians(ry))
            .rotateX((float) Math.toRadians(rx))
            .rotateZ((float) Math.toRadians(rz))
            .scale(ARM_SCALE_W * 0.58f, 1.32f * 0.58f, ARM_SCALE_W * 0.58f)
            .translate(-handCX, -0.625f, 0.0f);

        float freeWeight = MathHelper.clamp((1.0f - pose.armAttach) * inspectBlend, 0.0f, 1.0f);
        if (emptyBeat > 0.001f) {
            freeWeight = Math.max(freeWeight, emptyBeat);
        }
        if (freeWeight > 0.001f) {
            blendPoseStackSimple(gripStack, sc.armTarget, freeWeight, sc);
        }

        ModelPart arm = isLeftModel ? model.leftArm : model.rightArm;
        ModelPart sleeve = isLeftModel ? model.leftSleeve : model.rightSleeve;
        PlayerModelPart sleevePart = isLeftModel ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE;

        renderCleanPart(arm, gripStack, bufferSource.getBuffer(RenderLayer.getEntitySolid(skin)), packedLight);
        if (player.isPartVisible(sleevePart)) {
            renderCleanPart(sleeve, gripStack, bufferSource.getBuffer(RenderLayer.getEntityTranslucent(skin)), packedLight);
        }
    }

    private static void renderRealPlayerArm(
        VertexConsumerProvider bufferSource,
        int packedLight,
        boolean isLeftModel,
        boolean isJackal,
        float crossBlend,
        Matrix4f bonePos,
        Matrix3f boneNrm,
        Scratch sc
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        AbstractClientPlayerEntity player = client.player;
        if (player == null) {
            return;
        }
        if (!(client.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerEntityRenderer playerRenderer)) {
            return;
        }

        PlayerEntityModel<AbstractClientPlayerEntity> model = playerRenderer.getModel();
        boolean isSlim = "slim".equals(player.getModel());
        Identifier skin = player.getSkinTexture();
        float side = isLeftModel ? -1.0f : 1.0f;

        float targetRotX = isJackal ? -52.0f : -48.0f;
        float targetRotY = isJackal ? 12.0f : -20.0f;
        float targetScaleL = isJackal ? 1.75f : 1.90f;

        float armArc = MathHelper.sin(crossBlend * MathHelper.PI);
        float armRotX = MathHelper.lerp(crossBlend, ARM_ROT_X_IDLE, targetRotX) - armArc * 6.5f;
        float armRotY = MathHelper.lerp(crossBlend, ARM_ROT_Y_IDLE, targetRotY) + armArc * (isJackal ? 5.0f : -4.0f);
        float armScaleL = MathHelper.lerp(crossBlend, ARM_SCALE_L_IDLE, targetScaleL);

        MatrixStack matrices = sc.armStack;
        matrices.peek().getPositionMatrix().set(bonePos);
        matrices.peek().getNormalMatrix().set(boneNrm);

        sc.auxQ.identity().rotateY((float) Math.toRadians(side * armRotY));
        sc.auxQ2.identity().rotateX((float) Math.toRadians(armRotX));

        matrices.translate(GRIP_PIV_X, GRIP_PIV_Y, GRIP_PIV_Z);
        matrices.multiply(sc.auxQ);
        matrices.multiply(sc.auxQ2);
        matrices.scale(ARM_SCALE_W, armScaleL, ARM_SCALE_W);

        float halfPx = isSlim ? 0.03125f : 0.0625f;
        float handCX = isLeftModel ? halfPx : -halfPx;
        matrices.translate(-handCX, -0.625f, 0.0f);

        ModelPart arm = isLeftModel ? model.leftArm : model.rightArm;
        ModelPart sleeve = isLeftModel ? model.leftSleeve : model.rightSleeve;
        PlayerModelPart sleevePart = isLeftModel ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE;

        renderCleanPart(arm, matrices, bufferSource.getBuffer(RenderLayer.getEntitySolid(skin)), packedLight);
        if (player.isPartVisible(sleevePart)) {
            renderCleanPart(sleeve, matrices, bufferSource.getBuffer(RenderLayer.getEntityTranslucent(skin)), packedLight);
        }
    }

    private void renderThirdPersonPentagram(
        VertexConsumerProvider bufferSource,
        ThirdPersonCtx tpCtx,
        float progress,
        Scratch sc
    ) {
        HellsingAnimationUtil.PentagramState ps = HellsingAnimationUtil.computePentagramState(progress, true);
        if (ps == null) {
            return;
        }
        int alpha = MathHelper.clamp((int) (ps.alpha * 255.0f), 0, 255);
        if (alpha <= 2) {
            return;
        }

        boolean swapped = this.currentIsJackal ? (tpCtx.arm == Arm.RIGHT) : (tpCtx.arm == Arm.LEFT);
        float cx = swapped ? -0.135f : 0.135f;
        float cy = -0.009f;
        float cz = -0.285f;
        float h = ps.scale * 0.54f;

        MatrixStack starStack = sc.starStack;
        starStack.peek().getPositionMatrix().set(tpCtx.bodyPos);
        starStack.peek().getNormalMatrix().set(tpCtx.bodyNrm);
        sc.auxQ.identity().rotateZ((float) Math.toRadians(ps.swayDeg));
        starStack.translate(cx, cy, cz);
        starStack.multiply(sc.auxQ);
        cx = 0.0f;
        cy = 0.0f;
        cz = 0.0f;
        Matrix4f posMat = starStack.peek().getPositionMatrix();
        Matrix3f nrmMat = starStack.peek().getNormalMatrix();
        VertexConsumer vc = bufferSource.getBuffer(RenderLayer.getEntityTranslucent(PENTAGRAM_TEX));
        int fullBright = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        vc.vertex(posMat, cx - h, cy + h, cz).color(255, 255, 255, alpha).texture(0.0f, 1.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, -1.0f).next();
        vc.vertex(posMat, cx + h, cy + h, cz).color(255, 255, 255, alpha).texture(1.0f, 1.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, -1.0f).next();
        vc.vertex(posMat, cx + h, cy - h, cz).color(255, 255, 255, alpha).texture(1.0f, 0.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, -1.0f).next();
        vc.vertex(posMat, cx - h, cy - h, cz).color(255, 255, 255, alpha).texture(0.0f, 0.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, -1.0f).next();

        vc.vertex(posMat, cx + h, cy + h, cz).color(255, 255, 255, alpha).texture(1.0f, 1.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, 1.0f).next();
        vc.vertex(posMat, cx - h, cy + h, cz).color(255, 255, 255, alpha).texture(0.0f, 1.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, 1.0f).next();
        vc.vertex(posMat, cx - h, cy - h, cz).color(255, 255, 255, alpha).texture(0.0f, 0.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, 1.0f).next();
        vc.vertex(posMat, cx + h, cy - h, cz).color(255, 255, 255, alpha).texture(1.0f, 0.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, 1.0f).next();
    }

    private static void renderCleanPart(
        ModelPart part,
        MatrixStack matrices,
        VertexConsumer buffer,
        int light
    ) {
        float px = part.pivotX, py = part.pivotY, pz = part.pivotZ;
        float pitch = part.pitch, yaw = part.yaw, roll = part.roll;
        boolean vis = part.visible;
        part.pivotX = 0.0f;
        part.pivotY = 0.0f;
        part.pivotZ = 0.0f;
        part.pitch = 0.0f;
        part.yaw = 0.0f;
        part.roll = 0.0f;
        part.visible = true;
        try {
            part.render(matrices, buffer, light, OverlayTexture.DEFAULT_UV);
        } finally {
            part.pivotX = px;
            part.pivotY = py;
            part.pivotZ = pz;
            part.pitch = pitch;
            part.yaw = yaw;
            part.roll = roll;
            part.visible = vis;
        }
    }
}
