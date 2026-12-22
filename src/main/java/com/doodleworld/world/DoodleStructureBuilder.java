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
        buildAt(world, player, origin, res, pngBytes);
    }

    public static void buildAt(ServerWorld world, ServerPlayerEntity player, BlockPos rawOrigin, SketchResult res, byte[] pngBytes) {
        Direction facing = player.getHorizontalFacing();
        Random rand = new Random();
        BlockPos groundOrigin = snapToGround(world, rawOrigin);

        switch (res.structType()) {
            case "house" -> buildHouse(world, groundOrigin, facing, res.width(), res.height(), res.quality(), rand);
            case "tower" -> buildTower(world, groundOrigin, facing, res.width(), Math.max(res.height(), 8), res.quality());
            case "bridge" -> buildBridge(world, rawOrigin, facing, Math.max(res.width() + 2, 9));
            case "fence" -> buildFence(world, groundOrigin, facing, Math.max(res.width() + 2, 7));
            case "wall" -> buildWall(world, groundOrigin, facing, Math.max(res.width(), 7), Math.max(res.height(), 4), res.quality(), rand);
            case "door_tunnel" -> buildDoorTunnel(world, rawOrigin, facing);
            case "ladder" -> buildLadder(world, rawOrigin, facing, Math.max(res.height(), 6));
            default -> extrude2DSketch(world, groundOrigin, facing, pngBytes);
        }
    }

    private static BlockPos snapToGround(ServerWorld world, BlockPos pos) {
        BlockPos cur = pos;
        for (int i = 0; i < 14; i++) {
            if (!world.getBlockState(cur.down()).isAir() && !world.getBlockState(cur.down()).isReplaceable()) {
                return cur;
            }
            cur = cur.down();
        }
        return pos;
    }

    private static void buildHouse(ServerWorld world, BlockPos origin, Direction facing, int w, int h, int q, Random rand) {
        int size = Math.max(5, w | 1);
        int half = size / 2;
        BlockPos center = origin.offset(facing, half);

        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                world.setBlockState(center.add(x, -1, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                boolean isEdge = Math.abs(x) == half || Math.abs(z) == half;
                boolean isCorner = Math.abs(x) == half && Math.abs(z) == half;
                for (int y = 0; y < h; y++) {
                    BlockPos p = center.add(x, y, z);
                    if (isEdge) {
                        if (q <= 3 && !isCorner && rand.nextFloat() < 0.16f) continue;
                        if (y == 1 && !isCorner && (Math.abs(x) == 1 || Math.abs(z) == 1) && q >= 4) {
                            world.setBlockState(p, ModBlocks.DOODLE_GLASS.getDefaultState());
                        } else {
                            world.setBlockState(p, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        }
                    } else {
                        world.setBlockState(p, Blocks.AIR.getDefaultState());
                    }
                }
            }
        }

        for (int layer = 0; layer <= half; layer++) {
            int span = half - layer;
            int shift = (q <= 3 && layer == half) ? 1 : 0;
            for (int x = -span; x <= span; x++) {
                for (int z = -half; z <= half; z++) {
                    world.setBlockState(center.add(x + shift, h + layer, z), ModBlocks.DOODLE_ROOF.getDefaultState());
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

    // Proper medieval watchtower with door, ladder, doodle glass windows, overhanging top & battlements!
    private static void buildTower(ServerWorld world, BlockPos origin, Direction facing, int w, int h, int q) {
        int r = 2; // 5x5 tower footprint
        BlockPos center = origin.offset(facing, r);

        for (int y = -1; y < h; y++) {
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
                        if ((y == 3 || y == 6) && !isCorner && (x == 0 || z == 0)) {
                            world.setBlockState(p, ModBlocks.DOODLE_GLASS.getDefaultState());
                        } else {
                            world.setBlockState(p, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        }
                    } else {
                        world.setBlockState(p, Blocks.AIR.getDefaultState());
                    }
                }
            }
        }

        // Overhanging top observation deck (7x7) with battlements (зубцы)
        int topR = r + 1;
        for (int x = -topR; x <= topR; x++) {
            for (int z = -topR; z <= topR; z++) {
                boolean isOuter = Math.abs(x) == topR || Math.abs(z) == topR;
                // Floor of deck (leave 1-block hatch for ladder)
                if (!(x == 0 && z == 0)) {
                    world.setBlockState(center.add(x, h, z), ModBlocks.DOODLE_ROOF.getDefaultState());
                }
                if (isOuter) {
                    world.setBlockState(center.add(x, h + 1, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                    if ((Math.abs(x) + Math.abs(z)) % 2 == 0) {
                        world.setBlockState(center.add(x, h + 2, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                    }
                }
            }
        }

        // Entrance door
        BlockPos doorPos = center.offset(facing.getOpposite(), r);
        world.setBlockState(doorPos, ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, facing)
                .with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        world.setBlockState(doorPos.up(), ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, facing)
                .with(DoorBlock.HALF, DoubleBlockHalf.UPPER));

        // Interior ladder up to the roof deck
        BlockPos ladderCol = center.offset(facing, r - 1);
        for (int y = 0; y <= h; y++) {
            world.setBlockState(ladderCol.up(y), Blocks.LADDER.getDefaultState()
                    .with(LadderBlock.FACING, facing.getOpposite()));
        }
    }

    // Arched bridge with Doodle Fence railings and support pillars down to ground/water!
    private static void buildBridge(ServerWorld world, BlockPos origin, Direction facing, int length) {
        Direction side = facing.rotateYClockwise();
        int len = Math.max(7, length);
        for (int i = 0; i < len; i++) {
            // Smooth arch profile
            double t = (double) i / Math.max(1, len - 1);
            int archY = (int) Math.round(Math.sin(t * Math.PI) * 2.0);
            BlockPos deck = origin.offset(facing, i).up(archY - 1);

            for (int s = -1; s <= 1; s++) {
                world.setBlockState(deck.offset(side, s), ModBlocks.DOODLE_BLOCK.getDefaultState());
                world.setBlockState(deck.offset(side, s).up(1), Blocks.AIR.getDefaultState());
                world.setBlockState(deck.offset(side, s).up(2), Blocks.AIR.getDefaultState());
            }

            // Doodle Fence railings on both sides
            world.setBlockState(deck.offset(side, -1).up(1), ModBlocks.DOODLE_FENCE.getDefaultState());
            world.setBlockState(deck.offset(side, 1).up(1), ModBlocks.DOODLE_FENCE.getDefaultState());

            // Support pillars every 4 blocks going down until solid ground
            if (i == 0 || i == len - 1 || i % 4 == 0) {
                for (int s : new int[]{-1, 1}) {
                    BlockPos pillar = deck.offset(side, s).down();
                    for (int d = 0; d < 12; d++) {
                        if (!world.getBlockState(pillar).isAir() && !world.getBlockState(pillar).isReplaceable()) break;
                        world.setBlockState(pillar, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        pillar = pillar.down();
                    }
                }
            }
        }
    }

    // Hand-drawn Doodle Fence line
    private static void buildFence(ServerWorld world, BlockPos origin, Direction facing, int width) {
        Direction side = facing.rotateYClockwise();
        int half = width / 2;
        for (int i = -half; i <= half; i++) {
            BlockPos p = snapToGround(world, origin.offset(side, i).up(2));
            world.setBlockState(p, ModBlocks.DOODLE_FENCE.getDefaultState());
        }
    }

    // Fortress-style wall with battlements (зубцы)
    private static void buildWall(ServerWorld world, BlockPos origin, Direction facing, int w, int h, int q, Random rand) {
        Direction side = facing.rotateYClockwise();
        int half = w / 2;
        for (int i = -half; i <= half; i++) {
            for (int y = 0; y < h; y++) {
                if (q <= 3 && rand.nextFloat() < 0.18f) continue;
                world.setBlockState(origin.offset(side, i).up(y), ModBlocks.DOODLE_BLOCK.getDefaultState());
            }
            if ((i + half) % 2 == 0) {
                world.setBlockState(origin.offset(side, i).up(h), ModBlocks.DOODLE_BLOCK.getDefaultState());
            }
        }
    }

    // Cartoon door-in-a-cliff trick: carves a 3-block deep tunnel and places a Doodle Door!
    private static void buildDoorTunnel(ServerWorld world, BlockPos origin, Direction facing) {
        BlockPos base = snapToGround(world, origin);
        for (int d = 0; d <= 3; d++) {
            BlockPos p = base.offset(facing, d);
            world.setBlockState(p, Blocks.AIR.getDefaultState());
            world.setBlockState(p.up(), Blocks.AIR.getDefaultState());
        }
        world.setBlockState(base, ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, facing)
                .with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        world.setBlockState(base.up(), ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, facing)
                .with(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    // Vertical ladder up a cliff/wall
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

    private static void extrude2DSketch(ServerWorld world, BlockPos origin, Direction facing, byte[] pngBytes) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(pngBytes));
            int grid = 10;
            BufferedImage small = new BufferedImage(grid, grid, BufferedImage.TYPE_BYTE_GRAY);
            Graphics2D g = small.createGraphics();
            g.drawImage(src, 0, 0, grid, grid, null);
            g.dispose();

            Direction right = facing.rotateYClockwise();
            for (int y = 0; y < grid; y++) {
                for (int x = 0; x < grid; x++) {
                    int lum = small.getRGB(x, y) & 0xFF;
                    if (lum < 180) {
                        BlockPos p = origin.offset(right, x - grid / 2).up(grid - 1 - y);
                        world.setBlockState(p, ModBlocks.DOODLE_BLOCK.getDefaultState());
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }
}
