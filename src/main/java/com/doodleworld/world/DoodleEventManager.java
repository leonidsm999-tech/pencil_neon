package com.doodleworld.world;

import com.doodleworld.block.DoodleInkBlock;
import com.doodleworld.block.DoodleStickerBlockEntity;
import com.doodleworld.block.DoodleThinWallBlock;
import com.doodleworld.entity.DoodleMobEntity;
import com.doodleworld.entity.DoodlePlaneEntity;
import com.doodleworld.network.EventVisualPayload;
import com.doodleworld.registry.ModBlocks;
import com.doodleworld.registry.ModEntities;
import com.doodleworld.registry.ModItems;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.DustParticleEffect;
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
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import org.joml.Vector3f;

import java.util.*;

public class DoodleEventManager {
    public enum EventType {
        EDITOR_ERASER("editor_eraser", "Правки редактора (Гигантский ластик!)", 360, BossBar.Color.WHITE),
        DRAFT_REVOLT("draft_revolt", "Бунт черновика!", 600, BossBar.Color.PURPLE),
        GIANT_PENCIL("giant_pencil", "Гигантский карандаш с неба!", 500, BossBar.Color.YELLOW),
        INK_FLOOD("ink_flood", "Заливка из Paint (Чернильный потоп!)", 560, BossBar.Color.BLUE),
        SCISSORS("scissors", "Ножницы (Вырезание куска мира!)", 260, BossBar.Color.RED),
        SHREDDER("shredder", "Шредер (Бумагорезка!)", 420, BossBar.Color.RED),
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
    private static final DustParticleEffect WHITE_DOT = new DustParticleEffect(new Vector3f(0.98f, 0.98f, 0.98f), 1.4f);

    private static EventType activeEvent = null;
    private static int eventTicksLeft = 0;
    private static int eventTicksElapsed = 0;
    private static int cooldownTicks = 20 * 60 * 6;

    private static ServerWorld activeWorld = null;
    private static BlockPos eventAnchor = BlockPos.ORIGIN;
    private static final Set<BlockPos> inkBlocksPlaced = new LinkedHashSet<>();
    private static final Map<BlockPos, BlockState> pageFlipOriginals = new LinkedHashMap<>();
    private static final List<BlockPos> pageFlipStructures = new ArrayList<>();
    private static final List<FallingBlockEntity> levitatingBlocks = new ArrayList<>();
    private static boolean scissorsCutDone = false;
    private static int shredderStripeIndex = 0;
    private static Vec3d giantPencilPos = Vec3d.ZERO;

    static {
        EVENT_BAR.setVisible(false);
    }

    public static void registerInkBlock(BlockPos pos) {
        if (activeEvent == EventType.INK_FLOOD) {
            inkBlocksPlaced.add(pos.toImmutable());
        }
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
                cooldownTicks = 20 * 60 * 7;
                ServerPlayerEntity target = players.get(server.getOverworld().random.nextInt(players.size()));
                EventType[] vals = EventType.values();
                startEvent(target.getServerWorld(), target, vals[target.getRandom().nextInt(vals.length)]);
            }
            return;
        }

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

