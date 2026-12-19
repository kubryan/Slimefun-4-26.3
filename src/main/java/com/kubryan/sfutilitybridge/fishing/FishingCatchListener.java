package com.kubryan.sfutilitybridge.fishing;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.FurnaceSmeltEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 生態釣魚結算、AFK 傳說機率遞減、個人偏好開關與傳說／史詩魚防烹飪保護監聽器。
 */
public final class FishingCatchListener implements Listener {

    private static final class AfkTrack {
        int lastBlockX;
        int lastBlockZ;
        float lastYaw;
        int sameSpotCasts;
        int stillBites;
        long lastLegendaryMillis;
    }

    private static final Set<Material> VANILLA_FISH_MATERIALS = Set.of(
            Material.COD, Material.SALMON, Material.TROPICAL_FISH, Material.PUFFERFISH
    );

    private static final Set<Material> VANILLA_JUNK_MATERIALS = Set.of(
            Material.LILY_PAD, Material.BOWL, Material.LEATHER, Material.LEATHER_BOOTS,
            Material.ROTTEN_FLESH, Material.STICK, Material.POTION, Material.BONE,
            Material.INK_SAC, Material.TRIPWIRE_HOOK, Material.STRING
    );

    private final SFUtilityBridge plugin;
    private final FishingConfig config;
    private final FishItemCodec codec;
    private final FishingCodexRepository repository;
    private final FishingBeamService beamService;
    private final FishingTitleManager titleManager;

    private final NamespacedKey ecologyToggleKey;
    private final NamespacedKey legendaryMuteKey;
    private final Map<UUID, AfkTrack> afkTracks = new ConcurrentHashMap<>();

    public FishingCatchListener(
            SFUtilityBridge plugin,
            FishingConfig config,
            FishItemCodec codec,
            FishingCodexRepository repository,
            FishingBeamService beamService,
            FishingTitleManager titleManager
    ) {
        this.plugin = plugin;
        this.config = config;
        this.codec = codec;
        this.repository = repository;
        this.beamService = beamService;
        this.titleManager = titleManager;
        this.ecologyToggleKey = new NamespacedKey(plugin, "pref_fishing_ecology");
        this.legendaryMuteKey = new NamespacedKey(plugin, "pref_fishing_legendary_mute");
    }

    public boolean isEcologyEnabledFor(Player player) {
        if (player == null) return false;
        Byte b = player.getPersistentDataContainer().get(ecologyToggleKey, PersistentDataType.BYTE);
        return b == null || b == (byte) 1;
    }

    public boolean toggleEcology(Player player) {
        boolean next = !isEcologyEnabledFor(player);
        player.getPersistentDataContainer().set(ecologyToggleKey, PersistentDataType.BYTE, (byte) (next ? 1 : 0));
        return next;
    }

    public boolean isLegendaryMutedFor(Player player) {
        if (player == null) return false;
        Byte b = player.getPersistentDataContainer().get(legendaryMuteKey, PersistentDataType.BYTE);
        return b != null && b == (byte) 1;
    }

