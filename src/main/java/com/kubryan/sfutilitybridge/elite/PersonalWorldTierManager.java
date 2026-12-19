package com.kubryan.sfutilitybridge.elite;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.affix.AffixData;
import com.kubryan.sfutilitybridge.affix.AffixManager;
import com.kubryan.sfutilitybridge.affix.AffixRarity;
import com.kubryan.sfutilitybridge.combat.CombatBalanceCalculator;
import com.kubryan.sfutilitybridge.combat.CombatRecursionGuard;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Statistic;
import org.bukkit.World;
import org.bukkit.advancement.Advancement;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 個人 5 階世界階級管理器（支援回溯偵測既有進度／成就／擊殺統計，絕不卡關）：
 * <ul>
 *     <li>資料保存於 {@code plugins/SFUtilityBridge/content/world-tiers.yml}（零破壞性遷移）。</li>
 *     <li>僅縮放該玩家自身受到的怪物傷害與個人掉落／重鑄／附魔／釣魚加成，絕不連累同區低階玩家。</li>
 * </ul>
 */
public final class PersonalWorldTierManager implements Listener {

    private static final long SWITCH_COOLDOWN_MS = 10_000L;

    private record TierProfile(int selectedTier, int unlockedMask) {}

    private final SFUtilityBridge plugin;
    private final WorldTierResolver worldTierResolver;
    private final File storageFile;

    private final Map<UUID, TierProfile> profiles = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastSwitchMillis = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastOneShotGateMillis = new ConcurrentHashMap<>();
    private volatile boolean dirty = false;

    public PersonalWorldTierManager(SFUtilityBridge plugin, WorldTierResolver worldTierResolver) {
        this.plugin = plugin;
        this.worldTierResolver = worldTierResolver;
        this.storageFile = new File(plugin.getDataFolder(), "content/world-tiers.yml");
        load();
    }

    public void load() {
        profiles.clear();
        if (!storageFile.exists()) {
            return;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(storageFile);
        ConfigurationSection sec = yml.getConfigurationSection("players");
        if (sec == null) {
            return;
        }
        for (String key : sec.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                int selected = Math.clamp(sec.getInt(key + ".selected", 0), 0, 4);
                int mask = sec.getInt(key + ".unlocked-mask", 1) | 1;
                profiles.put(uuid, new TierProfile(selected, mask));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public synchronized void save() {
        if (!dirty && storageFile.exists()) {
            return;
        }
        File parent = storageFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        YamlConfiguration yml = new YamlConfiguration();
        for (Map.Entry<UUID, TierProfile> entry : profiles.entrySet()) {
            String base = "players." + entry.getKey();
            yml.set(base + ".selected", entry.getValue().selectedTier());
            yml.set(base + ".unlocked-mask", entry.getValue().unlockedMask());
        }
        try {
            yml.save(storageFile);
            dirty = false;
        } catch (IOException ex) {
            plugin.getLogger().warning("儲存個人世界階級資料失敗：" + ex.getMessage());
        }
    }

    public void shutdown() {
        save();
        lastSwitchMillis.clear();
        lastOneShotGateMillis.clear();
    }

    public int getSelectedTier(UUID playerId) {
        if (playerId == null) {
            return 0;
        }
        return profiles.getOrDefault(playerId, new TierProfile(0, 1)).selectedTier();
    }

    public int getUnlockedMask(UUID playerId) {
        if (playerId == null) {
            return 1;
        }
        return profiles.getOrDefault(playerId, new TierProfile(0, 1)).unlockedMask() | 1;
    }

    public boolean isUnlocked(UUID playerId, int tierLevel) {
        return PersonalWorldTier.isTierUnlocked(getUnlockedMask(playerId), tierLevel);
    }

    /**
     * 取得玩家當下最終有效階級：{@code Math.max(個人選擇階級, 當前世界／星球基礎階級)}。
     */
    public int getEffectiveTier(Player player) {
        if (player == null) {
            return 0;
        }
        int personal = getSelectedTier(player.getUniqueId());
        int worldBase = worldTierResolver.resolve(player.getWorld());
        return PersonalWorldTier.mergeEffectiveTier(personal, worldBase);
    }

    public PersonalWorldTier getEffectiveTierEnum(Player player) {
        return PersonalWorldTier.fromLevel(getEffectiveTier(player));
    }

    /**
     * 回溯檢查玩家裝備、成就、擊殺統計與當前維度，自動解鎖所有已達標階級。
     */
    public int evaluateAndUnlock(Player player) {
        if (player == null || !player.isOnline()) {
            return 0;
        }
        UUID uuid = player.getUniqueId();
        TierProfile old = profiles.getOrDefault(uuid, new TierProfile(0, 1));
        int newMask = old.unlockedMask() | 1;

        // 1. 檢查穿戴詞綴裝
        AffixManager affixMgr = plugin.getAffixManager();
        if (affixMgr != null && affixMgr.getConfig().isEnabled()) {
            List<AffixRarity> rarities = new ArrayList<>(6);
            var inv = player.getInventory();
            ItemStack[] equipped = {
                    inv.getItemInMainHand(), inv.getItemInOffHand(),
                    inv.getHelmet(), inv.getChestplate(), inv.getLeggings(), inv.getBoots()
            };
            for (ItemStack s : equipped) {
                if (s == null || s.getType().isAir()) {
                    continue;
                }
                AffixData data = affixMgr.getCodec().read(s);
                if (data != null && !data.isEmpty() && data.rarity() != null) {
                    rarities.add(data.rarity());
                }
            }
            int gearMax = PersonalWorldTier.computeGearUnlockedMaxTier(rarities);
            newMask = PersonalWorldTier.unlockUpTo(newMask, gearMax);
        }

        // 2. 檢查維度與既有原版成就（回溯友善，已打過龍的玩家立即解鎖！）
        World.Environment env = player.getWorld().getEnvironment();
        if (env == World.Environment.NETHER || hasAdvancement(player, "story/enter_the_nether")) {
            newMask = PersonalWorldTier.unlockUpTo(newMask, 1);
        }
        if (env == World.Environment.THE_END || hasAdvancement(player, "story/enter_the_end")) {
            newMask = PersonalWorldTier.unlockUpTo(newMask, 2);
        }
        if (hasAdvancement(player, "end/kill_dragon") || safeKillCount(player, EntityType.ENDER_DRAGON) > 0) {
            newMask = PersonalWorldTier.unlockUpTo(newMask, 3);
        }
        if (hasAdvancement(player, "nether/summon_wither") || safeKillCount(player, EntityType.WITHER) > 0) {
            newMask = PersonalWorldTier.unlockUpTo(newMask, 4);
        }

        if (newMask != old.unlockedMask()) {
            profiles.put(uuid, new TierProfile(old.selectedTier(), newMask));
            dirty = true;
            int highestNew = highestBit(newMask & ~old.unlockedMask());
            if (highestNew > 0) {
                PersonalWorldTier t = PersonalWorldTier.fromLevel(highestNew);
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.1f);
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&6[世界階級] &a已自動解鎖至 " + t.getColoredName()
                                + " &7（輸入 &f/sfbridge tier &7切換難度與加成）"
                ));
            }
            saveAsyncIfDirty();
        }
        return newMask;
    }

