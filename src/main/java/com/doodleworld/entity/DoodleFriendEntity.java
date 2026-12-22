package com.doodleworld.entity;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;

import java.util.EnumSet;
import java.util.UUID;

public class DoodleFriendEntity extends PathAwareEntity {
    public static final TrackedData<String> PIXELS_B64 =
            DataTracker.registerData(DoodleFriendEntity.class, TrackedDataHandlerRegistry.STRING);
    public static final TrackedData<String> OWNER_UUID =
            DataTracker.registerData(DoodleFriendEntity.class, TrackedDataHandlerRegistry.STRING);

    public DoodleFriendEntity(EntityType<? extends PathAwareEntity> entityType, World world) {
        super(entityType, world);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(PIXELS_B64, "");
        builder.add(OWNER_UUID, "");
    }

    public String getPixelsBase64() {
        return this.dataTracker.get(PIXELS_B64);
    }

    public void setPixelsBase64(String b64) {
        this.dataTracker.set(PIXELS_B64, b64 != null ? b64 : "");
    }

    public void setOwner(PlayerEntity player) {
        this.dataTracker.set(OWNER_UUID, player != null ? player.getUuidAsString() : "");
    }

    public PlayerEntity getOwner() {
        String s = this.dataTracker.get(OWNER_UUID);
        if (s == null || s.isEmpty()) return null;
        try {
            return this.getWorld().getPlayerByUuid(UUID.fromString(s));
        } catch (Exception e) {
            return null;
        }
    }

    public static DefaultAttributeContainer.Builder createFriendAttributes() {
        return PathAwareEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 30.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.32)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 5.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 28.0);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(1, new SwimGoal(this));
        this.goalSelector.add(2, new MeleeAttackGoal(this, 1.2, false));
        this.goalSelector.add(3, new FollowOwnerGoal(this));
        this.goalSelector.add(5, new WanderAroundFarGoal(this, 0.85));
        this.goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 10.0f));

        this.targetSelector.add(1, new ActiveTargetGoal<>(this, DoodleMobEntity.class, true));
        this.targetSelector.add(2, new ActiveTargetGoal<>(this, HostileEntity.class, 10, true, false,
                target -> !(target instanceof DoodleDragonEntity)));
    }

    @Override
    public ActionResult interactMob(PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        if (stack.isOf(Items.PAPER) && this.getHealth() < this.getMaxHealth()) {
            if (!getWorld().isClient) {
                this.heal(8.0f);
                if (!player.getAbilities().creativeMode) stack.decrement(1);
                if (getWorld() instanceof ServerWorld sw) {
                    sw.spawnParticles(ParticleTypes.HEART, getX(), getBodyY(0.8), getZ(), 5, 0.3, 0.3, 0.3, 0.02);
                }
                this.playSound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.8f, 1.4f);
            }
            return ActionResult.SUCCESS;
        }
        return super.interactMob(player, hand);
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putString("DoodlePixels", getPixelsBase64());
        nbt.putString("OwnerUuid", this.dataTracker.get(OWNER_UUID));
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        setPixelsBase64(nbt.getString("DoodlePixels"));
        this.dataTracker.set(OWNER_UUID, nbt.getString("OwnerUuid"));
    }

    private static class FollowOwnerGoal extends Goal {
        private final DoodleFriendEntity friend;
        private PlayerEntity owner;
        private int recalcTicks = 0;

        FollowOwnerGoal(DoodleFriendEntity friend) {
            this.friend = friend;
            this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
        }

        @Override
        public boolean canStart() {
            owner = friend.getOwner();
            return owner != null && !owner.isSpectator() && friend.squaredDistanceTo(owner) > 16.0;
        }

        @Override
        public boolean shouldContinue() {
            return owner != null && !owner.isSpectator() && friend.squaredDistanceTo(owner) > 6.0;
        }

        @Override
        public void tick() {
            if (owner == null) return;
            friend.getLookControl().lookAt(owner, 10.0f, friend.getMaxLookPitchChange());
            if (--recalcTicks <= 0) {
                recalcTicks = 10;
                double distSq = friend.squaredDistanceTo(owner);
                if (distSq > 256.0) {
                    friend.refreshPositionAndAngles(owner.getX() + 1.5, owner.getY(), owner.getZ() + 1.5, owner.getYaw(), 0);
                } else {
                    friend.getNavigation().startMovingTo(owner, 1.15);
                }
            }
        }
    }
}
