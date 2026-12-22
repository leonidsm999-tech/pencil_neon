package com.doodleworld.entity;

import com.doodleworld.item.EraserItem;
import com.doodleworld.registry.ModBlocks;
import com.doodleworld.registry.ModEntities;
import com.doodleworld.registry.ModItems;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public class DoodleMobEntity extends HostileEntity {
    public static final TrackedData<Integer> VARIANT = DataTracker.registerData(DoodleMobEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private int eraseCooldown = 40;
    private int summonCooldown = 220;

    public DoodleMobEntity(EntityType<? extends HostileEntity> entityType, World world) {
        super(entityType, world);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(VARIANT, 0); // 0=Double, 1=Creeper, 2=Zombie
    }

    public int getVariant() {
        return this.dataTracker.get(VARIANT);
    }

    public void setVariant(int v) {
        this.dataTracker.set(VARIANT, v % 3);
    }

    public static DefaultAttributeContainer.Builder createDoodleAttributes() {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 24.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.30)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 4.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 32.0);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(1, new SwimGoal(this));
        this.goalSelector.add(2, new MeleeAttackGoal(this, 1.15, false));
        this.goalSelector.add(5, new WanderAroundFarGoal(this, 0.8));
        this.goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 12.0f));
        this.targetSelector.add(1, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.getWorld().isClient) {
            if (this.isTouchingWaterOrRain() && this.age % 10 == 0) {
                this.damage(this.getDamageSources().drown(), 3.0f);
                if (this.getWorld() instanceof ServerWorld sw) {
                    sw.spawnParticles(ParticleTypes.CLOUD, getX(), getBodyY(0.5), getZ(), 4, 0.2, 0.3, 0.2, 0.01);
                }
            }
            if (--eraseCooldown <= 0) {
                eraseCooldown = 50;
                eraseNearbyDoodleBlock();
            }
            if (getVariant() == 0 && getTarget() != null && --summonCooldown <= 0) {
                summonCooldown = 300;
                DoodleMobEntity minion = new DoodleMobEntity(ModEntities.DOODLE_MOB, getWorld());
                minion.setVariant(1 + random.nextInt(2));
                minion.refreshPositionAndAngles(getX() + random.nextDouble() * 2 - 1, getY(), getZ() + random.nextDouble() * 2 - 1, getYaw(), 0);
                getWorld().spawnEntity(minion);
            }
        }
    }

    private void eraseNearbyDoodleBlock() {
        BlockPos center = this.getBlockPos();
        for (BlockPos pos : BlockPos.iterateOutwards(center, 2, 1, 2)) {
            if (ModBlocks.isDoodleBlock(getWorld().getBlockState(pos).getBlock())) {
                getWorld().removeBlock(pos, false);
                if (getWorld() instanceof ServerWorld sw) {
                    sw.spawnParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.2, 0.2, 0.2, 0.02);
                }
                break;
            }
        }
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (source.getAttacker() instanceof PlayerEntity player) {
            ItemStack weapon = player.getMainHandStack();
            if (!(weapon.getItem() instanceof EraserItem)) {
                amount *= 0.15f; // Heavily resistant to normal weapons
            }
        }
        return super.damage(source, amount);
    }

    @Override
    protected void dropLoot(DamageSource damageSource, boolean causedByPlayer) {
        super.dropLoot(damageSource, causedByPlayer);
        if (causedByPlayer) {
            this.dropStack(new ItemStack(ModItems.LIVING_LEAD, getVariant() == 0 ? 2 : 1));
        }
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("DoodleVariant", getVariant());
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        setVariant(nbt.getInt("DoodleVariant"));
    }
}