    /**
     * 切換個人世界階級（回傳 null 表示成功，否則為錯誤訊息）。
     */
    public String selectTier(Player player, int tierLevel) {
        if (player == null) {
            return "無效的玩家。";
        }
        if (tierLevel < 0 || tierLevel > 4) {
            return "階級範圍須為 0～4。";
        }
        evaluateAndUnlock(player);
        UUID uuid = player.getUniqueId();
        if (!isUnlocked(uuid, tierLevel)) {
            PersonalWorldTier t = PersonalWorldTier.fromLevel(tierLevel);
            return "尚未解鎖 " + t.getColoredName() + " &c（條件：" + t.getUnlockHint() + "）。";
        }
        if (getSelectedTier(uuid) == tierLevel) {
            return null;
        }
        if (!player.isOp() && !player.hasPermission("sfutilitybridge.admin")) {
            long now = System.currentTimeMillis();
            long last = lastSwitchMillis.getOrDefault(uuid, 0L);
            if (now - last < SWITCH_COOLDOWN_MS) {
                long remain = Math.max(1L, (SWITCH_COOLDOWN_MS - (now - last) + 999L) / 1000L);
                return "切換過於頻繁，請於 " + remain + " 秒後再試。";
            }
            lastSwitchMillis.put(uuid, now);
        }

        int mask = getUnlockedMask(uuid);
        profiles.put(uuid, new TierProfile(tierLevel, mask));
        dirty = true;
        saveAsyncIfDirty();
        PersonalWorldTier t = PersonalWorldTier.fromLevel(tierLevel);
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.25f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&6[世界階級] &a已切換個人階級為 " + t.getColoredName()
                        + " &7（怪物傷害 ×" + String.format("%.2f", t.getIncomingMonsterDamageMult())
                        + "｜稀有度加成 +" + String.format("%.2f", t.getRarityBiasBonus()) + "）"
        ));
        return null;
    }

    public void adminUnlockUpTo(UUID targetUuid, int maxTier) {
        if (targetUuid == null) {
            return;
        }
        TierProfile old = profiles.getOrDefault(targetUuid, new TierProfile(0, 1));
        int newMask = PersonalWorldTier.unlockUpTo(old.unlockedMask(), maxTier);
        profiles.put(targetUuid, new TierProfile(old.selectedTier(), newMask));
        dirty = true;
        saveAsyncIfDirty();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                evaluateAndUnlock(player);
            }
        }, 40L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        evaluateAndUnlock(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMonsterDamagePlayer(EntityDamageByEntityEvent event) {
        if (CombatRecursionGuard.isInGuardedDamage() || !(event.getEntity() instanceof Player victim)) {
            return;
        }
        Entity damager = event.getDamager();
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Entity shooter) {
            damager = shooter;
        }

        EliteManager eliteMgr = plugin.getEliteManager();
        EliteMobService eliteService = (eliteMgr != null) ? eliteMgr.getMobService() : null;
        EliteConfig eliteCfg = (eliteMgr != null) ? eliteMgr.getConfig() : null;

        boolean isElite = eliteService != null && damager instanceof LivingEntity living && eliteService.isElite(living);
        if (!isElite && !(damager instanceof Monster)) {
            return;
        }

        double eliteScaledMult = isElite ? eliteService.computeEliteScaledDamageMult((LivingEntity) damager) : 1.0;
        double tierMult = getEffectiveTierEnum(victim).getIncomingMonsterDamageMult();
        double maxCombined = (eliteCfg != null)
                ? eliteCfg.getMaxCombinedDamageMult()
                : CombatBalanceCalculator.DEFAULT_MAX_COMBINED_DAMAGE_MULT;

        double combinedMult = CombatBalanceCalculator.computeIncomingMonsterDamageMult(
                isElite, eliteScaledMult, tierMult, maxCombined
        );
        if (combinedMult > 1.001) {
            event.setDamage(event.getDamage() * combinedMult);
        }

        // 滿血防一擊秒殺保護（One-Shot Gate）
        boolean gateEnabled = eliteCfg == null || eliteCfg.isOneShotGateEnabled();
        if (gateEnabled && event.getFinalDamage() > 0.0) {
            AttributeInstance maxHpAttr = victim.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
            double currentHp = victim.getHealth();
            double absorption = Math.max(0.0, victim.getAbsorptionAmount());
            double finalDmg = event.getFinalDamage();
            double effectiveFinal = Math.max(0.0, finalDmg - absorption);

            long now = System.currentTimeMillis();
            Long lastTrigger = lastOneShotGateMillis.get(victim.getUniqueId());
            boolean onCooldown = lastTrigger != null && (now - lastTrigger) < CombatBalanceCalculator.ONE_SHOT_COOLDOWN_MS;
            if (CombatBalanceCalculator.shouldTriggerOneShotGate(currentHp, maxHp, effectiveFinal, onCooldown)) {
                double allowedFinal = Math.max(0.0, currentHp - 1.0) + absorption;
                double ratio = Math.clamp(allowedFinal / Math.max(0.01, finalDmg), 0.0, 1.0);
                event.setDamage(event.getDamage() * ratio);
                lastOneShotGateMillis.put(victim.getUniqueId(), now);
                victim.getWorld().playSound(victim.getLocation(), Sound.ITEM_TOTEM_USE, 0.45f, 1.5f);
                victim.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, victim.getLocation().add(0, 1.0, 0), 16, 0.3, 0.4, 0.3, 0.15);
                victim.sendActionBar(BaseMenu.colorizeItemText("&e[防秒殺護盾] &f已保留半顆心，冷卻 60 秒"));
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        lastSwitchMillis.remove(uid);
        lastOneShotGateMillis.remove(uid);
        CombatBalanceCalculator.clearPlayerState(uid);
    }

    private void saveAsyncIfDirty() {
        if (!dirty) {
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, this::save);
    }

    private static boolean hasAdvancement(Player player, String keyPath) {
        try {
            Advancement adv = Bukkit.getAdvancement(NamespacedKey.minecraft(keyPath));
            return adv != null && player.getAdvancementProgress(adv).isDone();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int safeKillCount(Player player, EntityType type) {
        try {
            return player.getStatistic(Statistic.KILL_ENTITY, type);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int highestBit(int mask) {
        for (int t = 4; t >= 0; t--) {
            if ((mask & (1 << t)) != 0) {
                return t;
            }
        }
        return 0;
    }
}
