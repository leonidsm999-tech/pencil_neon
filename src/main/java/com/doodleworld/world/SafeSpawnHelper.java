package com.doodleworld.world;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

public class SafeSpawnHelper {
    public static Vec3d findSafeSpawnPos(ServerWorld sw, double x, double z, int fallbackY) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);

        // Try exact column first, then small spiral outward if blocked
        int[][] offsets = {{0,0}, {1,0}, {-1,0}, {0,1}, {0,-1}, {1,1}, {-1,-1}, {2,0}, {-2,0}, {0,2}, {0,-2}};
        for (int[] off : offsets) {
            int cx = bx + off[0];
            int cz = bz + off[1];
            int topY = sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, cx, cz);
            // Check around topY and also near fallbackY (for caves/indoors)
            int[] candidateYs = {topY, fallbackY, fallbackY + 1, fallbackY + 2, fallbackY - 1, topY + 1};
            for (int cy : candidateYs) {
                if (cy <= sw.getBottomY() + 1 || cy >= sw.getTopY() - 2) continue;
                BlockPos pos = new BlockPos(cx, cy, cz);
                if (isPassable(sw, pos) && isPassable(sw, pos.up()) && !isPassable(sw, pos.down())) {
                    return new Vec3d(cx + 0.5, cy + 0.05, cz + 0.5);
                }
            }
        }
        int safeY = Math.max(fallbackY + 1, sw.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, bx, bz));
        return new Vec3d(bx + 0.5, safeY + 0.1, bz + 0.5);
    }

    private static boolean isPassable(ServerWorld sw, BlockPos pos) {
        var st = sw.getBlockState(pos);
        return st.isAir() || st.getCollisionShape(sw, pos).isEmpty();
    }
}
