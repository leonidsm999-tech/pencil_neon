package com.doodleworld.entity;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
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
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.world.World;

import java.util.EnumSet;
import java.util.UUID;

public class DoodleFriendEntity extends PathAwareEntity {
    public static final int MODE_FOLLOW = 0;
    public static final int MODE_STAY = 1;
    public static final int MODE_WANDER = 2;

    public static final TrackedData<String> PIXELS_B64 =
            DataTracker.registerData(DoodleFriendEntity.class, TrackedDataHandlerRegistry.STRING);
    public static final TrackedData<String> OWNER_UUID =
            DataTracker.registerData(DoodleFriendEntity.class, TrackedDataHandlerRegistry.STRING);
    public static final TrackedData<Integer> COMMAND_MODE =
            DataTracker.registerData(DoodleFriendEntity.class, TrackedDataHandlerRegistry.INTEGER);
    public static final TrackedData<Boolean> IS_ANGRY =
            DataTracker.registerData(DoodleFriendEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    private int angerTicks = 0;

    public DoodleFriendEntity(EntityType<? extends PathAwareEntity> entityType, World world) {
        super(entityType, world);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(PIXELS_B64, "");
        builder.add(OWNER_UUID, "");
        builder.add(COMMAND_MODE, MODE_FOLLOW);
        builder.add(IS_ANGRY, false);
    }

    public String getPixelsBase64() {
        return this.dataTracker.get(PIXELS_B64);
    }

    public void setPixelsBase64(String b64) {
        this.dataTracker.set(PIXELS_B64, b64 != null ? b64 : "");
    }

    public int getCommandMode() {
        return this.dataTracker.get(COMMAND_MODE);
    }

    public void setCommandMode(int mode) {
        this.dataTracker.set(COMMAND_MODE, Math.floorMod(mode, 3));
    }

    public boolean isAngry() {
        return this.dataTracker.get(IS_ANGRY);
    }

    public void provoke(LivingEntity attacker) {
        if (attacker == null) return;
        this.angerTicks = 400; // Angry for 20 seconds unless calmed with Paper!
        this.dataTracker.set(IS_ANGRY, true);
        this.setTarget(attacker);
        if (getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.ANGRY_VILLAGER, getX(), getBodyY(0.9), getZ(), 6, 0.35, 0.3, 0.35, 0.02);
            sw.playSound(null, getBlockPos(), SoundEvents.ENTITY_WOLF_GROWL, SoundCategory.HOSTILE, 0.9f, 1.35f);
        }
    }

