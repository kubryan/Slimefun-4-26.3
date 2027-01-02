package com.kubryan.sfutilitybridge.config;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;

/**
 * 集中管理分資料夾的模組設定檔：
 * <ul>
 *     <li>根目錄：{@code config.yml}（核心系統設定）</li>
 *     <li>{@code system/}：{@code database.yml}、{@code discord.yml}</li>
 *     <li>{@code ui/}：{@code messages.yml}、{@code gui.yml}、{@code display.yml}</li>
 *     <li>{@code gameplay/}：{@code teleport.yml}、{@code survival.yml}、{@code storage.yml}、{@code land.yml}</li>
 *     <li>{@code content/}：{@code quests.yml}、{@code quiz.yml}、{@code warps.yml}</li>
 * </ul>
 * <p>
 * 特色：
 * 1. 自動將舊版位於插件根目錄的獨立 YAML 檔案搬移至新資料夾（不遺失任何既有設定）。
 * 2. 自動將舊版龐大 {@code config.yml} 中的模組區塊遷移至對應子設定檔，並備份原檔為 {@code config.yml.bak}。
 * 3. 每次開服與重載皆自動補齊新版本預設鍵值，並建構合併後的 {@link #getMergedConfig()} 供全專案模組無縫讀取。
 */
public final class ConfigManager {

    public static final String MESSAGES_PATH = "ui/messages.yml";
    public static final String GUI_PATH = "ui/gui.yml";
    public static final String DISPLAY_PATH = "ui/display.yml";
    public static final String TELEPORT_PATH = "gameplay/teleport.yml";
    public static final String SURVIVAL_PATH = "gameplay/survival.yml";
    public static final String STORAGE_PATH = "gameplay/storage.yml";
    public static final String FISHING_PATH = "gameplay/fishing.yml";
    public static final String PORTAL_PATH = "gameplay/portal.yml";
    public static final String SQUAD_PATH = "gameplay/squad.yml";
    public static final String CLEANUP_PATH = "system/cleanup.yml";
    public static final String AFK_PROTECTION_PATH = "gameplay/afk-protection.yml";
    public static final String GOURMET_CODEX_PATH = "gameplay/gourmet-codex.yml";
    public static final String CARDBOARD_BOX_PATH = "gameplay/cardboard-box.yml";
    public static final String BIOME_COMPASS_PATH = "gameplay/biome-compass.yml";
    public static final String MUSIC_PATH = "gameplay/music.yml";
    public static final String INTEGRATIONS_PATH = "system/integrations.yml";
    public static final String DECOR_BUILDING_PATH = "gameplay/decor-and-building.yml";
    public static final String LOGISTICS_PATH = "gameplay/logistics.yml";
    public static final String CABLEWAY_PATH = "gameplay/cableway.yml";
    public static final String ELEVATOR_PATH = "gameplay/elevator.yml";
    public static final String KINETIC_ENERGY_PATH = "gameplay/kinetic-energy.yml";
    public static final String CRUSHING_MILL_PATH = "gameplay/crushing-mill.yml";
    public static final String MODULAR_MACHINERY_PATH = "gameplay/modular-machinery.yml";
    public static final String FURNITURE_PATH = "gameplay/furniture.yml";
    public static final String VISUAL_CONVEYOR_PATH = "gameplay/visual-conveyor.yml";
    public static final String LIVING_ATLAS_PATH = "gameplay/living-atlas.yml";

    /** 舊版根目錄檔案 -> 新版分類子路徑 */
    private static final Map<String, String> LEGACY_FILE_MOVES = new LinkedHashMap<>();
    /** 各模組設定檔對應的頂層設定區塊（用於從舊版 config.yml 自動遷移） */
    private static final Map<String, List<String>> MODULE_SECTIONS = new LinkedHashMap<>();

