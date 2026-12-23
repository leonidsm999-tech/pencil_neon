package com.doodleworld.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.Entity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

public class DoodleInkBlock extends Block {
    private static final VoxelShape SHAPE = Block.createCuboidShape(0, 0, 0, 16, 6, 16);

    public DoodleInkBlock(Settings settings) {
        super(settings);
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return SHAPE;
    }

    @Override
    public void onEntityCollision(BlockState state, World world, BlockPos pos, Entity entity) {
        // Thick black Paint ink slows movement down!
        entity.slowMovement(state, new Vec3d(0.32, 0.25, 0.32));
        if (world.isClient && world.random.nextInt(10) == 0) {
            world.addParticle(ParticleTypes.SQUID_INK,
                    entity.getX() + (world.random.nextDouble() - 0.5) * 0.5,
                    pos.getY() + 0.35,
                    entity.getZ() + (world.random.nextDouble() - 0.5) * 0.5,
                    0, 0.04, 0);
        }
    }
}
