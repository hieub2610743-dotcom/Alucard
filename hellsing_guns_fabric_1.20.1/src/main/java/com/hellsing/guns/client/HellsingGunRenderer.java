package com.hellsing.guns.client;

import com.hellsing.guns.item.HellsingGunItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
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
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoItemRenderer;

/**
 * GeckoLib 4 Item Renderer for .454 Casull and 13mm Jackal.
 * - Zero fake arm cubes in the gun .geo.json!
 * - In first-person view, captures the animated `frame` bone transform and renders
 *   the player's REAL Minecraft arm & outer sleeve (both Classic 4px Steve & Slim 3px Alex)
 *   locked directly onto the pistol grip through all recoil and Inverted Cross reload motions.
 */
public class HellsingGunRenderer extends GeoItemRenderer<HellsingGunItem> {
    // Pistol grip anchor in Minecraft item space (matching grip_center [0, 0.9, 4.3])
    private static final float GRIP_PIV_X = 0.0f;
    private static final float GRIP_PIV_Y = 1.65f / 16.0f;
    private static final float GRIP_PIV_Z = 4.30f / 16.0f;

    private static final float ARM_ROT_Y = 14.0f;
    private static final float ARM_ROT_X = -72.0f;
    private static final float ARM_SCALE_W = 0.92f;
    private static final float ARM_SCALE_L = 1.15f;

    private ModelTransformationMode currentMode = ModelTransformationMode.NONE;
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
        this.capturedFrame = false;
        try {
            super.render(stack, transformType, poseStack, bufferSource, packedLight, packedOverlay);
            boolean fpRight = (transformType == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND);
            boolean fpLeft = (transformType == ModelTransformationMode.FIRST_PERSON_LEFT_HAND);
            if ((fpRight || fpLeft) && this.capturedFrame) {
                renderRealPlayerArm(bufferSource, packedLight, fpLeft, this.framePos, this.frameNrm);
            }
        } finally {
            this.currentMode = ModelTransformationMode.NONE;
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
        if (!isReRender && !this.capturedFrame && "frame".equals(bone.getName())) {
            boolean isFirstPerson = this.currentMode == ModelTransformationMode.FIRST_PERSON_RIGHT_HAND
                || this.currentMode == ModelTransformationMode.FIRST_PERSON_LEFT_HAND;
            if (isFirstPerson) {
                MatrixStack.Entry entry = poseStack.peek();
                this.framePos.set(entry.getPositionMatrix());
                this.frameNrm.set(entry.getNormalMatrix());
                this.capturedFrame = true;
            }
        }

        super.renderRecursively(
            poseStack, animatable, bone, renderType, bufferSource, buffer,
            isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha
        );
    }

    private static void renderRealPlayerArm(
        VertexConsumerProvider bufferSource,
        int packedLight,
        boolean isLeftModel,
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

        MatrixStack matrices = new MatrixStack();
        matrices.peek().getPositionMatrix().set(bonePos);
        matrices.peek().getNormalMatrix().set(boneNrm);

        matrices.translate(GRIP_PIV_X, GRIP_PIV_Y, GRIP_PIV_Z);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * ARM_ROT_Y));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(ARM_ROT_X));
        matrices.scale(ARM_SCALE_W, ARM_SCALE_L, ARM_SCALE_W);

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
