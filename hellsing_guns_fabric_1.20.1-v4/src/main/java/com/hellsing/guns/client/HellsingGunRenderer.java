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
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoItemRenderer;

/**
 * GeckoLib 4 Item Renderer for .454 Casull and 13mm Jackal (v4).
 * - First-person: locks player's REAL Minecraft arm & outer sleeve onto the grip and smoothly
 *   extends/tilts the arm downward during Inverted Cross reload so zero shoulder stump appears.
 * - Third-person: overrides the first-person reload root transform with a mathematically exact
 *   chest-level Inverted Cross pose (canonical & swapped hands) and renders the crisp glowing
 *   crimson Inverted Pentagram PNG flat behind the crossed pistols for F5 & multiplayer.
 */
public class HellsingGunRenderer extends GeoItemRenderer<HellsingGunItem> {
    private static final Identifier PENTAGRAM_TEX =
        new Identifier(HellsingGunsMod.MOD_ID, "textures/misc/hellsing_pentagram_red.png");

    // Pistol grip anchor in Minecraft item space (matching grip_center [0, 0.9, 4.3])
    private static final float GRIP_PIV_X = 0.0f;
    private static final float GRIP_PIV_Y = 1.65f / 16.0f;
    private static final float GRIP_PIV_Z = 4.30f / 16.0f;

    private static final float ARM_ROT_Y_IDLE = 14.0f;
    private static final float ARM_ROT_X_IDLE = -72.0f;
    private static final float ARM_SCALE_W = 0.92f;
    private static final float ARM_SCALE_L_IDLE = 1.15f;

    private ModelTransformationMode currentMode = ModelTransformationMode.NONE;
    private boolean currentReloading = false;
    private boolean currentDualReload = false;
    private float currentReloadProgress = -1.0f;
    private boolean currentIsJackal = false;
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
        try {
            super.render(stack, transformType, poseStack, bufferSource, packedLight, packedOverlay);

            boolean fpRight = (transformType == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND);
            boolean fpLeft = (transformType == ModelTransformationMode.FIRST_PERSON_LEFT_HAND);
            boolean tpRight = (transformType == ModelTransformationMode.THIRD_PERSON_RIGHT_HAND);
            boolean tpLeft = (transformType == ModelTransformationMode.THIRD_PERSON_LEFT_HAND);

            if ((fpRight || fpLeft) && this.capturedFrame) {
                float crossBlend = computeCrossBlend(this.currentReloadProgress);
                renderRealPlayerArm(
                    bufferSource, packedLight, fpLeft, this.currentIsJackal,
                    crossBlend, this.framePos, this.frameNrm
                );
            } else if ((tpRight || tpLeft) && this.capturedFrame && this.currentReloading) {
                // Draw glowing crimson Inverted Pentagram ONCE behind the chest-crossed guns
                boolean shouldDrawStar = this.currentIsJackal || !this.currentDualReload;
                if (shouldDrawStar && this.currentReloadProgress >= 0.20f && this.currentReloadProgress <= 0.88f) {
                    renderThirdPersonPentagram(
                        bufferSource, this.currentIsJackal, this.currentReloadProgress,
                        this.framePos, this.frameNrm
                    );
                }
            }
        } finally {
            this.currentMode = ModelTransformationMode.NONE;
            this.currentReloading = false;
            this.currentDualReload = false;
            this.currentReloadProgress = -1.0f;
            this.currentIsJackal = false;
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

        // In 3rd person during reload, replace 1st-person screen-space root transform with chest cross pose
        boolean overrideRoot3P = !isReRender && isThirdPerson && this.currentReloading && "root".equals(bone.getName());
        float origPx = 0, origPy = 0, origPz = 0;
        float origRx = 0, origRy = 0, origRz = 0;

        if (overrideRoot3P) {
            origPx = bone.getPosX();
            origPy = bone.getPosY();
            origPz = bone.getPosZ();
            origRx = bone.getRotX();
            origRy = bone.getRotY();
            origRz = bone.getRotZ();

            boolean isLeftHand = (this.currentMode == ModelTransformationMode.THIRD_PERSON_LEFT_HAND);
            boolean isJackal = animatable.getGunType().isJackal;
            float blend = computeCrossBlend(this.currentReloadProgress);

            float tgtPx, tgtPy, tgtPz, tgtRx, tgtRy, tgtRz;
            if (!isJackal && !isLeftHand) {
                // Canonical Casull (right hand): horizontal crossbar across lower chest (z=0.72)
                tgtPx = -4.809f; tgtPy = 1.546f; tgtPz = -0.072f;
                tgtRx = 0.598f;  tgtRy = 1.075f; tgtRz = 0.540f;
            } else if (isJackal && isLeftHand) {
                // Canonical Jackal (left hand): vertical upright pillar behind Casull (z=0.66)
                tgtPx = -4.710f; tgtPy = 0.762f; tgtPz = -2.238f;
                tgtRx = 2.169f;  tgtRy = -1.075f; tgtRz = -0.540f;
            } else if (!isJackal) {
                // Swapped Casull (left hand): horizontal crossbar across lower chest
                tgtPx = 4.809f;  tgtPy = 1.546f; tgtPz = -0.072f;
                tgtRx = 0.598f;  tgtRy = -1.075f; tgtRz = -0.540f;
            } else {
                // Swapped Jackal (right hand): vertical upright pillar behind Casull
                tgtPx = -0.367f; tgtPy = 0.155f; tgtPz = -0.054f;
                tgtRx = -2.169f; tgtRy = -1.075f; tgtRz = -2.602f;
            }

            bone.setPosX(tgtPx * blend);
            bone.setPosY(tgtPy * blend);
            bone.setPosZ(tgtPz * blend);
            bone.setRotX(tgtRx * blend);
            bone.setRotY(tgtRy * blend);
            bone.setRotZ(tgtRz * blend);
        }

        if (!isReRender && !this.capturedFrame && (isFirstPerson || isThirdPerson) && "frame".equals(bone.getName())) {
            MatrixStack.Entry entry = poseStack.peek();
            this.framePos.set(entry.getPositionMatrix());
            this.frameNrm.set(entry.getNormalMatrix());
            this.capturedFrame = true;
        }

        try {
            super.renderRecursively(
                poseStack, animatable, bone, renderType, bufferSource, buffer,
                isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha
            );
        } finally {
            if (overrideRoot3P) {
                bone.setPosX(origPx);
                bone.setPosY(origPy);
                bone.setPosZ(origPz);
                bone.setRotX(origRx);
                bone.setRotY(origRy);
                bone.setRotZ(origRz);
            }
        }
    }

