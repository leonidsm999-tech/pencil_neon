package com.doodleworld.world;

import com.doodleworld.api.SketchResult;
import com.doodleworld.registry.ModBlocks;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Random;

public class DoodleStructureBuilder {
    public static void build(ServerWorld world, ServerPlayerEntity player, SketchResult res, byte[] pngBytes) {
        Direction facing = player.getHorizontalFacing();
        BlockPos origin = player.getBlockPos().offset(facing, 3);
        buildAt(world, player, origin, res, pngBytes, false, -1, 3.0f);
    }

    public static void buildAt(ServerWorld world, ServerPlayerEntity player, BlockPos rawOrigin, SketchResult res, byte[] pngBytes) {
        buildAt(world, player, rawOrigin, res, pngBytes, false, -1, 3.0f);
    }

    public static void buildAt(ServerWorld world, ServerPlayerEntity player, BlockPos rawOrigin, SketchResult res, byte[] pngBytes, boolean lookingDown) {
        buildAt(world, player, rawOrigin, res, pngBytes, lookingDown, -1, 3.0f);
    }

    public static void buildAt(ServerWorld world, ServerPlayerEntity player, BlockPos rawOrigin, SketchResult res,
                               byte[] pngBytes, boolean lookingDown, int faceOrdinal, float drawnBlocksSpan) {
        Direction facing = player.getHorizontalFacing();
        Random rand = new Random();
        int q = res.quality();
        // Scale factor from the player's actual drawn size in the world (~3 blocks = 1.0x, tiny = 0.6x, huge = 2.2x)
        float sizeMult = Math.max(0.6f, Math.min(2.2f, (drawnBlocksSpan > 0.1f ? drawnBlocksSpan : 3.0f) / 3.0f));
        BlockPos groundOrigin = snapToGround(world, rawOrigin);

        switch (res.structType()) {
            case "block" -> buildPlainBlock(world, rawOrigin, facing, drawnBlocksSpan);
            case "house" -> buildHouse(world, groundOrigin, facing, q, sizeMult, rand);
            case "tower" -> buildTower(world, groundOrigin, facing, res.height(), q, sizeMult);
            case "bridge" -> {
                double horizDist = Math.hypot(rawOrigin.getX() - player.getX(), rawOrigin.getZ() - player.getZ());
                boolean underFeet = rawOrigin.getY() <= player.getBlockY() + 1 || horizDist < 3.5;
                BlockPos bridgeStart = underFeet ? player.getBlockPos() : rawOrigin;
                int baseLen = Math.max(res.width() + 3, 10);
                buildBridge(world, bridgeStart, facing, Math.max(6, Math.min(28, Math.round(baseLen * sizeMult))), q);
            }
            case "castle" -> buildCastle(world, groundOrigin, facing, q, sizeMult);
            case "pyramid" -> buildPyramid(world, groundOrigin, facing, q, sizeMult);
            case "arch" -> buildArch(world, groundOrigin, facing, q, sizeMult);
            case "gazebo" -> buildGazebo(world, groundOrigin, facing, q, sizeMult);
            case "stairs" -> {
                double horizDist = Math.hypot(rawOrigin.getX() - player.getX(), rawOrigin.getZ() - player.getZ());
                BlockPos start = (lookingDown || horizDist < 3.5) ? player.getBlockPos().offset(facing, 1) : groundOrigin;
                int steps = Math.max(4, Math.min(18, Math.round(Math.max(res.height() + 2, 7) * sizeMult)));
                if (lookingDown) {
                    buildStairsDown(world, start, facing, steps, q);
                } else {
                    buildStairs(world, start, facing, steps, q);
                }
            }
            case "well" -> buildWell(world, groundOrigin, facing, q);
            case "tree" -> buildTree(world, groundOrigin, q, sizeMult);
            case "fence" -> buildFence(world, groundOrigin, facing, Math.max(5, Math.min(21, Math.round(9 * sizeMult))));
            case "wall" -> buildWall(world, groundOrigin, facing,
                    Math.max(5, Math.min(21, Math.round(Math.max(res.width() + 2, 9) * sizeMult))),
                    Math.max(3, Math.min(10, Math.round(Math.max(res.height(), 4) * sizeMult))), q, rand);
            case "door_tunnel" -> buildDoorTunnel(world, rawOrigin, facing, faceOrdinal);
            case "ladder" -> {
                int len = Math.max(5, Math.min(20, Math.round(Math.max(res.height(), 7) * sizeMult)));
                if (lookingDown) {
                    BlockPos start = player.getBlockPos().offset(facing, 1);
                    buildLadderDown(world, start, facing, len);
                } else {
                    buildLadder(world, rawOrigin, facing, len);
                }
            }
            default -> extrude2DSketch(world, groundOrigin, facing, pngBytes, q, sizeMult);
        }
    }

