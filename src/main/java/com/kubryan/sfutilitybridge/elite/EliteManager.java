package com.kubryan.sfutilitybridge.elite;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;

/**
 * 菁英怪與世界難度階級系統總控管理器（Part 2）。
 */
public final class EliteManager implements BridgeModule {

    private final SFUtilityBridge plugin;
    private final EliteConfig config;
    private final GalactifunWorldTierBridge galactifunBridge;
    private final WorldTierResolver worldTierResolver;
    private final PersonalWorldTierManager personalTierManager;
    private final EliteMobService mobService;

    public EliteManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.config = new EliteConfig();
        this.config.load(plugin.getConfig());
        this.galactifunBridge = new GalactifunWorldTierBridge();
        this.worldTierResolver = new WorldTierResolver(config, galactifunBridge);
        this.personalTierManager = new PersonalWorldTierManager(plugin, worldTierResolver);
        this.mobService = new EliteMobService(plugin, config, worldTierResolver);
    }

    @Override
    public String id() {
        return "elite";
    }

    @Override
    public String displayName() {
        return "菁英怪與世界階級系統";
    }

    public boolean isEnabled() {
        return config.isEnabled();
    }

    public void setLootProvider(EliteLootProvider provider) {
        mobService.setLootProvider(provider);
    }

    public void start() {
        mobService.start();
    }

    public void registerEvents(PluginManager pm) {
        pm.registerEvents(mobService, plugin);
        pm.registerEvents(personalTierManager, plugin);
    }

    @Override
    public void reload() {
        config.load(plugin.getConfig());
    }

    public void shutdown() {
        personalTierManager.shutdown();
        mobService.shutdown();
    }

    public EliteConfig getConfig() {
        return config;
    }

    public EliteMobService getMobService() {
        return mobService;
    }

    public PersonalWorldTierManager getPersonalTierManager() {
        return personalTierManager;
    }

    public int resolveWorldTier(World world) {
        return worldTierResolver.resolve(world);
    }

    public int resolveEffectiveTier(Player player) {
        return personalTierManager.getEffectiveTier(player);
    }

    public float filterMcMmoXp(Player player, float rawXp) {
        return mobService.filterMcMmoXp(player, rawXp);
    }

    /**
     * 管理員指令用：在指定位置生成一隻指定星級的菁英怪。
     */
    public LivingEntity spawnEliteAt(Location loc, EntityType type, int stars) {
        return spawnEliteAt(loc, type, stars, null);
    }

    /**
     * 管理員指令用：在指定位置生成帶有指定詞條組合的菁英怪。
     */
    public LivingEntity spawnEliteAt(Location loc, EntityType type, int stars, java.util.Set<EliteAffix> explicitAffixes) {
        if (loc == null || loc.getWorld() == null || type == null) {
            return null;
        }
        Entity ent = loc.getWorld().spawnEntity(loc, type);
        if (!(ent instanceof LivingEntity living)) {
            ent.remove();
            return null;
        }
        int worldTier = resolveWorldTier(loc.getWorld());
        mobService.convertToEliteWithAffixes(living, EliteTier.fromStars(stars), worldTier, explicitAffixes, true);
        return living;
    }
}
