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
        spawnRadius = config.getInt("spawn-radius", 300);
        maxAttempts = config.getInt("max-spawn-attempts", 75);
        maxSpawnY = config.getInt("max-spawn-y", 120);
        spawnCooldown = config.getInt("spawn-cooldown", 5);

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
            int x;
            int z;
            if (attempt % CANDIDATES_PER_CHUNK == 0) {
                x = random.nextInt(spawnRadius * 2) - spawnRadius;
                z = random.nextInt(spawnRadius * 2) - spawnRadius;
                terrain = new Terrain(world, unsafeBlocks, x >> 4, z >> 4);
            } else {
                x = terrain.originX() + random.nextInt(16);
                z = terrain.originZ() + random.nextInt(16);
                if (!isWithinRadius(x) || !isWithinRadius(z)) continue;
            }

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

        if (bestLocation == null) {
            int x = random.nextInt(spawnRadius * 2) - spawnRadius;
            int z = random.nextInt(spawnRadius * 2) - spawnRadius;
            bestLocation = new Location(world, x + 0.5, world.getMaxHeight() - 2, z + 0.5);
            plugin.getLogger().warning("Falling back to emergency spawn location at build height");
        }

        return bestLocation;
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
