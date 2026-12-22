package com.doodleworld.entity;

import com.doodleworld.item.EraserItem;
import com.doodleworld.registry.ModBlocks;
import com.doodleworld.registry.ModEntities;
import com.doodleworld.registry.ModItems;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public class DoodleDragonEntity extends HostileEntity {
    private final ServerBossBar bossBar = new ServerBossBar(
            Text.literal("Нарисованный Дракон").formatted(Formatting.WHITE, Formatting.BOLD),
            BossBar.Color.WHITE,
            BossBar.Style.NOTCHED_10
    );
    private int attackCooldown = 60;
    private int summonCooldown = 200;

    public DoodleDragonEntity(EntityType<? extends HostileEntity> entityType, World world) {
        super(entityType, world);
        this.setNoGravity(true);
        this.experiencePoints = 500;
    }

    public static DefaultAttributeContainer.Builder createDragonAttributes() {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 220.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.42)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 8.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 64.0);
    }

    @Override
    public void tick() {
        super.tick();
        if (!getWorld().isClient) {
            bossBar.setPercent(this.getHealth() / this.getMaxHealth());
            PlayerEntity target = getWorld().getClosestPlayer(this, 64.0);

            if (target != null) {
                double angle = (this.age * 0.05) % (Math.PI * 2);
                boolean swooping = (this.age % 160) > 115;
                double radius = swooping ? 1.5 : 10.0;
                double heightOffset = swooping ? 1.2 : 6.5;

                Vec3d desired = new Vec3d(
                        target.getX() + Math.cos(angle) * radius,
                        target.getY() + heightOffset,
                        target.getZ() + Math.sin(angle) * radius
                );
                Vec3d dir = desired.subtract(this.getPos()).normalize().multiply(0.38);
                this.setVelocity(this.getVelocity().lerp(dir, 0.15));
                this.lookAtEntity(target, 30.0f, 30.0f);

                if (this.squaredDistanceTo(target) < 12.0 && --attackCooldown <= 0) {
                    attackCooldown = 35;
                    target.damage(this.getDamageSources().mobAttack(this), 7.0f);
                    this.playSound(SoundEvents.ENTITY_ENDER_DRAGON_FLAP, 1.0f, 1.4f);
                }

                if (--summonCooldown <= 0) {
                    summonCooldown = 240;
                    DoodleMobEntity minion = new DoodleMobEntity(ModEntities.DOODLE_MOB, getWorld());
                    minion.setVariant(random.nextInt(3));
                    minion.refreshPositionAndAngles(getX(), Math.max(target.getY(), getY() - 3), getZ(), 0, 0);
                    getWorld().spawnEntity(minion);
                }
            }

            if (this.age % 25 == 0) {
                BlockPos center = this.getBlockPos();
                for (BlockPos pos : BlockPos.iterateOutwards(center, 3, 2, 3)) {
                    if (ModBlocks.isDoodleBlock(getWorld().getBlockState(pos).getBlock())) {
                        getWorld().removeBlock(pos, false);
                    }
                }
            }

            if (this.isTouchingWaterOrRain() && this.age % 15 == 0) {
                this.damage(this.getDamageSources().drown(), 4.0f);
            }
        }
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (source.getAttacker() instanceof PlayerEntity player) {
            if (!(player.getMainHandStack().getItem() instanceof EraserItem)) {
                amount *= 0.25f;
            }
        }
        return super.damage(source, amount);
    }

    @Override
    public void onDeath(DamageSource damageSource) {
        super.onDeath(damageSource);
        if (getWorld() instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.CLOUD, getX(), getY(), getZ(), 60, 2.0, 2.0, 2.0, 0.08);
            for (ServerPlayerEntity p : sw.getPlayers()) {
                p.sendMessage(Text.literal("ПОБЕДА! Нарисованный Дракон стёрт из мира!").formatted(Formatting.GOLD, Formatting.BOLD), false);
            }
            this.dropStack(new ItemStack(ModItems.LIVING_LEAD, 8));
            this.dropStack(new ItemStack(Items.DIAMOND, 12));
        }
    }

    @Override
    public void onStartedTrackingBy(ServerPlayerEntity player) {
        super.onStartedTrackingBy(player);
        this.bossBar.addPlayer(player);
    }

    @Override
    public void onStoppedTrackingBy(ServerPlayerEntity player) {
        super.onStoppedTrackingBy(player);
        this.bossBar.removePlayer(player);
    }
}
