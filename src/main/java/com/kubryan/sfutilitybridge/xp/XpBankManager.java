package com.kubryan.sfutilitybridge.xp;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

public class XpBankManager {

    private final SFUtilityBridge plugin;
    private final File storageFile;
    private final XpBankRepository repository;
    private final Map<UUID, Integer> balances = new ConcurrentHashMap<>();
    private final Map<UUID, CompletableFuture<Void>> pendingWrites = new ConcurrentHashMap<>();
    private static final int MAX_SAFE_LEVEL = 21863;

    public XpBankManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.storageFile = new File(plugin.getDataFolder(), "xp-bank.yml");
        this.repository = (plugin.getDatabaseManager() != null)
                ? new XpBankRepository(plugin.getDatabaseManager())
                : null;
        if (this.repository != null) {
            this.repository.initialize();
        }
        loadBalances();
    }

    public void shutdown() {
        if (!pendingWrites.isEmpty()) {
            CompletableFuture<?>[] inFlight = pendingWrites.values().toArray(new CompletableFuture[0]);
            try {
                CompletableFuture.allOf(inFlight).get(3, TimeUnit.SECONDS);
            } catch (Exception ignored) {
            }
            pendingWrites.clear();
        }
        saveBalancesSync();
    }

    public boolean isFeatureEnabled() {
        return plugin.getConfig().getBoolean("xp-bank.enabled", true);
    }

    public int getBalance(UUID playerUuid) {
        return Math.max(0, balances.getOrDefault(playerUuid, 0));
    }

    public int getMaxStorage() {
        return Math.max(1000, plugin.getConfig().getInt("xp-bank.max-points", 1_000_000));
    }

    /**
     * 存入玩家身上全部經驗值
     */
    public boolean depositAll(Player player) {
        if (!isFeatureEnabled() || player == null) {
            return false;
        }
        int currentXp = getTotalExperience(player);
        if (currentXp <= 0) {
            playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.xp-bank-nothing-to-deposit",
                    "&c你身上目前沒有可存入的經驗值。"
            );
            return false;
        }

        int currentBalance = getBalance(player.getUniqueId());
        int capacity = Math.max(0, getMaxStorage() - currentBalance);
        if (capacity <= 0) {
            playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.xp-bank-full",
                    "&c你的經驗存摺已達儲存上限（&e%max% &c點）。",
                    text -> text.replace("%max%", String.valueOf(getMaxStorage()))
            );
            return false;
        }

        int actualDeposit = Math.min(currentXp, capacity);
        setTotalExperience(player, currentXp - actualDeposit);
        int newBalance = currentBalance + actualDeposit;
        balances.put(player.getUniqueId(), newBalance);
        savePlayerBalance(player.getUniqueId());

        playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.25f);
        BaseMenu.sendConfigMessage(
                plugin,
                player,
                "messages.xp-bank-deposited",
                "&a已存入 &e%amount% &a點經驗值（存摺餘額：&b%balance% &a點）。",
                text -> text
                        .replace("%amount%", String.valueOf(actualDeposit))
                        .replace("%balance%", String.valueOf(newBalance))
        );
        return true;
    }

    /**
     * 存入指定等級數的經驗值（若不足該等級數則存入全部）
     */
    public boolean depositLevels(Player player, int levels) {
        if (!isFeatureEnabled() || player == null) {
            return false;
        }
        int currentXp = getTotalExperience(player);
        if (currentXp <= 0) {
            playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.xp-bank-nothing-to-deposit",
                    "&c你身上目前沒有可存入的經驗值。"
            );
            return false;
        }

        int currentLevel = player.getLevel();
        int targetLevel = Math.max(0, currentLevel - Math.max(1, levels));
        int targetXp = getTotalExperienceForLevel(targetLevel);
        int wantDeposit = Math.max(1, currentXp - targetXp);

        int currentBalance = getBalance(player.getUniqueId());
        int capacity = Math.max(0, getMaxStorage() - currentBalance);
        if (capacity <= 0) {
            playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.xp-bank-full",
                    "&c你的經驗存摺已達儲存上限（&e%max% &c點）。",
                    text -> text.replace("%max%", String.valueOf(getMaxStorage()))
            );
            return false;
        }

        int actualDeposit = Math.min(wantDeposit, capacity);
        setTotalExperience(player, currentXp - actualDeposit);
        int newBalance = currentBalance + actualDeposit;
        balances.put(player.getUniqueId(), newBalance);
        savePlayerBalance(player.getUniqueId());

        playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.25f);
        BaseMenu.sendConfigMessage(
                plugin,
                player,
                "messages.xp-bank-deposited",
                "&a已存入 &e%amount% &a點經驗值（存摺餘額：&b%balance% &a點）。",
                text -> text
                        .replace("%amount%", String.valueOf(actualDeposit))
                        .replace("%balance%", String.valueOf(newBalance))
        );
        return true;
    }

    /**
     * 供「經驗共鳴手鐲」使用：直接將指定點數存入玩家經驗存摺（不從玩家身上扣經驗，回傳實際存入點數）。
     */
    public int depositRawExperience(Player player, int amount) {
        if (!isFeatureEnabled() || player == null || amount <= 0) {
            return 0;
        }
        int currentBalance = getBalance(player.getUniqueId());
        int capacity = Math.max(0, getMaxStorage() - currentBalance);
        if (capacity <= 0) {
            return 0;
        }
        int actual = Math.min(amount, capacity);
        balances.put(player.getUniqueId(), currentBalance + actual);
        savePlayerBalance(player.getUniqueId());
        return actual;
    }

    /**
     * 提領存摺內全部經驗值
     */
    public boolean withdrawAll(Player player) {
        if (!isFeatureEnabled() || player == null) {
            return false;
        }
        int currentBalance = getBalance(player.getUniqueId());
        if (currentBalance <= 0) {
            playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.xp-bank-empty",
                    "&c你的經驗存摺目前沒有餘額。"
            );
            return false;
        }

        int currentXp = getTotalExperience(player);
        int maxCanAdd = Integer.MAX_VALUE - currentXp;
        if (maxCanAdd <= 0) {
            playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.xp-bank-player-max",
                    "&c你身上的經驗值已達上限，無法繼續提領。"
            );
            return false;
        }

        int actualWithdraw = Math.min(currentBalance, maxCanAdd);
        int newBalance = currentBalance - actualWithdraw;
        balances.put(player.getUniqueId(), newBalance);
        savePlayerBalance(player.getUniqueId());
        setTotalExperience(player, currentXp + actualWithdraw);

        playSound(player, Sound.ENTITY_PLAYER_LEVELUP, 1.2f);
        BaseMenu.sendConfigMessage(
                plugin,
                player,
                "messages.xp-bank-withdrawn",
                "&a已提領 &e%amount% &a點經驗值（目前等級：&e%level% 級&a，剩餘餘額：&b%balance% &a點）。",
                text -> text
                        .replace("%amount%", String.valueOf(actualWithdraw))
                        .replace("%level%", String.valueOf(player.getLevel()))
                        .replace("%balance%", String.valueOf(newBalance))
        );
        return true;
    }

    /**
     * 從存摺提領足以讓玩家上升指定等級數的經驗值（若餘額不足則提領全部餘額）
     */
    public boolean withdrawLevels(Player player, int levelsToAdd) {
        if (!isFeatureEnabled() || player == null) {
            return false;
        }
        int currentBalance = getBalance(player.getUniqueId());
        if (currentBalance <= 0) {
            playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.xp-bank-empty",
                    "&c你的經驗存摺目前沒有餘額。"
            );
            return false;
        }

        int currentXp = getTotalExperience(player);
        int maxCanAdd = Integer.MAX_VALUE - currentXp;
        if (maxCanAdd <= 0) {
            playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.xp-bank-player-max",
                    "&c你身上的經驗值已達上限，無法繼續提領。"
            );
            return false;
        }

        long targetLevelLong = Math.min(
                (long) MAX_SAFE_LEVEL,
                (long) Math.max(0, player.getLevel()) + Math.max(1, levelsToAdd)
        );
        long targetXpLong = Math.min((long) Integer.MAX_VALUE, getTotalExperienceForLevelLong((int) targetLevelLong));
        long neededLong = Math.max(1L, targetXpLong - currentXp);
        int actualWithdraw = (int) Math.min(Math.min((long) currentBalance, neededLong), (long) maxCanAdd);

        int newBalance = currentBalance - actualWithdraw;
        balances.put(player.getUniqueId(), newBalance);
        savePlayerBalance(player.getUniqueId());
        setTotalExperience(player, currentXp + actualWithdraw);

        playSound(player, Sound.ENTITY_PLAYER_LEVELUP, 1.2f);
        BaseMenu.sendConfigMessage(
                plugin,
                player,
                "messages.xp-bank-withdrawn",
                "&a已提領 &e%amount% &a點經驗值（目前等級：&e%level% 級&a，剩餘餘額：&b%balance% &a點）。",
                text -> text
                        .replace("%amount%", String.valueOf(actualWithdraw))
                        .replace("%level%", String.valueOf(player.getLevel()))
                        .replace("%balance%", String.valueOf(newBalance))
        );
        return true;
    }

    // =========================================================================
    // 原版精確經驗點數與等級換算
    // =========================================================================

    public int getTotalExperience(Player player) {
        int level = Math.max(0, player.getLevel());
        if (level > MAX_SAFE_LEVEL) {
            return Integer.MAX_VALUE;
        }
        long base = getTotalExperienceForLevelLong(level);
        long progress = Math.round(Math.max(0.0f, Math.min(1.0f, player.getExp())) * (double) getXpToNextLevel(level));
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, base + progress));
    }

    public void setTotalExperience(Player player, int totalXp) {
        int clamped = Math.max(0, totalXp);
        player.setExp(0.0f);
        player.setLevel(0);
        player.setTotalExperience(0);

        int level = estimateLevelForExperience(clamped);
        int baseForLevel = getTotalExperienceForLevel(level);
        int leftover = Math.max(0, clamped - baseForLevel);
        int toNext = getXpToNextLevel(level);

        player.setLevel(level);
        player.setExp(toNext > 0 ? Math.min(0.9999f, (float) leftover / (float) toNext) : 0.0f);
        player.setTotalExperience(clamped);
    }

    public int estimateLevelForExperience(int totalXp) {
        if (totalXp <= 0) {
            return 0;
        }
        int low = 0;
        int high = MAX_SAFE_LEVEL;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (getTotalExperienceForLevelLong(mid) <= totalXp) {
                low = mid;
            } else {
                high = mid - 1;
            }
        }
        return low;
    }

    public static int getTotalExperienceForLevel(int level) {
        long xp = getTotalExperienceForLevelLong(level);
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, xp));
    }

    public static long getTotalExperienceForLevelLong(int level) {
        if (level <= 0) {
            return 0L;
        }
        long lvl = level;
        if (lvl <= 16) {
            return lvl * lvl + 6L * lvl;
        } else if (lvl <= 31) {
            return (5L * lvl * lvl - 81L * lvl) / 2L + 360L;
        } else {
            return (9L * lvl * lvl - 325L * lvl) / 2L + 2220L;
        }
    }

    public static int getXpToNextLevel(int level) {
        if (level < 0) return 0;
        if (level >= 30) return 112 + (level - 30) * 9;
        if (level >= 15) return 37 + (level - 15) * 5;
        return 7 + level * 2;
    }

    // =========================================================================
    // YAML 持久化儲存
    // =========================================================================

    private void loadBalances() {
        balances.clear();
        if (repository != null && repository.isReady()) {
            balances.putAll(repository.loadAllSync());
            if (balances.isEmpty() && storageFile.exists()) {
                loadBalancesFromYaml();
                if (!balances.isEmpty()) {
                    repository.saveAllSync(balances);
                }
                AbstractRepository.archiveMigratedFile(storageFile, plugin.getLogger());
            }
            return;
        }
        loadBalancesFromYaml();
    }

    private void loadBalancesFromYaml() {
        if (!storageFile.exists()) {
            return;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(storageFile);
        ConfigurationSection section = cfg.getConfigurationSection("balances");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                int amount = Math.max(0, section.getInt(key, 0));
                if (amount > 0) {
                    balances.put(uuid, amount);
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void savePlayerBalance(UUID uuid) {
        if (repository != null && repository.isReady()) {
            CompletableFuture<Void> chained = pendingWrites.compute(uuid, (key, prev) -> {
                CompletableFuture<Void> base = (prev != null)
                        ? prev.exceptionally(ex -> null)
                        : CompletableFuture.completedFuture(null);
                return base.thenCompose(ignored -> repository.upsertBalanceAsync(uuid, getBalance(uuid)))
                        .thenAccept(rows -> {
                        })
                        .exceptionally(ex -> {
                            plugin.getLogger().log(Level.WARNING, "非同步儲存經驗銀行餘額失敗 (" + uuid + ")", ex);
                            return null;
                        });
            });
            if (chained != null) {
                chained.whenComplete((v, err) -> pendingWrites.remove(uuid, chained));
            }
            return;
        }
        saveBalancesToYaml();
    }

    private void saveBalances() {
        if (repository != null && repository.isReady()) {
            Map<UUID, Integer> snapshot = Map.copyOf(balances);
            repository.saveAllAsync(snapshot).exceptionally(ex -> {
                plugin.getLogger().log(Level.WARNING, "非同步整批儲存經驗銀行餘額失敗", ex);
                return null;
            });
            return;
        }
        saveBalancesToYaml();
    }

    private void saveBalancesSync() {
        if (repository != null && repository.isReady()) {
            try {
                repository.saveAllSync(balances);
            } catch (RuntimeException ex) {
                plugin.getLogger().log(Level.SEVERE, "同步儲存經驗銀行餘額至資料庫失敗", ex);
            }
            return;
        }
        saveBalancesToYaml();
    }

    private void saveBalancesToYaml() {
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            return;
        }
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<UUID, Integer> entry : balances.entrySet()) {
            if (entry.getValue() > 0) {
                cfg.set("balances." + entry.getKey(), entry.getValue());
            }
        }
        try {
            cfg.save(storageFile);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "儲存 xp-bank.yml 失敗", e);
        }
    }

    private void playSound(Player player, Sound sound, float pitch) {
        boolean soundsEnabled = (plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getGuiBoolean("sounds-enabled", true)
                : plugin.getConfig().getBoolean("gui.sounds-enabled", true);
        if (player != null && soundsEnabled) {
            player.playSound(player.getLocation(), sound, 0.8f, pitch);
        }
    }
}