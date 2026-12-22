package com.doodleworld.world;

import com.doodleworld.config.DoodleConfig;
import com.doodleworld.entity.DoodleMobEntity;
import com.doodleworld.registry.ModEntities;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DoodleRaidManager {
    private static int tickCounter = 0;
    private static final Map<UUID, Integer> FAIL_STREAKS = new ConcurrentHashMap<>();

    public static void onServerTick(MinecraftServer server) {
        int intervalTicks = Math.max(1, DoodleConfig.get().raidIntervalMinutes) * 60 * 20;
        if (++tickCounter >= intervalTicks) {
            tickCounter = 0;
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                spawnRaidWave(player.getServerWorld(), player, 3, "НАШЕСТВИЕ КАРАКУЛЬ! Приготовь Ластик!");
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
        mob.refreshPositionAndAngles(
                player.getX() + Math.cos(angle) * dist,
                player.getY() + 1,
                player.getZ() + Math.sin(angle) * dist,
                0, 0
        );
        world.spawnEntity(mob);
    }
}
