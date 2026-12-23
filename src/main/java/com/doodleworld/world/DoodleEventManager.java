package com.doodleworld.world;

import com.doodleworld.block.DoodleStickerBlockEntity;
import com.doodleworld.entity.DoodleMobEntity;
import com.doodleworld.entity.DoodlePlaneEntity;
import com.doodleworld.registry.ModBlocks;
import com.doodleworld.registry.ModEntities;
import com.doodleworld.registry.ModItems;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.*;

public class DoodleEventManager {
    public enum EventType {
        EDITOR_ERASER("editor_eraser", "Правки редактора (Гигантский ластик!)", 400, BossBar.Color.WHITE),
        DRAFT_REVOLT("draft_revolt", "Бунт черновика!", 700, BossBar.Color.PURPLE),
        GIANT_PENCIL("giant_pencil", "Гигантский карандаш с неба!", 500, BossBar.Color.YELLOW),
        INK_FLOOD("ink_flood", "Заливка из Paint (Чернильный потоп!)", 560, BossBar.Color.BLUE),
        SCISSORS("scissors", "Ножницы (Вырезание куска мира!)", 260, BossBar.Color.RED),
        SHREDDER("shredder", "Шредер (Бумагорезка!)", 400, BossBar.Color.RED),
        PAPER_PLANES("paper_planes", "Налёт бумажных самолётиков!", 480, BossBar.Color.WHITE),
        PAGE_FLIP("page_flip", "Переворот страницы!", 640, BossBar.Color.GREEN);

        public final String id;
        public final String title;
        public final int durationTicks;
        public final BossBar.Color color;

        EventType(String id, String title, int durationTicks, BossBar.Color color) {
            this.id = id;
            this.title = title;
            this.durationTicks = durationTicks;
            this.color = color;
        }
    }

    private static final ServerBossBar EVENT_BAR = new ServerBossBar(
            Text.literal(""), BossBar.Color.WHITE, BossBar.Style.PROGRESS
    );

    private static EventType activeEvent = null;
    private static int eventTicksLeft = 0;
    private static int eventTicksElapsed = 0;
    private static int cooldownTicks = 20 * 60 * 6; // First random event after 6 minutes

    // Per-event state
    private static ServerWorld activeWorld = null;
    private static BlockPos eventAnchor = BlockPos.ORIGIN;
    private static final List<BlockPos> inkBlocksPlaced = new ArrayList<>();
    private static final Map<BlockPos, BlockState> pageFlipOriginals = new LinkedHashMap<>();
    private static final List<BlockPos> pageFlipStructures = new ArrayList<>();
    private static boolean scissorsCutDone = false;
    private static int shredderStripeIndex = 0;

    static {
        EVENT_BAR.setVisible(false);
    }

