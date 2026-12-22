package com.doodleworld.world;

import com.doodleworld.api.SketchResult;
import com.doodleworld.registry.ModBlocks;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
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
            case "wall" -> buildWall(world, groundOrigin, facing, res.width(), res.height(), res.quality(), rand);
            case "bridge" -> buildBridge(world, rawOrigin, facing, Math.max(res.width(), 7));
            case "tower" -> buildTower(world, groundOrigin, res.width(), Math.max(res.height(), 7));
            default -> extrude2DSketch(world, groundOrigin, facing, pngBytes);
        }
    }

    private static BlockPos snapToGround(ServerWorld world, BlockPos pos) {
        BlockPos cur = pos;
        for (int i = 0; i < 12; i++) {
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
                        // Simple window cutouts on middle wall height
                        if (y == 1 && !isCorner && (Math.abs(x) == 1 || Math.abs(z) == 1) && q >= 4) {
                            world.setBlockState(p, Blocks.GLASS_PANE.getDefaultState());
                        } else {
                            world.setBlockState(p, ModBlocks.DOODLE_BLOCK.getDefaultState());
                        }
                    } else {
                        world.setBlockState(p, Blocks.AIR.getDefaultState());
                    }
                }
            }
        }

        // Triangular pitched roof
        for (int layer = 0; layer <= half; layer++) {
            int span = half - layer;
            int shift = (q <= 3 && layer == half) ? 1 : 0;
            for (int x = -span; x <= span; x++) {
                for (int z = -half; z <= half; z++) {
                    world.setBlockState(center.add(x + shift, h + layer, z), ModBlocks.DOODLE_ROOF.getDefaultState());
                }
            }
        }

        // Door facing player
        BlockPos doorPos = center.offset(facing.getOpposite(), half);
        world.setBlockState(doorPos, ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, facing)
                .with(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        world.setBlockState(doorPos.up(), ModBlocks.DOODLE_DOOR.getDefaultState()
                .with(DoorBlock.FACING, facing)
                .with(DoorBlock.HALF, DoubleBlockHalf.UPPER));

        if (q >= 8) {
            world.setBlockState(center.add(0, 0, 0), Blocks.CHEST.getDefaultState());
            world.setBlockState(center.add(1, 0, 0), Blocks.TORCH.getDefaultState());
        }
    }

    private static void buildWall(ServerWorld world, BlockPos origin, Direction facing, int w, int h, int q, Random rand) {
        Direction side = facing.rotateYClockwise();
        int half = w / 2;
        for (int i = -half; i <= half; i++) {
            for (int y = 0; y < h; y++) {
                if (q <= 3 && rand.nextFloat() < 0.2f) continue;
                world.setBlockState(origin.offset(side, i).up(y), ModBlocks.DOODLE_BLOCK.getDefaultState());
            }
        }
    }

    private static void buildBridge(ServerWorld world, BlockPos origin, Direction facing, int length) {
        Direction side = facing.rotateYClockwise();
        for (int i = 0; i < length; i++) {
            BlockPos p = origin.offset(facing, i).down();
            world.setBlockState(p, ModBlocks.DOODLE_BLOCK.getDefaultState());
            world.setBlockState(p.offset(side, 1), ModBlocks.DOODLE_BLOCK.getDefaultState());
            world.setBlockState(p.offset(side, -1), ModBlocks.DOODLE_BLOCK.getDefaultState());
        }
    }

    private static void buildTower(ServerWorld world, BlockPos origin, int w, int h) {
        int r = Math.max(1, Math.min(2, w / 2));
        for (int y = 0; y < h; y++) {
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    if (Math.abs(x) == r || Math.abs(z) == r) {
                        world.setBlockState(origin.add(x, y, z), ModBlocks.DOODLE_BLOCK.getDefaultState());
                    }
                }
            }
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