    private static BlockPos snapToGround(ServerWorld world, BlockPos pos) {
        BlockPos cur = pos;
        for (int i = 0; i < 16; i++) {
            if (!world.getBlockState(cur.down()).isAir() && !world.getBlockState(cur.down()).isReplaceable()) {
                return cur;
            }
            cur = cur.down();
        }
        return pos;
    }

    // Plain block (1x1x1 for small square, or 2x2x2..5x5x5 cube if drawn larger!)
    private static void buildPlainBlock(ServerWorld world, BlockPos origin, Direction facing, float drawnBlocksSpan) {
        if (drawnBlocksSpan < 2.2f) {
            world.setBlockState(origin, ModBlocks.DOODLE_BLOCK.getDefaultState());
            return;
        }
        int dim = Math.max(2, Math.min(5, Math.round(drawnBlocksSpan / 1.8f)));
        int half = dim / 2;
        BlockPos base = snapToGround(world, origin);
        for (int x = -half; x < dim - half; x++) {
            for (int z = -half; z < dim - half; z++) {
                for (int y = 0; y < dim; y++) {
                    world.setBlockState(base.add(x, y, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                }
            }
        }
    }

    private static void buildHouse(ServerWorld world, BlockPos origin, Direction facing, int q, float sizeMult, Random rand) {
        int baseSize = (q >= 8) ? 9 : (q >= 4 ? 7 : 5);
        int size = Math.max(5, Math.min(15, Math.round(baseSize * sizeMult))) | 1; // Always odd so door is centered
        int baseWallH = (q >= 8) ? 8 : (q >= 4 ? 4 : 3);
        int wallH = Math.max(3, Math.min(11, Math.round(baseWallH * Math.min(1.5f, sizeMult))));
        int half = size / 2;
        BlockPos center = origin.offset(facing, half + 1);

        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                world.setBlockState(center.add(x, -1, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                boolean isEdge = Math.abs(x) == half || Math.abs(z) == half;
                boolean isCorner = Math.abs(x) == half && Math.abs(z) == half;

                for (int y = 0; y < wallH; y++) {
                    BlockPos p = center.add(x, y, z);
                    if (isEdge) {
                        if (q <= 3 && !isCorner && rand.nextFloat() < 0.16f) continue;
                        boolean winFloor1 = (y == 1 || (wallH >= 7 && y == 2)) && !isCorner && (Math.abs(x) == 2 || Math.abs(z) == 2 || (size <= 7 && (Math.abs(x) == 1 || Math.abs(z) == 1)));
                        boolean winFloor2 = (wallH >= 7) && (y == 5 || y == 6) && !isCorner && (Math.abs(x) == 2 || Math.abs(z) == 2 || x == 0 || z == 0);
                        if ((winFloor1 || winFloor2) && q >= 4) {
                            world.setBlockState(p, ModBlocks.DOODLE_GLASS.getDefaultState());
                        } else {
                            world.setBlockState(p, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        }
                    } else {
                        if (wallH >= 7 && y == 4 && !(x == half - 1 && z <= 0)) {
                            world.setBlockState(p, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        } else {
                            world.setBlockState(p, Blocks.AIR.getDefaultState());
                        }
                    }
                }
            }
        }

        int roofSpan = (q >= 4) ? half + 1 : half;
        for (int layer = 0; layer <= roofSpan; layer++) {
            int span = roofSpan - layer;
            int shift = (q <= 3 && layer == roofSpan) ? 1 : 0;
            for (int x = -span; x <= span; x++) {
                for (int z = -roofSpan; z <= roofSpan; z++) {
                    world.setBlockState(center.add(x + shift, wallH + layer, z), ModBlocks.DOODLE_ROOF.getDefaultState());
                }
            }
        }

        if (q >= 8 || wallH >= 7) {
            for (int y = wallH; y <= wallH + roofSpan + 2; y++) {
                world.setBlockState(center.add(half - 1, y, half - 1), ModBlocks.DOODLE_BLOCK.getDefaultState());
            }
            for (int y = 0; y <= 4; y++) {
                world.setBlockState(center.add(half - 1, y, 0), Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, Direction.WEST));
            }
            Direction front = facing.getOpposite();
            Direction side = facing.rotateYClockwise();
            for (int s = -2; s <= 2; s++) {
                BlockPos porch = center.offset(front, half + 1).offset(side, s);
                world.setBlockState(porch.down(), ModBlocks.DOODLE_BLOCK.getDefaultState());
                world.setBlockState(porch.offset(front, 1).down(), ModBlocks.DOODLE_BLOCK.getDefaultState());
                if (Math.abs(s) == 2) {
                    world.setBlockState(porch.offset(front, 1), ModBlocks.DOODLE_FENCE.getDefaultState());
                    world.setBlockState(porch.offset(front, 1).up(), ModBlocks.DOODLE_FENCE.getDefaultState());
                    world.setBlockState(porch.offset(front, 1).up(2), ModBlocks.DOODLE_ROOF.getDefaultState());
                }
            }
        }

        BlockPos doorPos = center.offset(facing.getOpposite(), half);
        world.setBlockState(doorPos, ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, facing)
                .with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        world.setBlockState(doorPos.up(), ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, facing)
                .with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static void buildTower(ServerWorld world, BlockPos origin, Direction facing, int h, int q, float sizeMult) {
        int baseR = (q >= 8) ? 3 : (q >= 4 ? 2 : 1);
        int r = Math.max(1, Math.min(4, Math.round(baseR * Math.min(1.4f, sizeMult))));
        int baseH = (q >= 8) ? Math.max(h, 13) : (q >= 4 ? Math.max(h, 9) : Math.max(h, 6));
        int height = Math.max(5, Math.min(24, Math.round(baseH * sizeMult)));
        BlockPos center = origin.offset(facing, r + 1);

        for (int y = -1; y < height; y++) {
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    BlockPos p = center.add(x, y, z);
                    if (y == -1) {
                        world.setBlockState(p, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        continue;
                    }
                    boolean isCorner = Math.abs(x) == r && Math.abs(z) == r;
                    boolean isEdge = Math.abs(x) == r || Math.abs(z) == r;
                    if (isEdge) {
                        if (q >= 4 && (y % 4 == 2) && !isCorner && (x == 0 || z == 0)) {
                            world.setBlockState(p, ModBlocks.DOODLE_GLASS.getDefaultState());
                        } else {
                            world.setBlockState(p, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        }
                    } else {
                        if (q >= 8 && y > 0 && y % 5 == 0 && !(x == 0 && z == 0)) {
                            world.setBlockState(p, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        } else {
                            world.setBlockState(p, Blocks.AIR.getDefaultState());
                        }
                    }
                }
            }
        }

        int topR = (q >= 4) ? r + 1 : r;
        for (int x = -topR; x <= topR; x++) {
            for (int z = -topR; z <= topR; z++) {
                boolean isOuter = Math.abs(x) == topR || Math.abs(z) == topR;
                if (!(x == 0 && z == 0)) {
                    world.setBlockState(center.add(x, height, z), ModBlocks.DOODLE_ROOF.getDefaultState());
                }
                if (isOuter && q >= 4) {
                    world.setBlockState(center.add(x, height + 1, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                    if ((Math.abs(x) + Math.abs(z)) % 2 == 0) {
                        world.setBlockState(center.add(x, height + 2, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                    }
                }
            }
        }

        if (q >= 8) {
            for (int layer = 0; layer <= topR; layer++) {
                int span = topR - layer;
                for (int x = -span; x <= span; x++) {
                    for (int z = -span; z <= span; z++) {
                        if (Math.abs(x) == span || Math.abs(z) == span) {
                            world.setBlockState(center.add(x, height + 3 + layer * 2, z), ModBlocks.DOODLE_ROOF.getDefaultState());
                            world.setBlockState(center.add(x, height + 4 + layer * 2, z), ModBlocks.DOODLE_ROOF.getDefaultState());
                        }
                    }
                }
            }
        }

        BlockPos doorPos = center.offset(facing.getOpposite(), r);
        world.setBlockState(doorPos, ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, facing)
                .with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        world.setBlockState(doorPos.up(), ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, facing)
                .with(DoorBlock.HALF, DoubleBlockHalf.UPPER));

        BlockPos ladderCol = center.offset(facing, Math.max(0, r - 1));
        for (int y = 0; y <= height; y++) {
            world.setBlockState(ladderCol.up(y), Blocks.LADDER.getDefaultState()
                    .with(LadderBlock.FACING, facing.getOpposite()));
        }
    }

    private static void buildBridge(ServerWorld world, BlockPos origin, Direction facing, int length, int q) {
        Direction side = facing.rotateYClockwise();

        if (q <= 3) {
            int len = Math.max(6, length);
            for (int i = 0; i < len; i++) {
                BlockPos deck = origin.offset(facing, i).down();
                for (int s = -1; s <= 1; s++) {
                    world.setBlockState(deck.offset(side, s), ModBlocks.DOODLE_BLOCK.getDefaultState());
                }
            }
            return;
        }

        int len = (q >= 8) ? Math.max(14, length + 4) : Math.max(9, length);
        int halfW = (q >= 8) ? 2 : 1;
        double archHeight = (q >= 8) ? 3.0 : 2.0;

        for (int i = 0; i < len; i++) {
            double t = (double) i / Math.max(1, len - 1);
            int archY = (int) Math.round(Math.sin(t * Math.PI) * archHeight);
            BlockPos deck = origin.offset(facing, i).up(archY - 1);

            for (int s = -halfW; s <= halfW; s++) {
                world.setBlockState(deck.offset(side, s), ModBlocks.DOODLE_BLOCK.getDefaultState());
                world.setBlockState(deck.offset(side, s).up(1), Blocks.AIR.getDefaultState());
                world.setBlockState(deck.offset(side, s).up(2), Blocks.AIR.getDefaultState());
            }

            world.setBlockState(deck.offset(side, -halfW).up(1), ModBlocks.DOODLE_FENCE.getDefaultState());
            world.setBlockState(deck.offset(side, halfW).up(1), ModBlocks.DOODLE_FENCE.getDefaultState());

            if (i == 0 || i == len - 1 || i % 4 == 0) {
                for (int s : new int[]{-halfW, halfW}) {
                    BlockPos pillar = deck.offset(side, s).down();
                    for (int d = 0; d < 14; d++) {
                        if (!world.getBlockState(pillar).isAir() && !world.getBlockState(pillar).isReplaceable()) break;
                        world.setBlockState(pillar, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        pillar = pillar.down();
                    }
                }
            }

            if (q >= 8 && (i == 3 || i == len - 4)) {
                for (int py = 1; py <= 6; py++) {
                    world.setBlockState(deck.offset(side, -halfW).up(py), ModBlocks.DOODLE_BLOCK.getDefaultState());
                    world.setBlockState(deck.offset(side, halfW).up(py), ModBlocks.DOODLE_BLOCK.getDefaultState());
                }
                for (int s = -halfW; s <= halfW; s++) {
                    world.setBlockState(deck.offset(side, s).up(6), ModBlocks.DOODLE_ROOF.getDefaultState());
                }
                world.setBlockState(deck.offset(side, -halfW).up(7), Blocks.TORCH.getDefaultState());
                world.setBlockState(deck.offset(side, halfW).up(7), Blocks.TORCH.getDefaultState());
            } else if (q >= 8 && i > 3 && i < len - 4) {
                int cableY = 3 + (int) Math.round(Math.abs(t - 0.5) * 6.0);
                world.setBlockState(deck.offset(side, -halfW).up(cableY), ModBlocks.DOODLE_FENCE.getDefaultState());
                world.setBlockState(deck.offset(side, halfW).up(cableY), ModBlocks.DOODLE_FENCE.getDefaultState());
            }
        }
    }

    private static void buildCastle(ServerWorld world, BlockPos origin, Direction facing, int q, float sizeMult) {
        int baseHalf = (q >= 8) ? 6 : 5;
        int half = Math.max(4, Math.min(10, Math.round(baseHalf * sizeMult)));
        int wallH = Math.max(3, Math.min(9, Math.round(((q >= 8) ? 6 : 4) * Math.min(1.5f, sizeMult))));
        int towerH = wallH + 4;
        BlockPos center = origin.offset(facing, half + 1);

        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                world.setBlockState(center.add(x, -1, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                boolean isOuter = Math.abs(x) == half || Math.abs(z) == half;
                boolean isCornerTower = Math.abs(x) >= half - 1 && Math.abs(z) >= half - 1;

                if (isCornerTower) {
                    for (int y = 0; y < towerH; y++) {
                        world.setBlockState(center.add(x, y, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                    }
                    if ((Math.abs(x) + Math.abs(z)) % 2 == 0) {
                        world.setBlockState(center.add(x, towerH, z), ModBlocks.DOODLE_ROOF.getDefaultState());
                    }
                } else if (isOuter) {
                    for (int y = 0; y < wallH; y++) {
                        world.setBlockState(center.add(x, y, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                    }
                    if ((Math.abs(x) + Math.abs(z)) % 2 == 0) {
                        world.setBlockState(center.add(x, wallH, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                    }
                }
            }
        }

        BlockPos gate = center.offset(facing.getOpposite(), half);
        Direction side = facing.rotateYClockwise();
        for (int s = -1; s <= 1; s++) {
            for (int y = 0; y < 3; y++) {
                world.setBlockState(gate.offset(side, s).up(y), Blocks.AIR.getDefaultState());
            }
        }
        world.setBlockState(gate, ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, facing).with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        world.setBlockState(gate.up(), ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, facing).with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static void buildPyramid(ServerWorld world, BlockPos origin, Direction facing, int q, float sizeMult) {
        int baseHalf = (q >= 8) ? 6 : (q >= 4 ? 5 : 3);
        int half = Math.max(3, Math.min(11, Math.round(baseHalf * sizeMult)));
        BlockPos center = origin.offset(facing, half + 1);

        for (int y = 0; y <= half; y++) {
            int span = half - y;
            for (int x = -span; x <= span; x++) {
                for (int z = -span; z <= span; z++) {
                    boolean isShell = Math.abs(x) == span || Math.abs(z) == span || y == half;
                    if (isShell) {
                        world.setBlockState(center.add(x, y, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                    } else {
                        world.setBlockState(center.add(x, y, z), Blocks.AIR.getDefaultState());
                    }
                }
            }
        }
        for (int d = 0; d <= 2; d++) {
            BlockPos p = center.offset(facing.getOpposite(), half - d);
            world.setBlockState(p, Blocks.AIR.getDefaultState());
            world.setBlockState(p.up(), Blocks.AIR.getDefaultState());
        }
    }

    private static void buildArch(ServerWorld world, BlockPos origin, Direction facing, int q, float sizeMult) {
        Direction side = facing.rotateYClockwise();
        int r = Math.max(2, Math.min(7, Math.round(((q >= 8) ? 4 : 3) * sizeMult)));
        int pillarH = Math.max(2, Math.min(8, Math.round(((q >= 8) ? 5 : 3) * sizeMult)));

        for (int y = 0; y < pillarH; y++) {
            world.setBlockState(origin.offset(side, -r).up(y), ModBlocks.DOODLE_BLOCK.getDefaultState());
            world.setBlockState(origin.offset(side, r).up(y), ModBlocks.DOODLE_BLOCK.getDefaultState());
        }
        for (int a = 0; a <= 24; a++) {
            double rad = Math.PI * a / 24.0;
            int sx = (int) Math.round(Math.cos(rad) * r);
            int sy = pillarH + (int) Math.round(Math.sin(rad) * r);
            world.setBlockState(origin.offset(side, sx).up(sy), ModBlocks.DOODLE_BLOCK.getDefaultState());
        }
    }

    private static void buildGazebo(ServerWorld world, BlockPos origin, Direction facing, int q, float sizeMult) {
        int r = Math.max(2, Math.min(5, Math.round(((q >= 8) ? 3 : 2) * sizeMult)));
        BlockPos center = origin.offset(facing, r + 1);

        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                world.setBlockState(center.add(x, -1, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                boolean isCorner = Math.abs(x) == r && Math.abs(z) == r;
                boolean isEdge = Math.abs(x) == r || Math.abs(z) == r;
                if (isCorner) {
                    for (int y = 0; y < 4; y++) world.setBlockState(center.add(x, y, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                } else if (isEdge && !(x == 0 || z == 0)) {
                    world.setBlockState(center.add(x, 0, z), ModBlocks.DOODLE_FENCE.getDefaultState());
                }
            }
        }
        for (int layer = 0; layer <= r + 1; layer++) {
            int span = r + 1 - layer;
            for (int x = -span; x <= span; x++) {
                for (int z = -span; z <= span; z++) {
                    world.setBlockState(center.add(x, 4 + layer, z), ModBlocks.DOODLE_ROOF.getDefaultState());
                }
            }
        }
    }

    private static void buildStairs(ServerWorld world, BlockPos origin, Direction facing, int steps, int q) {
        Direction side = facing.rotateYClockwise();
        int halfW = (q >= 5) ? 1 : 0;
        for (int i = 0; i < steps; i++) {
            BlockPos step = origin.offset(facing, i).up(i);
            for (int s = -halfW; s <= halfW; s++) {
                world.setBlockState(step.offset(side, s), ModBlocks.DOODLE_BLOCK.getDefaultState());
                world.setBlockState(step.offset(side, s).up(1), Blocks.AIR.getDefaultState());
                world.setBlockState(step.offset(side, s).up(2), Blocks.AIR.getDefaultState());
            }
            if (q >= 5) {
                world.setBlockState(step.offset(side, -halfW - 1).up(1), ModBlocks.DOODLE_FENCE.getDefaultState());
                world.setBlockState(step.offset(side, halfW + 1).up(1), ModBlocks.DOODLE_FENCE.getDefaultState());
            }
        }
    }

    private static void buildWell(ServerWorld world, BlockPos origin, Direction facing, int q) {
        BlockPos c = origin.offset(facing, 2);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                boolean isCorner = Math.abs(x) == 1 && Math.abs(z) == 1;
                if (x == 0 && z == 0) {
                    world.setBlockState(c.down(), Blocks.WATER.getDefaultState());
                    world.setBlockState(c, Blocks.WATER.getDefaultState());
                } else {
                    world.setBlockState(c.add(x, 0, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                    if (isCorner) {
                        world.setBlockState(c.add(x, 1, z), ModBlocks.DOODLE_FENCE.getDefaultState());
                        world.setBlockState(c.add(x, 2, z), ModBlocks.DOODLE_FENCE.getDefaultState());
                    }
                }
                world.setBlockState(c.add(x, 3, z), ModBlocks.DOODLE_ROOF.getDefaultState());
            }
        }
    }

    private static void buildTree(ServerWorld world, BlockPos origin, int q, float sizeMult) {
        int trunkH = Math.max(3, Math.min(10, Math.round(((q >= 7) ? 6 : 4) * sizeMult)));
        for (int y = 0; y < trunkH; y++) {
            world.setBlockState(origin.up(y), ModBlocks.DOODLE_BLOCK.getDefaultState());
        }
        int r = Math.max(2, Math.min(5, Math.round(((q >= 7) ? 3 : 2) * Math.min(1.5f, sizeMult))));
        for (int y = trunkH - 1; y <= trunkH + 2; y++) {
            int rad = (y == trunkH + 2) ? Math.max(1, r - 1) : r;
            for (int x = -rad; x <= rad; x++) {
                for (int z = -rad; z <= rad; z++) {
                    if (Math.abs(x) == rad && Math.abs(z) == rad && y > trunkH) continue;
                    world.setBlockState(origin.add(x, y, z), ModBlocks.DOODLE_ROOF.getDefaultState());
                }
            }
        }
    }

    private static void buildFence(ServerWorld world, BlockPos origin, Direction facing, int width) {
        Direction side = facing.rotateYClockwise();
        int half = width / 2;
        for (int i = -half; i <= half; i++) {
            BlockPos p = snapToGround(world, origin.offset(side, i).up(2));
            world.setBlockState(p, ModBlocks.DOODLE_FENCE.getDefaultState());
        }
    }

    private static void buildWall(ServerWorld world, BlockPos origin, Direction facing, int w, int h, int q, Random rand) {
        Direction side = facing.rotateYClockwise();
        int half = w / 2;
        int depth = (q >= 8) ? 2 : 0;

        for (int i = -half; i <= half; i++) {
            for (int d = 0; d <= depth; d++) {
                for (int y = 0; y < h; y++) {
                    if (q <= 3 && rand.nextFloat() < 0.18f) continue;
                    world.setBlockState(origin.offset(side, i).offset(facing, d).up(y), ModBlocks.DOODLE_BLOCK.getDefaultState());
                }
                if (q >= 4 && (d == 0 || d == depth) && (i + half) % 2 == 0) {
                    world.setBlockState(origin.offset(side, i).offset(facing, d).up(h), ModBlocks.DOODLE_BLOCK.getDefaultState());
                }
            }
        }
    }

    // Cartoon door recessed INSIDE the wall block itself (not sticking out in front)!
    private static void buildDoorTunnel(ServerWorld world, BlockPos origin, Direction facing, int faceOrdinal) {
        Direction intoWall = facing;
        if (faceOrdinal >= 0 && faceOrdinal <= 5) {
            Direction clickedFace = Direction.byId(faceOrdinal);
            if (clickedFace.getAxis().isHorizontal()) {
                intoWall = clickedFace.getOpposite();
            }
        }

        BlockPos base = origin;
        // Snap down to floor level right in front of the wall
        if (world.getBlockState(base.down()).isAir() && !world.getBlockState(base.down(2)).isAir()) {
            base = base.down();
        } else {
            base = snapToGround(world, base);
        }

        // Step 1 block INTO the cliff/wall so the door sits flush inside the wall block!
        BlockPos wallBlock = base.offset(intoWall);
        if (world.getBlockState(base).isReplaceable() && !world.getBlockState(wallBlock).isReplaceable()) {
            base = wallBlock;
        }

        // Carve 4 blocks deep starting at the door block itself
        for (int d = 0; d <= 3; d++) {
            BlockPos p = base.offset(intoWall, d);
            if (world.getBlockState(p).getHardness(world, p) >= 0) {
                world.setBlockState(p, Blocks.AIR.getDefaultState());
            }
            if (world.getBlockState(p.up()).getHardness(world, p.up()) >= 0) {
                world.setBlockState(p.up(), Blocks.AIR.getDefaultState());
            }
        }
        world.setBlockState(base, ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, intoWall)
                .with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        world.setBlockState(base.up(), ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, intoWall)
                .with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static void buildLadder(ServerWorld world, BlockPos origin, Direction facing, int height) {
        BlockPos base = snapToGround(world, origin);
        for (int y = 0; y < height; y++) {
            BlockPos p = base.up(y);
            if (world.getBlockState(p.offset(facing)).isAir()) {
                world.setBlockState(p.offset(facing), ModBlocks.DOODLE_BLOCK.getDefaultState());
            }
            world.setBlockState(p, Blocks.LADDER.getDefaultState()
                    .with(LadderBlock.FACING, facing.getOpposite()));
        }
    }

    private static void buildStairsDown(ServerWorld world, BlockPos origin, Direction facing, int steps, int q) {
        Direction side = facing.rotateYClockwise();
        int halfW = (q >= 5) ? 1 : 0;
        for (int i = 0; i < steps; i++) {
            BlockPos step = origin.offset(facing, i).down(i + 1);
            for (int s = -halfW; s <= halfW; s++) {
                world.setBlockState(step.offset(side, s), ModBlocks.DOODLE_BLOCK.getDefaultState());
                for (int clearY = 1; clearY <= 3; clearY++) {
                    BlockPos c = step.offset(side, s).up(clearY);
                    if (world.getBlockState(c).getHardness(world, c) >= 0) {
                        world.setBlockState(c, Blocks.AIR.getDefaultState());
                    }
                }
            }
            if (q >= 5) {
                world.setBlockState(step.offset(side, -halfW - 1).up(1), ModBlocks.DOODLE_FENCE.getDefaultState());
                world.setBlockState(step.offset(side, halfW + 1).up(1), ModBlocks.DOODLE_FENCE.getDefaultState());
            }
        }
    }

    private static void buildLadderDown(ServerWorld world, BlockPos origin, Direction facing, int depth) {
        for (int d = 0; d < depth; d++) {
            BlockPos p = origin.down(d);
            if (world.getBlockState(p).getHardness(world, p) < 0) break;
            BlockPos back = p.offset(facing);
            if (world.getBlockState(back).isAir() || world.getBlockState(back).isReplaceable()) {
                world.setBlockState(back, ModBlocks.DOODLE_BLOCK.getDefaultState());
            }
            world.setBlockState(p, Blocks.LADDER.getDefaultState()
                    .with(LadderBlock.FACING, facing.getOpposite()));
        }
        BlockPos bottom = origin.down(depth - 1);
        BlockPos pocket = bottom.offset(facing.getOpposite());
        if (world.getBlockState(pocket).getHardness(world, pocket) >= 0) {
            world.setBlockState(pocket, Blocks.AIR.getDefaultState());
        }
        if (world.getBlockState(pocket.up()).getHardness(world, pocket.up()) >= 0) {
            world.setBlockState(pocket.up(), Blocks.AIR.getDefaultState());
        }
        world.setBlockState(bottom.down(), ModBlocks.DOODLE_BLOCK.getDefaultState());
    }

    private static void extrude2DSketch(ServerWorld world, BlockPos origin, Direction facing, byte[] pngBytes, int q, float sizeMult) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(pngBytes));
            int baseGrid = (q >= 7) ? 14 : 11;
            int grid = Math.max(7, Math.min(22, Math.round(baseGrid * sizeMult)));
            int thickness = (q >= 8) ? 2 : 1;
            BufferedImage small = new BufferedImage(grid, grid, BufferedImage.TYPE_BYTE_GRAY);
            Graphics2D g = small.createGraphics();
            g.drawImage(src, 0, 0, grid, grid, null);
            g.dispose();

            Direction right = facing.rotateYClockwise();
            for (int y = 0; y < grid; y++) {
                for (int x = 0; x < grid; x++) {
                    int lum = small.getRGB(x, y) & 0xFF;
                    if (lum < 185) {
                        for (int d = 0; d < thickness; d++) {
                            BlockPos p = origin.offset(right, x - grid / 2).offset(facing, d).up(grid - 1 - y);
                            world.setBlockState(p, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }
}
