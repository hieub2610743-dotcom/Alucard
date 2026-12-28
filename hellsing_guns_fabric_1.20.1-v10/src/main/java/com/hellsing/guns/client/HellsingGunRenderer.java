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
 * GeckoLib 4 Item Renderer for .454 Casull and 13mm Jackal (v9).
 * - First-person: blends poseStack directly into exact camera-space Inverted Cross matrices
 *   (Jackal vertical behind at z=-1.10 with 77.4% upper barrel, Casull horizontal in front at
 *   z=-0.98 with exact 50/50 split & ray-aligned Y across FOV 70-90) and keeps the player's
 *   real arm & sleeve attached cleanly to each pistol grip.
 * - Third-person: uses the body-space matrix captured by HeldItemFeatureRendererMixin to lock
 *   each grip onto the posed fist (<=0.022 blocks error) and draws the two-sided glowing crimson
 *   Inverted Pentagram PNG flat between chest (-0.125) and Jackal rear (-0.363).
 * - Zero per-frame scratch allocations (ThreadLocal Matrix/Vector/Quaternion/MatrixStack pools).
 */
public class HellsingGunRenderer extends GeoItemRenderer<HellsingGunItem> {
    private static final Identifier PENTAGRAM_TEX =
        new Identifier(HellsingGunsMod.MOD_ID, "textures/misc/hellsing_pentagram_red.png");

    // First-person real arm attachment point (matching grip_center)
    private static final float GRIP_PIV_X = 0.0f;
    private static final float GRIP_PIV_Y = 1.65f / 16.0f;
    private static final float GRIP_PIV_Z = 4.30f / 16.0f;

    private static final float ARM_ROT_Y_IDLE = 14.0f;
    private static final float ARM_ROT_X_IDLE = -72.0f;
    private static final float ARM_SCALE_W = 0.92f;
    private static final float ARM_SCALE_L_IDLE = 1.15f;

    // Reusable third-person body-space context captured at HeldItemFeatureRenderer.renderItem HEAD
    private static final ThreadLocal<ThirdPersonCtx> TP_CTX = ThreadLocal.withInitial(ThirdPersonCtx::new);
    // Reusable scratch math objects (eliminates per-frame GC churn at 60/144/240 FPS)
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
        this.currentIsJackal = (stack.getItem() instanceof HellsingGunItem g) && g.getGunType().isJackal;
        this.capturedFrame = false;

        boolean fpRight = (transformType == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND);
        boolean fpLeft = (transformType == ModelTransformationMode.FIRST_PERSON_LEFT_HAND);
        boolean tpRight = (transformType == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND);
        boolean tpLeft = (transformType == ModelTransformationMode.THIRD_PERSON_LEFT_HAND);
        ThirdPersonCtx tpCtx = TP_CTX.get();
        boolean hasTpCtx = tpCtx.active;

        // Smooth frame-rate-independent reload progress (60/144/240 FPS, deduplicated per frame)
        if (fpRight || fpLeft) {
            this.currentReloadProgress = HellsingAnimationUtil.getSmoothFirstPersonProgress(fpLeft, stack);
        } else if ((tpRight || tpLeft) && hasTpCtx) {
            this.currentReloadProgress = HellsingAnimationUtil.getSmoothThirdPersonProgress(tpCtx.entity, tpCtx.arm, stack);
        } else {
            this.currentReloadProgress = HellsingGunItem.getReloadProgress(stack, MinecraftClient.getInstance().getTickDelta());
        }

        float crossBlend = HellsingAnimationUtil.computeCrossBlend(
            this.currentReloadProgress, this.currentIsJackal, this.currentDualReload
        );
        this.currentCrossBlend = crossBlend;
        Scratch sc = SCRATCH.get();