    private static float computeCrossBlend(float progress) {
        if (progress < 0.0f) {
            return 0.0f;
        }
        float t;
        if (progress < 0.20f) {
            t = progress / 0.20f;
        } else if (progress > 0.82f) {
            t = (1.0f - progress) / 0.18f;
        } else {
            return 1.0f;
        }
        t = MathHelper.clamp(t, 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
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
        float targetRotX = isJackal ? -58.0f : -42.0f;
        float targetRotY = isJackal ? 10.0f : -24.0f;
        float targetScaleL = isJackal ? 1.55f : 1.85f;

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

    private static void renderThirdPersonPentagram(
        VertexConsumerProvider bufferSource,
        boolean isJackal,
        float progress,
        Matrix4f bonePos,
        Matrix3f boneNrm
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

        MatrixStack matrices = new MatrixStack();
        matrices.peek().getPositionMatrix().set(bonePos);
        matrices.peek().getNormalMatrix().set(boneNrm);

        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f nrmMat = entry.getNormalMatrix();
        VertexConsumer vc = bufferSource.getBuffer(RenderLayer.getEntityTranslucent(PENTAGRAM_TEX));
        int fullBright = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        // Place quad slightly behind the crossed gun barrels facing flat outward
        if (isJackal) {
            // Jackal vertical: +Y = viewer right, -Z = viewer up, +X = toward player chest (behind)
            float cx = 0.10f;
            float cy = 5.78f / 16.0f;
            float cz = -6.0f / 16.0f;
            float h = scaleF;
            vc.vertex(posMat, cx, cy - h, cz + h).color(255, 255, 255, alpha).texture(0.0f, 1.0f)
                .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, -1.0f, 0.0f, 0.0f).next();
            vc.vertex(posMat, cx, cy + h, cz + h).color(255, 255, 255, alpha).texture(1.0f, 1.0f)
                .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, -1.0f, 0.0f, 0.0f).next();
            vc.vertex(posMat, cx, cy + h, cz - h).color(255, 255, 255, alpha).texture(1.0f, 0.0f)
                .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, -1.0f, 0.0f, 0.0f).next();
            vc.vertex(posMat, cx, cy - h, cz - h).color(255, 255, 255, alpha).texture(0.0f, 0.0f)
                .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, -1.0f, 0.0f, 0.0f).next();
        } else {
            // Single-wield Casull horizontal: -Z = viewer right, +Y = viewer up, -X = toward player chest (behind)
            float cx = -0.10f;
            float cy = 5.65f / 16.0f;
            float cz = -4.8f / 16.0f;
            float h = scaleF * 0.90f;
            vc.vertex(posMat, cx, cy - h, cz + h).color(255, 255, 255, alpha).texture(0.0f, 1.0f)
                .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 1.0f, 0.0f, 0.0f).next();
            vc.vertex(posMat, cx, cy - h, cz - h).color(255, 255, 255, alpha).texture(1.0f, 1.0f)
                .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 1.0f, 0.0f, 0.0f).next();
            vc.vertex(posMat, cx, cy + h, cz - h).color(255, 255, 255, alpha).texture(1.0f, 0.0f)
                .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 1.0f, 0.0f, 0.0f).next();
            vc.vertex(posMat, cx, cy + h, cz + h).color(255, 255, 255, alpha).texture(0.0f, 0.0f)
                .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 1.0f, 0.0f, 0.0f).next();
        }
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
