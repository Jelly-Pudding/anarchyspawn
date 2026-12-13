package com.jellypudding.anarchySpawn.managers;

import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.World;

import java.util.ArrayDeque;
import java.util.Set;

// Surface of a single chunk. Nothing here reads outside that chunk which keeps a search to one chunk load.
final class Terrain {

    private static final int SIZE = 16;
    private static final int MAX_STEP_UP = 1;
    private static final int MAX_DROP = 3;
    private static final int ESCAPE_DISTANCE = 6;
    private static final int[][] NEIGHBOURS = { {1, 0}, {-1, 0}, {0, 1}, {0, -1} };

    private final World world;
    private final Set<Material> unsafeBlocks;
    private final int originX;
    private final int originZ;
    private final int[] heights = new int[SIZE * SIZE];
    private final Boolean[] hazards = new Boolean[SIZE * SIZE];

    Terrain(World world, Set<Material> unsafeBlocks, int chunkX, int chunkZ) {
        this.world = world;
        this.unsafeBlocks = unsafeBlocks;
        this.originX = chunkX << 4;
        this.originZ = chunkZ << 4;
        for (int dx = 0; dx < SIZE; dx++) {
            for (int dz = 0; dz < SIZE; dz++) {
                heights[index(dx, dz)] = world.getHighestBlockYAt(originX + dx, originZ + dz,
                        HeightMap.MOTION_BLOCKING_NO_LEAVES);
            }
        }
    }

    int originX() { return originX; }
    int originZ() { return originZ; }

    int groundY(int x, int z) {
        return heights[index(x - originX, z - originZ)];
    }

    boolean hasHazardBeside(int x, int z) {
        int feetY = groundY(x, z) + 1;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int nx = x - originX + dx;
                int nz = z - originZ + dz;
                if ((dx == 0 && dz == 0) || !inChunk(nx, nz)) continue;
                if (isHazard(nx, nz)
                        || unsafeBlocks.contains(world.getBlockAt(x + dx, feetY, z + dz).getType())
                        || unsafeBlocks.contains(world.getBlockAt(x + dx, feetY + 1, z + dz).getType())) {
                    return true;
                }
            }
        }
        return false;
    }

    // False for pits and enclosed pockets and for ledges with nothing but long drops around them
    boolean canWalkAway(int x, int z) {
        int startX = x - originX;
        int startZ = z - originZ;
        boolean[] visited = new boolean[SIZE * SIZE];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        visited[index(startX, startZ)] = true;
        queue.add(index(startX, startZ));

        while (!queue.isEmpty()) {
            int current = queue.poll();
            int cx = current / SIZE;
            int cz = current % SIZE;
            if (Math.max(Math.abs(cx - startX), Math.abs(cz - startZ)) >= ESCAPE_DISTANCE) return true;

            for (int[] offset : NEIGHBOURS) {
                int nx = cx + offset[0];
                int nz = cz + offset[1];
                if (!inChunk(nx, nz) || visited[index(nx, nz)]) continue;
                int rise = heights[index(nx, nz)] - heights[current];
                if (rise > MAX_STEP_UP || rise < -MAX_DROP || isHazard(nx, nz)) continue;
                visited[index(nx, nz)] = true;
                queue.add(index(nx, nz));
            }
        }
        return false;
    }

    private boolean isHazard(int dx, int dz) {
        int i = index(dx, dz);
        if (hazards[i] == null) {
            hazards[i] = unsafeBlocks.contains(world.getBlockAt(originX + dx, heights[i], originZ + dz).getType());
        }
        return hazards[i];
    }

    private static boolean inChunk(int dx, int dz) {
        return dx >= 0 && dx < SIZE && dz >= 0 && dz < SIZE;
    }

    private static int index(int dx, int dz) {
        return dx * SIZE + dz;
    }
}