    public boolean toggleLegendaryMute(Player player) {
        boolean next = !isLegendaryMutedFor(player);
        player.getPersistentDataContainer().set(legendaryMuteKey, PersistentDataType.BYTE, (byte) (next ? 1 : 0));
        return next;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (config.isEnabled()) {
            titleManager.syncPlayerTitle(event.getPlayer());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        afkTracks.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerFish(PlayerFishEvent event) {
        if (!config.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (!isEcologyEnabledFor(player)) {
            return;
        }

        ItemStack rod = resolveFishingRod(player);
        int rodTier = FishingRodModule.readRodTier(plugin, rod);
        List<FishingRodModule> modules = FishingRodModule.readRodModules(plugin, rod);

        // 感應收竿模組提示（不代拋、連續無移動暫停）
        if (event.getState() == PlayerFishEvent.State.BITE && modules.contains(FishingRodModule.SENSE_REEL)) {
            AfkTrack track = updateAfkTrack(player, false);
            if (track.stillBites < 5) {
                player.sendActionBar(BaseMenu.colorizeItemText("&b✦ 感應模組：魚上鉤了！立即右鍵收竿！"));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f, 1.6f);
            }
            return;
        }

        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) {
            return;
        }
        if (!(event.getCaught() instanceof Item caughtItemEntity)) {
            return;
        }

        ItemStack vanillaDrop = caughtItemEntity.getItemStack();
        boolean isVanillaFish = VANILLA_FISH_MATERIALS.contains(vanillaDrop.getType());
        boolean isJunk = VANILLA_JUNK_MATERIALS.contains(vanillaDrop.getType());

        // 經驗模組加成
        if (modules.contains(FishingRodModule.EXP_BOOST) && event.getExpToDrop() > 0) {
            event.setExpToDrop(event.getExpToDrop() * 2);
        }

        // 淨化模組：垃圾轉為原版魚，只出魚與寶藏
        if (isJunk && modules.contains(FishingRodModule.PURIFY)) {
            caughtItemEntity.setItemStack(new ItemStack(Material.COD, 1));
            isVanillaFish = true;
            isJunk = false;
        }

        // 寶藏模組：非收集魚時額外小機率升級為原版附魔書
        if (!isVanillaFish) {
            return; // 寶藏與垃圾維持原版，不被收集魚吃掉
        }

        AfkTrack track = updateAfkTrack(player, true);
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        // 釣魚額外詞綴寶藏（非垃圾且非重度原地掛機時，機率額外獲得詞綴裝或詞綴寶石）
        var affixMgr = plugin.getAffixManager();
        if (!isJunk && affixMgr != null && affixMgr.getConfig().isEnabled() && track.sameSpotCasts < 25) {
            double fishAffixChance = affixMgr.getConfig().getSourceFishingAffixChance();
            if (fishAffixChance > 0.0 && rng.nextDouble() < fishAffixChance) {
                if (rng.nextBoolean()) {
                    Material eqMat = com.kubryan.sfutilitybridge.affix.AffixSourceListener.pickRandomFishingGear(rng);
                    ItemStack gear = new ItemStack(eqMat, 1);
                    var cat = com.kubryan.sfutilitybridge.affix.EquipCategory.classify(
                            gear, affixMgr.getConfig().getSlimefunWhitelist()
                    );
                    if (cat != null) {
                        int worldTier = (plugin.getEliteManager() != null)
                                ? plugin.getEliteManager().resolveEffectiveTier(player)
                                : 0;
                        double tierBias = com.kubryan.sfutilitybridge.elite.PersonalWorldTier.fromLevel(worldTier).getRarityBiasBonus();
                        var data = com.kubryan.sfutilitybridge.affix.AffixItemCodec.rollDeterministic(
                                rng.nextLong(), cat, eqMat, affixMgr.getConfig(), 1.0 + tierBias, worldTier
                        );
                        affixMgr.getCodec().write(gear, data);
                        affixMgr.syncItemAttributesAndLore(gear);
                        player.getWorld().dropItemNaturally(player.getLocation(), gear);
                        player.sendMessage(BaseMenu.colorizeItemText(
                                "&b[釣魚] 釣獲秘寶！額外獲得 " + data.rarity().getColoredName() + " &b詞綴裝備！"
                        ));
                    }
                } else {
                    var gemTypes = com.kubryan.sfutilitybridge.affix.GemType.values();
                    var gemPurities = com.kubryan.sfutilitybridge.affix.GemPurity.values();
                    var gType = gemTypes[rng.nextInt(gemTypes.length)];
                    var gPurity = gemPurities[rng.nextInt(Math.min(gemPurities.length, 3))];
                    ItemStack gem = affixMgr.getGemCodec().createGem(gType, gPurity, 1);
                    player.getWorld().dropItemNaturally(player.getLocation(), gem);
                    player.sendMessage(BaseMenu.colorizeItemText("&b[釣魚] 釣獲秘寶！額外獲得一顆詞綴寶石！"));
                }
            }
        }

        // 釣魚額外特殊附魔書寶藏（非垃圾且非原地掛機時，3% 機率釣獲 1 本初階特殊附魔書）
        var sem = plugin.getSpecialEnchantManager();
        if (!isJunk && sem != null && sem.isFeatureEnabled() && track.sameSpotCasts < 25 && rng.nextDouble() < 0.03) {
            boolean bedrockCompact = plugin.getBedrockFormManager() != null
                    && plugin.getBedrockFormManager().isAvailableFor(player);
            ItemStack book = sem.rollSpecialBook(false, true, bedrockCompact);
            player.getWorld().dropItemNaturally(player.getLocation(), book);
            player.sendMessage(BaseMenu.colorizeItemText("&d[釣魚] 釣獲失落典籍！獲得一本「特殊附魔書」！"));
        }

        double triggerChance = (rodTier > 0)
                ? config.getCustomRodTriggerChance(rodTier)
                : config.getVanillaTriggerChance();
        if (rng.nextDouble() >= triggerChance) {
            return;
        }

        FishHook hook = event.getHook();
        Location hookLoc = hook.getLocation();
        World world = hookLoc.getWorld();
        FishBiomePool pool = FishBiomePool.resolve(
                world.getEnvironment(),
                hookLoc.getBlock().getBiome(),
                hookLoc.getBlockY(),
                hookLoc.getBlock().getLightFromSky()
        );
        boolean isNight = world.getTime() >= 13000L && world.getTime() <= 23000L;
        boolean isRaining = world.hasStorm();
        int waterDepth = measureWaterDepth(hookLoc);

        boolean hasNightMod = modules.contains(FishingRodModule.NIGHT);
        boolean hasRainMod = modules.contains(FishingRodModule.RAIN);
        boolean hasDeepMod = modules.contains(FishingRodModule.DEEP_WATER);
        boolean hasCodexMod = modules.contains(FishingRodModule.CODEX);
        boolean hasGiantMod = modules.contains(FishingRodModule.GIANT);
        boolean hasBiomeMod = modules.contains(FishingRodModule.BIOME);

        // 檢查副手是否有魚餌（魚餌可提高稀有／史詩／傳說權重）
        double baitBoost = consumeOffhandBaitIfPresent(player, modules.contains(FishingRodModule.BAIT_SAVER));

        // 讀取 mcMMO 釣魚等級作為微幅加成（軟依賴，讀不到當 0）
        int mcmmoFishingLv = readMcMmoFishingLevel(player);
        double mcmmoBoost = Math.min(0.25, mcmmoFishingLv * 0.0005);

        boolean caughtLegendaryRecently = (System.currentTimeMillis() - track.lastLegendaryMillis)
                < (config.getAfkLegendaryWindowMinutes() * 60_000L);
        double afkFactor = config.computeAfkLegendaryFactor(track.sameSpotCasts, caughtLegendaryRecently);

        FishSpecies rolled = rollSpecies(
                pool, rodTier, isNight, isRaining, waterDepth,
                hasNightMod, hasRainMod, hasDeepMod, hasCodexMod, hasBiomeMod,
                baitBoost, mcmmoBoost, afkFactor, triggerChance,
                player.getUniqueId(), rng
        );
        if (rolled == null) {
            return;
        }

        double sizeCm = rolled.rollSizeCm(rng.nextDouble(), hasGiantMod);
        ItemStack fishItem = codec.createFish(rolled, sizeCm, player.getName());
        caughtItemEntity.setItemStack(fishItem);
        beamService.trackItemEntity(caughtItemEntity);

        // 上鉤水花粒子與音效演出
        playCatchEffects(player, hookLoc, rolled.getRarity());
        handlePostCatchRecords(player, rolled, sizeCm, track);

        // 雙釣模組：12% 機率額外釣起一條同池魚
        if (modules.contains(FishingRodModule.DOUBLE_CATCH) && rng.nextDouble() < 0.12) {
            double size2 = rolled.rollSizeCm(rng.nextDouble(), hasGiantMod);
            ItemStack bonus = codec.createFish(rolled, size2, player.getName());
            Item dropped = world.dropItemNaturally(player.getLocation(), bonus);
            beamService.trackItemEntity(dropped);
            handlePostCatchRecords(player, rolled, size2, track);
            player.sendMessage(BaseMenu.colorizeItemText("&b[釣魚] 雙釣模組觸發！額外獲得一條 " + rolled.getColoredName() + "&b！"));
        }
    }

    private FishSpecies rollSpecies(
            FishBiomePool pool,
            int rodTier,
            boolean isNight,
            boolean isRaining,
            int waterDepth,
            boolean hasNightMod,
            boolean hasRainMod,
            boolean hasDeepMod,
            boolean hasCodexMod,
            boolean hasBiomeMod,
            double baitBoost,
            double mcmmoBoost,
            double afkFactor,
            double triggerChance,
            UUID playerId,
            ThreadLocalRandom rng
    ) {
        boolean allowHighTier = rodTier > 0;
        List<FishSpecies> eligible = new ArrayList<>();
        for (FishSpecies sp : FishSpecies.getActiveSpecies()) {
            if (sp.getPool() != pool) {
                continue;
            }
            if (!allowHighTier && (sp.getRarity() == FishRarity.EPIC || sp.getRarity() == FishRarity.LEGENDARY)) {
                continue;
            }
            if (sp.getCondition().matches(isNight, isRaining, waterDepth, hasNightMod, hasRainMod, hasDeepMod)) {
                eligible.add(sp);
            }
        }
        if (eligible.isEmpty()) {
            return null;
        }

        // 計算實得傳說封頂（0.80% 單竿封頂）
        double legWeight = config.getBaseWeight(FishRarity.LEGENDARY)
                * (1.0 + rodTier * 0.25 + baitBoost + mcmmoBoost + (hasBiomeMod ? 0.2 : 0.0))
                * afkFactor;
        double epicWeight = config.getBaseWeight(FishRarity.EPIC)
                * (1.0 + rodTier * 0.15 + baitBoost * 0.6 + mcmmoBoost + (hasBiomeMod ? 0.15 : 0.0));
        double rareWeight = config.getBaseWeight(FishRarity.RARE)
                * (1.0 + rodTier * 0.08 + baitBoost * 0.3 + mcmmoBoost);
        double commonWeight = config.getBaseWeight(FishRarity.COMMON);

        double nonLegSum = commonWeight + rareWeight + (allowHighTier ? epicWeight : 0.0);
        double maxLegRatio = Math.min(0.25, config.getMaxLegendaryRealChance() / Math.max(0.01, triggerChance));
        double maxLegWeight = (nonLegSum * maxLegRatio) / Math.max(0.01, 1.0 - maxLegRatio);
        legWeight = Math.min(legWeight, maxLegWeight);

        double total = 0.0;
        double[] weights = new double[eligible.size()];
        for (int i = 0; i < eligible.size(); i++) {
            FishSpecies sp = eligible.get(i);
            double w = switch (sp.getRarity()) {
                case COMMON -> commonWeight;
                case RARE -> rareWeight;
                case EPIC -> epicWeight;
                case LEGENDARY -> legWeight;
            };
            if (hasCodexMod && !repository.hasUnlocked(playerId, sp)) {
                w *= 2.0;
            }
            weights[i] = w;
            total += w;
        }
        if (total <= 0.0) {
            return eligible.get(0);
        }
        double pick = rng.nextDouble() * total;
        double acc = 0.0;
        for (int i = 0; i < eligible.size(); i++) {
            acc += weights[i];
            if (pick <= acc) {
                return eligible.get(i);
            }
        }
        return eligible.get(eligible.size() - 1);
    }

    private void handlePostCatchRecords(Player player, FishSpecies species, double sizeCm, AfkTrack track) {
        FishingCodexRepository.CatchUpdateResult res = repository.recordCatch(
                player.getUniqueId(), player.getName(), species, sizeCm
        );
        String sizeStr = String.format(Locale.ROOT, "%.1f cm", sizeCm);
        if (res.firstDiscovery()) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&a[釣魚圖鑑] 新魚種登錄！獲得 " + species.getColoredName()
                            + " &7(" + sizeStr + ") &8[進度 " + res.totalUniqueUnlocked() + "/"
                            + FishSpecies.getActiveSpecies().size() + "]"
            ));
            titleManager.syncPlayerTitle(player);
        } else if (res.newPersonalRecord()) {
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&e✦ 突破個人紀錄！" + species.getColoredName() + " &f" + sizeStr
            ));
        }

        if (species.getRarity() == FishRarity.LEGENDARY) {
            track.lastLegendaryMillis = System.currentTimeMillis();
            boolean muted = isLegendaryMutedFor(player);
            String msg = "&6&l✦ 傳說魚獲！&f" + player.getName() + " &e釣起了傳說級 "
                    + species.getColoredName() + " &e（&f" + sizeStr + "&e）！";
            if (muted) {
                player.sendMessage(BaseMenu.colorizeItemText(msg + " &8[已開啟靜音僅本人可見]"));
            } else {
                Bukkit.broadcast(BaseMenu.colorizeItemText(msg));
                if (plugin.getDiscordBridgeManager() != null) {
                    try {
                        plugin.getDiscordBridgeManager().sendSystemNotice(
                                "✦ 傳說魚獲！",
                                player.getName() + " 釣起了傳說級 **" + species.getDisplayName() + "**（" + sizeStr + "）！",
                                new Color(255, 200, 30)
                        );
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }

    private void playCatchEffects(Player player, Location hookLoc, FishRarity rarity) {
        World w = hookLoc.getWorld();
        if (w == null) return;
        w.spawnParticle(Particle.SPLASH, hookLoc, 16, 0.35, 0.2, 0.35, 0.1);
        if (rarity == FishRarity.LEGENDARY) {
            w.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.85f, 1.1f);
            w.spawnParticle(Particle.TOTEM_OF_UNDYING, hookLoc.clone().add(0, 0.5, 0), 24, 0.4, 0.5, 0.4, 0.15);
        } else if (rarity == FishRarity.EPIC) {
            w.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
        } else if (rarity == FishRarity.RARE) {
            w.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
        }
    }

    // ==================== 傳說／史詩魚防烹飪保護 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFurnaceSmelt(FurnaceSmeltEvent event) {
        FishItemCodec.FishRecord rec = codec.readFish(event.getSource());
        if (rec != null && (rec.species().getRarity() == FishRarity.LEGENDARY || rec.species().getRarity() == FishRarity.EPIC)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFurnaceBurn(FurnaceBurnEvent event) {
        if (event.getBlock().getState() instanceof org.bukkit.block.Furnace furnace) {
            FishItemCodec.FishRecord rec = codec.readFish(furnace.getInventory().getSmelting());
            if (rec != null && (rec.species().getRarity() == FishRarity.LEGENDARY || rec.species().getRarity() == FishRarity.EPIC)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCampfireInteract(PlayerInteractEvent event) {
        Block clicked = event.getClickedBlock();
        if (clicked == null || (clicked.getType() != Material.CAMPFIRE && clicked.getType() != Material.SOUL_CAMPFIRE)) {
            return;
        }
        ItemStack item = event.getItem();
        FishItemCodec.FishRecord rec = codec.readFish(item);
        if (rec != null && (rec.species().getRarity() == FishRarity.LEGENDARY || rec.species().getRarity() == FishRarity.EPIC)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(BaseMenu.colorizeItemText("&c[釣魚] 傳說與史詩級收集魚不可放上營火烹飪！"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFurnaceClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory() instanceof FurnaceInventory)) {
            return;
        }
        ItemStack item = event.getCurrentItem();
        FishItemCodec.FishRecord rec = codec.readFish(item);
        if (rec != null && (rec.species().getRarity() == FishRarity.LEGENDARY || rec.species().getRarity() == FishRarity.EPIC)
                && event.isShiftClick()) {
            event.setCancelled(true);
            event.getWhoClicked().sendMessage(BaseMenu.colorizeItemText("&c[釣魚] 傳說與史詩級收集魚不可放進熔爐烹飪！"));
        }
    }

    // ==================== 輔助方法 ====================

    private AfkTrack updateAfkTrack(Player player, boolean isCatch) {
        AfkTrack t = afkTracks.computeIfAbsent(player.getUniqueId(), k -> new AfkTrack());
        Location loc = player.getLocation();
        boolean samePos = (loc.getBlockX() == t.lastBlockX && loc.getBlockZ() == t.lastBlockZ
                && Math.abs(loc.getYaw() - t.lastYaw) < 2.0f);
        if (samePos) {
            if (isCatch) t.sameSpotCasts++;
            else t.stillBites++;
        } else {
            t.lastBlockX = loc.getBlockX();
            t.lastBlockZ = loc.getBlockZ();
            t.lastYaw = loc.getYaw();
            t.sameSpotCasts = isCatch ? 1 : 0;
            t.stillBites = 0;
        }
        return t;
    }

    private static ItemStack resolveFishingRod(Player player) {
        ItemStack main = player.getInventory().getItemInMainHand();
        if (main.getType() == Material.FISHING_ROD) {
            return main;
        }
        ItemStack off = player.getInventory().getItemInOffHand();
        return off.getType() == Material.FISHING_ROD ? off : main;
    }

    private static int measureWaterDepth(Location hookLoc) {
        int depth = 0;
        Block cur = hookLoc.getBlock();
        for (int i = 0; i < 12; i++) {
            Material m = cur.getRelative(0, -i, 0).getType();
            if (m == Material.WATER || m == Material.KELP || m == Material.KELP_PLANT || m == Material.SEAGRASS || m == Material.TALL_SEAGRASS) {
                depth++;
            } else {
                break;
            }
        }
        return depth;
    }

    private double consumeOffhandBaitIfPresent(Player player, boolean hasBaitSaver) {
        ItemStack off = player.getInventory().getItemInOffHand();
        if (off.getType().isAir() || !off.hasItemMeta()) {
            return 0.0;
        }
        Double boost = off.getItemMeta().getPersistentDataContainer()
                .get(new NamespacedKey(plugin, "sfu_fishing_bait_boost"), PersistentDataType.DOUBLE);
        if (boost == null || boost <= 0.0) {
            return 0.0;
        }
        if (!hasBaitSaver || ThreadLocalRandom.current().nextDouble() >= 0.40) {
            if (off.getAmount() <= 1) {
                player.getInventory().setItemInOffHand(null);
            } else {
                off.setAmount(off.getAmount() - 1);
                player.getInventory().setItemInOffHand(off);
            }
        }
        return boost;
    }

    private int readMcMmoFishingLevel(Player player) {
        if (plugin.getMcMmoBridgeManager() == null || !plugin.getMcMmoBridgeManager().isAvailable()) {
            return 0;
        }
        try {
            return plugin.getMcMmoBridgeManager().getSkillLevel(player, "FISHING");
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