    public static void registerCommands(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("doodleevent")
                .requires(src -> src.hasPermissionLevel(2))
                .then(CommandManager.argument("name", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            for (EventType t : EventType.values()) builder.suggest(t.id);
                            builder.suggest("random");
                            builder.suggest("stop");
                            return builder.buildFuture();
                        })
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "name").toLowerCase(Locale.ROOT);
                            var player = ctx.getSource().getPlayer();
                            if ("stop".equals(name)) {
                                stopActiveEvent(ctx.getSource().getServer());
                                ctx.getSource().sendFeedback(() -> Text.literal("Ивент остановлен.").formatted(Formatting.GRAY), false);
                                return 1;
                            }
                            if (player == null) return 0;
                            EventType chosen = null;
                            if ("random".equals(name)) {
                                EventType[] vals = EventType.values();
                                chosen = vals[player.getRandom().nextInt(vals.length)];
                            } else {
                                for (EventType t : EventType.values()) {
                                    if (t.id.equals(name)) { chosen = t; break; }
                                }
                            }
                            if (chosen == null) {
                                ctx.getSource().sendError(Text.literal("Неизвестный ивент: " + name));
                                return 0;
                            }
                            startEvent(player.getServerWorld(), player, chosen);
                            return 1;
                        })
                )
        );
    }

    public static void onServerTick(MinecraftServer server) {
        CombatGestureHandler.tick(server);

        List<ServerPlayerEntity> players = server.getPlayerManager().getPlayerList();
        if (players.isEmpty()) return;

        if (activeEvent == null) {
            if (--cooldownTicks <= 0) {
                cooldownTicks = 20 * 60 * 7; // Every 7 minutes
                ServerPlayerEntity target = players.get(server.getOverworld().random.nextInt(players.size()));
                EventType[] vals = EventType.values();
                startEvent(target.getServerWorld(), target, vals[target.getRandom().nextInt(vals.length)]);
            }
            return;
        }

        // Sync boss bar players
        for (ServerPlayerEntity p : players) {
            if (!EVENT_BAR.getPlayers().contains(p)) EVENT_BAR.addPlayer(p);
        }

        eventTicksElapsed++;
        eventTicksLeft--;
        EVENT_BAR.setPercent(Math.max(0.0f, (float) eventTicksLeft / Math.max(1, activeEvent.durationTicks)));

        ServerPlayerEntity focus = findFocusPlayer(players);
        if (focus != null && activeWorld != null) {
            tickActiveEvent(activeWorld, focus);
        }

        if (eventTicksLeft <= 0) {
            stopActiveEvent(server);
        }
    }

    private static ServerPlayerEntity findFocusPlayer(List<ServerPlayerEntity> players) {
        for (ServerPlayerEntity p : players) {
            if (p.getServerWorld() == activeWorld) return p;
        }
        return players.isEmpty() ? null : players.get(0);
    }

    public static void startEvent(ServerWorld world, ServerPlayerEntity player, EventType type) {
        if (activeEvent != null) stopActiveEvent(world.getServer());

        activeEvent = type;
        activeWorld = world;
        eventAnchor = player.getBlockPos();
        eventTicksLeft = type.durationTicks;
        eventTicksElapsed = 0;
        scissorsCutDone = false;
        shredderStripeIndex = 0;
        inkBlocksPlaced.clear();
        pageFlipOriginals.clear();
        pageFlipStructures.clear();

        EVENT_BAR.setName(Text.literal("✎ ИВЕНТ: " + type.title).formatted(Formatting.BOLD));
        EVENT_BAR.setColor(type.color);
        EVENT_BAR.setPercent(1.0f);
        EVENT_BAR.setVisible(true);
        for (ServerPlayerEntity p : world.getServer().getPlayerManager().getPlayerList()) {
            EVENT_BAR.addPlayer(p);
            p.sendMessage(Text.literal("✎ [МИР-КАРАКУЛЯ] Начался ивент: " + type.title).formatted(Formatting.GOLD, Formatting.BOLD), false);
        }
        world.playSound(null, player.getBlockPos(), SoundEvents.EVENT_RAID_HORN.value(), SoundCategory.AMBIENT, 1.0f, 1.2f);
    }

    public static void stopActiveEvent(MinecraftServer server) {
        if (activeEvent == null) return;

        // Clean up temporary Ink Flood blocks and drop Living Lead on the floor!
        if (activeEvent == EventType.INK_FLOOD && activeWorld != null) {
            int dropped = 0;
            for (BlockPos p : inkBlocksPlaced) {
                if (activeWorld.getBlockState(p).isOf(ModBlocks.DOODLE_INK)) {
                    activeWorld.setBlockState(p, Blocks.AIR.getDefaultState());
                    if (dropped < 6 && activeWorld.random.nextFloat() < 0.04f) {
                        activeWorld.spawnEntity(new ItemEntity(activeWorld, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5,
                                new ItemStack(ModItems.LIVING_LEAD, 1)));
                        dropped++;
                    }
                }
            }
            inkBlocksPlaced.clear();
        }

        // Restore original terrain after Page Flip!
        if (activeEvent == EventType.PAGE_FLIP && activeWorld != null) {
            for (BlockPos p : pageFlipStructures) {
                if (ModBlocks.isDoodleBlock(activeWorld.getBlockState(p).getBlock())) {
                    activeWorld.setBlockState(p, Blocks.AIR.getDefaultState());
                }
            }
            for (Map.Entry<BlockPos, BlockState> entry : pageFlipOriginals.entrySet()) {
                if (activeWorld.getBlockState(entry.getKey()).isOf(ModBlocks.DOODLE_GRID_BLOCK)) {
                    activeWorld.setBlockState(entry.getKey(), entry.getValue());
                }
            }
            pageFlipStructures.clear();
            pageFlipOriginals.clear();
        }

        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            p.sendMessage(Text.literal("✎ Ивент «" + activeEvent.title + "» завершён!").formatted(Formatting.GRAY), false);
        }
        EVENT_BAR.setVisible(false);
        EVENT_BAR.clearPlayers();
        activeEvent = null;
        activeWorld = null;
    }

    private static void tickActiveEvent(ServerWorld sw, ServerPlayerEntity player) {
        switch (activeEvent) {
            case EDITOR_ERASER -> tickEditorEraser(sw, player);
            case DRAFT_REVOLT -> tickDraftRevolt(sw, player);
            case GIANT_PENCIL -> tickGiantPencil(sw, player);
            case INK_FLOOD -> tickInkFlood(sw, player);
            case SCISSORS -> tickScissors(sw, player);
            case SHREDDER -> tickShredder(sw, player);
            case PAPER_PLANES -> tickPaperPlanes(sw, player);
            case PAGE_FLIP -> tickPageFlip(sw, player);
        }
    }

    // 1. EDITOR'S ERASER: Giant eraser swath sweeps across the terrain, erasing top blocks & dropping loot crumbs!
    private static void tickEditorEraser(ServerWorld sw, ServerPlayerEntity player) {
        if (eventTicksElapsed % 5 != 0) return;
        double progress = (double) eventTicksElapsed / activeEvent.durationTicks;
        int sweepX = eventAnchor.getX() - 14 + (int) (progress * 28.0);
        var crumbs = new BlockStateParticleEffect(ParticleTypes.FALLING_DUST, Blocks.WHITE_CONCRETE.getDefaultState());

        for (int dz = -4; dz <= 4; dz++) {
            int z = eventAnchor.getZ() + dz;
            int topY = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, sweepX, z) - 1;
            BlockPos p = new BlockPos(sweepX, topY, z);
            sw.spawnParticles(crumbs, p.getX() + 0.5, p.getY() + 1.5, p.getZ() + 0.5, 4, 0.3, 0.6, 0.3, 0.02);

            if (isSafeToModify(sw, p) && sw.random.nextFloat() < 0.65f) {
                sw.removeBlock(p, false);
                if (sw.random.nextFloat() < 0.035f) {
                    ItemStack loot = sw.random.nextBoolean() ? new ItemStack(ModItems.LIVING_LEAD) : new ItemStack(Items.IRON_INGOT);
                    sw.spawnEntity(new ItemEntity(sw, p.getX() + 0.5, p.getY() + 0.8, p.getZ() + 0.5, loot));
                }
            }
        }
        sw.playSound(null, new BlockPos(sweepX, player.getBlockY(), eventAnchor.getZ()),
                SoundEvents.BLOCK_WOOL_BREAK, SoundCategory.AMBIENT, 0.6f, 0.7f);
    }

    // 2. DRAFT REVOLT: Sticker chests sneeze items + doodle mobs draw wall mazes around the player!
    private static void tickDraftRevolt(ServerWorld sw, ServerPlayerEntity player) {
        if (eventTicksElapsed % 60 == 10) {
            // Nearby sticker chests sneeze out 1 random item!
            BlockPos center = player.getBlockPos();
            for (BlockPos p : BlockPos.iterateOutwards(center, 10, 4, 10)) {
                if (sw.getBlockEntity(p) instanceof DoodleStickerBlockEntity sticker && sticker.isStorageType()) {
                    for (int slot = 0; slot < sticker.size(); slot++) {
                        ItemStack st = sticker.getStack(slot);
                        if (!st.isEmpty()) {
                            ItemStack popped = st.split(1);
                            sticker.markDirty();
                            ItemEntity ie = new ItemEntity(sw, p.getX() + 0.5, p.getY() + 0.6, p.getZ() + 0.5, popped);
                            ie.setVelocity((sw.random.nextDouble() - 0.5) * 0.3, 0.35, (sw.random.nextDouble() - 0.5) * 0.3);
                            sw.spawnEntity(ie);
                            sw.playSound(null, p, SoundEvents.ENTITY_PANDA_SNEEZE, SoundCategory.BLOCKS, 0.8f, 1.4f);
                            break;
                        }
                    }
                }
            }
        }

        if (eventTicksElapsed % 70 == 20) {
            // Spawn a doodle mob and draw a random paper maze wall near the player
            BlockPos p = player.getBlockPos().add(sw.random.nextInt(9) - 4, 0, sw.random.nextInt(9) - 4);
            boolean alongX = sw.random.nextBoolean();
            for (int i = -2; i <= 2; i++) {
                for (int y = 0; y <= 2; y++) {
                    BlockPos wp = alongX ? p.add(i, y, 0) : p.add(0, y, i);
                    if (sw.getBlockState(wp).isAir() && wp.getSquaredDistance(player.getBlockPos()) > 4.0) {
                        sw.setBlockState(wp, ModBlocks.DOODLE_BLOCK.getDefaultState());
                    }
                }
            }
            if (eventTicksElapsed % 140 == 20) {
                DoodleMobEntity mob = new DoodleMobEntity(ModEntities.DOODLE_MOB, sw);
                mob.setVariant(sw.random.nextInt(3));
                mob.refreshPositionAndAngles(p.getX() + 0.5, player.getY() + 1, p.getZ() + 0.5, 0, 0);
                sw.spawnEntity(mob);
            }
        }
    }

    // 3. GIANT PENCIL FROM THE SKY: Draws walls in real time, drops falling blocks, ends with mini-boss!
    private static void tickGiantPencil(ServerWorld sw, ServerPlayerEntity player) {
        if (eventTicksElapsed % 18 == 0) {
            BlockPos target = player.getBlockPos().add(sw.random.nextInt(13) - 6, 0, sw.random.nextInt(13) - 6);
            int topY = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, target.getX(), target.getZ());
            // Draw a paper pillar/wall segment
            for (int y = 0; y < 3; y++) {
                BlockPos wp = new BlockPos(target.getX(), topY + y, target.getZ());
                if (sw.getBlockState(wp).isAir()) {
                    sw.setBlockState(wp, ModBlocks.DOODLE_BLOCK.getDefaultState());
                }
            }
            sw.spawnParticles(ParticleTypes.SQUID_INK, target.getX() + 0.5, topY + 3.5, target.getZ() + 0.5, 12, 0.4, 0.8, 0.4, 0.04);
            sw.playSound(null, target, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundCategory.HOSTILE, 0.9f, 0.7f);
        }

        if (eventTicksElapsed % 45 == 0) {
            // Drop a falling anvil from the sky near the player!
            BlockPos drop = player.getBlockPos().add(sw.random.nextInt(9) - 4, 14, sw.random.nextInt(9) - 4);
            FallingBlockEntity.spawnFromBlock(sw, drop, Blocks.ANVIL.getDefaultState());
        }

        if (eventTicksLeft == 40) {
            // Finale: Giant Pencil sketches a tough Doodle Double mini-boss!
            DoodleMobEntity boss = new DoodleMobEntity(ModEntities.DOODLE_MOB, sw);
            boss.setVariant(0);
            boss.setCustomName(Text.literal("Главный Черновик").formatted(Formatting.RED, Formatting.BOLD));
            boss.setCustomNameVisible(true);
            boss.refreshPositionAndAngles(player.getX() + 5, player.getY() + 1, player.getZ() + 5, 0, 0);
            sw.spawnEntity(boss);
            player.sendMessage(Text.literal("Гигантский карандаш дорисовал мини-босса!").formatted(Formatting.RED), true);
        }
    }

    // 4. INK FLOOD (Paint Bucket Fill): Expanding dark ink wave floods low-lying ground!
    private static void tickInkFlood(ServerWorld sw, ServerPlayerEntity player) {
        if (eventTicksElapsed % 15 == 0 && eventTicksElapsed < 300) {
            int radius = Math.min(12, 2 + eventTicksElapsed / 25);
            int baseY = eventAnchor.getY();
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dz * dz > radius * radius) continue;
                    if (sw.random.nextFloat() > 0.25f) continue;
                    int x = eventAnchor.getX() + dx;
                    int z = eventAnchor.getZ() + dz;
                    int y = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
                    if (y <= baseY + 1) {
                        BlockPos p = new BlockPos(x, y, z);
                        if (sw.getBlockState(p).isAir()) {
                            sw.setBlockState(p, ModBlocks.DOODLE_INK.getDefaultState());
                            inkBlocksPlaced.add(p);
                        }
                    }
                }
            }
        }
        if (eventTicksElapsed % 100 == 40) {
            DoodleMobEntity mob = new DoodleMobEntity(ModEntities.DOODLE_MOB, sw);
            mob.setVariant(1 + sw.random.nextInt(2));
            mob.refreshPositionAndAngles(eventAnchor.getX() + sw.random.nextInt(10) - 5, eventAnchor.getY() + 1,
                    eventAnchor.getZ() + sw.random.nextInt(10) - 5, 0, 0);
            sw.spawnEntity(mob);
        }
    }

    // 5. SCISSORS: Dotted outline for 3 seconds -> cuts out 7x7 island & lifts it into the sky with loot!
    private static void tickScissors(ServerWorld sw, ServerPlayerEntity player) {
        BlockPos c = eventAnchor;
        if (!scissorsCutDone && eventTicksElapsed < 60) {
            if (eventTicksElapsed % 6 == 0) {
                // Dotted black outline particles around 7x7 square
                for (int i = -3; i <= 3; i++) {
                    sw.spawnParticles(ParticleTypes.SQUID_INK, c.getX() + i + 0.5, c.getY() + 0.3, c.getZ() - 3.5, 2, 0.05, 0.1, 0.05, 0.0);
                    sw.spawnParticles(ParticleTypes.SQUID_INK, c.getX() + i + 0.5, c.getY() + 0.3, c.getZ() + 3.5, 2, 0.05, 0.1, 0.05, 0.0);
                    sw.spawnParticles(ParticleTypes.SQUID_INK, c.getX() - 3.5, c.getY() + 0.3, c.getZ() + i + 0.5, 2, 0.05, 0.1, 0.05, 0.0);
                    sw.spawnParticles(ParticleTypes.SQUID_INK, c.getX() + 3.5, c.getY() + 0.3, c.getZ() + i + 0.5, 2, 0.05, 0.1, 0.05, 0.0);
                }
                sw.playSound(null, c, SoundEvents.ENTITY_SHEEP_SHEAR, SoundCategory.AMBIENT, 1.0f, 0.8f);
            }
            return;
        }

        if (!scissorsCutDone) {
            scissorsCutDone = true;
            int liftY = 9;
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    for (int dy = -2; dy <= 0; dy++) {
                        BlockPos src = c.add(dx, dy, dz);
                        BlockPos dst = src.up(liftY);
                        if (isSafeToModify(sw, src)) {
                            BlockState st = sw.getBlockState(src);
                            boolean isBorder = Math.abs(dx) == 3 || Math.abs(dz) == 3;
                            sw.setBlockState(dst, isBorder ? ModBlocks.DOODLE_BLOCK.getDefaultState() : st);
                            sw.removeBlock(src, false);
                        }
                    }
                    // Carve chasm below
                    for (int dy = -5; dy <= -3; dy++) {
                        BlockPos pit = c.add(dx, dy, dz);
                        if (isSafeToModify(sw, pit)) sw.removeBlock(pit, false);
                    }
                }
            }
            // Spawn rare loot on the lifted floating island!
            BlockPos lootPos = c.up(liftY + 1);
            sw.setBlockState(lootPos, ModBlocks.DOODLE_CHEST.getDefaultState());
            sw.spawnEntity(new ItemEntity(sw, lootPos.getX() + 0.5, lootPos.getY() + 1.2, lootPos.getZ() + 0.5,
                    new ItemStack(Items.DIAMOND, 3)));
            sw.spawnEntity(new ItemEntity(sw, lootPos.getX() + 0.5, lootPos.getY() + 1.2, lootPos.getZ() + 0.5,
                    new ItemStack(ModItems.LIVING_LEAD, 3)));
            sw.playSound(null, c, SoundEvents.ENTITY_SHEEP_SHEAR, SoundCategory.AMBIENT, 1.6f, 0.5f);
        }
    }

    // 6. SHREDDER: Slices 5 parallel trenches across the terrain!
    private static void tickShredder(ServerWorld sw, ServerPlayerEntity player) {
        if (shredderStripeIndex >= 5) return;
        int phaseTick = eventTicksElapsed % 70;
        int stripeOffset = (shredderStripeIndex - 2) * 3;
        int x = eventAnchor.getX() + stripeOffset;

        if (phaseTick < 40) {
            if (phaseTick % 5 == 0) {
                for (int dz = -9; dz <= 9; dz++) {
                    int y = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, eventAnchor.getZ() + dz);
                    sw.spawnParticles(ParticleTypes.SQUID_INK, x + 0.5, y + 0.3, eventAnchor.getZ() + dz + 0.5, 2, 0.05, 0.1, 0.05, 0.0);
                }
            }
        } else if (phaseTick == 40) {
            for (int dz = -9; dz <= 9; dz++) {
                int z = eventAnchor.getZ() + dz;
                int topY = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                for (int d = 0; d < 5; d++) {
                    BlockPos p = new BlockPos(x, topY - d, z);
                    if (isSafeToModify(sw, p)) sw.removeBlock(p, false);
                }
            }
            sw.playSound(null, new BlockPos(x, player.getBlockY(), eventAnchor.getZ()),
                    SoundEvents.ENTITY_SHEEP_SHEAR, SoundCategory.AMBIENT, 1.3f, 0.6f);
            shredderStripeIndex++;
        }
    }

    // 7. PAPER PLANES RAID: Swooping giant 3-block paper airplanes!
    private static void tickPaperPlanes(ServerWorld sw, ServerPlayerEntity player) {
        if (eventTicksElapsed % 55 == 10) {
            double angle = sw.random.nextDouble() * Math.PI * 2;
            double dist = 22.0;
            double sx = player.getX() + Math.cos(angle) * dist;
            double sz = player.getZ() + Math.sin(angle) * dist;
            double sy = player.getY() + 9.0 + sw.random.nextDouble() * 5.0;

            DoodlePlaneEntity plane = new DoodlePlaneEntity(ModEntities.DOODLE_PLANE, sw);
            plane.refreshPositionAndAngles(sx, sy, sz, 0, 0);
            plane.launchToward(player.getPos().add(0, 1.0, 0));
            sw.spawnEntity(plane);
            sw.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_PHANTOM_FLAP, SoundCategory.HOSTILE, 1.1f, 1.5f);
        }
    }

    // 8. PAGE FLIP: Sweeping white wave turns ground into graph paper + spawns "other artist's sketches"!
    private static void tickPageFlip(ServerWorld sw, ServerPlayerEntity player) {
        if (eventTicksElapsed == 1) {
            for (int dx = -12; dx <= 12; dx++) {
                for (int dz = -12; dz <= 12; dz++) {
                    if (dx * dx + dz * dz > 144) continue;
                    int x = eventAnchor.getX() + dx;
                    int z = eventAnchor.getZ() + dz;
                    int y = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                    BlockPos p = new BlockPos(x, y, z);
                    if (isSafeToModify(sw, p)) {
                        pageFlipOriginals.put(p, sw.getBlockState(p));
                        sw.setBlockState(p, ModBlocks.DOODLE_GRID_BLOCK.getDefaultState());
                    }
                }
            }
            // Spawn 3 random "other artist's sketches" (mini paper towers + loot + mobs)
            for (int i = 0; i < 3; i++) {
                int ox = eventAnchor.getX() + sw.random.nextInt(17) - 8;
                int oz = eventAnchor.getZ() + sw.random.nextInt(17) - 8;
                int oy = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, ox, oz);
                for (int y = 0; y < 4; y++) {
                    BlockPos tp = new BlockPos(ox, oy + y, oz);
                    if (sw.getBlockState(tp).isAir()) {
                        sw.setBlockState(tp, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        pageFlipStructures.add(tp);
                    }
                }
                sw.spawnEntity(new ItemEntity(sw, ox + 0.5, oy + 4.5, oz + 0.5,
                        new ItemStack(sw.random.nextBoolean() ? Items.IRON_INGOT : ModItems.LIVING_LEAD, 2)));

                DoodleMobEntity mob = new DoodleMobEntity(ModEntities.DOODLE_MOB, sw);
                mob.setVariant(sw.random.nextInt(3));
                mob.refreshPositionAndAngles(ox + 1.5, oy + 1, oz + 1.5, 0, 0);
                sw.spawnEntity(mob);
            }
            sw.playSound(null, eventAnchor, SoundEvents.ITEM_BOOK_PAGE_TURN, SoundCategory.AMBIENT, 1.5f, 0.7f);
        }
    }

    private static boolean isSafeToModify(ServerWorld sw, BlockPos pos) {
        BlockState st = sw.getBlockState(pos);
        if (st.isAir() || st.hasBlockEntity()) return false;
        return st.getHardness(sw, pos) >= 0.0f && !st.isOf(Blocks.BEDROCK) && !st.isOf(Blocks.END_PORTAL_FRAME);
    }
}