        poseStack.push();
        try {
            if ((fpRight || fpLeft) && crossBlend > 0.001f) {
                buildFirstPersonCrossMatrix(this.currentIsJackal, fpLeft, sc.target);
                blendPoseStackTo(
                    poseStack, sc.target, crossBlend,
                    this.currentReloadProgress, this.currentIsJackal, this.currentDualReload, true, fpLeft, sc
                );
            } else if ((tpRight || tpLeft) && crossBlend > 0.001f && hasTpCtx) {
                boolean isLeftHand = (tpCtx.arm == Arm.LEFT);
                buildThirdPersonCrossMatrix(tpCtx.bodyPos, this.currentIsJackal, isLeftHand, sc, sc.target);
                blendPoseStackTo(
                    poseStack, sc.target, crossBlend,
                    this.currentReloadProgress, this.currentIsJackal, this.currentDualReload, false, isLeftHand, sc
                );
            }

            super.render(stack, transformType, poseStack, bufferSource, packedLight, packedOverlay);

            if ((fpRight || fpLeft) && this.capturedFrame) {
                renderRealPlayerArm(
                    bufferSource, packedLight, fpLeft, this.currentIsJackal,
                    crossBlend, this.framePos, this.frameNrm, sc
                );
            } else if ((tpRight || tpLeft) && this.currentReloading && hasTpCtx) {
                // Draw glowing crimson Inverted Pentagram ONCE behind the chest-crossed guns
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

        // Damp lingering shoot/recoil GeoBone offsets (notably Jackal root pitch=-15..-27 deg) to strict 0 during Inverted Cross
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

    /**
     * First-person camera-space matrix matching reference anime silhouette:
     * - Jackal (vertical, rear z=-1.10, scale 0.56): 77.4% barrel above cross, 22.6% grip below
     * - Casull (horizontal, front z=-0.98, scale 0.62): exact 50/50 split, ray-aligned Y
     * Post-multiplies T(-0.5, -0.51, -0.5) to cancel GeoItemRenderer's internal shift.
     */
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

    /**
     * Third-person body-space matrix locking each pistol grip strictly onto the posed fist.
     * Model coords: +X = entity left (viewer right from front), +Y = down, -Z = front.
     */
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
            // Canonical Casull (right hand): horizontal crossbar IN FRONT (z=0.540)
            sc.palmFv.set(-0.185f, -0.159f, 0.540f);
            sc.barrelFv.set(1.0f, 0.0f, 0.0f);
            sc.upFv.set(0.0f, 1.0f, 0.0f);
        } else if (isJackal && isLeftHand) {
            // Canonical Jackal (left hand): vertical pillar BEHIND Casull (z=0.415)
            sc.palmFv.set(-0.022f, -0.058f, 0.415f);
            sc.barrelFv.set(0.0f, 1.0f, 0.0f);
            sc.upFv.set(1.0f, 0.0f, 0.0f);
        } else if (!isJackal) {
            // Swapped Casull (left hand): mirrored X
            sc.palmFv.set(0.185f, -0.159f, 0.540f);
            sc.barrelFv.set(-1.0f, 0.0f, 0.0f);
            sc.upFv.set(0.0f, 1.0f, 0.0f);
        } else {
            // Swapped Jackal (right hand): mirrored X
            sc.palmFv.set(0.022f, -0.058f, 0.415f);
            sc.barrelFv.set(0.0f, 1.0f, 0.0f);
            sc.upFv.set(-1.0f, 0.0f, 0.0f);
        }

        // Convert front-view (x, y, z) -> model space (x, -y, -z)
        sc.palmM.set(sc.palmFv.x, -sc.palmFv.y, -sc.palmFv.z);
        sc.zAx.set(-sc.barrelFv.x, sc.barrelFv.y, sc.barrelFv.z).normalize(); // local -Z is barrel
        sc.yAx.set(sc.upFv.x, -sc.upFv.y, -sc.upFv.z).normalize();
        sc.xAx.set(sc.yAx).cross(sc.zAx).normalize();
        sc.yAx.set(sc.zAx).cross(sc.xAx).normalize();

        // JOML Matrix4f.set(16 floats) is column-major: col0=xAx, col1=yAx, col2=zAx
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

        // Guard shortest-arc slerp so quaternion never flips the long way around
        if (sc.q0.dot(sc.q1) < 0.0f) {
            sc.q1.set(-sc.q1.x, -sc.q1.y, -sc.q1.z, -sc.q1.w);
        }

        sc.t0.lerp(sc.t1, blend);
        sc.s0.lerp(sc.s1, blend);
        sc.q0.slerp(sc.q1, blend);

        if (isFirstPerson) {
            // Smooth curved arc lift & subtle wrist twist during entry/exit sweep
            float arc = MathHelper.sin(blend * MathHelper.PI);
            float side = isLeftHand ? -1.0f : 1.0f;
            sc.t0.x += arc * side * 0.022f;
            sc.t0.y += arc * (isJackal ? 0.036f : 0.024f);
            sc.t0.z -= arc * 0.032f;
            float twistDeg = (isJackal ? -9.5f : 8.0f) * side * arc;
            sc.q0.rotateZ((float) Math.toRadians(twistDeg));

            // Tactile damped lock-in settle impulse right as each gun snaps into the cross
            float imp = HellsingAnimationUtil.computeLockImpulse(progress, isJackal, isDual);
            if (Math.abs(imp) > 0.0005f) {
                sc.t0.y -= imp * (isJackal ? 0.015f : 0.011f);
                sc.t0.z -= imp * 0.018f;
                sc.q0.rotateX((float) Math.toRadians(imp * (isJackal ? -1.6f : 1.2f)));
            }

            // Very subtle ritual breathing drift while holding the cross (keeps straight 0 deg silhouette)
            float holdEnv = HellsingAnimationUtil.computeHoldEnvelope(progress);
            if (holdEnv > 0.001f) {
                float phase = progress * 19.0f + (isJackal ? 0.0f : 0.45f);
                sc.t0.y += MathHelper.sin(phase) * 0.0055f * holdEnv;
                sc.t0.z += MathHelper.cos(phase * 0.7f) * 0.0030f * holdEnv;
            }
        } else {
            // Subtle living sway & arc in third-person F5/MP while keeping grip tight on fist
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
        // Unit-length rotation normal matrix prevents shading darkening/washout from gun/player scale
        entry.getNormalMatrix().set(sc.q0);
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

        // Smoothly sweep arms down off the bottom screen corners during cross reload (no floating stump!)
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

        // Handle both canonical & swapped dual-wield AND single-wield Casull/Jackal accurately
        boolean swapped = this.currentIsJackal ? (tpCtx.arm == Arm.RIGHT) : (tpCtx.arm == Arm.LEFT);
        // Body space: exact GeoJSON barrel centerline intersection (Jackal x=+0.135, Casull y=-0.009)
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

        // Front-facing quad (normal -Z_model = facing front F5 camera, +Y_model is DOWN so V=1 at +h)
        vc.vertex(posMat, cx - h, cy + h, cz).color(255, 255, 255, alpha).texture(0.0f, 1.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, -1.0f).next();
        vc.vertex(posMat, cx + h, cy + h, cz).color(255, 255, 255, alpha).texture(1.0f, 1.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, -1.0f).next();
        vc.vertex(posMat, cx + h, cy - h, cz).color(255, 255, 255, alpha).texture(1.0f, 0.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, -1.0f).next();
        vc.vertex(posMat, cx - h, cy - h, cz).color(255, 255, 255, alpha).texture(0.0f, 0.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, -1.0f).next();

        // Back-facing quad (visible from F5 rear camera)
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
