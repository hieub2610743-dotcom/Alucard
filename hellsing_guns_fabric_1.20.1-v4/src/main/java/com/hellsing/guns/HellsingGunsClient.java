package com.hellsing.guns;

import com.hellsing.guns.client.HellsingGunRenderer;
import com.hellsing.guns.item.HellsingGunItem;
import com.hellsing.guns.network.HellsingNetworking;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.entity.FlyingItemEntityRenderer;
import net.minecraft.client.render.item.BuiltinModelItemRenderer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import software.bernie.geckolib.animatable.client.RenderProvider;

public class HellsingGunsClient implements ClientModInitializer {
    private static KeyBinding reloadKey;
    private static int autoFireCooldown = 0;

    public static void triggerShot(ClientPlayerEntity player) {
        if (autoFireCooldown > 0) {
            return;
        }
        ItemStack main = player.getMainHandStack();
        if (!(main.getItem() instanceof HellsingGunItem mainGun)) {
            return;
        }
        if (HellsingGunItem.isReloading(main)) {
            return;
        }
        boolean dual = HellsingGunsMod.isDualWielding(player);
        if (dual && HellsingGunItem.isReloading(player.getOffHandStack())) {
            return;
        }

        ClientPlayNetworking.send(HellsingNetworking.C2S_SHOOT, PacketByteBufs.empty());
        autoFireCooldown = dual
            ? mainGun.getGunType().dualFireCooldown
            : mainGun.getGunType().singleFireCooldown;
    }

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(
            HellsingGunsMod.HELLSING_BULLET,
            ctx -> new FlyingItemEntityRenderer<>(ctx, 0.35f, true)
        );

        HellsingGunItem.clientRendererFactory = consumer -> consumer.accept(new RenderProvider() {
            private HellsingGunRenderer renderer;

            @Override
            public BuiltinModelItemRenderer getCustomRenderer() {
                if (this.renderer == null) {
                    this.renderer = new HellsingGunRenderer();
                }
                return this.renderer;
            }
        });

        reloadKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.hellsing_guns.reload",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_R,
            "category.hellsing_guns.controls"
        ));

        ClientPlayNetworking.registerGlobalReceiver(HellsingNetworking.S2C_RECOIL, (client, handler, buf, sender) -> {
            float pitchKick = buf.readFloat();
            float yawKick = buf.readFloat();
            client.execute(() -> {
                if (client.player != null) {
                    client.player.setPitch(client.player.getPitch() - pitchKick);
                    client.player.setYaw(client.player.getYaw() + yawKick);
                }
            });
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (autoFireCooldown > 0) {
                autoFireCooldown--;
            }
            if (client.player == null || client.currentScreen != null) {
                return;
            }

            boolean holdingGun = HellsingGunsMod.isHoldingGunInMainHand(client.player);

            // Hold Left-Click for continuous automatic firing (single or alternating dual-wield)
            if (holdingGun && client.options.attackKey.isPressed() && autoFireCooldown <= 0) {
                triggerShot(client.player);
            }

            // Press R for Inverted Cross reload
            while (reloadKey.wasPressed()) {
                if (holdingGun) {
                    ClientPlayNetworking.send(HellsingNetworking.C2S_RELOAD, PacketByteBufs.empty());
                }
            }
        });
    }
}
