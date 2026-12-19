package com.kubryan.sfutilitybridge.dungeon;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.MarkerSet;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.PlacedRoom;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.RoomCategory;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.RoomTemplateDef;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.structure.Structure;
import org.bukkit.structure.StructureManager;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

/**
 * 地牢房間模板選擇、Paper Structure API ({@code .nbt}) 貼房與內建主題房程式化備援生成器。
 * <p>
 * 嚴格遵守白名單標記羊毛原則：只清除並辨識 {@code gameplay/dungeon.yml} 定義的標記羊毛，
 * 絕不誤刪 {@code dungeon_m3_rose_tower} 內裝飾用的 {@code PINK_WOOL}。
 */
public final class DungeonTemplateBuilder {

    private final SFUtilityBridge plugin;
    private final DungeonConfig config;
    private final File templatesDir;

    public DungeonTemplateBuilder(SFUtilityBridge plugin, DungeonConfig config) {
        this.plugin = plugin;
        this.config = config;
        this.templatesDir = new File(plugin.getDataFolder(), "dungeons/templates");
        if (!templatesDir.exists()) {
            templatesDir.mkdirs();
        }
    }

    /**
     * 純邏輯：依設定選出單次地牢的房間序列（入口 → 走廊／戰鬥／寶藏房 → Boss 房）。
     * Phase 1 不會挑選 {@code enabled: false} 的房間（例如 {@code dungeon_corridor_trap}）。
     */
    public static List<RoomTemplateDef> selectRoomChain(
            MapView roomsById,
            int middleRoomCount,
            Random random
    ) {
        List<RoomTemplateDef> chain = new ArrayList<>();
        RoomTemplateDef entrance = roomsById.firstEnabled(RoomCategory.ENTRANCE);
        if (entrance != null) {
            chain.add(entrance);
        }
        RoomTemplateDef corridor = roomsById.firstEnabled(RoomCategory.CORRIDOR);
        List<RoomTemplateDef> middlePool = new ArrayList<>();
        for (RoomTemplateDef r : roomsById.all()) {
            if (r.enabled() && r.weight() > 0
                    && (r.category() == RoomCategory.COMBAT || r.category() == RoomCategory.TREASURE)) {
                middlePool.add(r);
            }
        }
        for (int i = 0; i < Math.max(1, middleRoomCount); i++) {
            if (corridor != null) {
                chain.add(corridor);
            }
            RoomTemplateDef picked = pickWeighted(middlePool, random);
            if (picked != null) {
                chain.add(picked);
            }
        }
        List<RoomTemplateDef> bossPool = new ArrayList<>();
        for (RoomTemplateDef r : roomsById.all()) {
            if (r.enabled() && r.category() == RoomCategory.BOSS) {
                bossPool.add(r);
            }
        }
        RoomTemplateDef boss = pickWeighted(bossPool, random);
        if (corridor != null) {
            chain.add(corridor);
        }
        if (boss != null) {
            chain.add(boss);
        }
        return chain;
    }

    public interface MapView {
        Iterable<RoomTemplateDef> all();
        default RoomTemplateDef firstEnabled(RoomCategory cat) {
            for (RoomTemplateDef r : all()) {
                if (r.enabled() && r.category() == cat) return r;
            }
            return null;
        }
    }

    private static RoomTemplateDef pickWeighted(List<RoomTemplateDef> pool, Random random) {
        if (pool == null || pool.isEmpty()) return null;
        int total = 0;
        for (RoomTemplateDef r : pool) total += Math.max(1, r.weight());
        int roll = random.nextInt(total);
        int acc = 0;
        for (RoomTemplateDef r : pool) {
            acc += Math.max(1, r.weight());
            if (roll < acc) return r;
        }
        return pool.get(pool.size() - 1);
    }

    public List<RoomTemplateDef> selectRoomChainForRun() {
        return selectRoomChain(() -> config.getRooms().values(), config.getRoomsPerRun(), ThreadLocalRandom.current());
    }

    /**
     * 在指定原點沿著北向（-Z 軸）貼齊 3×3 門洞依序建構房間，並僅掃描白名單標記羊毛。
     */
    public PlacedRoom placeRoom(World world, RoomTemplateDef def, int centerX, int baseY, int southEdgeZ) {
        int w = def.width();
        int h = def.height();
        int l = def.length();
        int minX = centerX - (w / 2);
        int minY = baseY;
        int maxZ = southEdgeZ;
        int minZ = southEdgeZ - (l - 1);
        int maxX = minX + w - 1;
        int maxY = minY + h - 1;

        File nbtFile = new File(templatesDir, def.id() + ".nbt");
        boolean loadedFromNbt = false;
        if (nbtFile.isFile()) {
            loadedFromNbt = tryPasteNbt(world, nbtFile, new Location(world, minX, minY, minZ));
        }
        if (!loadedFromNbt) {
            buildProceduralRoom(world, def, minX, minY, minZ, maxX, maxY, maxZ, centerX);
        }

        MarkerSet markers = scanAndReplaceMarkers(world, def, minX, minY, minZ, maxX, maxY, maxZ, centerX);
        return new PlacedRoom(def, minX, minY, minZ, maxX, maxY, maxZ, markers);
    }

