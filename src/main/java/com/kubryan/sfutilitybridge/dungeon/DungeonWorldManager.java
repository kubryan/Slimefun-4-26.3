package com.kubryan.sfutilitybridge.dungeon;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.DungeonInstance;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.generator.ChunkGenerator;
import org.jetbrains.annotations.NotNull;

import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 負責建立／載入單一虛空地牢世界（預設 {@code sfb_dungeon}）、分區槽位配置與實例回收。
 */
public final class DungeonWorldManager {

    private final SFUtilityBridge plugin;
    private final DungeonConfig config;
    private final Set<Integer> allocatedSlots = ConcurrentHashMap.newKeySet();
    private volatile World dungeonWorld;

    public DungeonWorldManager(SFUtilityBridge plugin, DungeonConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    /**
     * 純空白虛空生成器（零地形 I/O、零生態域干擾、零外部插件依賴）。
     */
    private static final class VoidChunkGenerator extends ChunkGenerator {
        @Override
        public boolean shouldGenerateNoise() { return false; }
        @Override
        public boolean shouldGenerateSurface() { return false; }
        @Override
        public boolean shouldGenerateCaves() { return false; }
        @Override
        public boolean shouldGenerateDecorations() { return false; }
        @Override
        public boolean shouldGenerateMobs() { return false; }
        @Override
        public boolean shouldGenerateStructures() { return false; }
    }

    public World getOrCreateWorld() {
        World existing = Bukkit.getWorld(config.getWorldName());
        if (existing != null) {
            this.dungeonWorld = existing;
            return existing;
        }
        try {
            WorldCreator creator = new WorldCreator(config.getWorldName());
            creator.environment(World.Environment.NORMAL);
            creator.generator(new VoidChunkGenerator());
            creator.generateStructures(false);
            World created = creator.createWorld();
            if (created != null) {
                created.setAutoSave(false);
                created.setPVP(false);
                created.setStorm(false);
                created.setThundering(false);
                created.setTime(18000L);
                applySafeGameRules(created);
                this.dungeonWorld = created;
                plugin.getLogger().info("已建立／載入純原生虛空地牢世界：" + created.getName());
            }
            return created;
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.SEVERE, "建立虛空地牢世界失敗: " + config.getWorldName(), ex);
            return null;
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked", "deprecation"})
    private void applySafeGameRules(World world) {
        // 使用名稱反射兼容 Paper 26.3 GameRule / GameRules 遷移，避免跨小版本編譯斷裂
        String[] falseRules = {
                "doDaylightCycle", "advance_time",
                "doWeatherCycle", "advance_weather",
                "doMobSpawning", "spawn_mobs",
                "doFireTick", "fire_spread_radius_around_player",
                "mobGriefing", "mob_griefing",
                "keepInventory", "keep_inventory",
                "doImmediateRespawn", "immediate_respawn",
                "announceAdvancements", "show_advancement_messages"
        };
        for (String name : falseRules) {
            try {
                org.bukkit.GameRule<?> rule = org.bukkit.GameRule.getByName(name);
                if (rule != null && rule.getType() == Boolean.class) {
                    world.setGameRule((org.bukkit.GameRule<Boolean>) rule, name.equals("keepInventory") || name.equals("keep_inventory"));
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public World getDungeonWorld() {
        if (dungeonWorld == null) {
            dungeonWorld = Bukkit.getWorld(config.getWorldName());
        }
        return dungeonWorld;
    }

    public boolean isDungeonWorld(World world) {
        return world != null && world.getName().equalsIgnoreCase(config.getWorldName());
    }

    public boolean isDungeonWorldName(String name) {
        return name != null && name.equalsIgnoreCase(config.getWorldName());
    }

    public int allocateSlot() {
        int max = Math.max(1, config.getMaxConcurrentInstances());
        for (int i = 0; i < max; i++) {
            if (allocatedSlots.add(i)) {
                return i;
            }
        }
        return -1;
    }

    public void releaseSlot(int slotIndex) {
        allocatedSlots.remove(slotIndex);
    }

    public void clearAllSlots() {
        allocatedSlots.clear();
    }

    /**
     * 安全清除實例區域內所有非玩家實體與已放置房間方塊。
     */
    public void cleanupInstance(DungeonInstance instance) {
        if (instance == null) {
            return;
        }
        World world = getDungeonWorld();
        if (world != null) {
            for (DungeonModels.PlacedRoom room : instance.getRooms()) {
                for (int x = room.minX(); x <= room.maxX(); x++) {
                    for (int y = room.minY(); y <= room.maxY(); y++) {
                        for (int z = room.minZ(); z <= room.maxZ(); z++) {
                            Block b = world.getBlockAt(x, y, z);
                            if (!b.getType().isAir()) {
                                b.setType(Material.AIR, false);
                            }
                        }
                    }
                }
            }
            for (Entity entity : world.getEntities()) {
                if (entity instanceof Player) continue;
                Location loc = entity.getLocation();
                if (instance.containsXZ(loc.getX(), loc.getZ())) {
                    entity.remove();
                }
            }
        }
        releaseSlot(instance.getSlotIndex());
    }

    public Location getSafeFallbackLocation() {
        World main = Bukkit.getWorlds().stream()
                .filter(w -> !isDungeonWorld(w))
                .findFirst()
                .orElse(null);
        return main != null ? main.getSpawnLocation() : null;
    }
}
