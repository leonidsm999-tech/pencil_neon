package com.doodleworld.entity;

import com.doodleworld.registry.ModBlocks;
import com.doodleworld.registry.ModEntities;
import com.doodleworld.registry.ModItems;
import com.doodleworld.world.SafeSpawnHelper;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.UUID;

public class DoodlePlaneEntity extends HostileEntity {
    private Vec3d flightDir = new Vec3d(0, -0.1, 1);
    private int lifeTicks = 0;
    private boolean playerOwned = false;
    private UUID ownerUuid = null;

    public DoodlePlaneEntity(EntityType<? extends HostileEntity> entityType, World world) {
        super(entityType, world);
        this.setNoGravity(true);
    }

    public void setPlayerOwned(boolean owned, UUID owner) {
        this.playerOwned = owned;
        this.ownerUuid = owner;
    }

    public void launchToward(Vec3d targetPos) {
        Vec3d diff = targetPos.subtract(this.getPos());
        if (diff.lengthSquared() < 0.01) diff = new Vec3d(1, -0.1, 0);
        launchInDirection(diff.normalize());
    }

    public void launchInDirection(Vec3d dir) {
        this.flightDir = dir.normalize();
        this.setVelocity(flightDir.multiply(playerOwned ? 0.85 : 0.62));
    }

