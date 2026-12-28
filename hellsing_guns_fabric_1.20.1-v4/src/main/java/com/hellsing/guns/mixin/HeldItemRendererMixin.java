package com.hellsing.guns.mixin;

import com.hellsing.guns.HellsingGunsMod;
import com.hellsing.guns.item.HellsingGunItem;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders the glowing crimson Inverted 5-Pointed Star in first-person
 * BEHIND the crossed Jackal (z=-1.10) and Casull (z=-0.96) guns at z=-1.18.
 */
@Mixin(HeldItemRenderer.class)
public class HeldItemRendererMixin {
    @Unique
    private static final Identifier PENTAGRAM_TEX =
        new Identifier(HellsingGunsMod.MOD_ID, "textures/misc/hellsing_pentagram_red.png");

    @Inject(method = "renderFirstPersonItem", at = @At("TAIL"))
    private void hellsingGuns$renderInvertedPentagram(
        AbstractClientPlayerEntity player,
        float tickDelta,
        float pitch,
        Hand hand,
        float swingProgress,
        ItemStack item,
        float equipProgress,
        MatrixStack matrices,
        VertexConsumerProvider vertexConsumers,
        int light,
        CallbackInfo ci
    ) {
        if (hand != Hand.MAIN_HAND || !HellsingGunsMod.isHellsingGun(item)) {
            return;
        }
        float progress = HellsingGunItem.getReloadProgress(item);
        if (progress < 0.20f || progress > 0.88f) {
            return;
        }

        // Smooth scale & alpha envelope: bloom in (0.20..0.28), pulse (0.28..0.80), fade out (0.80..0.88)
        float alphaF;
        float scaleF;
        if (progress < 0.28f) {
            float t = (progress - 0.20f) / 0.08f;
            alphaF = MathHelper.clamp(t, 0.0f, 1.0f);
            scaleF = 0.22f + 0.54f * t;
        } else if (progress > 0.80f) {
            float t = 1.0f - (progress - 0.80f) / 0.08f;
            alphaF = MathHelper.clamp(t, 0.0f, 1.0f);
            scaleF = 0.76f * Math.max(0.08f, t);
        } else {
            alphaF = 0.96f;
            float pulse = MathHelper.sin((progress - 0.28f) * 32.0f) * 0.035f;
            scaleF = 0.76f + pulse;
        }

        int alpha = MathHelper.clamp((int) (alphaF * 255.0f), 0, 255);
        if (alpha <= 2) {
            return;
        }

        matrices.push();
        // Placed at z = -1.18 so both Jackal (z=-1.10) and Casull (z=-0.96) sit crisply IN FRONT
        matrices.translate(0.0f, -0.04f, -1.18f);
        float swayDeg = MathHelper.sin((progress - 0.20f) * 10.0f) * 2.5f;
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(swayDeg));
        matrices.scale(scaleF, scaleF, scaleF);

        MatrixStack.Entry entry = matrices.peek();
        Matrix4f posMat = entry.getPositionMatrix();
        Matrix3f nrmMat = entry.getNormalMatrix();

        VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityTranslucent(PENTAGRAM_TEX));
        int fullBright = LightmapTextureManager.MAX_LIGHT_COORDINATE;

        // V=0 at top, V=1 at bottom (keeps inverted pentagram vertex pointing straight DOWN)
        vc.vertex(posMat, -0.5f, -0.5f, 0.0f).color(255, 255, 255, alpha).texture(0.0f, 1.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, 1.0f).next();
        vc.vertex(posMat,  0.5f, -0.5f, 0.0f).color(255, 255, 255, alpha).texture(1.0f, 1.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, 1.0f).next();
        vc.vertex(posMat,  0.5f,  0.5f, 0.0f).color(255, 255, 255, alpha).texture(1.0f, 0.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, 1.0f).next();
        vc.vertex(posMat, -0.5f,  0.5f, 0.0f).color(255, 255, 255, alpha).texture(0.0f, 0.0f)
            .overlay(OverlayTexture.DEFAULT_UV).light(fullBright).normal(nrmMat, 0.0f, 0.0f, 1.0f).next();

        matrices.pop();
    }
}