    private static void broadcastVisual(ServerWorld sw, int kind, double x, double y, double z, float progress, float scale) {
        EventVisualPayload pkt = new EventVisualPayload(kind, x, y, z, progress, scale);
        for (ServerPlayerEntity p : sw.getPlayers()) {
            ServerPlayNetworking.send(p, pkt);
        }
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
        giantPencilPos = player.getPos().add(4, 0, 4);
        inkBlocksPlaced.clear();
        pageFlipOriginals.clear();
        pageFlipStructures.clear();
        levitatingBlocks.clear();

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

        if (activeWorld != null) {
            broadcastVisual(activeWorld, EventVisualPayload.NONE, 0, 0, 0, 0, 1);
        }

        // Clean up flowing Ink Flood blocks and leave Living Lead behind
        if (activeEvent == EventType.INK_FLOOD && activeWorld != null) {
            int dropped = 0;
            for (BlockPos p : inkBlocksPlaced) {
                if (activeWorld.getBlockState(p).isOf(ModBlocks.DOODLE_INK)) {
                    activeWorld.setBlockState(p, Blocks.AIR.getDefaultState());
                    if (dropped < 6 && activeWorld.random.nextFloat() < 0.03f) {
                        activeWorld.spawnEntity(new ItemEntity(activeWorld, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5,
                                new ItemStack(ModItems.LIVING_LEAD, 1)));
                        dropped++;
                    }
                }
            }
            inkBlocksPlaced.clear();
        }

        // Restore Page Flip terrain & release levitating blocks
        if (activeEvent == EventType.PAGE_FLIP && activeWorld != null) {
            for (FallingBlockEntity fb : levitatingBlocks) {
                if (fb.isAlive()) fb.discard();
            }
            levitatingBlocks.clear();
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

    // 1. EDITOR'S ERASER: Giant 3D textured eraser sweeps across, erasing 21 blocks wide & 5-6 blocks deep (NO iron/lead drops!)
    private static void tickEditorEraser(ServerWorld sw, ServerPlayerEntity player) {
        double progress = (double) eventTicksElapsed / activeEvent.durationTicks;
        double sweepX = eventAnchor.getX() - 18.0 + progress * 36.0;
        int sx = (int) Math.round(sweepX);
        int centerTopY = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, sx, eventAnchor.getZ());

        // Render giant 3D textured eraser on clients!
        broadcastVisual(sw, EventVisualPayload.GIANT_ERASER, sweepX, centerTopY, eventAnchor.getZ(), (float) progress, 1.0f);

        if (eventTicksElapsed % 4 != 0) return;
        var crumbs = new BlockStateParticleEffect(ParticleTypes.FALLING_DUST, Blocks.WHITE_CONCRETE.getDefaultState());

        for (int dz = -10; dz <= 10; dz++) {
            int z = eventAnchor.getZ() + dz;
            int topY = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, sx, z) - 1;
            if (dz % 2 == 0) {
                sw.spawnParticles(crumbs, sx + 0.5, topY + 1.8, z + 0.5, 4, 0.4, 0.7, 0.4, 0.03);
            }
            // Erase 5-6 blocks deep cleanly without dropping random loot!
            for (int depth = 0; depth < 6; depth++) {
                BlockPos p = new BlockPos(sx, topY - depth, z);
                if (isSafeToModify(sw, p)) {
                    sw.setBlockState(p, Blocks.AIR.getDefaultState());
                }
            }
        }
        sw.playSound(null, new BlockPos(sx, centerTopY, eventAnchor.getZ()),
                SoundEvents.BLOCK_WOOL_BREAK, SoundCategory.AMBIENT, 0.8f, 0.65f);
    }

