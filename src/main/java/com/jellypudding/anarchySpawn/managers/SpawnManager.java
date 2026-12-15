package com.jellypudding.anarchySpawn.managers;

import com.jellypudding.anarchySpawn.AnarchySpawn;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.*;

public class SpawnManager {

    private static final int CANDIDATES_PER_CHUNK = 4;

    private final AnarchySpawn plugin;
    private int spawnRadius;
    private int maxAttempts;
    private int maxSpawnY;
    private int spawnCooldown;
    private final Random random = new Random();
    private final Set<Material> unsafeBlocks = new HashSet<>();
    private final Map<UUID, Long> spawnCooldowns = new HashMap<>();

    public SpawnManager(AnarchySpawn plugin) {
        this.plugin = plugin;
    }

    public void loadConfig() {
        FileConfiguration config = plugin.getConfig();
        // A radius under one chunk leaves no column to pick and the search needs one attempt at least.
        spawnRadius = atLeast("spawn-radius", config.getInt("spawn-radius", 300), 16);
        maxAttempts = atLeast("max-spawn-attempts", config.getInt("max-spawn-attempts", 75), 1);
        maxSpawnY = config.getInt("max-spawn-y", 120);
        spawnCooldown = atLeast("spawn-cooldown", config.getInt("spawn-cooldown", 5), 0);

        unsafeBlocks.clear();
        List<String> unsafeBlocksList = config.getStringList("unsafe-blocks");
        for (String blockName : unsafeBlocksList) {
            try {
                unsafeBlocks.add(Material.valueOf(blockName.toUpperCase()));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Invalid material name in config: " + blockName);
            }
        }
    }

    public Location findSafeSpawnLocation(World world) {
        Location bestLocation = null;
        int bestSafetyScore = -1;
        Terrain terrain = null;

        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            if (attempt % CANDIDATES_PER_CHUNK == 0) {
                int chunkX = (random.nextInt(spawnRadius * 2) - spawnRadius) >> 4;
                int chunkZ = (random.nextInt(spawnRadius * 2) - spawnRadius) >> 4;
                terrain = new Terrain(world, unsafeBlocks, chunkX, chunkZ);
            }

            // Never a column on the chunk's edge. What lies beside one is in the next chunk and goes unchecked.
            int x = terrain.originX() + 1 + random.nextInt(14);
            int z = terrain.originZ() + 1 + random.nextInt(14);
            if (!isWithinRadius(x) || !isWithinRadius(z)) continue;

            int y = terrain.groundY(x, z);
            int safetyScore = calculateSafetyScore(world, terrain, x, y, z);
            if (safetyScore > bestSafetyScore) {
                bestSafetyScore = safetyScore;
                bestLocation = new Location(world, x + 0.5, y + 1, z + 0.5);
                if (safetyScore == 100) {
                    return bestLocation;
                }
            }
        }

        // Null when every candidate fell outside the radius. The world's own spawn point is the answer left.
        return bestLocation != null ? bestLocation : world.getSpawnLocation();
    }

    private int atLeast(String key, int value, int minimum) {
        if (value >= minimum) return value;
        plugin.getLogger().warning(key + " is " + value + " in the config. Using " + minimum + ".");
        return minimum;
    }

    private boolean isWithinRadius(int coordinate) {
        return coordinate >= -spawnRadius && coordinate < spawnRadius;
    }

    private int calculateSafetyScore(World world, Terrain terrain, int x, int y, int z) {
        if (!isClear(world.getBlockAt(x, y + 1, z)) || !isClear(world.getBlockAt(x, y + 2, z))) {
            return 0;
        }

        Block ground = world.getBlockAt(x, y, z);
        int score = 100;
        if (!ground.getType().isSolid())             score -= 50;
        if (ground.isLiquid())                       score -= 30;
        if (unsafeBlocks.contains(ground.getType())) score -= 40;
        if (y + 1 > maxSpawnY)                       score -= 25;
        if (terrain.hasHazardBeside(x, z))           score -= 15;
        if (!terrain.canWalkAway(x, z))              score -= 30;

        return Math.max(score, 0);
    }

    // Grass and flowers and snow layers are fine to stand in
    private boolean isClear(Block block) {
        return block.isPassable() && !block.isLiquid() && !unsafeBlocks.contains(block.getType());
    }

    public boolean isOnCooldown(UUID playerId, long currentTime) {
        Long lastUsed = spawnCooldowns.get(playerId);
        if (lastUsed == null) return false;
        return (currentTime - lastUsed) / 1000 < spawnCooldown;
    }

    public long getRemainingCooldown(UUID playerId, long currentTime) {
        Long lastUsed = spawnCooldowns.get(playerId);
        if (lastUsed == null) return 0;
        return Math.max(0, spawnCooldown - (currentTime - lastUsed) / 1000);
    }

    public void setCooldown(UUID playerId, long currentTime) {
        spawnCooldowns.put(playerId, currentTime);
    }

    public void cleanupExpiredCooldowns(long currentTime) {
        long expiredThreshold = currentTime - (spawnCooldown * 1000L);
        spawnCooldowns.entrySet().removeIf(entry -> entry.getValue() < expiredThreshold);
    }

    public void clearCooldowns() {
        spawnCooldowns.clear();
    }
}