    static {
        LEGACY_FILE_MOVES.put("database.yml", "system/database.yml");
        LEGACY_FILE_MOVES.put("discord.yml", "system/discord.yml");
        LEGACY_FILE_MOVES.put("messages.yml", MESSAGES_PATH);
        LEGACY_FILE_MOVES.put("gui.yml", GUI_PATH);
        LEGACY_FILE_MOVES.put("land.yml", "gameplay/land.yml");
        LEGACY_FILE_MOVES.put("quests.yml", "content/quests.yml");
        LEGACY_FILE_MOVES.put("quiz.yml", "content/quiz.yml");
        LEGACY_FILE_MOVES.put("warps.yml", "content/warps.yml");

        MODULE_SECTIONS.put(DISPLAY_PATH, List.of("hud", "sidebar", "food-tooltip"));
        MODULE_SECTIONS.put(TELEPORT_PATH, List.of(
                "cooldowns", "teleport-warmup", "tpa-notify", "rtp",
                "waypoints", "home-teleport-animation", "soul-projection",
                "vehicle-qol", "sign-waypoints"
        ));
        MODULE_SECTIONS.put(SURVIVAL_PATH, List.of(
                "durability-guard", "head-equip-guard", "linked-inventory",
                "research-sync", "research", "xp-bank", "quests", "multiblock-batch",
                "tree-chop", "fast-leaf-decay", "vein-miner", "auto-restock",
                "auto-sort", "right-click-harvest", "trash-filter", "ammo-quiz",
                "soul-fire-alchemy", "shulker-open-in-hand",
                "material-planner", "debug-stick", "leash-enhancement",
                "farm-manager", "agro-machines", "villager-inventory", "villager-trade-cycle",
                "special-naming", "copper-oxidation", "beehive-info",
                "auto-best-tool", "nether-roof-pass", "phantom-control",
                "anvil-penalty", "chat-showcase", "decor-editor",
                "pose", "mcmmo-bridge", "xp-orb", "slot-lock", "ladder-qol",
                "bulk-concrete", "enchanting-lapis"
        ));
        MODULE_SECTIONS.put(STORAGE_PATH, List.of(
                "storage-network", "chunk-loader", "flux-energy", "soul-inscription", "chunk-destroyer"
        ));
        MODULE_SECTIONS.put(FISHING_PATH, List.of("fishing"));
        MODULE_SECTIONS.put(PORTAL_PATH, List.of("portal"));
        MODULE_SECTIONS.put(SQUAD_PATH, List.of("squad"));
        MODULE_SECTIONS.put(CLEANUP_PATH, List.of("cleanup"));
        MODULE_SECTIONS.put(AFK_PROTECTION_PATH, List.of("afk-protection"));
        MODULE_SECTIONS.put(GOURMET_CODEX_PATH, List.of("gourmet-codex"));
        MODULE_SECTIONS.put(CARDBOARD_BOX_PATH, List.of("cardboard-box"));
        MODULE_SECTIONS.put(BIOME_COMPASS_PATH, List.of("biome-compass"));
        MODULE_SECTIONS.put(MUSIC_PATH, List.of("music"));
        MODULE_SECTIONS.put(INTEGRATIONS_PATH, List.of("jei-bridge", "recipe-equivalence", "slimeae-integration"));
        MODULE_SECTIONS.put(DECOR_BUILDING_PATH, List.of(
                "wool-dye-in-place", "glass-display", "double-door-sync",
                "blocked-chest-open", "pass-through-labels",
                "tool-transform-guard", "painting-switch", "decor-tool", "light-block"
        ));
        MODULE_SECTIONS.put(LOGISTICS_PATH, List.of(
                "furnace-ingredient-guard", "hopper-filter", "hopper-counter"
        ));
        MODULE_SECTIONS.put(CABLEWAY_PATH, List.of("cableway"));
        MODULE_SECTIONS.put(ELEVATOR_PATH, List.of("elevator"));
        MODULE_SECTIONS.put(KINETIC_ENERGY_PATH, List.of("kinetic-energy"));
        MODULE_SECTIONS.put(CRUSHING_MILL_PATH, List.of("crushing-mill"));
        MODULE_SECTIONS.put(MODULAR_MACHINERY_PATH, List.of("modular-machinery"));
        MODULE_SECTIONS.put(FURNITURE_PATH, List.of("furniture"));
        MODULE_SECTIONS.put(VISUAL_CONVEYOR_PATH, List.of("visual-conveyor"));
        MODULE_SECTIONS.put(LIVING_ATLAS_PATH, List.of("living-atlas"));
    }