    // 2. DRAFT REVOLT (Reworked!): Placed doodle blocks pop to life as mobs, sticker chests sneeze,
    //    and rebel mobs leave behind temporary thin paper walls!
    private static void tickDraftRevolt(ServerWorld sw, ServerPlayerEntity player) {
        // Sticker chests sneeze 1 item upward with message
        if (eventTicksElapsed % 80 == 15) {
            BlockPos center = player.getBlockPos();
            for (BlockPos p : BlockPos.iterateOutwards(center, 12, 5, 12)) {
                if (sw.getBlockEntity(p) instanceof DoodleStickerBlockEntity sticker && sticker.isStorageType()) {
                    for (int slot = 0; slot < sticker.size(); slot++) {
                        ItemStack st = sticker.getStack(slot);
                        if (!st.isEmpty()) {
                            ItemStack popped = st.split(1);
                            sticker.markDirty();
                            ItemEntity ie = new ItemEntity(sw, p.getX() + 0.5, p.getY() + 0.7, p.getZ() + 0.5, popped);
                            ie.setVelocity((sw.random.nextDouble() - 0.5) * 0.28, 0.4, (sw.random.nextDouble() - 0.5) * 0.28);
                            sw.spawnEntity(ie);
                            sw.playSound(null, p, SoundEvents.ENTITY_PANDA_SNEEZE, SoundCategory.BLOCKS, 0.9f, 1.35f);
                            player.sendMessage(Text.literal("Нарисованный сундук чихнул предметом!").formatted(Formatting.LIGHT_PURPLE), true);
                            break;
                        }
                    }
                }
            }
        }

        // Nearby placed doodle blocks come alive as rebellious doodle mobs!
        if (eventTicksElapsed % 90 == 30) {
            BlockPos center = player.getBlockPos();
            boolean animatedBlock = false;
            for (int attempt = 0; attempt < 20; attempt++) {
                BlockPos p = center.add(sw.random.nextInt(17) - 8, sw.random.nextInt(7) - 2, sw.random.nextInt(17) - 8);
                if (sw.getBlockState(p).isOf(ModBlocks.DOODLE_BLOCK)) {
                    sw.removeBlock(p, false);
                    sw.spawnParticles(ParticleTypes.CLOUD, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 12, 0.3, 0.3, 0.3, 0.04);
                    Vec3d safe = SafeSpawnHelper.findSafeSpawnPos(sw, p.getX() + 0.5, p.getZ() + 0.5, p.getY());
                    DoodleMobEntity mob = new DoodleMobEntity(ModEntities.DOODLE_MOB, sw);
                    mob.setVariant(sw.random.nextInt(3));
                    mob.refreshPositionAndAngles(safe.x, safe.y, safe.z, 0, 0);
                    sw.spawnEntity(mob);
                    animatedBlock = true;
                    break;
                }
            }
            if (!animatedBlock) {
                double ang = sw.random.nextDouble() * Math.PI * 2;
                Vec3d safe = SafeSpawnHelper.findSafeSpawnPos(sw, player.getX() + Math.cos(ang) * 9, player.getZ() + Math.sin(ang) * 9, player.getBlockY());
                DoodleMobEntity mob = new DoodleMobEntity(ModEntities.DOODLE_MOB, sw);
                mob.setVariant(sw.random.nextInt(3));
                mob.refreshPositionAndAngles(safe.x, safe.y, safe.z, 0, 0);
                sw.spawnEntity(mob);
            }
        }

        // Rebel mobs drop temporary thin paper shield walls (5 sec) near the player instead of permanent ugly walls!
        if (eventTicksElapsed % 65 == 45) {
            Direction dir = player.getHorizontalFacing();
            Direction side = dir.rotateYClockwise();
            BlockPos ahead = player.getBlockPos().offset(dir, 3);
            var wallState = ModBlocks.DOODLE_THIN_WALL.getDefaultState().with(DoodleThinWallBlock.FACING, dir.getOpposite());
            for (int s = -1; s <= 1; s++) {
                for (int y = 0; y <= 1; y++) {
                    CombatGestureHandler.placeTempBlock(sw, ahead.offset(side, s).up(y), wallState, 100);
                }
            }
            sw.playSound(null, ahead, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundCategory.HOSTILE, 0.8f, 1.3f);
        }
    }

    // 3. GIANT PENCIL: Visible 3D giant pencil in the sky drawing walls, dropping anvils, spawning NEW Sketch Boss (Variant 3)!
    private static void tickGiantPencil(ServerWorld sw, ServerPlayerEntity player) {
        // Move the giant pencil tip smoothly around the player
        double angle = eventTicksElapsed * 0.06;
        double tx = player.getX() + Math.cos(angle) * 6.5;
        double tz = player.getZ() + Math.sin(angle) * 6.5;
        int ty = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(tx), (int) Math.floor(tz));
        giantPencilPos = new Vec3d(tx, ty, tz);

        broadcastVisual(sw, EventVisualPayload.GIANT_PENCIL, tx, ty, tz, (float) eventTicksElapsed / activeEvent.durationTicks, 1.0f);

        if (eventTicksElapsed % 16 == 0) {
            BlockPos bp = BlockPos.ofFloored(tx, ty, tz);
            for (int y = 0; y < 3; y++) {
                if (sw.getBlockState(bp.up(y)).isAir()) {
                    sw.setBlockState(bp.up(y), ModBlocks.DOODLE_BLOCK.getDefaultState());
                }
            }
            sw.spawnParticles(ParticleTypes.SQUID_INK, tx, ty + 2.5, tz, 10, 0.4, 0.6, 0.4, 0.04);
            sw.playSound(null, bp, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundCategory.HOSTILE, 0.9f, 0.75f);
        }

        if (eventTicksElapsed % 50 == 0) {
            BlockPos drop = player.getBlockPos().add(sw.random.nextInt(9) - 4, 14, sw.random.nextInt(9) - 4);
            FallingBlockEntity.spawnFromBlock(sw, drop, Blocks.ANVIL.getDefaultState());
        }

