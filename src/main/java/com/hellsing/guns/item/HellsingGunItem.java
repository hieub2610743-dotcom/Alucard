package com.hellsing.guns.item;

import com.hellsing.guns.HellsingGunsMod;
import com.hellsing.guns.entity.HellsingBulletEntity;
import com.hellsing.guns.network.HellsingNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Arm;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.SingletonGeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class HellsingGunItem extends Item implements GeoItem {
    public enum GunType {
        CASULL("hellsing_454_casull", 6, 12.0f, 0, 8, 5, 2.0f, 0.55f, false),
        JACKAL("hellsing_13mm_jackal", 6, 16.0f, 1, 10, 5, 3.0f, 0.80f, true);

        public final String id;
        public final int maxAmmo;
        public final float damage;
        public final int pierce;
        public final int singleFireCooldown;
        public final int dualFireCooldown;
        public final float recoilPitch;
        public final float recoilYaw;
        public final boolean isJackal;

        GunType(
            String id, int maxAmmo, float damage, int pierce,
            int singleFireCooldown, int dualFireCooldown,
            float recoilPitch, float recoilYaw, boolean isJackal
        ) {
            this.id = id;
            this.maxAmmo = maxAmmo;
            this.damage = damage;
            this.pierce = pierce;
            this.singleFireCooldown = singleFireCooldown;
            this.dualFireCooldown = dualFireCooldown;
            this.recoilPitch = recoilPitch;
            this.recoilYaw = recoilYaw;
            this.isJackal = isJackal;
        }
    }

    public static final int SINGLE_RELOAD_TICKS = 60; // 3.0s
    public static final int DUAL_RELOAD_TICKS = 80;   // 4.0s Inverted Cross Reload

    private static final String NBT_AMMO = "HellsingAmmo";
    private static final String NBT_COOLDOWN = "HellsingCooldown";
    private static final String NBT_RELOADING = "HellsingReloading";
    private static final String NBT_RELOAD_TICKS = "HellsingReloadTicks";
    private static final String NBT_RELOAD_TOTAL = "HellsingReloadTotal";
    private static final String NBT_RELOAD_DUAL = "HellsingReloadDual";
    private static final String NBT_NEXT_OFFHAND = "HellsingNextOffhand";
    private static final String NBT_SHELL_TICKS = "HellsingShellTicks";
    private static final String NBT_SHELL_JACKAL = "HellsingShellJackal";

    private static final String CONTROLLER_NAME = "hellsing_controller";
    private static final DustParticleEffect RED_RITUAL_DUST =
        new DustParticleEffect(new Vector3f(0.95f, 0.06f, 0.08f), 1.25f);

    // Assigned client-side in HellsingGunsClient
    public static Consumer<Consumer<Object>> clientRendererFactory = c -> {};

    private final GunType gunType;
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final Supplier<Object> renderProvider = GeoItem.makeRenderer(this);

    private final RawAnimation animShoot;
    private final RawAnimation animDualShoot;
    private final RawAnimation animReload;
    private final RawAnimation animReloadRight;
    private final RawAnimation animReloadLeft;
    private final RawAnimation animReset;

    public HellsingGunItem(Settings settings, GunType gunType) {
        super(settings);
        this.gunType = gunType;
        String p = "animation." + gunType.id + ".";
        this.animShoot = RawAnimation.begin().thenPlay(p + "shoot");
        this.animDualShoot = RawAnimation.begin().thenPlay(p + "dual_shoot");
        this.animReload = RawAnimation.begin().thenPlay(p + "reload");
        this.animReloadRight = RawAnimation.begin().thenPlay(p + "reload_right");
        this.animReloadLeft = RawAnimation.begin().thenPlay(p + "reload_left");
        this.animReset = RawAnimation.begin().thenPlay(p + "reset");
        SingletonGeoAnimatable.registerSyncedAnimatable(this);
    }

    public GunType getGunType() {
        return this.gunType;
    }

    public static boolean isRightVisualHand(PlayerEntity player, Hand hand) {
        return (hand == Hand.MAIN_HAND) == (player.getMainArm() == Arm.RIGHT);
    }

    // ==================== BLOCK VANILLA MINING / USE ====================

    @Override
    public boolean canMine(BlockState state, World world, BlockPos pos, PlayerEntity miner) {
        return false;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        return TypedActionResult.fail(user.getStackInHand(hand));
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        return ActionResult.FAIL;
    }

    @Override
    public ActionResult useOnEntity(ItemStack stack, PlayerEntity user, LivingEntity entity, Hand hand) {
        return ActionResult.FAIL;
    }

    @Override
    public boolean allowNbtUpdateAnimation(PlayerEntity player, Hand hand, ItemStack oldStack, ItemStack newStack) {
        return false;
    }

    // ==================== HOLD LEFT-CLICK SHOOT (SINGLE & DUAL ALTERNATING) ====================

    public static void handleShootInput(ServerWorld world, ServerPlayerEntity player) {
        ItemStack mainStack = player.getMainHandStack();
        if (!(mainStack.getItem() instanceof HellsingGunItem mainGun)) {
            return;
        }

        boolean dual = HellsingGunsMod.isDualWielding(player);
        ItemStack offStack = dual ? player.getOffHandStack() : ItemStack.EMPTY;
        HellsingGunItem offGun = dual ? (HellsingGunItem) offStack.getItem() : null;

        NbtCompound mainNbt = mainStack.getOrCreateNbt();
        NbtCompound offNbt = dual ? offStack.getOrCreateNbt() : null;

        if (mainNbt.getBoolean(NBT_RELOADING) || mainNbt.getInt(NBT_COOLDOWN) > 0) {
            return;
        }
        if (dual && (offNbt.getBoolean(NBT_RELOADING) || offNbt.getInt(NBT_COOLDOWN) > 0)) {
            return;
        }

        Hand firingHand = Hand.MAIN_HAND;
        ItemStack firingStack = mainStack;
        HellsingGunItem firingGun = mainGun;

        if (dual) {
            int mainAmmo = getAmmo(mainStack, mainGun.gunType);
            int offAmmo = getAmmo(offStack, offGun.gunType);
            if (mainAmmo <= 0 && offAmmo <= 0) {
                playEmptyClickSound(world, player);
                mainNbt.putInt(NBT_COOLDOWN, 8);
                offNbt.putInt(NBT_COOLDOWN, 8);
                player.sendMessage(Text.translatable("message.hellsing_guns.empty").formatted(Formatting.RED), true);
                return;
            }

            boolean preferOff = mainNbt.getBoolean(NBT_NEXT_OFFHAND);
            if (preferOff && offAmmo > 0) {
                firingHand = Hand.OFF_HAND;
                firingStack = offStack;
                firingGun = offGun;
                mainNbt.putBoolean(NBT_NEXT_OFFHAND, false);
            } else if (!preferOff && mainAmmo > 0) {
                firingHand = Hand.MAIN_HAND;
                firingStack = mainStack;
                firingGun = mainGun;
                mainNbt.putBoolean(NBT_NEXT_OFFHAND, true);
            } else if (mainAmmo > 0) {
                firingHand = Hand.MAIN_HAND;
                firingStack = mainStack;
                firingGun = mainGun;
                mainNbt.putBoolean(NBT_NEXT_OFFHAND, true);
            } else {
                firingHand = Hand.OFF_HAND;
                firingStack = offStack;
                firingGun = offGun;
                mainNbt.putBoolean(NBT_NEXT_OFFHAND, false);
            }
        } else {
            if (getAmmo(mainStack, mainGun.gunType) <= 0) {
                playEmptyClickSound(world, player);
                mainNbt.putInt(NBT_COOLDOWN, 8);
                player.sendMessage(Text.translatable("message.hellsing_guns.empty").formatted(Formatting.RED), true);
                return;
            }
        }

        // Consume 1 bullet
        GunType gt = firingGun.gunType;
        int newAmmo = getAmmo(firingStack, gt) - 1;
        setAmmo(firingStack, gt, newAmmo);

        int cd = dual ? gt.dualFireCooldown : gt.singleFireCooldown;
        mainNbt.putInt(NBT_COOLDOWN, cd);
        if (dual) {
            offNbt.putInt(NBT_COOLDOWN, cd);
        }

        // Trigger GeckoLib fire animation on firing gun
        long geoId = GeoItem.getOrAssignId(firingStack, world);
        firingGun.triggerAnim(player, geoId, CONTROLLER_NAME, dual ? "dual_shoot" : "shoot");

        // Spawn high-velocity straight bullet
        Vec3d look = player.getRotationVec(1.0f).normalize();
        Vec3d muzzle = getMuzzleWorldPos(player, firingHand);
        HellsingBulletEntity bullet = new HellsingBulletEntity(world, player, gt.damage, gt.pierce, gt.isJackal);
        bullet.setPosition(muzzle.x, muzzle.y, muzzle.z);
        bullet.setVelocity(look.multiply(4.6));
        world.spawnEntity(bullet);

        // Muzzle flash + gunshot sound
        world.spawnParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 4, 0.04, 0.04, 0.04, 0.02);
        world.spawnParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 6, 0.06, 0.06, 0.06, 0.03);
        playGunshotSound(world, player, gt.isJackal);
        NbtCompound firingNbt = firingStack.getOrCreateNbt();
        firingNbt.putInt(NBT_SHELL_TICKS, gt.isJackal ? 4 : 3);
        firingNbt.putBoolean(NBT_SHELL_JACKAL, gt.isJackal);

        float yawSign = isRightVisualHand(player, firingHand) ? 1.0f : -1.0f;
        HellsingNetworking.sendRecoil(player, gt.recoilPitch, yawSign * gt.recoilYaw);
        sendAmmoHud(player, mainStack, mainGun, offStack, offGun, dual, Formatting.GOLD);
    }

    // ==================== R-KEY INVERTED CROSS RELOAD (NO MAGAZINE SWAP!) ====================

    public static void handleReloadInput(ServerWorld world, ServerPlayerEntity player) {
        ItemStack mainStack = player.getMainHandStack();
        if (!(mainStack.getItem() instanceof HellsingGunItem mainGun)) {
            return;
        }

        boolean dual = HellsingGunsMod.isDualWielding(player);
        ItemStack offStack = dual ? player.getOffHandStack() : ItemStack.EMPTY;
        HellsingGunItem offGun = dual ? (HellsingGunItem) offStack.getItem() : null;

        NbtCompound mainNbt = mainStack.getOrCreateNbt();
        NbtCompound offNbt = dual ? offStack.getOrCreateNbt() : null;

        if (mainNbt.getBoolean(NBT_RELOADING) || (dual && offNbt.getBoolean(NBT_RELOADING))) {
            return;
        }

        boolean mainNeeds = getAmmo(mainStack, mainGun.gunType) < mainGun.gunType.maxAmmo;
        boolean offNeeds = dual && getAmmo(offStack, offGun.gunType) < offGun.gunType.maxAmmo;
        if (!mainNeeds && !offNeeds) {
            sendAmmoHud(player, mainStack, mainGun, offStack, offGun, dual, Formatting.GREEN);
            return;
        }

        int totalTicks = dual ? DUAL_RELOAD_TICKS : SINGLE_RELOAD_TICKS;

        mainNbt.putBoolean(NBT_RELOADING, true);
        mainNbt.putInt(NBT_RELOAD_TICKS, totalTicks);
        mainNbt.putInt(NBT_RELOAD_TOTAL, totalTicks);
        mainNbt.putBoolean(NBT_RELOAD_DUAL, dual);
        mainNbt.putInt(NBT_COOLDOWN, 0);

        long mainId = GeoItem.getOrAssignId(mainStack, world);
        if (dual) {
            offNbt.putBoolean(NBT_RELOADING, true);
            offNbt.putInt(NBT_RELOAD_TICKS, totalTicks);
            offNbt.putInt(NBT_RELOAD_TOTAL, totalTicks);
            offNbt.putBoolean(NBT_RELOAD_DUAL, true);
            offNbt.putInt(NBT_COOLDOWN, 0);

            String mainAnim = isRightVisualHand(player, Hand.MAIN_HAND) ? "reload_right" : "reload_left";
            String offAnim = isRightVisualHand(player, Hand.OFF_HAND) ? "reload_right" : "reload_left";
            mainGun.triggerAnim(player, mainId, CONTROLLER_NAME, mainAnim);
            long offId = GeoItem.getOrAssignId(offStack, world);
            offGun.triggerAnim(player, offId, CONTROLLER_NAME, offAnim);
        } else {
            mainGun.triggerAnim(player, mainId, CONTROLLER_NAME, "reload");
        }

        // Anime-style coat sweep & crisp gun spin/draw sound
        playReloadStartSound(world, player);
        player.sendMessage(Text.translatable("message.hellsing_guns.reloading").formatted(Formatting.DARK_RED), true);
    }

    // ==================== INVENTORY TICK: RELOAD TIMER & CRIMSON PENTAGRAM VFX ====================

    @Override
    public void inventoryTick(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        if (world.isClient || !(entity instanceof ServerPlayerEntity player)) {
            return;
        }
        NbtCompound nbt = stack.getNbt();
        if (nbt == null) {
            return;
        }

        int cd = nbt.getInt(NBT_COOLDOWN);
        if (cd > 0) {
            nbt.putInt(NBT_COOLDOWN, cd - 1);
        }

        int shellTicks = nbt.getInt(NBT_SHELL_TICKS);
        if (shellTicks > 0) {
            if (shellTicks == 1) {
                playShellCasingSound((ServerWorld) world, player, nbt.getBoolean(NBT_SHELL_JACKAL));
            }
            nbt.putInt(NBT_SHELL_TICKS, shellTicks - 1);
        }

        if (!nbt.getBoolean(NBT_RELOADING)) {
            return;
        }

        boolean isMain = (stack == player.getMainHandStack());
        boolean isOff = (stack == player.getOffHandStack());

        // Cancel reload if player swaps the gun away from their hands
        if (!isMain && !isOff) {
            clearReloadState(stack);
            return;
        }

        // Only the main-hand stack drives synchronized tick progression when dual-wielding
        boolean wasDual = nbt.getBoolean(NBT_RELOAD_DUAL);
        if (isOff && wasDual && HellsingGunsMod.isHoldingGunInMainHand(player)) {
            return;
        }

        int remaining = nbt.getInt(NBT_RELOAD_TICKS) - 1;
        int total = Math.max(1, nbt.getInt(NBT_RELOAD_TOTAL));
        int elapsed = total - remaining;
        nbt.putInt(NBT_RELOAD_TICKS, Math.max(0, remaining));

        if (wasDual && HellsingGunsMod.isDualWielding(player)) {
            player.getOffHandStack().getOrCreateNbt().putInt(NBT_RELOAD_TICKS, Math.max(0, remaining));
        }

        ServerWorld sw = (ServerWorld) world;

        // Gun rotation metallic slide tick at ~0.4s (tick 8)
        if (elapsed == 8) {
            sw.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BLOCK_CHAIN_STEP, SoundCategory.PLAYERS, 0.50f, 1.50f);
        }

        // Cross lock-in + Crimson Inverted Pentagram activation at ~0.85s (tick 17)
        if (elapsed == 17) {
            playReloadCrossLockSound(sw, player);
        }

        // Ominous dark ritual heartbeat pulse during pentagram hold
        if ((wasDual && (elapsed == 34 || elapsed == 52)) || (!wasDual && elapsed == 34)) {
            playReloadPulseSound(sw, player);
        }

        // Spawn crimson ritual ring particles in world space during pentagram phase (visible in 3rd-person / multiplayer)
        if (elapsed >= 17 && elapsed <= total - 15 && elapsed % 3 == 0) {
            spawnInvertedPentagramWorldParticles(sw, player);
        }

        // Complete reload!
        if (remaining <= 0) {
            setAmmo(stack, this.gunType, this.gunType.maxAmmo);
            clearReloadState(stack);

            ItemStack offStack = ItemStack.EMPTY;
            HellsingGunItem offGun = null;
            if (wasDual && HellsingGunsMod.isDualWielding(player)) {
                offStack = player.getOffHandStack();
                offGun = (HellsingGunItem) offStack.getItem();
                setAmmo(offStack, offGun.gunType, offGun.gunType.maxAmmo);
                clearReloadState(offStack);
            }

            playReloadFinishSound(sw, player);
            sendAmmoHud(player, stack, this, offStack, offGun, wasDual && offGun != null, Formatting.GREEN);
        }
    }

    private static void clearReloadState(ItemStack stack) {
        NbtCompound nbt = stack.getOrCreateNbt();
        nbt.putBoolean(NBT_RELOADING, false);
        nbt.putInt(NBT_RELOAD_TICKS, 0);
        nbt.putBoolean(NBT_RELOAD_DUAL, false);
    }

    private static void spawnInvertedPentagramWorldParticles(ServerWorld world, ServerPlayerEntity player) {
        Vec3d look = player.getRotationVec(1.0f).normalize();
        Vec3d right = look.crossProduct(new Vec3d(0.0, 1.0, 0.0));
        if (right.lengthSquared() < 1.0e-5) {
            right = Vec3d.fromPolar(0.0f, player.getYaw() + 90.0f);
        } else {
            right = right.normalize();
        }
        Vec3d up = right.crossProduct(look).normalize();
        Vec3d center = player.getEyePos().add(look.multiply(0.95)).add(up.multiply(-0.1));

        double radius = 0.36;
        for (int i = 0; i < 5; i++) {
            // 1 vertex pointing straight DOWN (-up) -> Inverted 5-pointed star
            double angle = Math.toRadians(-90.0 + i * 72.0);
            Vec3d pt = center
                .add(right.multiply(Math.cos(angle) * radius))
                .add(up.multiply(Math.sin(angle) * radius));
            world.spawnParticles(RED_RITUAL_DUST, pt.x, pt.y, pt.z, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    // ==================== ANIME-INSPIRED LAYERED SOUND EFFECTS ====================

    private static void playGunshotSound(ServerWorld world, ServerPlayerEntity player, boolean isJackal) {
        double x = player.getX(), y = player.getY(), z = player.getZ();
        if (isJackal) {
            // 13mm Jackal: massive hand-cannon boom + concussive roar + dark tail + heavy bolt slam
            world.playSound(null, x, y, z, SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 1.10f, 0.85f);
            world.playSound(null, x, y, z, SoundEvents.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, SoundCategory.PLAYERS, 0.90f, 0.70f);
            world.playSound(null, x, y, z, SoundEvents.ENTITY_WITHER_SHOOT, SoundCategory.PLAYERS, 0.50f, 0.62f);
            world.playSound(null, x, y, z, SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, SoundCategory.PLAYERS, 0.60f, 0.95f);
        } else {
            // .454 Casull: crisp whip-crack + punchy muzzle snap + sharp steel slide action
            world.playSound(null, x, y, z, SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST, SoundCategory.PLAYERS, 1.00f, 1.18f);
            world.playSound(null, x, y, z, SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 0.55f, 1.75f);
            world.playSound(null, x, y, z, SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, SoundCategory.PLAYERS, 0.45f, 1.85f);
        }
    }

    private static void playShellCasingSound(ServerWorld world, ServerPlayerEntity player, boolean isJackal) {
        double x = player.getX(), y = player.getY(), z = player.getZ();
        if (isJackal) {
            // Heavy 13mm shell casing ring
            world.playSound(null, x, y, z, SoundEvents.BLOCK_ANVIL_PLACE, SoundCategory.PLAYERS, 0.22f, 1.90f);
        } else {
            // Bright .454 brass casing clink
            world.playSound(null, x, y, z, SoundEvents.BLOCK_CHAIN_HIT, SoundCategory.PLAYERS, 0.32f, 1.95f);
        }
    }

    private static void playEmptyClickSound(ServerWorld world, ServerPlayerEntity player) {
        double x = player.getX(), y = player.getY(), z = player.getZ();
        world.playSound(null, x, y, z, SoundEvents.BLOCK_DISPENSER_FAIL, SoundCategory.PLAYERS, 0.75f, 1.65f);
        world.playSound(null, x, y, z, SoundEvents.BLOCK_IRON_TRAPDOOR_OPEN, SoundCategory.PLAYERS, 0.40f, 1.95f);
    }

    private static void playReloadStartSound(ServerWorld world, ServerPlayerEntity player) {
        double x = player.getX(), y = player.getY(), z = player.getZ();
        world.playSound(null, x, y, z, SoundEvents.ITEM_ARMOR_EQUIP_IRON, SoundCategory.PLAYERS, 0.75f, 1.35f);
        world.playSound(null, x, y, z, SoundEvents.ITEM_CROSSBOW_QUICK_CHARGE_1, SoundCategory.PLAYERS, 0.55f, 1.45f);
    }

    private static void playReloadCrossLockSound(ServerWorld world, ServerPlayerEntity player) {
        double x = player.getX(), y = player.getY(), z = player.getZ();
        // Sharp steel-on-steel Inverted Cross lock clang
        world.playSound(null, x, y, z, SoundEvents.BLOCK_ANVIL_LAND, SoundCategory.PLAYERS, 0.40f, 1.95f);
        world.playSound(null, x, y, z, SoundEvents.BLOCK_CHAIN_PLACE, SoundCategory.PLAYERS, 0.65f, 1.25f);
        // Crimson Pentagram ignition hum
        world.playSound(null, x, y, z, SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, SoundCategory.PLAYERS, 0.85f, 0.60f);
        world.playSound(null, x, y, z, SoundEvents.ENTITY_BLAZE_SHOOT, SoundCategory.PLAYERS, 0.45f, 0.55f);
    }

    private static void playReloadPulseSound(ServerWorld world, ServerPlayerEntity player) {
        double x = player.getX(), y = player.getY(), z = player.getZ();
        world.playSound(null, x, y, z, SoundEvents.ENTITY_WARDEN_HEARTBEAT, SoundCategory.PLAYERS, 0.60f, 0.85f);
        world.playSound(null, x, y, z, SoundEvents.BLOCK_RESPAWN_ANCHOR_AMBIENT, SoundCategory.PLAYERS, 0.30f, 0.55f);
    }

    private static void playReloadFinishSound(ServerWorld world, ServerPlayerEntity player) {
        double x = player.getX(), y = player.getY(), z = player.getZ();
        // Heavy twin slide rack & uncross lock-in
        world.playSound(null, x, y, z, SoundEvents.ITEM_CROSSBOW_LOADING_END, SoundCategory.PLAYERS, 1.00f, 1.10f);
        world.playSound(null, x, y, z, SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, SoundCategory.PLAYERS, 0.75f, 1.25f);
        // Subtle dark seal chime
        world.playSound(null, x, y, z, SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 0.35f, 1.75f);
        world.playSound(null, x, y, z, SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 0.45f, 0.55f);
    }

    // ==================== NBT GETTERS / HUD / TOOLTIP ====================

    public static int getAmmo(ItemStack stack, GunType gt) {
        NbtCompound nbt = stack.getNbt();
        if (nbt == null || !nbt.contains(NBT_AMMO)) {
            return gt.maxAmmo;
        }
        return nbt.getInt(NBT_AMMO);
    }

    public static void setAmmo(ItemStack stack, GunType gt, int ammo) {
        stack.getOrCreateNbt().putInt(NBT_AMMO, Math.max(0, Math.min(gt.maxAmmo, ammo)));
    }

    public static boolean isReloading(ItemStack stack) {
        NbtCompound nbt = stack.getNbt();
        return nbt != null && nbt.getBoolean(NBT_RELOADING);
    }

    /** Returns normalized reload progress [0..1], or -1 if not reloading. */
    public static float getReloadProgress(ItemStack stack) {
        NbtCompound nbt = stack.getNbt();
        if (nbt == null || !nbt.getBoolean(NBT_RELOADING)) {
            return -1.0f;
        }
        int total = Math.max(1, nbt.getInt(NBT_RELOAD_TOTAL));
        int remaining = Math.max(0, nbt.getInt(NBT_RELOAD_TICKS));
        return Math.min(1.0f, Math.max(0.0f, (float) (total - remaining) / (float) total));
    }

    private static void sendAmmoHud(
        ServerPlayerEntity player,
        ItemStack mainStack, HellsingGunItem mainGun,
        ItemStack offStack, @Nullable HellsingGunItem offGun,
        boolean dual, Formatting color
    ) {
        if (dual && offGun != null && !offStack.isEmpty()) {
            player.sendMessage(Text.translatable(
                "tooltip.hellsing_guns.dual_ammo",
                getAmmo(mainStack, mainGun.gunType), mainGun.gunType.maxAmmo,
                getAmmo(offStack, offGun.gunType), offGun.gunType.maxAmmo
            ).formatted(color), true);
        } else {
            player.sendMessage(Text.translatable(
                "tooltip.hellsing_guns.ammo",
                getAmmo(mainStack, mainGun.gunType), mainGun.gunType.maxAmmo
            ).formatted(color), true);
        }
    }

    private static Vec3d getMuzzleWorldPos(ServerPlayerEntity player, Hand hand) {
        Vec3d look = player.getRotationVec(1.0f).normalize();
        Vec3d right = look.crossProduct(new Vec3d(0.0, 1.0, 0.0));
        if (right.lengthSquared() < 1.0e-6) {
            right = Vec3d.fromPolar(0.0f, player.getYaw() + 90.0f);
        } else {
            right = right.normalize();
        }
        double side = isRightVisualHand(player, hand) ? 0.30 : -0.30;
        return player.getEyePos()
            .add(look.multiply(0.85))
            .add(right.multiply(side))
            .add(0.0, -0.14, 0.0);
    }

    @Override
    public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
        tooltip.add(Text.translatable("tooltip.hellsing_guns.ammo", getAmmo(stack, this.gunType), this.gunType.maxAmmo)
            .formatted(Formatting.GOLD));
        tooltip.add(Text.translatable(
            this.gunType.isJackal ? "tooltip.hellsing_guns.jackal_lore" : "tooltip.hellsing_guns.casull_lore"
        ).formatted(Formatting.DARK_RED));
        tooltip.add(Text.translatable("tooltip.hellsing_guns.controls").formatted(Formatting.GRAY));
    }

    // ==================== GECKOLIB 4 CONTROLLERS ====================

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, CONTROLLER_NAME, 0, state -> PlayState.STOP)
            .triggerableAnim("shoot", this.animShoot)
            .triggerableAnim("dual_shoot", this.animDualShoot)
            .triggerableAnim("reload", this.animReload)
            .triggerableAnim("reload_right", this.animReloadRight)
            .triggerableAnim("reload_left", this.animReloadLeft)
            .triggerableAnim("reset", this.animReset));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    public void createRenderer(Consumer<Object> consumer) {
        clientRendererFactory.accept(consumer);
    }

    @Override
    public Supplier<Object> getRenderProvider() {
        return this.renderProvider;
    }
}