    private boolean tryPasteNbt(World world, File file, Location origin) {
        try {
            StructureManager sm = Bukkit.getStructureManager();
            Structure structure = sm.loadStructure(file);
            structure.place(origin, true, StructureRotation.NONE, Mirror.NONE, 0, 1.0f, new Random());
            return true;
        } catch (IOException | RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING, "載入地牢 .nbt 模板失敗，改用內建主題房生成器: " + file.getName(), ex);
            return false;
        }
    }

    private void buildProceduralRoom(
            World world,
            RoomTemplateDef def,
            int minX, int minY, int minZ,
            int maxX, int maxY, int maxZ,
            int centerX
    ) {
        Material wall = Material.STONE_BRICKS;
        Material floor = Material.CRACKED_STONE_BRICKS;
        Material ceiling = Material.DEEPSLATE_TILES;
        Material accent = Material.CHISELED_STONE_BRICKS;
        Material light = Material.SEA_LANTERN;

        switch (def.id()) {
            case "dungeon_combat_crypt", "dungeon_m3_skeleton_cellar", "dungeon_m3_undead_tomb" -> {
                wall = Material.MOSSY_STONE_BRICKS;
                floor = Material.POLISHED_DEEPSLATE;
                accent = Material.BONE_BLOCK;
                light = Material.SOUL_LANTERN;
            }
            case "dungeon_combat_lava" -> {
                wall = Material.DEEPSLATE_BRICKS;
                floor = Material.BASALT;
                accent = Material.RED_NETHER_BRICKS;
                light = Material.SHROOMLIGHT;
            }
            case "dungeon_m3_white_snake_temple" -> {
                wall = Material.QUARTZ_BRICKS;
                floor = Material.PRISMARINE_BRICKS;
                ceiling = Material.DARK_PRISMARINE;
                accent = Material.CHISELED_QUARTZ_BLOCK;
                light = Material.SEA_LANTERN;
            }
            case "dungeon_m3_rose_tower" -> {
                wall = Material.PURPUR_BLOCK;
                floor = Material.PINK_WOOL; // 裝飾用粉紅羊毛（嚴格驗證掃描器不誤刪！）
                ceiling = Material.DARK_OAK_PLANKS;
                accent = Material.CHISELED_STONE_BRICKS;
                light = Material.GLOWSTONE;
            }
            case "dungeon_treasure" -> {
                wall = Material.SPRUCE_PLANKS;
                floor = Material.POLISHED_ANDESITE;
                accent = Material.GOLD_BLOCK;
                light = Material.LANTERN;
            }
            case "dungeon_boss_throne" -> {
                wall = Material.POLISHED_BLACKSTONE_BRICKS;
                floor = Material.DEEPSLATE_TILES;
                ceiling = Material.BLACKSTONE;
                accent = Material.GILDED_BLACKSTONE;
                light = Material.SOUL_LANTERN;
            }
            case "dungeon_m3_sky_boss" -> {
                wall = Material.QUARTZ_PILLAR;
                floor = Material.SMOOTH_QUARTZ;
                ceiling = Material.LIGHT_BLUE_STAINED_GLASS;
                accent = Material.GOLD_BLOCK;
                light = Material.SEA_LANTERN;
            }
            default -> {
            }
        }

        // 1. 清空內部並築起封頂外殼
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    boolean isFloor = (y == minY);
                    boolean isCeil = (y == maxY);
                    boolean isWall = (x == minX || x == maxX || z == minZ || z == maxZ);
                    Block b = world.getBlockAt(x, y, z);
                    if (isFloor) {
                        boolean isLavaTrench = def.id().equals("dungeon_combat_lava")
                                && Math.abs(x - centerX) >= 2 && x > minX && x < maxX
                                && z > minZ + 1 && z < maxZ - 1;
                        b.setType(isLavaTrench ? Material.MAGMA_BLOCK : floor, false);
                    } else if (isCeil) {
                        b.setType(ceiling, false);
                    } else if (isWall) {
                        boolean corner = (x == minX || x == maxX) && (z == minZ || z == maxZ);
                        b.setType(corner ? accent : wall, false);
                    } else {
                        b.setType(Material.AIR, false);
                    }
                }
            }
        }

        // 2. 四角照明燈（嵌在天花板下一格，避免卡視野）
        if (maxX - minX >= 4 && maxZ - minZ >= 4) {
            world.getBlockAt(minX + 1, maxY - 1, minZ + 1).setType(light, false);
            world.getBlockAt(maxX - 1, maxY - 1, minZ + 1).setType(light, false);
            world.getBlockAt(minX + 1, maxY - 1, maxZ - 1).setType(light, false);
            world.getBlockAt(maxX - 1, maxY - 1, maxZ - 1).setType(light, false);
        }

        // 3. 南北 3×3 門洞（入口僅北門、Boss 僅南門、其餘南北雙門）
        boolean openNorth = def.category() != RoomCategory.BOSS;
        boolean openSouth = def.category() != RoomCategory.ENTRANCE;
        if (openNorth) {
            carveDoorway(world, centerX, minY + 1, minZ);
        }
        if (openSouth) {
            carveDoorway(world, centerX, minY + 1, maxZ);
        }

        // 4. 依房間類型放置白名單標記羊毛（供後續掃描器精準辨識並替換）
        int midZ = (minZ + maxZ) / 2;
        switch (def.category()) {
            case ENTRANCE -> {
                world.getBlockAt(centerX, minY, midZ).setType(config.getMarkerEntranceSpawn(), false);
                world.getBlockAt(centerX - 2, minY + 1, midZ).setType(config.getMarkerExitPortal(), false);
            }
            case COMBAT -> {
                world.getBlockAt(centerX - 2, minY, midZ).setType(config.getMarkerSpawnMob(), false);
                world.getBlockAt(centerX + 2, minY, midZ).setType(config.getMarkerSpawnMob(), false);
                if (def.waves() >= 2 || def.width() >= 13) {
                    world.getBlockAt(centerX, minY, midZ - 2).setType(config.getMarkerSpawnMob(), false);
                    world.getBlockAt(centerX, minY, midZ + 2).setType(config.getMarkerSpawnMob(), false);
                }
            }
            case TREASURE -> world.getBlockAt(centerX, minY + 1, midZ).setType(config.getMarkerLootChest(), false);
            case BOSS -> {
                world.getBlockAt(centerX, minY, midZ).setType(config.getMarkerBossSpawn(), false);
                world.getBlockAt(centerX - 4, minY, midZ + 2).setType(config.getMarkerSpawnMob(), false);
                world.getBlockAt(centerX + 4, minY, midZ + 2).setType(config.getMarkerSpawnMob(), false);
                world.getBlockAt(centerX, minY + 1, minZ + 2).setType(config.getMarkerLootChest(), false);
                world.getBlockAt(centerX - 3, minY + 1, minZ + 2).setType(config.getMarkerExitPortal(), false);
            }
            default -> {
            }
        }
    }

    private static void carveDoorway(World world, int centerX, int bottomY, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = 0; dy <= 2; dy++) {
                world.getBlockAt(centerX + dx, bottomY + dy, z).setType(Material.AIR, false);
            }
        }
    }

    private MarkerSet scanAndReplaceMarkers(
            World world,
            RoomTemplateDef def,
            int minX, int minY, int minZ,
            int maxX, int maxY, int maxZ,
            int centerX
    ) {
        Set<Material> whitelist = config.getMarkerWhitelist();
        Location entranceSpawn = null;
        Location bossSpawn = null;
        List<Location> mobSpawns = new ArrayList<>();
        List<Location> lootChests = new ArrayList<>();
        List<Location> exitPortals = new ArrayList<>();

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    Block b = world.getBlockAt(x, y, z);
                    Material mat = b.getType();
                    if (!DungeonModels.isWhitelistedMarkerWool(mat, whitelist)) {
                        continue; // 嚴禁碰觸任何非白名單羊毛（如玫瑰塔 PINK_WOOL）
                    }
                    if (mat == config.getMarkerEntranceSpawn()) {
                        entranceSpawn = new Location(world, x + 0.5, y + 1.0, z + 0.5, 180f, 0f);
                        b.setType(Material.EMERALD_BLOCK, false);
                    } else if (mat == config.getMarkerSpawnMob()) {
                        mobSpawns.add(new Location(world, x + 0.5, y + 1.0, z + 0.5));
                        b.setType(y == minY ? Material.CHISELED_STONE_BRICKS : Material.AIR, false);
                    } else if (mat == config.getMarkerBossSpawn()) {
                        bossSpawn = new Location(world, x + 0.5, y + 1.0, z + 0.5, 0f, 0f);
                        b.setType(y == minY ? Material.CRYING_OBSIDIAN : Material.AIR, false);
                    } else if (mat == config.getMarkerLootChest()) {
                        b.setType(Material.CHEST, false);
                        lootChests.add(new Location(world, x, y, z));
                    } else if (mat == config.getMarkerExitPortal()) {
                        b.setType(Material.AMETHYST_BLOCK, false);
                        exitPortals.add(new Location(world, x, y, z));
                    } else if (mat == config.getMarkerGateSeal()) {
                        b.setType(Material.AIR, false);
                    }
                }
            }
        }

        if (def.category() == RoomCategory.ENTRANCE && entranceSpawn == null) {
            entranceSpawn = new Location(world, centerX + 0.5, minY + 1.0, (minZ + maxZ) / 2.0 + 0.5, 180f, 0f);
        }
        if (def.category() == RoomCategory.BOSS && bossSpawn == null) {
            bossSpawn = new Location(world, centerX + 0.5, minY + 1.0, (minZ + maxZ) / 2.0 + 0.5, 0f, 0f);
        }
        return new MarkerSet(entranceSpawn, mobSpawns, lootChests, bossSpawn, exitPortals);
    }
}
