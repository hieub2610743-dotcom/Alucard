package com.hellsing.guns.network;

import com.hellsing.guns.HellsingGunsMod;
import com.hellsing.guns.item.HellsingGunItem;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

public final class HellsingNetworking {
    public static final Identifier C2S_SHOOT = new Identifier(HellsingGunsMod.MOD_ID, "shoot");
    public static final Identifier C2S_RELOAD = new Identifier(HellsingGunsMod.MOD_ID, "reload");
    public static final Identifier S2C_RECOIL = new Identifier(HellsingGunsMod.MOD_ID, "recoil");

    private HellsingNetworking() {
    }

    public static void registerC2SPackets() {
        ServerPlayNetworking.registerGlobalReceiver(C2S_SHOOT, (server, player, handler, buf, sender) ->
            server.execute(() -> HellsingGunItem.handleShootInput(player.getServerWorld(), player))
        );

        ServerPlayNetworking.registerGlobalReceiver(C2S_RELOAD, (server, player, handler, buf, sender) ->
            server.execute(() -> HellsingGunItem.handleReloadInput(player.getServerWorld(), player))
        );
    }

    public static void sendRecoil(ServerPlayerEntity player, float pitchKick, float yawKick) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeFloat(pitchKick);
        buf.writeFloat(yawKick);
        ServerPlayNetworking.send(player, S2C_RECOIL, buf);
    }
}
