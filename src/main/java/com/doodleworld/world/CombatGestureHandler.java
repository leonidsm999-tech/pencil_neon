package com.doodleworld.world;

import com.doodleworld.block.DoodleThinWallBlock;
import com.doodleworld.entity.DoodleMobEntity;
import com.doodleworld.entity.DoodlePlaneEntity;
import com.doodleworld.item.MagicPencilItem;
import com.doodleworld.network.CombatGesturePayload;
import com.doodleworld.network.LightningFxPayload;
import com.doodleworld.registry.ModBlocks;
import com.doodleworld.registry.ModComponents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class CombatGestureHandler {
    private record TempBlock(ServerWorld world, BlockPos pos, BlockState restoreState, long expireTick) {}
    private static final List<TempBlock> TEMP_BLOCKS = new ArrayList<>();

    public static void tick(MinecraftServer server) {
        if (TEMP_BLOCKS.isEmpty()) return;
        Iterator<TempBlock> it = TEMP_BLOCKS.iterator();
        while (it.hasNext()) {
            TempBlock tb = it.next();
            if (tb.world().getTime() >= tb.expireTick()) {
                if (ModBlocks.isDoodleBlock(tb.world().getBlockState(tb.pos()).getBlock())) {
                    tb.world().setBlockState(tb.pos(), tb.restoreState());
                    tb.world().spawnParticles(ParticleTypes.CLOUD,
                            tb.pos().getX() + 0.5, tb.pos().getY() + 0.5, tb.pos().getZ() + 0.5,
                            3, 0.2, 0.2, 0.2, 0.01);
                }
                it.remove();
            }
        }
    }

    public static void placeTempBlock(ServerWorld sw, BlockPos pos, BlockState newState, int durationTicks) {
        BlockState prev = sw.getBlockState(pos);
        if (!prev.isAir() && !prev.isReplaceable()) return;
        sw.setBlockState(pos, newState);
        TEMP_BLOCKS.add(new TempBlock(sw, pos, Blocks.AIR.getDefaultState(), sw.getTime() + durationTicks));
    }

    public static void handle(ServerPlayerEntity player, CombatGesturePayload payload) {
        ItemStack held = player.getMainHandStack();
        if (!(held.getItem() instanceof MagicPencilItem)) held = player.getOffHandStack();
        if (!(held.getItem() instanceof MagicPencilItem)) return;

        int cost = switch (payload.gestureId()) {
            case CombatGesturePayload.GESTURE_CIRCLE, CombatGesturePayload.GESTURE_ZIGZAG -> 2;
            default -> 1;
        };
        if (!player.getAbilities().creativeMode) {
            int ink = MagicPencilItem.getInk(held);
            if (ink < cost) {
                player.sendMessage(Text.literal("Мало грифеля!").formatted(Formatting.RED), true);
                return;
            }
            held.set(ModComponents.PENCIL_INK, ink - cost);
        }

        ServerWorld sw = player.getServerWorld();
        Vec3d pos = new Vec3d(payload.x(), payload.y(), payload.z());

        switch (payload.gestureId()) {
            case CombatGesturePayload.GESTURE_CROSS -> doCrossSlash(sw, player, pos, payload.targetEntityId());
            case CombatGesturePayload.GESTURE_CIRCLE -> doPaperCage(sw, player, pos, payload.targetEntityId());
            case CombatGesturePayload.GESTURE_ZIGZAG -> doInkLightning(sw, player);
            case CombatGesturePayload.GESTURE_WALL -> doThinShieldWall(sw, player, pos);
            case CombatGesturePayload.GESTURE_SPRING -> doSpringBounce(sw, player, pos);
        }
    }

    // 1. CROSS (X): Sharp slash damage + Slowness III for 3 seconds!
    private static void doCrossSlash(ServerWorld sw, ServerPlayerEntity player, Vec3d pos, int targetId) {
        LivingEntity target = findTarget(sw, player, pos, targetId, 4.5);
        Vec3d fxPos = target != null ? target.getPos().add(0, target.getHeight() * 0.5, 0) : pos;

        sw.spawnParticles(ParticleTypes.SQUID_INK, fxPos.x, fxPos.y, fxPos.z, 24, 0.5, 0.5, 0.5, 0.08);
        sw.spawnParticles(ParticleTypes.SWEEP_ATTACK, fxPos.x, fxPos.y, fxPos.z, 2, 0.2, 0.2, 0.2, 0.0);
        sw.playSound(null, BlockPos.ofFloored(fxPos), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 1.0f, 1.4f);

        Box area = new Box(fxPos.subtract(2.2, 1.8, 2.2), fxPos.add(2.2, 1.8, 2.2));
        for (LivingEntity e : sw.getEntitiesByClass(LivingEntity.class, area, e -> e != player && e.isAlive())) {
            if (e instanceof DoodleMobEntity mob) {
                mob.applyEraseTick(player, 9.0f, true);
            } else {
                e.damage(sw.getDamageSources().magic(), 9.0f);
            }
            e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 2));
        }
        player.sendMessage(Text.literal("✕ Зачёркнуто!").formatted(Formatting.WHITE), true);
    }

    // 2. CIRCLE (O): Temporary paper cage around targeted enemy for 4 seconds!
    private static void doPaperCage(ServerWorld sw, ServerPlayerEntity player, Vec3d pos, int targetId) {
        LivingEntity target = findTarget(sw, player, pos, targetId, 6.0);
        BlockPos center = target != null ? target.getBlockPos() : BlockPos.ofFloored(pos);

        // 3x3 ring of thin paper walls + roof for 80 ticks (4 sec)
        for (int y = 0; y <= 1; y++) {
            placeTempBlock(sw, center.add(0, y, -1), ModBlocks.DOODLE_THIN_WALL.getDefaultState().with(DoodleThinWallBlock.FACING, Direction.SOUTH), 80);
            placeTempBlock(sw, center.add(0, y, 1), ModBlocks.DOODLE_THIN_WALL.getDefaultState().with(DoodleThinWallBlock.FACING, Direction.NORTH), 80);
            placeTempBlock(sw, center.add(-1, y, 0), ModBlocks.DOODLE_THIN_WALL.getDefaultState().with(DoodleThinWallBlock.FACING, Direction.EAST), 80);
            placeTempBlock(sw, center.add(1, y, 0), ModBlocks.DOODLE_THIN_WALL.getDefaultState().with(DoodleThinWallBlock.FACING, Direction.WEST), 80);
            placeTempBlock(sw, center.add(-1, y, -1), ModBlocks.DOODLE_FENCE.getDefaultState(), 80);
            placeTempBlock(sw, center.add(1, y, -1), ModBlocks.DOODLE_FENCE.getDefaultState(), 80);
            placeTempBlock(sw, center.add(-1, y, 1), ModBlocks.DOODLE_FENCE.getDefaultState(), 80);
            placeTempBlock(sw, center.add(1, y, 1), ModBlocks.DOODLE_FENCE.getDefaultState(), 80);
        }
        placeTempBlock(sw, center.up(2), ModBlocks.DOODLE_BLOCK.getDefaultState(), 80);

        sw.playSound(null, center, SoundEvents.BLOCK_WOOL_PLACE, SoundCategory.PLAYERS, 1.0f, 0.8f);
        player.sendMessage(Text.literal("◯ Бумажная клетка (4 сек)").formatted(Formatting.AQUA), true);
    }

    // 3. ZIGZAG: Instant flat 2D Ink Lightning bolt that ignites & knocks back enemies!
    private static void doInkLightning(ServerWorld sw, ServerPlayerEntity player) {
        Vec3d start = player.getCameraPosVec(1.0f).add(player.getRotationVec(1.0f).multiply(0.8));
        Vec3d dir = player.getRotationVec(1.0f).normalize();
        double range = 18.0;
        Vec3d end = start.add(dir.multiply(range));

        // Broadcast visual 2D zigzag bolt to nearby players
        for (ServerPlayerEntity p : sw.getPlayers()) {
            if (p.squaredDistanceTo(player) < 2500.0) {
                ServerPlayNetworking.send(p, new LightningFxPayload(start.x, start.y, start.z, end.x, end.y, end.z));
            }
        }
        sw.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 0.7f, 1.8f);

        // Hit all enemies along the bolt ray
        for (int step = 1; step <= 18; step++) {
            Vec3d pt = start.add(dir.multiply(step));
            sw.spawnParticles(ParticleTypes.SQUID_INK, pt.x, pt.y, pt.z, 3, 0.15, 0.15, 0.15, 0.02);
            Box box = new Box(pt.subtract(1.2, 1.2, 1.2), pt.add(1.2, 1.2, 1.2));
            for (LivingEntity e : sw.getEntitiesByClass(LivingEntity.class, box, e -> e != player && e.isAlive())) {
                if (e instanceof DoodlePlaneEntity plane) {
                    plane.applyEraseTick(player, 15.0f);
                } else {
                    e.damage(sw.getDamageSources().lightningBolt(), 7.5f);
                }
                e.setOnFireFor(3);
                e.takeKnockback(1.1, -dir.x, -dir.z);
            }
        }
        player.sendMessage(Text.literal("⚡ Чернильная молния!").formatted(Formatting.YELLOW), true);
    }

    // 4. HORIZONTAL LINE: Thin 2-pixel paper shield wall right in front of the player for 3 seconds!
    private static void doThinShieldWall(ServerWorld sw, ServerPlayerEntity player, Vec3d pos) {
        Direction facing = player.getHorizontalFacing();
        Direction side = facing.rotateYClockwise();
        BlockPos base = player.getBlockPos().offset(facing, 2);

        BlockState wallState = ModBlocks.DOODLE_THIN_WALL.getDefaultState().with(DoodleThinWallBlock.FACING, facing.getOpposite());
        for (int s = -2; s <= 2; s++) {
            for (int y = 0; y <= 2; y++) {
                placeTempBlock(sw, base.offset(side, s).up(y), wallState, 60); // 3 seconds
            }
        }
        sw.playSound(null, base, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundCategory.PLAYERS, 1.0f, 1.3f);
        player.sendMessage(Text.literal("▬ Бумажный щит (3 сек)").formatted(Formatting.GRAY), true);
    }

    // 5. SPRING / V-CHECK: Cartoon trampoline launch under feet or under enemies!
    private static void doSpringBounce(ServerWorld sw, ServerPlayerEntity player, Vec3d pos) {
        boolean nearPlayer = pos.squaredDistanceTo(player.getPos()) < 10.5 || player.getPitch() > 42.0f;
        if (nearPlayer) {
            Vec3d v = player.getVelocity();
            player.setVelocity(v.x, 1.18, v.z);
            player.velocityModified = true;
            player.fallDistance = 0.0f;
            sw.spawnParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.1, player.getZ(), 16, 0.5, 0.1, 0.5, 0.06);
            sw.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_SLIME_BLOCK_FALL, SoundCategory.PLAYERS, 1.0f, 1.6f);
            player.sendMessage(Text.literal("⇪ Пружина!").formatted(Formatting.GREEN), true);
        } else {
            Box area = new Box(pos.subtract(2.5, 2.0, 2.5), pos.add(2.5, 2.0, 2.5));
            int count = 0;
            for (LivingEntity e : sw.getEntitiesByClass(LivingEntity.class, area, e -> e != player && e.isAlive())) {
                e.setVelocity(e.getVelocity().x, 1.25, e.getVelocity().z);
                e.velocityModified = true;
                count++;
            }
            sw.spawnParticles(ParticleTypes.CLOUD, pos.x, pos.y + 0.2, pos.z, 18, 0.6, 0.1, 0.6, 0.08);
            sw.playSound(null, BlockPos.ofFloored(pos), SoundEvents.BLOCK_SLIME_BLOCK_FALL, SoundCategory.PLAYERS, 1.0f, 1.5f);
            player.sendMessage(Text.literal(count > 0 ? "⇪ Враги подброшены!" : "⇪ Батут!").formatted(Formatting.GREEN), true);
        }
    }

    private static LivingEntity findTarget(ServerWorld sw, ServerPlayerEntity player, Vec3d pos, int targetId, double radius) {
        if (targetId >= 0) {
            Entity e = sw.getEntityById(targetId);
            if (e instanceof LivingEntity le && le != player && le.isAlive()) return le;
        }
        Box box = new Box(pos.subtract(radius, radius, radius), pos.add(radius, radius, radius));
        List<LivingEntity> list = sw.getEntitiesByClass(LivingEntity.class, box, e -> e != player && e.isAlive());
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity le : list) {
            double d = le.squaredDistanceTo(pos);
            if (d < bestDist) {
                bestDist = d;
                best = le;
            }
        }
        return best;
    }
}