        if (eventTicksLeft == 40) {
            // Spawn the unique Variant 3 Sketch Boss safely on the surface!
            Vec3d safe = SafeSpawnHelper.findSafeSpawnPos(sw, tx, tz, ty);
            DoodleMobEntity boss = new DoodleMobEntity(ModEntities.DOODLE_MOB, sw);
            boss.setVariant(3); // New custom Sketch Boss model & stats!
            boss.setCustomName(Text.literal("Главный Черновик").formatted(Formatting.RED, Formatting.BOLD));
            boss.setCustomNameVisible(true);
            boss.refreshPositionAndAngles(safe.x, safe.y, safe.z, 0, 0);
            sw.spawnEntity(boss);
            player.sendMessage(Text.literal("Гигантский карандаш нарисовал босса: Главный Черновик!").formatted(Formatting.RED, Formatting.BOLD), true);
        }
    }

    // 4. INK FLOOD: Drops ink sources that physically FLOW downhill & spread like real water!
    private static void tickInkFlood(ServerWorld sw, ServerPlayerEntity player) {
        if (eventTicksElapsed == 1 || (eventTicksElapsed % 50 == 0 && eventTicksElapsed < 260)) {
            int ox = eventAnchor.getX() + (eventTicksElapsed == 1 ? 0 : sw.random.nextInt(13) - 6);
            int oz = eventAnchor.getZ() + (eventTicksElapsed == 1 ? 0 : sw.random.nextInt(13) - 6);
            int oy = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, ox, oz);
            BlockPos src = new BlockPos(ox, oy, oz);
            if (sw.getBlockState(src).isAir() || sw.getBlockState(src).isReplaceable()) {
                sw.setBlockState(src, ModBlocks.DOODLE_INK.getDefaultState().with(DoodleInkBlock.LEVEL, 0));
                inkBlocksPlaced.add(src);
                sw.playSound(null, src, SoundEvents.ITEM_BUCKET_EMPTY, SoundCategory.AMBIENT, 1.2f, 0.7f);
            }
        }
        if (eventTicksElapsed % 110 == 40) {
            Vec3d safe = SafeSpawnHelper.findSafeSpawnPos(sw,
                    eventAnchor.getX() + sw.random.nextInt(12) - 6,
                    eventAnchor.getZ() + sw.random.nextInt(12) - 6,
                    eventAnchor.getY());
            DoodleMobEntity mob = new DoodleMobEntity(ModEntities.DOODLE_MOB, sw);
            mob.setVariant(1 + sw.random.nextInt(2));
            mob.refreshPositionAndAngles(safe.x, safe.y, safe.z, 0, 0);
            sw.spawnEntity(mob);
        }
    }

    // 5. SCISSORS: 13x13 WHITE dotted outline -> cuts ALL THE WAY to bottom of world & lifts island!
    private static void tickScissors(ServerWorld sw, ServerPlayerEntity player) {
        BlockPos c = eventAnchor;
        int half = 6; // 13x13 area!
        if (!scissorsCutDone && eventTicksElapsed < 70) {
            broadcastVisual(sw, EventVisualPayload.SCISSORS_BOX, c.getX() + 0.5, c.getY(), c.getZ() + 0.5,
                    eventTicksElapsed / 70.0f, half);
            if (eventTicksElapsed % 8 == 0) {
                for (int i = -half; i <= half; i += 2) {
                    sw.spawnParticles(WHITE_DOT, c.getX() + i + 0.5, c.getY() + 0.3, c.getZ() - half - 0.5, 1, 0, 0, 0, 0);
                    sw.spawnParticles(WHITE_DOT, c.getX() + i + 0.5, c.getY() + 0.3, c.getZ() + half + 0.5, 1, 0, 0, 0, 0);
                    sw.spawnParticles(WHITE_DOT, c.getX() - half - 0.5, c.getY() + 0.3, c.getZ() + i + 0.5, 1, 0, 0, 0, 0);
                    sw.spawnParticles(WHITE_DOT, c.getX() + half + 0.5, c.getY() + 0.3, c.getZ() + i + 0.5, 1, 0, 0, 0, 0);
                }
                sw.playSound(null, c, SoundEvents.ENTITY_SHEEP_SHEAR, SoundCategory.AMBIENT, 1.1f, 0.8f);
            }
            return;
        }

        if (!scissorsCutDone) {
            scissorsCutDone = true;
            broadcastVisual(sw, EventVisualPayload.NONE, 0, 0, 0, 0, 1);
            int liftY = 10;
            int minY = sw.getBottomY() + 1;

            for (int dx = -half; dx <= half; dx++) {
                for (int dz = -half; dz <= half; dz++) {
                    int topY = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, c.getX() + dx, c.getZ() + dz) - 1;
                    // Copy top 6 layers up into the floating island
                    for (int dy = -5; dy <= 0; dy++) {
                        BlockPos src = new BlockPos(c.getX() + dx, topY + dy, c.getZ() + dz);
                        BlockPos dst = src.up(liftY);
                        if (isSafeToModify(sw, src)) {
                            BlockState st = sw.getBlockState(src);
                            boolean isBorder = Math.abs(dx) == half || Math.abs(dz) == half;
                            sw.setBlockState(dst, isBorder ? ModBlocks.DOODLE_BLOCK.getDefaultState() : st);
                        }
                    }
                    // Cut ALL THE WAY DOWN to the bottom of the world!
                    for (int y = topY; y >= minY; y--) {
                        BlockPos pit = new BlockPos(c.getX() + dx, y, c.getZ() + dz);
                        if (isSafeToModify(sw, pit)) {
                            sw.setBlockState(pit, Blocks.AIR.getDefaultState());
                        }
                    }
                }
            }
            int centerTop = c.getY() + liftY;
            BlockPos lootPos = new BlockPos(c.getX(), centerTop + 1, c.getZ());
            sw.setBlockState(lootPos, ModBlocks.DOODLE_CHEST.getDefaultState());
            sw.spawnEntity(new ItemEntity(sw, lootPos.getX() + 0.5, lootPos.getY() + 1.2, lootPos.getZ() + 0.5,
                    new ItemStack(Items.DIAMOND, 4)));
            sw.spawnEntity(new ItemEntity(sw, lootPos.getX() + 0.5, lootPos.getY() + 1.2, lootPos.getZ() + 0.5,
                    new ItemStack(ModItems.LIVING_LEAD, 4)));
            sw.playSound(null, c, SoundEvents.ENTITY_SHEEP_SHEAR, SoundCategory.AMBIENT, 1.8f, 0.5f);
        }
    }

    // 6. SHREDDER: 5 parallel WHITE dotted lines that slice ALL THE WAY to the bottom of the world!
    private static void tickShredder(ServerWorld sw, ServerPlayerEntity player) {
        if (shredderStripeIndex >= 5) return;
        int phaseTick = eventTicksElapsed % 75;
        int stripeOffset = (shredderStripeIndex - 2) * 4;
        int x = eventAnchor.getX() + stripeOffset;
        int halfLen = 14; // 29 blocks long!

        if (phaseTick < 45) {
            broadcastVisual(sw, EventVisualPayload.SHREDDER_LINE, x + 0.5, eventAnchor.getY(), eventAnchor.getZ() + 0.5,
                    phaseTick / 45.0f, halfLen);
            if (phaseTick % 6 == 0) {
                for (int dz = -halfLen; dz <= halfLen; dz += 3) {
                    int y = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, eventAnchor.getZ() + dz);
                    sw.spawnParticles(WHITE_DOT, x + 0.5, y + 0.3, eventAnchor.getZ() + dz + 0.5, 1, 0, 0, 0, 0);
                }
            }
        } else if (phaseTick == 45) {
            int minY = sw.getBottomY() + 1;
            for (int dz = -halfLen; dz <= halfLen; dz++) {
                int z = eventAnchor.getZ() + dz;
                int topY = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                for (int y = topY; y >= minY; y--) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (isSafeToModify(sw, p)) {
                        sw.setBlockState(p, Blocks.AIR.getDefaultState());
                    }
                }
            }
            sw.playSound(null, new BlockPos(x, player.getBlockY(), eventAnchor.getZ()),
                    SoundEvents.ENTITY_SHEEP_SHEAR, SoundCategory.AMBIENT, 1.5f, 0.55f);
            shredderStripeIndex++;
            if (shredderStripeIndex >= 5) {
                broadcastVisual(sw, EventVisualPayload.NONE, 0, 0, 0, 0, 1);
            }
        }
    }

    // 7. PAPER PLANES RAID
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

    // 8. PAGE FLIP: Huge 48x48 scale + real curving 3D notebook page animation + LEVITATING blocks!
    private static void tickPageFlip(ServerWorld sw, ServerPlayerEntity player) {
        int radius = 24; // 48x48 massive scale!

        // First 45 ticks: giant white page sweeps & flips across the sky!
        if (eventTicksElapsed <= 45) {
            broadcastVisual(sw, EventVisualPayload.PAGE_FLIP, eventAnchor.getX(), eventAnchor.getY() + 2, eventAnchor.getZ(),
                    eventTicksElapsed / 45.0f, radius);
        } else if (eventTicksLeft <= 45) {
            // Last 45 ticks: page flips back!
            broadcastVisual(sw, EventVisualPayload.PAGE_FLIP, eventAnchor.getX(), eventAnchor.getY() + 2, eventAnchor.getZ(),
                    eventTicksLeft / 45.0f, radius);
        } else if (eventTicksElapsed == 46) {
            broadcastVisual(sw, EventVisualPayload.NONE, 0, 0, 0, 0, 1);
        }

        // At tick 22 (mid-flip), transform terrain to graph paper + spawn sketches + lift levitating blocks!
        if (eventTicksElapsed == 22) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dz * dz > radius * radius) continue;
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

            // Spawn 16 levitating blocks bobbing in midair!
            for (int i = 0; i < 16; i++) {
                int lx = eventAnchor.getX() + sw.random.nextInt(33) - 16;
                int lz = eventAnchor.getZ() + sw.random.nextInt(33) - 16;
                int ly = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, lx, lz);
                BlockPos lp = new BlockPos(lx, ly + 2 + sw.random.nextInt(4), lz);
                BlockState st = sw.random.nextBoolean() ? ModBlocks.DOODLE_BLOCK.getDefaultState() : ModBlocks.DOODLE_GRID_BLOCK.getDefaultState();
                FallingBlockEntity fb = FallingBlockEntity.spawnFromBlock(sw, lp, st);
                if (fb != null) {
                    fb.setNoGravity(true);
                    fb.dropItem = false;
                    levitatingBlocks.add(fb);
                }
            }

            // Spawn 6 "other artist's sketches" (towers, loot, safely spawned mobs)
            for (int i = 0; i < 6; i++) {
                int ox = eventAnchor.getX() + sw.random.nextInt(33) - 16;
                int oz = eventAnchor.getZ() + sw.random.nextInt(33) - 16;
                int oy = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, ox, oz);
                int h = 4 + sw.random.nextInt(4);
                for (int y = 0; y < h; y++) {
                    BlockPos tp = new BlockPos(ox, oy + y, oz);
                    if (sw.getBlockState(tp).isAir()) {
                        sw.setBlockState(tp, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        pageFlipStructures.add(tp);
                    }
                }
                sw.spawnEntity(new ItemEntity(sw, ox + 0.5, oy + h + 0.5, oz + 0.5,
                        new ItemStack(sw.random.nextBoolean() ? Items.IRON_INGOT : ModItems.LIVING_LEAD, 2)));

                Vec3d safe = SafeSpawnHelper.findSafeSpawnPos(sw, ox + 2, oz + 2, oy);
                DoodleMobEntity mob = new DoodleMobEntity(ModEntities.DOODLE_MOB, sw);
                mob.setVariant(sw.random.nextInt(3));
                mob.refreshPositionAndAngles(safe.x, safe.y, safe.z, 0, 0);
                sw.spawnEntity(mob);
            }
            sw.playSound(null, eventAnchor, SoundEvents.ITEM_BOOK_PAGE_TURN, SoundCategory.AMBIENT, 1.8f, 0.65f);
        }

        // Gently bob all levitating blocks in midair!
        for (int i = 0; i < levitatingBlocks.size(); i++) {
            FallingBlockEntity fb = levitatingBlocks.get(i);
            if (fb.isAlive()) {
                fb.timeFalling = 1; // Prevent auto-despawn
                double bob = Math.sin(eventTicksElapsed * 0.1 + i * 0.9) * 0.05;
                fb.setVelocity(0.0, bob, 0.0);
                fb.velocityModified = true;
            }
        }
    }

    private static boolean isSafeToModify(ServerWorld sw, BlockPos pos) {
        BlockState st = sw.getBlockState(pos);
        if (st.isAir() || st.hasBlockEntity()) return false;
        return st.getHardness(sw, pos) >= 0.0f && !st.isOf(Blocks.BEDROCK) && !st.isOf(Blocks.END_PORTAL_FRAME);
    }
}
