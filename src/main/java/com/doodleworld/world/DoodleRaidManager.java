package com.doodleworld.world;

import com.doodleworld.config.DoodleConfig;
import com.doodleworld.entity.DoodleMobEntity;
import com.doodleworld.registry.ModBlocks;
import com.doodleworld.registry.ModEntities;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DoodleRaidManager {
    private static int tickCounter = 0;
    private static int rainMeltTicker = 0;
    private static final Map<UUID, Integer> FAIL_STREAKS = new ConcurrentHashMap<>();

    public static void onServerTick(MinecraftServer server) {
        int intervalTicks = Math.max(1, DoodleConfig.get().raidIntervalMinutes) * 60 * 20;
        if (++tickCounter >= intervalTicks) {
            tickCounter = 0;
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                spawnRaidWave(player.getServerWorld(), player, 3, "НАШЕСТВИЕ КАРАКУЛЬ! Приготовь Ластик!");
            }
        }

        // Rain melts exposed paper blocks slowly with ink drips!
        if (++rainMeltTicker >= 40) {
            rainMeltTicker = 0;
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                ServerWorld sw = player.getServerWorld();
                if (sw.isRaining()) {
                    meltExposedDoodleBlocks(sw, player.getBlockPos());
                }
                // Paper boat speed boost & rain soaking
                if (player.getVehicle() instanceof BoatEntity boat && boat.getCommandTags().contains("doodle_boat")) {
                    if (sw.isRaining()) {
                        sw.spawnParticles(ParticleTypes.SQUID_INK, boat.getX(), boat.getY() + 0.2, boat.getZ(), 4, 0.4, 0.1, 0.4, 0.01);
                    } else if (boat.isTouchingWater()) {
                        var v = boat.getVelocity();
                        boat.setVelocity(v.x * 1.08, v.y, v.z * 1.08);
                    }
                }
            }
        }
    }

    private static void meltExposedDoodleBlocks(ServerWorld sw, BlockPos center) {
        var rand = sw.random;
        for (int attempt = 0; attempt < 8; attempt++) {
            BlockPos p = center.add(rand.nextInt(17) - 8, rand.nextInt(7) - 2, rand.nextInt(17) - 8);
            var block = sw.getBlockState(p).getBlock();
            if (ModBlocks.isDoodleBlock(block) && block != ModBlocks.DOODLE_CHEST && block != ModBlocks.DOODLE_FURNACE
                    && sw.hasRain(p.up())) {
                sw.spawnParticles(ParticleTypes.SQUID_INK, p.getX() + 0.5, p.getY() + 0.9, p.getZ() + 0.5, 6, 0.3, 0.1, 0.3, 0.02);
                if (rand.nextFloat() < 0.12f) {
                    sw.removeBlock(p, false);
                    sw.playSound(null, p, SoundEvents.BLOCK_WOOL_BREAK, SoundCategory.BLOCKS, 0.5f, 0.7f);
                }
                break;
            }
        }
    }

    public static void recordSketchResult(ServerPlayerEntity player, int quality) {
        if (quality <= 0) {
            int count = FAIL_STREAKS.merge(player.getUuid(), 1, Integer::sum);
            if (count >= 3) {
                FAIL_STREAKS.put(player.getUuid(), 0);
                spawnRaidWave(player.getServerWorld(), player, 2, "3 неудачных рисунка! Твои каракули ожили!");
            } else {
                spawnSingleDoodle(player.getServerWorld(), player, 1 + player.getRandom().nextInt(2));
            }
        } else {
            FAIL_STREAKS.put(player.getUuid(), 0);
        }
    }

    public static void spawnRaidWave(ServerWorld world, ServerPlayerEntity player, int count, String announcement) {
        player.sendMessage(Text.literal(announcement).formatted(Formatting.RED, Formatting.BOLD), false);
        for (int i = 0; i < count; i++) {
            spawnSingleDoodle(world, player, i == 0 ? 0 : (1 + world.random.nextInt(2)));
        }
    }

    private static void spawnSingleDoodle(ServerWorld world, ServerPlayerEntity player, int variant) {
        DoodleMobEntity mob = new DoodleMobEntity(ModEntities.DOODLE_MOB, world);
        mob.setVariant(variant);
        double angle = world.random.nextDouble() * Math.PI * 2;
        double dist = 7.0 + world.random.nextDouble() * 5.0;
        var safe = SafeSpawnHelper.findSafeSpawnPos(world,
                player.getX() + Math.cos(angle) * dist,
                player.getZ() + Math.sin(angle) * dist,
                player.getBlockY());
        mob.refreshPositionAndAngles(safe.x, safe.y, safe.z, 0, 0);
        world.spawnEntity(mob);
    }
}