    public void calmDown() {
        this.angerTicks = 0;
        this.dataTracker.set(IS_ANGRY, false);
        this.setTarget(null);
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
        this.goalSelector.add(2, new MeleeAttackGoal(this, 1.25, false));
        this.goalSelector.add(3, new FollowOwnerGoal(this));
        this.goalSelector.add(5, new ConditionalWanderGoal(this));
        this.goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 10.0f));

        this.targetSelector.add(1, new RevengeGoal(this));
        this.targetSelector.add(2, new ActiveTargetGoal<>(this, DoodleMobEntity.class, 10, true, false,
                t -> !this.isAngry()));
        this.targetSelector.add(3, new ActiveTargetGoal<>(this, HostileEntity.class, 10, true, false,
                target -> !this.isAngry() && !(target instanceof DoodleDragonEntity)));
    }

    @Override
    public void tick() {
        super.tick();
        if (!getWorld().isClient) {
            if (this.angerTicks > 0) {
                this.angerTicks--;
                if (this.age % 12 == 0 && getWorld() instanceof ServerWorld sw) {
                    sw.spawnParticles(ParticleTypes.SMOKE, getX(), getBodyY(0.95), getZ(), 2, 0.2, 0.1, 0.2, 0.01);
                }
                if (this.angerTicks == 0 || (this.getTarget() != null && !this.getTarget().isAlive())) {
                    calmDown();
                }
            } else if (getCommandMode() == MODE_STAY && getTarget() == null) {
                this.getNavigation().stop();
            }
        }
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        boolean damaged = super.damage(source, amount);
        if (damaged && !getWorld().isClient && source.getAttacker() instanceof LivingEntity attacker) {
            // Hitting your drawn friend makes them angry at you!
            provoke(attacker);
            if (attacker instanceof PlayerEntity p) {
                p.sendMessage(Text.literal("Твой нарисованный друг обозлился! Успокой его бумагой (ПКМ).")
                        .formatted(Formatting.RED), true);
            }
        }
        return damaged;
    }

    @Override
    public ActionResult interactMob(PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);

        // Paper heals AND calms down an angry friend!
        if (stack.isOf(Items.PAPER) && (this.getHealth() < this.getMaxHealth() || this.isAngry())) {
            if (!getWorld().isClient) {
                this.heal(10.0f);
                boolean wasAngry = this.isAngry();
                calmDown();
                if (!player.getAbilities().creativeMode) stack.decrement(1);
                if (getWorld() instanceof ServerWorld sw) {
                    sw.spawnParticles(ParticleTypes.HEART, getX(), getBodyY(0.8), getZ(), 6, 0.3, 0.3, 0.3, 0.02);
                }
                this.playSound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.8f, 1.4f);
                if (wasAngry) {
                    player.sendMessage(Text.literal("Нарисованный друг простил тебя!").formatted(Formatting.GREEN), true);
                }
            }
            return ActionResult.SUCCESS;
        }

        // Shift + RMB cycles commands: Follow -> Stay -> Wander!
        if (player.isSneaking() && hand == Hand.MAIN_HAND) {
            if (!getWorld().isClient) {
                if (this.isAngry()) {
                    player.sendMessage(Text.literal("Друг зол и не слушается! Дай ему бумагу.").formatted(Formatting.RED), true);
                    return ActionResult.SUCCESS;
                }
                int next = (getCommandMode() + 1) % 3;
                setCommandMode(next);
                if (next == MODE_STAY) {
                    this.getNavigation().stop();
                }
                String label = switch (next) {
                    case MODE_STAY -> "Стоять";
                    case MODE_WANDER -> "Бродить";
                    default -> "Следовать";
                };
                player.sendMessage(Text.literal("[Друг] Команда: " + label).formatted(Formatting.AQUA), true);
                this.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.7f, 1.15f + next * 0.1f);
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
        nbt.putInt("CommandMode", getCommandMode());
        nbt.putInt("AngerTicks", this.angerTicks);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        setPixelsBase64(nbt.getString("DoodlePixels"));
        this.dataTracker.set(OWNER_UUID, nbt.getString("OwnerUuid"));
        setCommandMode(nbt.getInt("CommandMode"));
        this.angerTicks = nbt.getInt("AngerTicks");
        this.dataTracker.set(IS_ANGRY, this.angerTicks > 0);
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
            if (friend.isAngry() || friend.getCommandMode() != MODE_FOLLOW) return false;
            owner = friend.getOwner();
            return owner != null && !owner.isSpectator() && friend.squaredDistanceTo(owner) > 14.0;
        }

        @Override
        public boolean shouldContinue() {
            if (friend.isAngry() || friend.getCommandMode() != MODE_FOLLOW) return false;
            return owner != null && !owner.isSpectator() && friend.squaredDistanceTo(owner) > 5.0;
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
                    friend.getNavigation().startMovingTo(owner, 1.18);
                }
            }
        }
    }

    private static class ConditionalWanderGoal extends WanderAroundFarGoal {
        private final DoodleFriendEntity friend;

        ConditionalWanderGoal(DoodleFriendEntity friend) {
            super(friend, 0.85);
            this.friend = friend;
        }

        @Override
        public boolean canStart() {
            if (friend.getCommandMode() == MODE_STAY) return false;
            return super.canStart();
        }

        @Override
        public boolean shouldContinue() {
            if (friend.getCommandMode() == MODE_STAY) return false;
            return super.shouldContinue();
        }
    }
}