    private final SFUtilityBridge plugin;
    private final File messagesFile;
    private final File guiFile;
    private final Map<String, File> moduleFiles = new LinkedHashMap<>();
    private final Map<String, YamlConfiguration> moduleConfigs = new LinkedHashMap<>();

    private YamlConfiguration messagesConfig;
    private YamlConfiguration guiConfig;
    private YamlConfiguration mergedConfig;

    public ConfigManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.messagesFile = new File(plugin.getDataFolder(), MESSAGES_PATH);
        this.guiFile = new File(plugin.getDataFolder(), GUI_PATH);
        for (String path : MODULE_SECTIONS.keySet()) {
            moduleFiles.put(path, new File(plugin.getDataFolder(), path));
        }
        reload();
    }

    public void reload() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }

        // 1. 先遷移舊版根目錄獨立 YAML 至新分類資料夾（須早於各模組載入）
        migrateLegacyRootFiles();

        // 2. 釋出並載入 messages.yml、gui.yml 與 4 個模組設定檔
        boolean messagesJustCreated = ensureDefaultResource(messagesFile, MESSAGES_PATH);
        boolean guiJustCreated = ensureDefaultResource(guiFile, GUI_PATH);
        this.messagesConfig = YamlConfiguration.loadConfiguration(messagesFile);
        this.guiConfig = YamlConfiguration.loadConfiguration(guiFile);

        Map<String, Boolean> moduleJustCreated = new LinkedHashMap<>();
        moduleConfigs.clear();
        for (Map.Entry<String, File> entry : moduleFiles.entrySet()) {
            String resPath = entry.getKey();
            File file = entry.getValue();
            boolean created = ensureDefaultResource(file, resPath);
            moduleJustCreated.put(resPath, created);
            moduleConfigs.put(resPath, YamlConfiguration.loadConfiguration(file));
        }

        // 3. 若舊版 config.yml 仍殘留已拆分區塊，自動遷移至對應新檔並備份 config.yml
        migrateLegacySectionsIfNeeded(messagesJustCreated, guiJustCreated, moduleJustCreated);

        // 4. 補齊各檔案的新版本預設鍵值
        mergeDefaults(messagesFile, messagesConfig, MESSAGES_PATH);
        mergeDefaults(guiFile, guiConfig, GUI_PATH);
        for (Map.Entry<String, File> entry : moduleFiles.entrySet()) {
            String resPath = entry.getKey();
            mergeDefaults(entry.getValue(), moduleConfigs.get(resPath), resPath);
        }

        // 5. 建構合併設定視圖供 plugin.getConfig() 透明讀取
        rebuildMergedConfig();
    }

    /**
     * 將舊版位於插件根目錄的獨立 YAML（如 database.yml、land.yml 等）搬移至新分類資料夾。
     */
    private void migrateLegacyRootFiles() {
        for (Map.Entry<String, String> entry : LEGACY_FILE_MOVES.entrySet()) {
            File oldFile = new File(plugin.getDataFolder(), entry.getKey());
            File newFile = new File(plugin.getDataFolder(), entry.getValue());
            if (oldFile.exists() && !newFile.exists()) {
                if (newFile.getParentFile() != null && !newFile.getParentFile().exists()) {
                    newFile.getParentFile().mkdirs();
                }
                try {
                    Files.move(oldFile.toPath(), newFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    plugin.getLogger().info("已自動將舊設定檔 " + entry.getKey() + " 搬移至 " + entry.getValue() + "。");
                } catch (IOException ex) {
                    plugin.getLogger().log(Level.WARNING,
                            "自動搬移舊設定檔 " + entry.getKey() + " 至 " + entry.getValue() + " 失敗", ex);
                }
            }
        }
    }

    private boolean ensureDefaultResource(File targetFile, String resourcePath) {
        if (targetFile.exists()) {
            return false;
        }
        if (targetFile.getParentFile() != null && !targetFile.getParentFile().exists()) {
            targetFile.getParentFile().mkdirs();
        }
        if (plugin.getResource(resourcePath) != null) {
            plugin.saveResource(resourcePath, false);
            return true;
        }
        try {
            targetFile.createNewFile();
            return true;
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "建立預設設定檔 " + resourcePath + " 失敗", e);
            return false;
        }
    }

    private void migrateLegacySectionsIfNeeded(
            boolean messagesJustCreated,
            boolean guiJustCreated,
            Map<String, Boolean> moduleJustCreated
    ) {
        FileConfiguration coreConfig = plugin.getCoreConfig();
        boolean migratedAny = false;

        if (messagesJustCreated && coreConfig.isConfigurationSection("messages")) {
            ConfigurationSection legacyMessages = coreConfig.getConfigurationSection("messages");
            if (legacyMessages != null) {
                copySectionValues(legacyMessages, messagesConfig);
                saveYaml(messagesConfig, messagesFile, MESSAGES_PATH);
            }
            coreConfig.set("messages", null);
            migratedAny = true;
        }

        if (guiJustCreated && coreConfig.isConfigurationSection("gui")) {
            ConfigurationSection legacyGui = coreConfig.getConfigurationSection("gui");
            if (legacyGui != null) {
                copySectionValues(legacyGui, guiConfig);
                saveYaml(guiConfig, guiFile, GUI_PATH);
            }
            coreConfig.set("gui", null);
            migratedAny = true;
        }

        // 遷移拆分至 ui/display.yml、gameplay/teleport.yml、gameplay/survival.yml、gameplay/storage.yml 的區塊
        for (Map.Entry<String, List<String>> entry : MODULE_SECTIONS.entrySet()) {
            String resPath = entry.getKey();
            YamlConfiguration targetYaml = moduleConfigs.get(resPath);
            File targetFile = moduleFiles.get(resPath);
            boolean targetWasJustCreated = Boolean.TRUE.equals(moduleJustCreated.get(resPath));
            boolean targetChanged = false;

            for (String sectionKey : entry.getValue()) {
                if (!coreConfig.contains(sectionKey)) {
                    continue;
                }
                if (targetYaml != null && (targetWasJustCreated || !targetYaml.contains(sectionKey))) {
                    ConfigurationSection legacySec = coreConfig.getConfigurationSection(sectionKey);
                    if (legacySec != null) {
                        for (String subKey : legacySec.getKeys(true)) {
                            if (!legacySec.isConfigurationSection(subKey)) {
                                targetYaml.set(sectionKey + "." + subKey, legacySec.get(subKey));
                            }
                        }
                        targetChanged = true;
                    } else {
                        targetYaml.set(sectionKey, coreConfig.get(sectionKey));
                        targetChanged = true;
                    }
                }
                coreConfig.set(sectionKey, null);
                migratedAny = true;
            }

            if (targetChanged && targetYaml != null && targetFile != null) {
                saveYaml(targetYaml, targetFile, resPath);
            }
        }

        if (migratedAny) {
            File mainFile = new File(plugin.getDataFolder(), "config.yml");
            if (mainFile.exists()) {
                try {
                    File backupFile = new File(plugin.getDataFolder(), "config.yml.bak");
                    Files.copy(mainFile.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException e) {
                    plugin.getLogger().warning("備份 config.yml 失敗: " + e.getMessage());
                }
            }
            // 直接儲存 coreConfig，絕不呼叫 plugin.saveConfig()（因為 getConfig() 回傳 mergedConfig，會把所有模組設定寫回撐爆 config.yml）
            try {
                coreConfig.save(mainFile);
            } catch (IOException e) {
                plugin.getLogger().warning("儲存瘦身後的 config.yml 失敗: " + e.getMessage());
            }
            plugin.getLogger().info("已自動將舊版 config.yml 內的模組設定遷移至分類子資料夾（原檔已備份為 config.yml.bak）。");
        }
    }

    private void rebuildMergedConfig() {
        YamlConfiguration merged = new YamlConfiguration();
        FileConfiguration core = plugin.getCoreConfig();
        copyAllLeafValues(core, merged);
        for (YamlConfiguration modCfg : moduleConfigs.values()) {
            copyAllLeafValues(modCfg, merged);
        }
        this.mergedConfig = merged;
    }

    private static void copySectionValues(ConfigurationSection source, YamlConfiguration target) {
        for (String key : source.getKeys(true)) {
            if (!source.isConfigurationSection(key)) {
                target.set(key, source.get(key));
            }
        }
    }

    private static void copyAllLeafValues(ConfigurationSection source, YamlConfiguration target) {
        for (String key : source.getKeys(true)) {
            if (source.isConfigurationSection(key)) {
                ConfigurationSection sub = source.getConfigurationSection(key);
                if (sub != null && sub.getKeys(false).isEmpty() && !target.contains(key)) {
                    target.createSection(key);
                }
                continue;
            }
            target.set(key, source.get(key));
        }
    }

    private void mergeDefaults(File targetFile, YamlConfiguration currentConfig, String resourceName) {
        try (InputStream defaultStream = plugin.getResource(resourceName)) {
            if (defaultStream == null) {
                return;
            }
            String defaultText = new String(defaultStream.readAllBytes(), StandardCharsets.UTF_8);
            int addedCount = CommentPreservingYamlMerger.mergeMissingKeys(targetFile, defaultText);
            if (addedCount > 0) {
                // 重新載入已保留註解的新檔，確保記憶體中的設定與硬碟同步
                YamlConfiguration reloaded = YamlConfiguration.loadConfiguration(targetFile);
                for (String key : reloaded.getKeys(true)) {
                    if (!reloaded.isConfigurationSection(key)) {
                        currentConfig.set(key, reloaded.get(key));
                    }
                }
                plugin.getLogger().info("已自動補齊 " + addedCount + " 項新版本預設項目至 " + resourceName + "（已完整保留既有註解）。");
            }
        } catch (IOException e) {
            plugin.getLogger().warning("自動合併新版 " + resourceName + " 設定時發生錯誤: " + e.getMessage());
        }
    }

    private void saveYaml(YamlConfiguration config, File file, String name) {
        try {
            if (file.getParentFile() != null && !file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "儲存 " + name + " 失敗", e);
        }
    }

    public FileConfiguration getMergedConfig() {
        return mergedConfig != null ? mergedConfig : plugin.getCoreConfig();
    }

    public String getMessage(String path, String defaultValue) {
        if (path == null || path.isEmpty()) {
            return defaultValue;
        }
        String normalized = path.startsWith("messages.") ? path.substring("messages.".length()) : path;
        if (messagesConfig != null && messagesConfig.contains(normalized)) {
            return messagesConfig.getString(normalized, defaultValue);
        }
        return getMergedConfig().getString(path, defaultValue);
    }

    public @Nullable ConfigurationSection getGuiSection(String path) {
        if (path == null || path.isEmpty()) {
            return null;
        }
        String normalized = path.startsWith("gui.") ? path.substring("gui.".length()) : path;
        if (guiConfig != null) {
            ConfigurationSection section = guiConfig.getConfigurationSection(normalized);
            if (section != null) {
                return section;
            }
        }
        return getMergedConfig().getConfigurationSection(path);
    }

    public boolean getGuiBoolean(String path, boolean defaultValue) {
        if (path == null || path.isEmpty()) {
            return defaultValue;
        }
        String normalized = path.startsWith("gui.") ? path.substring("gui.".length()) : path;
        if (guiConfig != null && guiConfig.contains(normalized)) {
            return guiConfig.getBoolean(normalized, defaultValue);
        }
        return getMergedConfig().getBoolean(path, defaultValue);
    }

    public YamlConfiguration getMessagesConfig() {
        return messagesConfig;
    }

    public YamlConfiguration getGuiConfig() {
        return guiConfig;
    }

    public @Nullable YamlConfiguration getModuleConfig(String resourcePath) {
        return moduleConfigs.get(resourcePath);
    }
}
