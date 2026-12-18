package com.kubryan.sfutilitybridge.fishing;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;

/**
 * 生態釣魚收集系統總控管理器（Phase 1 + Phase 2A + Phase 2B）。
 */
public final class FishingManager implements BridgeModule {

    private final SFUtilityBridge plugin;
    private final FishingConfig config;
    private final FishItemCodec codec;
    private final FishingCodexRepository repository;
    private final FishingBeamService beamService;
    private final FishingTitleManager titleManager;
    private final FishingCatchListener catchListener;

    public FishingManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.config = new FishingConfig();
        this.config.load(plugin.getConfig());
        this.codec = new FishItemCodec(plugin);
        this.repository = new FishingCodexRepository(plugin);
        this.beamService = new FishingBeamService(plugin, config, codec);
        this.titleManager = new FishingTitleManager(plugin, config, repository);
        this.catchListener = new FishingCatchListener(plugin, config, codec, repository, beamService, titleManager);
    }

    @Override
    public String id() {
        return "fishing";
    }

    @Override
    public String displayName() {
        return "生態釣魚收集系統";
    }

    public boolean isFeatureEnabled() {
        return config.isEnabled();
    }

    public void registerEvents(PluginManager pm) {
        pm.registerEvents(beamService, plugin);
        pm.registerEvents(catchListener, plugin);
    }

    public void registerSlimefunItems() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }
        new FishingSlimefunRegistry(plugin, this).register();
    }

    public void start() {
        repository.initialize();
        beamService.start();
    }

    @Override
    public void reload() {
        config.load(plugin.getConfig());
    }

    public void shutdown() {
        beamService.shutdown();
        repository.shutdown();
    }

    public FishingConfig getConfig() { return config; }
    public FishItemCodec getCodec() { return codec; }
    public FishingCodexRepository getRepository() { return repository; }
    public FishingBeamService getBeamService() { return beamService; }
    public FishingTitleManager getTitleManager() { return titleManager; }
    public FishingCatchListener getCatchListener() { return catchListener; }

    public void openCodex(Player player) {
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().isAvailableFor(player)) {
            if (plugin.getBedrockFormManager().openFishingCodexForm(player)) {
                return;
            }
        }
        new FishingCodexMenu(plugin, player, this).open();
    }
}
