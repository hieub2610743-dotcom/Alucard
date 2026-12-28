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
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoItemRenderer;

/**
 * GeckoLib 4 Item Renderer for .454 Casull and 13mm Jackal (v6).
 * - First-person: blends poseStack directly into exact camera-space Inverted Cross matrices
 *   (Jackal vertical behind at z=-1.10 with 77.4% upper barrel, Casull horizontal in front at
 *   z=-0.98 with exact 50/50 split & ray-aligned Y across FOV 70-90) and keeps the player's
 *   real arm & sleeve attached cleanly to each pistol grip.
 * - Third-person: uses the body-space matrix captured by HeldItemFeatureRendererMixin to lock
 *   each grip onto the posed fist (<=0.022 blocks error) and draws the two-sided glowing crimson
 *   Inverted Pentagram PNG flat between chest (-0.125) and Jackal rear (-0.363).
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

    // Third-person body-space context captured at HeldItemFeatureRenderer.renderItem HEAD
    private static final ThreadLocal<ThirdPersonCtx> TP_CTX = new ThreadLocal<>();

    private static final class ThirdPersonCtx {
        final Arm arm;
        final Matrix4f bodyPos;
        final Matrix3f bodyNrm;

        ThirdPersonCtx(Arm arm, Matrix4f bodyPos, Matrix3f bodyNrm) {
            this.arm = arm;
            this.bodyPos = new Matrix4f(bodyPos);
            this.bodyNrm = new Matrix3f(bodyNrm);
        }
    }

    public static void setThirdPersonContext(Arm arm, Matrix4f bodyPos, Matrix3f bodyNrm) {
        TP_CTX.set(new ThirdPersonCtx(arm, bodyPos, bodyNrm));
    }

    public static void clearThirdPersonContext() {
        TP_CTX.remove();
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
        this.currentReloadProgress = HellsingGunItem.getReloadProgress(stack);
        this.currentIsJackal = (stack.getItem() instanceof HellsingGunItem g) && g.getGunType().isJackal;
        this.capturedFrame = false;

        boolean fpRight = (transformType == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND);
        boolean fpLeft = (transformType == ModelTransformationMode.FIRST_PERSON_LEFT_HAND);
        boolean tpRight = (transformType == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND);
        boolean tpLeft = (transformType == ModelTransformationMode.THIRD_PERSON_LEFT_HAND);
        float crossBlend = HellsingGunItem.computeCrossBlend(this.currentReloadProgress);
        this.currentCrossBlend = crossBlend;
        ThirdPersonCtx tpCtx = TP_CTX.get();

        poseStack.push();
        try {
            if ((fpRight || fpLeft) && crossBlend > 0.001f) {
                Matrix4f target = buildFirstPersonCrossMatrix(this.currentIsJackal, fpLeft);
                blendPoseStackTo(poseStack, target, crossBlend);
            } else if ((tpRight || tpLeft) && crossBlend > 0.001f && tpCtx != null) {
                boolean isLeftHand = (tpCtx.arm == Arm.LEFT);
                Matrix4f target = buildThirdPersonCrossMatrix(tpCtx.bodyPos, this.currentIsJackal, isLeftHand);
                blendPoseStackTo(poseStack, target, crossBlend);
            }

            super.render(stack, transformType, poseStack, bufferSource, packedLight, packedOverlay);

            if ((fpRight || fpLeft) && this.capturedFrame) {
                renderRealPlayerArm(
                    bufferSource, packedLight, fpLeft, this.currentIsJackal,
                    crossBlend, this.framePos, this.frameNrm
                );
            } else if ((tpRight || tpLeft) && this.currentReloading && tpCtx != null) {
                // Draw glowing crimson Inverted Pentagram ONCE behind the chest-crossed guns
                boolean shouldDrawStar = this.currentIsJackal || !this.currentDualReload;
                if (shouldDrawStar && this.currentReloadProgress >= 0.20f && this.currentReloadProgress <= 0.88f) {
                    renderThirdPersonPentagram(bufferSource, tpCtx, this.currentReloadProgress);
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
    private static Matrix4f buildFirstPersonCrossMatrix(boolean isJackal, boolean isLeftHand) {
        Matrix4f m = new Matrix4f();
        if (isJackal) {
            float tx = isLeftHand ? -0.2023f : 0.2023f;
            m.translate(tx, -0.0875f, -1.1000f);
            m.rotateY((float) Math.toRadians(isLeftHand ? 90.0f : -90.0f));
            m.rotateX((float) Math.toRadians(90.0f));
            m.scale(0.56f);
        } else {
            float tx = isLeftHand ? -0.1837f : 0.1837f;
            m.translate(tx, -0.3437f, -0.9800f);
            m.rotateY((float) Math.toRadians(isLeftHand ? -90.0f : 90.0f));
            m.scale(0.62f);
        }
        m.translate(-0.5f, -0.51f, -0.5f);
        return m;
    }

    /**
     * Third-person body-space matrix locking each pistol grip strictly onto the posed fist.
     * Model coords: +X = entity left (viewer right from front), +Y = down, -Z = front.
     */
    private static Matrix4f buildThirdPersonCrossMatrix(Matrix4f bodyPos, boolean isJackal, boolean isLeftHand) {
        float gunScale = isJackal ? 0.58f : 0.62f;
        Vector3f gripLocal = new Vector3f(0.0f, 1.0f / 16.0f, (isJackal ? 3.6f : 3.5f) / 16.0f);

        Vector3f palmFv;
        Vector3f barrelFv;
        Vector3f upFv;

        if (!isJackal && !isLeftHand) {
            // Canonical Casull (right hand): horizontal crossbar IN FRONT (z=0.540)
            palmFv = new Vector3f(-0.185f, -0.159f, 0.540f);
            barrelFv = new Vector3f(1.0f, 0.0f, 0.0f);
            upFv = new Vector3f(0.0f, 1.0f, 0.0f);
        } else if (isJackal && isLeftHand) {
            // Canonical Jackal (left hand): vertical pillar BEHIND Casull (z=0.415)
            palmFv = new Vector3f(-0.022f, -0.058f, 0.415f);
            barrelFv = new Vector3f(0.0f, 1.0f, 0.0f);
            upFv = new Vector3f(1.0f, 0.0f, 0.0f);
        } else if (!isJackal) {
            // Swapped Casull (left hand): mirrored X
            palmFv = new Vector3f(0.185f, -0.159f, 0.540f);
            barrelFv = new Vector3f(-1.0f, 0.0f, 0.0f);
            upFv = new Vector3f(0.0f, 1.0f, 0.0f);
        } else {
            // Swapped Jackal (right hand): mirrored X
            palmFv = new Vector3f(0.022f, -0.058f, 0.415f);
            barrelFv = new Vector3f(0.0f, 1.0f, 0.0f);
            upFv = new Vector3f(-1.0f, 0.0f, 0.0f);
        }

        // Convert front-view (x, y, z) -> model space (x, -y, -z)
        Vector3f palmM = new Vector3f(palmFv.x, -palmFv.y, -palmFv.z);
        Vector3f zAx = new Vector3f(-barrelFv.x, barrelFv.y, barrelFv.z).normalize(); // local -Z is barrel
        Vector3f yAx = new Vector3f(upFv.x, -upFv.y, -upFv.z).normalize();
        Vector3f xAx = new Vector3f(yAx).cross(zAx).normalize();
        yAx.set(zAx).cross(xAx).normalize();

        // JOML Matrix4f.set(16 floats) is column-major: col0=xAx, col1=yAx, col2=zAx
        Matrix4f rotM = new Matrix4f().set(
            xAx.x, xAx.y, xAx.z, 0.0f,
            yAx.x, yAx.y, yAx.z, 0.0f,
            zAx.x, zAx.y, zAx.z, 0.0f,
            0.0f,  0.0f,  0.0f,  1.0f
        );

        Vector3f scaledGrip = new Vector3f(gripLocal).mul(gunScale);
        rotM.transformDirection(scaledGrip);
        Vector3f originM = new Vector3f(palmM).sub(scaledGrip);

        Matrix4f local = new Matrix4f()
            .translate(originM)
            .mul(rotM)
            .scale(gunScale)
            .translate(-0.5f, -0.51f, -0.5f);

        return new Matrix4f(bodyPos).mul(local);
    }

    private static void blendPoseStackTo(MatrixStack poseStack, Matrix4f targetMat, float blend) {
        MatrixStack.Entry entry = poseStack.peek();
        Matrix4f idleMat = entry.getPositionMatrix();

        if (blend >= 0.999f) {
            Quaternionf qExact = targetMat.getNormalizedRotation(new Quaternionf()).normalize();
            idleMat.set(targetMat);
            entry.getNormalMatrix().set(qExact);
            return;
        }

        Vector3f t0 = idleMat.getTranslation(new Vector3f());
        Vector3f t1 = targetMat.getTranslation(new Vector3f());
        Vector3f s0 = idleMat.getScale(new Vector3f());
        Vector3f s1 = targetMat.getScale(new Vector3f());
        Quaternionf q0 = idleMat.getNormalizedRotation(new Quaternionf()).normalize();
        Quaternionf q1 = targetMat.getNormalizedRotation(new Quaternionf()).normalize();

        t0.lerp(t1, blend);
        s0.lerp(s1, blend);
        q0.slerp(q1, blend);

        Matrix4f blended = new Matrix4f().translationRotateScale(t0, q0, s0);
        idleMat.set(blended);
        // Unit-length rotation normal matrix prevents shading darkening/washout from gun/player scale
        entry.getNormalMatrix().set(q0);
    }

    private static void renderRealPlayerArm(
        VertexConsumerProvider bufferSource,
        int packedLight,
        boolean isLeftModel,
        boolean isJackal,
        float crossBlend,
        Matrix4f bonePos,
        Matrix3f boneNrm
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

        float armRotX = MathHelper.lerp(crossBlend, ARM_ROT_X_IDLE, targetRotX);
        float armRotY = MathHelper.lerp(crossBlend, ARM_ROT_Y_IDLE, targetRotY);
        float armScaleL = MathHelper.lerp(crossBlend, ARM_SCALE_L_IDLE, targetScaleL);

        MatrixStack matrices = new MatrixStack();
        matrices.peek().getPositionMatrix().set(bonePos);
        matrices.peek().getNormalMatrix().set(boneNrm);

        matrices.translate(GRIP_PIV_X, GRIP_PIV_Y, GRIP_PIV_Z);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * armRotY));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(armRotX));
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
        float progress
    ) {
        float alphaF;
        float scaleF;
        if (progress < 0.28f) {
            float t = (progress - 0.20f) / 0.08f;
            alphaF = MathHelper.clamp(t, 0.0f, 1.0f);
            scaleF = 0.22f + 0.50f * t;
        } else if (progress > 0.80f) {
            float t = 1.0f - (progress - 0.80f) / 0.08f;
            alphaF = MathHelper.clamp(t, 0.0f, 1.0f);
            scaleF = 0.72f * Math.max(0.08f, t);
        } else {
            alphaF = 0.96f;
            scaleF = 0.72f + MathHelper.sin((progress - 0.28f) * 32.0f) * 0.03f;
        }
        int alpha = MathHelper.clamp((int) (alphaF * 255.0f), 0, 255);
        if (alpha <= 2) {
            return;
        }

        // Handle both canonical & swapped dual-wield AND single-wield Casull/Jackal accurately
        boolean swapped = this.currentIsJackal ? (tpCtx.arm == Arm.RIGHT) : (tpCtx.arm == Arm.LEFT);
        // Body space: centered behind Jackal rear (z_model=-0.363) and ahead of chest (z_model=-0.125)
        float cx = swapped ? -0.151f : 0.151f;
        float cy = -0.021f;
        float cz = -0.285f;
        float h = scaleF * 0.54f;

        Matrix4f posMat = tpCtx.bodyPos;
        Matrix3f nrmMat = tpCtx.bodyNrm;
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
