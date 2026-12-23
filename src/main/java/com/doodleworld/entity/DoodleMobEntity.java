package com.doodleworld.entity;

import com.doodleworld.item.MagicPencilItem;
import com.doodleworld.network.InkSplatPayload;
import com.doodleworld.registry.ModBlocks;
import com.doodleworld.registry.ModComponents;
import com.doodleworld.registry.ModEntities;
import com.doodleworld.registry.ModItems;
import com.doodleworld.world.SafeSpawnHelper;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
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
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

public class DoodleMobEntity extends HostileEntity {
    public static final TrackedData<Integer> VARIANT = DataTracker.registerData(DoodleMobEntity.class, TrackedDataHandlerRegistry.INTEGER);
    public static final TrackedData<Integer> ERASED_TOP = DataTracker.registerData(DoodleMobEntity.class, TrackedDataHandlerRegistry.INTEGER);
    public static final TrackedData<Integer> ERASED_BOTTOM = DataTracker.registerData(DoodleMobEntity.class, TrackedDataHandlerRegistry.INTEGER);

    private int eraseCooldown = 40;
    private int summonCooldown = 220;
    private int creeperFuse = 0;

    public DoodleMobEntity(EntityType<? extends HostileEntity> entityType, World world) {
        super(entityType, world);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(VARIANT, 0);       // 0=Double, 1=Creeper, 2=Zombie
        builder.add(ERASED_TOP, 0);    // 0..100
        builder.add(ERASED_BOTTOM, 0); // 0..100
    }

    public int getVariant() {
        return this.dataTracker.get(VARIANT);
    }

    public void setVariant(int v) {
        int clamped = Math.floorMod(v, 4);
        this.dataTracker.set(VARIANT, clamped);
        if (clamped == 3) {
            var hp = this.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
            if (hp != null) hp.setBaseValue(80.0);
            this.setHealth(80.0f);
            var atk = this.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
            if (atk != null) atk.setBaseValue(7.0);
        }
    }

    public float getErasedTopFraction() {
        return Math.max(0.0f, Math.min(1.0f, this.dataTracker.get(ERASED_TOP) / 100.0f));
    }

    public float getErasedBottomFraction() {
        return Math.max(0.0f, Math.min(1.0f, this.dataTracker.get(ERASED_BOTTOM) / 100.0f));
    }

