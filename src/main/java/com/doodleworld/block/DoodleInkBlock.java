package com.doodleworld.block;

import com.doodleworld.registry.ModBlocks;
import com.doodleworld.world.DoodleEventManager;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

public class DoodleInkBlock extends Block {
    public static final IntProperty LEVEL = IntProperty.of("level", 0, 7);

    private static final VoxelShape[] SHAPES = {
            Block.createCuboidShape(0, 0, 0, 16, 14, 16),
            Block.createCuboidShape(0, 0, 0, 16, 12, 16),
            Block.createCuboidShape(0, 0, 0, 16, 10, 16),
            Block.createCuboidShape(0, 0, 0, 16, 8, 16),
            Block.createCuboidShape(0, 0, 0, 16, 6, 16),
            Block.createCuboidShape(0, 0, 0, 16, 5, 16),
            Block.createCuboidShape(0, 0, 0, 16, 4, 16),
            Block.createCuboidShape(0, 0, 0, 16, 2, 16)
    };

    public DoodleInkBlock(Settings settings) {
        super(settings);
        this.setDefaultState(this.stateManager.getDefaultState().with(LEVEL, 0));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(LEVEL);
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return SHAPES[state.get(LEVEL)];
    }

    @Override
    protected void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState oldState, boolean notify) {
        if (!world.isClient) {
            world.scheduleBlockTick(pos, this, 4);
        }
    }

    @Override
    protected void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        int level = state.get(LEVEL);

        // 1) Gravity flow straight DOWN like a waterfall!
        BlockPos down = pos.down();
        BlockState downState = world.getBlockState(down);
        if (canFlowInto(downState)) {
            world.setBlockState(down, this.getDefaultState().with(LEVEL, 0));
            DoodleEventManager.registerInkBlock(down);
            return;
        }
        // If flowing onto another ink block that is shallower, fill it up
        if (downState.isOf(ModBlocks.DOODLE_INK) && downState.get(LEVEL) > 0) {
            world.setBlockState(down, this.getDefaultState().with(LEVEL, 0));
            return;
        }

        // 2) Horizontal water-like spread up to 7 blocks!
        if (level < 7) {
            int nextLevel = level + 1;
            for (Direction dir : Direction.Type.HORIZONTAL) {
                BlockPos adj = pos.offset(dir);
                BlockState adjState = world.getBlockState(adj);
                if (canFlowInto(adjState)) {
                    world.setBlockState(adj, this.getDefaultState().with(LEVEL, nextLevel));
                    DoodleEventManager.registerInkBlock(adj);
                } else if (adjState.isOf(ModBlocks.DOODLE_INK) && adjState.get(LEVEL) > nextLevel) {
                    world.setBlockState(adj, this.getDefaultState().with(LEVEL, nextLevel));
                }
            }
        }
    }

    private static boolean canFlowInto(BlockState st) {
        return st.isAir() || (st.isReplaceable() && !st.isOf(ModBlocks.DOODLE_INK) && st.getFluidState().isEmpty());
    }

    @Override
    public void onEntityCollision(BlockState state, World world, BlockPos pos, Entity entity) {
        // Real water-like thick liquid physics: drag, no fall damage, swimming buoyancy!
        entity.fallDistance = 0.0f;
        Vec3d vel = entity.getVelocity();
        double vy = vel.y;
        if (entity instanceof LivingEntity living) {
            if (living.isSneaking()) {
                vy = Math.max(vy - 0.04, -0.15);
            } else if (vy < -0.06) {
                vy = -0.06; // Buoyant slow sinking like thick water
            }
            if (!living.isOnGround() && vel.y > 0.05) {
                vy = Math.min(0.28, vel.y * 0.92 + 0.04); // Swimming upward
            }
        }
        entity.setVelocity(vel.x * 0.58, vy, vel.z * 0.58);

        if (world.isClient && world.random.nextInt(8) == 0) {
            world.addParticle(ParticleTypes.SQUID_INK,
                    entity.getX() + (world.random.nextDouble() - 0.5) * 0.5,
                    pos.getY() + 0.5,
                    entity.getZ() + (world.random.nextDouble() - 0.5) * 0.5,
                    0, 0.05, 0);
        }
    }
}
