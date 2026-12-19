package com.kubryan.sfutilitybridge.apotheosis;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.PluginManager;

/**
 * Apotheosis 擴充包總控管理器（Phase A + Phase C）：
 * 實作 {@link BridgeModule} 僅負責設定熱重載與子服務協調，事件監聽器由 {@code PluginLifecycleCoordinator} 顯式註冊。
 */
public final class ApotheosisManager implements BridgeModule {

    private final SFUtilityBridge plugin;
    private final ApotheosisConfig config;
    private final GemDustCodec gemDustCodec;
    private final GemCrushingListener gemCrushingListener;
    private final SpawnerModService spawnerModService;
    private final EnchantingStatsService enchantingStatsService;
    private final OverCapAnvilListener overCapAnvilListener;
    private final InstancedLootRepository instancedLootRepository;
    private final InstancedLootService instancedLootService;
    private final RogueSpawnerService rogueSpawnerService;

    public ApotheosisManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.config = new ApotheosisConfig();
        this.config.load(plugin.getConfig());
        this.gemDustCodec = new GemDustCodec(plugin, config);
        this.gemCrushingListener = new GemCrushingListener(plugin, config, gemDustCodec);
        this.spawnerModService = new SpawnerModService(plugin, config);
        this.enchantingStatsService = new EnchantingStatsService(plugin, config);
        this.overCapAnvilListener = new OverCapAnvilListener(config);
        this.instancedLootRepository = new InstancedLootRepository(plugin);
        this.instancedLootService = new InstancedLootService(plugin, config, instancedLootRepository);
        this.rogueSpawnerService = new RogueSpawnerService(plugin, config);
    }

    @Override
    public String id() {
        return "apotheosis";
    }

    @Override
    public String displayName() {
        return "Apotheosis 擴充包（刷怪籠／寶石粉／附魔台／個人戰利品／流氓籠）";
    }

    public void registerEvents(PluginManager pm) {
        pm.registerEvents(gemCrushingListener, plugin);
        pm.registerEvents(spawnerModService, plugin);
        pm.registerEvents(enchantingStatsService, plugin);
        pm.registerEvents(overCapAnvilListener, plugin);
        pm.registerEvents(instancedLootService, plugin);
        pm.registerEvents(rogueSpawnerService, plugin);
    }

    public void start() {
        instancedLootService.start();
        rogueSpawnerService.start();
    }

    @Override
    public void reload() {
        config.load(plugin.getConfig());
    }

    public void shutdown() {
        rogueSpawnerService.shutdown();
        instancedLootService.shutdown();
        spawnerModService.shutdown();
    }

    public ApotheosisConfig getConfig() {
        return config;
    }

    public GemDustCodec getGemDustCodec() {
        return gemDustCodec;
    }

    public SpawnerModService getSpawnerModService() {
        return spawnerModService;
    }

    public EnchantingStatsService getEnchantingStatsService() {
        return enchantingStatsService;
    }

    public InstancedLootService getInstancedLootService() {
        return instancedLootService;
    }

    public RogueSpawnerService getRogueSpawnerService() {
        return rogueSpawnerService;
    }

    /**
     * 供 {@code EliteMobService} 呼叫：排除改造刷怪籠與野外流氓刷怪籠生成的生物，確保不轉菁英、不掉寶石。
     */
    public boolean isExcludedFromElite(Entity entity) {
        return spawnerModService.isModdedSpawnerMob(entity) || rogueSpawnerService.isRogueSpawnerMob(entity);
    }
}