    public float getErasedFraction() {
        return Math.max(0.0f, Math.min(1.0f, 1.0f - (this.getHealth() / Math.max(1.0f, this.getMaxHealth()))));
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
            float bottomErased = getErasedBottomFraction();
            float topErased = getErasedTopFraction();

            // Half-erased cartoon debuff 1: erased legs -> crawls 3x slower!
            if (bottomErased >= 0.35f) {
                var v = this.getVelocity();
                this.setVelocity(v.x * 0.35, v.y, v.z * 0.35);
            }

            // Half-erased cartoon debuff 2: erased head -> loses orientation and spins in circles!
            if (topErased >= 0.35f) {
                this.setTarget(null);
                float spinAngle = (this.age * 0.32f) % (float) (Math.PI * 2);
                this.setYaw((this.getYaw() + 18.0f) % 360.0f);
                this.setVelocity(Math.cos(spinAngle) * 0.14, this.getVelocity().y, Math.sin(spinAngle) * 0.14);
            }

            // Rain & water melts doodle mobs with ink drops
            if (this.isTouchingWaterOrRain() && this.age % 10 == 0) {
                this.damage(this.getDamageSources().drown(), 3.0f);
                if (this.getWorld() instanceof ServerWorld sw) {
                    sw.spawnParticles(ParticleTypes.SQUID_INK, getX(), getBodyY(0.5), getZ(), 5, 0.25, 0.3, 0.25, 0.02);
                }
            }

            // Variant 1 (Doodle Creeper): swells and explodes into a black Ink Splat!
            if (getVariant() == 1 && topErased < 0.35f) {
                PlayerEntity nearest = getWorld().getClosestPlayer(this, 3.2);
                if (nearest != null && !nearest.isCreative() && !nearest.isSpectator()) {
                    if (creeperFuse == 0) {
                        getWorld().playSound(null, getBlockPos(), SoundEvents.ENTITY_CREEPER_PRIMED, SoundCategory.HOSTILE, 1.0f, 1.3f);
                    }
                    creeperFuse++;
                    if (creeperFuse >= 26) {
                        triggerInkSplatExplosion();
                        return;
                    }
                } else if (creeperFuse > 0) {
                    creeperFuse--;
                }
            }

            if (--eraseCooldown <= 0) {
                eraseCooldown = 50;
                eraseNearbyDoodleBlock();
            }

            if (getVariant() == 0 && getTarget() != null && getErasedFraction() < 0.5f && --summonCooldown <= 0) {
                summonCooldown = 300;
                if (getWorld() instanceof ServerWorld sw) {
                    var safe = SafeSpawnHelper.findSafeSpawnPos(sw, getX() + random.nextDouble() * 3 - 1.5, getZ() + random.nextDouble() * 3 - 1.5, getBlockY());
                    DoodleMobEntity minion = new DoodleMobEntity(ModEntities.DOODLE_MOB, sw);
                    minion.setVariant(1 + random.nextInt(2));
                    minion.refreshPositionAndAngles(safe.x, safe.y, safe.z, getYaw(), 0);
                    sw.spawnEntity(minion);
                }
            }
        }
    }

    // Doodle Double (Variant 0) trick: bites ink from player's pencil & draws a paper wall or trap pit!
    @Override
    public boolean tryAttack(Entity target) {
        boolean hit = super.tryAttack(target);
        if (hit && !getWorld().isClient && getVariant() == 0 && target instanceof ServerPlayerEntity player) {
            ItemStack pencil = player.getMainHandStack();
            if (!(pencil.getItem() instanceof MagicPencilItem)) pencil = player.getOffHandStack();
            if (pencil.getItem() instanceof MagicPencilItem) {
                int cur = MagicPencilItem.getInk(pencil);
                if (cur > 0 && !player.getAbilities().creativeMode) {
                    pencil.set(ModComponents.PENCIL_INK, Math.max(0, cur - 6));
                    player.sendMessage(Text.literal("Каракуля-двойник откусила грифель!").formatted(Formatting.DARK_GRAY), true);
                }
            }

            if (random.nextFloat() < 0.55f) {
                Direction dir = player.getHorizontalFacing();
                BlockPos inFront = player.getBlockPos().offset(dir, 2);
                if (random.nextBoolean()) {
                    // Draws a 3x2 paper wall right in front of the player
                    Direction side = dir.rotateYClockwise();
                    for (int s = -1; s <= 1; s++) {
                        for (int y = 0; y <= 1; y++) {
                            BlockPos p = inFront.offset(side, s).up(y);
                            if (getWorld().getBlockState(p).isAir()) {
                                getWorld().setBlockState(p, ModBlocks.DOODLE_BLOCK.getDefaultState());
                            }
                        }
                    }
                } else {
                    // Erases a 2-block deep cartoon trap pit under the player's next step
                    for (int d = 1; d <= 2; d++) {
                        BlockPos pit = inFront.down(d);
                        if (getWorld().getBlockState(pit).getHardness(getWorld(), pit) >= 0) {
                            getWorld().removeBlock(pit, false);
                        }
                    }
                }
                getWorld().playSound(null, inFront, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundCategory.HOSTILE, 0.9f, 0.8f);
            }
        }
        return hit;
    }

    private void triggerInkSplatExplosion() {
        if (getWorld() instanceof ServerWorld sw) {
            sw.playSound(null, getBlockPos(), SoundEvents.ENTITY_SQUID_SQUIRT, SoundCategory.HOSTILE, 1.4f, 0.7f);
            sw.spawnParticles(ParticleTypes.SQUID_INK, getX(), getBodyY(0.5), getZ(), 55, 1.2, 1.0, 1.2, 0.15);

            // Erase nearby doodle blocks
            BlockPos center = getBlockPos();
            for (BlockPos pos : BlockPos.iterateOutwards(center, 3, 2, 3)) {
                if (ModBlocks.isDoodleBlock(sw.getBlockState(pos).getBlock())) {
                    sw.removeBlock(pos, false);
                }
            }

            // Splat ink on nearby players' screens!
            for (ServerPlayerEntity p : sw.getPlayers()) {
                if (p.squaredDistanceTo(this) <= 36.0) {
                    ServerPlayNetworking.send(p, new InkSplatPayload(80)); // 4 seconds of ink blotches
                    p.damage(sw.getDamageSources().mobAttack(this), 5.0f);
                }
            }
        }
        this.discard();
    }

    public void applyEraseTick(PlayerEntity player, float amount, boolean upperHalf) {
        if (upperHalf) {
            this.dataTracker.set(ERASED_TOP, Math.min(100, this.dataTracker.get(ERASED_TOP) + 18));
        } else {
            this.dataTracker.set(ERASED_BOTTOM, Math.min(100, this.dataTracker.get(ERASED_BOTTOM) + 18));
        }
        if (this.getWorld() instanceof ServerWorld sw) {
            var crumbs = new BlockStateParticleEffect(ParticleTypes.FALLING_DUST, Blocks.WHITE_CONCRETE.getDefaultState());
            sw.spawnParticles(crumbs, getX(), getBodyY(upperHalf ? 0.75 : 0.25), getZ(), 10, 0.35, 0.25, 0.35, 0.04);
            sw.spawnParticles(ParticleTypes.CLOUD, getX(), getBodyY(upperHalf ? 0.75 : 0.25), getZ(), 4, 0.2, 0.2, 0.2, 0.02);
        }
        super.damage(this.getDamageSources().magic(), amount);
    }

    private void eraseNearbyDoodleBlock() {
        BlockPos center = this.getBlockPos();
        for (BlockPos pos : BlockPos.iterateOutwards(center, 2, 1, 2)) {
            if (ModBlocks.isDoodleBlock(getWorld().getBlockState(pos).getBlock())) {
                getWorld().removeBlock(pos, false);
                if (getWorld() instanceof ServerWorld sw) {
                    var crumbs = new BlockStateParticleEffect(ParticleTypes.FALLING_DUST, Blocks.WHITE_CONCRETE.getDefaultState());
                    sw.spawnParticles(crumbs, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 8, 0.25, 0.25, 0.25, 0.03);
                }
                break;
            }
        }
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (source.getAttacker() instanceof PlayerEntity) {
            amount *= 0.05f;
        }
        return super.damage(source, amount);
    }

    @Override
    protected void dropLoot(DamageSource damageSource, boolean causedByPlayer) {
        super.dropLoot(damageSource, causedByPlayer);
        this.dropStack(new ItemStack(ModItems.LIVING_LEAD, getVariant() == 3 ? 5 : (getVariant() == 0 ? 2 : 1)));
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("DoodleVariant", getVariant());
        nbt.putInt("ErasedTop", this.dataTracker.get(ERASED_TOP));
        nbt.putInt("ErasedBottom", this.dataTracker.get(ERASED_BOTTOM));
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        setVariant(nbt.getInt("DoodleVariant"));
        this.dataTracker.set(ERASED_TOP, nbt.getInt("ErasedTop"));
        this.dataTracker.set(ERASED_BOTTOM, nbt.getInt("ErasedBottom"));
    }
}