    public static DefaultAttributeContainer.Builder createPlaneAttributes() {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 12.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.5)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 6.0);
    }

    @Override
    public void tick() {
        super.tick();
        if (getWorld().isClient) return;

        lifeTicks++;
        if (lifeTicks > 200) {
            this.discard();
            return;
        }

        double speed = playerOwned ? 0.85 : 0.62;
        if (!playerOwned) {
            PlayerEntity target = getWorld().getClosestPlayer(this, 48.0);
            if (target != null && lifeTicks < 45) {
                Vec3d desired = target.getPos().add(0, 1.0, 0).subtract(this.getPos()).normalize();
                this.flightDir = this.flightDir.lerp(desired, 0.08).normalize();
            }
        } else {
            // Player-launched paper airplane glides gently with subtle gravity!
            this.flightDir = this.flightDir.add(0, -0.008, 0).normalize();
        }

        this.setVelocity(this.flightDir.multiply(speed));
        this.velocityModified = true;

        float yaw = (float) (Math.atan2(-flightDir.x, flightDir.z) * (180.0 / Math.PI));
        float pitch = (float) (-Math.asin(Math.max(-1.0, Math.min(1.0, flightDir.y))) * (180.0 / Math.PI));
        this.setYaw(yaw);
        this.setPitch(pitch);

        if (playerOwned) {
            // Friendly plane: hit hostile mobs & enemy planes, ignore owner!
            Box hitBox = this.getBoundingBox().expand(1.1);
            for (LivingEntity e : getWorld().getEntitiesByClass(LivingEntity.class, hitBox,
                    ent -> ent != this && ent.isAlive() && (ownerUuid == null || !ent.getUuid().equals(ownerUuid)))) {
                if (e instanceof DoodleFriendEntity) continue;
                friendlyExplode(e);
                return;
            }
            if (this.horizontalCollision || this.verticalCollision) {
                friendlyExplode(null);
            }
            return;
        }

        // Hostile event plane: blocked by Thin Paper Shield Wall!
        BlockPos ahead = BlockPos.ofFloored(this.getPos().add(flightDir.multiply(1.4)));
        if (getWorld().getBlockState(ahead).isOf(ModBlocks.DOODLE_THIN_WALL)) {
            if (getWorld() instanceof ServerWorld sw) {
                sw.spawnParticles(ParticleTypes.CLOUD, getX(), getY(), getZ(), 20, 0.6, 0.6, 0.6, 0.06);
                sw.playSound(null, ahead, SoundEvents.BLOCK_WOOL_BREAK, SoundCategory.HOSTILE, 1.2f, 1.5f);
            }
            this.dropStack(new ItemStack(ModItems.PAPER_AIRPLANE, 1));
            this.discard();
            return;
        }

        PlayerEntity target = getWorld().getClosestPlayer(this, 48.0);
        boolean hitPlayer = target != null && this.squaredDistanceTo(target) < 4.5;
        if (hitPlayer || this.horizontalCollision || this.verticalCollision) {
            crashAndBurst(hitPlayer ? target : null);
        }
    }

    private void friendlyExplode(LivingEntity directHit) {
        if (getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, getBlockPos(), SoundEvents.BLOCK_WOOL_BREAK, SoundCategory.PLAYERS, 1.2f, 1.3f);
            sw.spawnParticles(ParticleTypes.CLOUD, getX(), getY(), getZ(), 24, 0.9, 0.6, 0.9, 0.08);
            Box area = this.getBoundingBox().expand(2.4);
            for (LivingEntity e : sw.getEntitiesByClass(LivingEntity.class, area,
                    ent -> ent != this && ent.isAlive() && !(ent instanceof DoodleFriendEntity)
                            && (ownerUuid == null || !ent.getUuid().equals(ownerUuid)))) {
                if (e instanceof DoodleMobEntity mob) {
                    mob.applyEraseTick(null, 10.0f, true);
                } else {
                    e.damage(sw.getDamageSources().magic(), 10.0f);
                }
                e.takeKnockback(1.0, -flightDir.x, -flightDir.z);
            }
        }
        this.discard();
    }

    private void crashAndBurst(PlayerEntity hitPlayer) {
        if (getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, getBlockPos(), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.HOSTILE, 0.9f, 1.4f);
            sw.spawnParticles(ParticleTypes.CLOUD, getX(), getY(), getZ(), 32, 1.2, 0.8, 1.2, 0.08);
            if (hitPlayer != null) {
                hitPlayer.damage(sw.getDamageSources().mobAttack(this), 6.5f);
            }
            BlockPos c = getBlockPos();
            for (BlockPos p : BlockPos.iterateOutwards(c, 1, 1, 1)) {
                if (ModBlocks.isDoodleBlock(sw.getBlockState(p).getBlock())) {
                    sw.removeBlock(p, false);
                }
            }
            // Safely spawn 1-2 doodle mobs on the surface (never inside blocks!)
            for (int i = 0; i < 2; i++) {
                Vec3d safe = SafeSpawnHelper.findSafeSpawnPos(sw, getX() + random.nextDouble() * 3 - 1.5,
                        getZ() + random.nextDouble() * 3 - 1.5, getBlockY());
                DoodleMobEntity mob = new DoodleMobEntity(ModEntities.DOODLE_MOB, sw);
                mob.setVariant(1 + random.nextInt(2));
                mob.refreshPositionAndAngles(safe.x, safe.y, safe.z, 0, 0);
                sw.spawnEntity(mob);
            }
        }
        this.discard();
    }

    public void applyEraseTick(PlayerEntity player, float amount) {
        if (getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.CLOUD, getX(), getY(), getZ(), 10, 0.5, 0.5, 0.5, 0.04);
        }
        super.damage(getDamageSources().magic(), amount);
    }

    @Override
    protected void dropLoot(DamageSource damageSource, boolean causedByPlayer) {
        super.dropLoot(damageSource, causedByPlayer);
        if (causedByPlayer && !playerOwned) {
            this.dropStack(new ItemStack(ModItems.PAPER_AIRPLANE, 1));
        }
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putBoolean("PlayerOwned", playerOwned);
        if (ownerUuid != null) nbt.putUuid("OwnerUuid", ownerUuid);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        playerOwned = nbt.getBoolean("PlayerOwned");
        if (nbt.containsUuid("OwnerUuid")) ownerUuid = nbt.getUuid("OwnerUuid");
    }
}
