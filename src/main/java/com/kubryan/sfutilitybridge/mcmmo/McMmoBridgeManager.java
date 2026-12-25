package com.kubryan.sfutilitybridge.mcmmo;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.PluginManager;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * mcMMO 軟依賴橋接與防衝突管理器（零硬編譯依賴，未安裝 mcMMO 時自動休眠）：
 * <ul>
 *     <li>領地保護連動：在無破壞權限的他人領地攔截爆破採礦／伐木／超級挖掘／大地祝福等破壞型技能；在禁 PvP 領地攔截解除武裝（Disarm）。</li>
 *     <li>連鎖砍樹／連鎖挖礦智慧避讓：當玩家發動 Tree Feller／Super Breaker／Giga Drill 時通知 SFU 暫讓，避免雙重觸發。</li>
 *     <li>戰力與技能查詢：提供側邊欄總戰力顯示，以及 Java GUI／基岩版原生表單的技能總覽入口。</li>
 * </ul>
 */
public final class McMmoBridgeManager implements Listener {

    private static final Set<String> DESTRUCTIVE_ABILITIES = Set.of(
            "TREE_FELLER",
            "SUPER_BREAKER",
            "GIGA_DRILL_BREAKER",
            "BLAST_MINING",
            "GREEN_TERRA"
    );

    private static final Map<String, String> SKILL_DISPLAY_NAMES = Map.ofEntries(
            Map.entry("MINING", "採礦"),
            Map.entry("WOODCUTTING", "伐木"),
            Map.entry("HERBALISM", "草藥學"),
            Map.entry("EXCAVATION", "挖掘"),
            Map.entry("FISHING", "釣魚"),
            Map.entry("SWORDS", "劍術"),
            Map.entry("AXES", "斧術"),
            Map.entry("ARCHERY", "箭術"),
            Map.entry("UNARMED", "格鬥"),
            Map.entry("ACROBATICS", "特技"),
            Map.entry("TAMING", "馴獸"),
            Map.entry("REPAIR", "修理"),
            Map.entry("ALCHEMY", "煉金"),
            Map.entry("CROSSBOWS", "弩術"),
            Map.entry("TRIDENTS", "三叉戟"),
            Map.entry("MACES", "重錘"),
            Map.entry("SALVAGE", "分解"),
            Map.entry("SMELTING", "熔煉")
    );

    private final SFUtilityBridge plugin;
    private boolean available;
    private boolean enabled;
    private boolean protectClaims;
    private boolean yieldTreeChop;
    private boolean yieldVeinMiner;
    private boolean actionBarXp;

    private Method treeFellerMethod;
    private Method superBreakerMethod;
    private Method gigaDrillMethod;
    private Method getPowerLevelMethod;
    private Method getSkillLevelMethod;
    private Method getXpMethod;
    private Method getXpToNextLevelMethod;

    public McMmoBridgeManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
        initReflection();
    }

    public void reload() {
        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("mcmmo-bridge.enabled", true);
        this.protectClaims = cfg.getBoolean("mcmmo-bridge.protect-claims", true);
        this.yieldTreeChop = cfg.getBoolean("mcmmo-bridge.yield-tree-chop", true);
        this.yieldVeinMiner = cfg.getBoolean("mcmmo-bridge.yield-vein-miner", true);
        this.actionBarXp = cfg.getBoolean("mcmmo-bridge.actionbar-xp", true);
    }

    private void initReflection() {
        PluginManager pm = Bukkit.getPluginManager();
        if (!pm.isPluginEnabled("mcMMO")) {
            this.available = false;
            return;
        }
        try {
            Class<?> abilityApi = Class.forName("com.gmail.nossr50.api.AbilityAPI");
            this.treeFellerMethod = abilityApi.getMethod("treeFellerEnabled", Player.class);
            this.superBreakerMethod = abilityApi.getMethod("superBreakerEnabled", Player.class);
            this.gigaDrillMethod = abilityApi.getMethod("gigaDrillBreakerEnabled", Player.class);

            Class<?> expApi = Class.forName("com.gmail.nossr50.api.ExperienceAPI");
            this.getPowerLevelMethod = expApi.getMethod("getPowerLevel", Player.class);
            this.getSkillLevelMethod = expApi.getMethod("getLevel", Player.class, String.class);
            this.getXpMethod = expApi.getMethod("getXP", Player.class, String.class);
            this.getXpToNextLevelMethod = expApi.getMethod("getXPToNextLevel", Player.class, String.class);

            this.available = true;
            plugin.getLogger().info("已偵測到 mcMMO，已啟用 SFUtilityBridge 軟依賴整合（領地保護／砍樹挖礦避讓／戰力顯示）。");
        } catch (Throwable ex) {
            this.available = false;
            plugin.getLogger().warning("初始化 mcMMO API 橋接失敗（已略過）: " + ex.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    public void registerEvents(PluginManager pm) {
        if (!available) {
            return;
        }
        try {
            Class<? extends Event> activateEventCls = (Class<? extends Event>)
                    Class.forName("com.gmail.nossr50.events.skills.abilities.McMMOPlayerAbilityActivateEvent");
            Method getPlayer = activateEventCls.getMethod("getPlayer");
            Method getAbility = activateEventCls.getMethod("getAbility");

            pm.registerEvent(activateEventCls, this, EventPriority.HIGH, (listener, event) -> {
                if (!enabled || !protectClaims || !(event instanceof Cancellable cancellable) || cancellable.isCancelled()) {
                    return;
                }
                try {
                    Player player = (Player) getPlayer.invoke(event);
                    Object abilityObj = getAbility.invoke(event);
                    if (player == null || abilityObj == null) {
                        return;
                    }
                    String abilityName = abilityObj.toString();
                    if (!DESTRUCTIVE_ABILITIES.contains(abilityName)) {
                        return;
                    }
                    ClaimManager cm = plugin.getClaimManager();
                    if (cm == null || !cm.settings().isEnabled()) {
                        return;
                    }
                    Claim claim = cm.getClaimAt(player.getLocation());
                    if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.DESTROY)) {
                        cancellable.setCancelled(true);
                        BaseMenu.sendConfigMessage(plugin, player, "messages.mcmmo-claim-blocked",
                                "&c你在此領地沒有破壞權限，無法發動 mcMMO 破壞型技能。");
                    }
                } catch (Throwable ignored) {
                }
            }, plugin, true);
        } catch (Throwable ex) {
            plugin.getLogger().warning("註冊 mcMMO 技能啟動保護監聽失敗: " + ex.getMessage());
        }

        try {
            Class<? extends Event> disarmEventCls = (Class<? extends Event>)
                    Class.forName("com.gmail.nossr50.events.skills.unarmed.McMMOPlayerDisarmEvent");
            Method getDefender = disarmEventCls.getMethod("getDefender");

            pm.registerEvent(disarmEventCls, this, EventPriority.HIGH, (listener, event) -> {
                if (!enabled || !protectClaims || !(event instanceof Cancellable cancellable) || cancellable.isCancelled()) {
                    return;
                }
                try {
                    Player defender = (Player) getDefender.invoke(event);
                    if (defender == null) {
                        return;
                    }
                    ClaimManager cm = plugin.getClaimManager();
                    if (cm == null || !cm.settings().isEnabled()) {
                        return;
                    }
                    Claim claim = cm.getClaimAt(defender.getLocation());
                    if (claim != null && !cm.flagResolver().isAllowed(defender, claim, LandFlag.PVP)) {
                        cancellable.setCancelled(true);
                    }
                } catch (Throwable ignored) {
                }
            }, plugin, true);
        } catch (Throwable ex) {
            plugin.getLogger().warning("註冊 mcMMO 解除武裝保護監聽失敗: " + ex.getMessage());
        }

        // 監聽 mcMMO 技能經驗獲取事件，以簡潔 ActionBar 取代頂部 BossBar（避免與準心透視重疊）
        try {
            Class<? extends Event> xpEventCls = (Class<? extends Event>)
                    Class.forName("com.gmail.nossr50.events.experience.McMMOPlayerXpGainEvent");
            Method getPlayer = xpEventCls.getMethod("getPlayer");
            Method getSkill = xpEventCls.getMethod("getSkill");
            Method getRawXpGained = xpEventCls.getMethod("getRawXpGained");
            Method setRawXpGained = xpEventCls.getMethod("setRawXpGained", float.class);

            // 菁英怪模組已移除，不再掛載額外 mcMMO 經驗上限攔截

            pm.registerEvent(xpEventCls, this, EventPriority.MONITOR, (listener, event) -> {
                if (!enabled || !actionBarXp) {
                    return;
                }
                if (event instanceof Cancellable c && c.isCancelled()) {
                    return;
                }
                try {
                    Player player = (Player) getPlayer.invoke(event);
                    Object skillObj = getSkill.invoke(event);
                    Object gainedObj = getRawXpGained.invoke(event);
                    if (player == null || skillObj == null || !(gainedObj instanceof Number num)) {
                        return;
                    }
                    int gained = Math.round(num.floatValue());
                    if (gained <= 0) {
                        return;
                    }
                    String skillKey = skillObj.toString().toUpperCase(java.util.Locale.ROOT);
                    // 延遲 1 tick 讀取已加完經驗後的最新等級與進度
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline() || !enabled || !actionBarXp) {
                            return;
                        }
                        sendXpActionBar(player, skillKey, gained);
                    });
                } catch (Throwable ignored) {
                }
            }, plugin, true);
        } catch (Throwable ex) {
            plugin.getLogger().warning("註冊 mcMMO 經驗 ActionBar 監聽失敗: " + ex.getMessage());
        }
    }

    private void sendXpActionBar(Player player, String skillKey, int gained) {
        int level = getSkillLevel(player, skillKey);
        int curXp = invokeIntMethod(getXpMethod, player, skillKey);
        int needXp = Math.max(1, invokeIntMethod(getXpToNextLevelMethod, player, skillKey));
        double ratio = Math.clamp((double) curXp / needXp, 0.0, 1.0);
        int filled = (int) Math.round(ratio * 10);
        String bar = "&a" + "█".repeat(filled) + "&8" + "░".repeat(10 - filled);
        String name = SKILL_DISPLAY_NAMES.getOrDefault(skillKey, skillKey);
        String msg = "&6⚔ " + name + " &fLv." + level
                + " &e+" + gained + " XP "
                + "&8[" + bar + "&8] &7" + curXp + "/" + needXp;
        player.sendActionBar(BaseMenu.colorizeItemText(msg));
    }

    private int invokeIntMethod(Method method, Player player, String skillKey) {
        if (method == null) {
            return 0;
        }
        try {
            Object val = method.invoke(null, player, skillKey);
            return val instanceof Integer i ? i : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public boolean isAvailable() {
        return available && enabled;
    }

    public boolean shouldYieldTreeChop(Player player) {
        if (!isAvailable() || !yieldTreeChop || player == null || treeFellerMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(treeFellerMethod.invoke(null, player));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public boolean shouldYieldVeinMiner(Player player) {
        if (!isAvailable() || !yieldVeinMiner || player == null) {
            return false;
        }
        try {
            boolean sb = superBreakerMethod != null && Boolean.TRUE.equals(superBreakerMethod.invoke(null, player));
            boolean gd = gigaDrillMethod != null && Boolean.TRUE.equals(gigaDrillMethod.invoke(null, player));
            return sb || gd;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public int getPowerLevel(Player player) {
        if (!isAvailable() || player == null || getPowerLevelMethod == null) {
            return -1;
        }
        try {
            Object val = getPowerLevelMethod.invoke(null, player);
            return val instanceof Integer i ? i : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    public int getSkillLevel(Player player, String skillKey) {
        if (!isAvailable() || player == null || getSkillLevelMethod == null) {
            return 0;
        }
        try {
            Object val = getSkillLevelMethod.invoke(null, player, skillKey);
            return val instanceof Integer i ? i : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public Map<String, Integer> getPrimarySkillLevels(Player player) {
        Map<String, Integer> map = new LinkedHashMap<>();
        String[] skills = {
                "MINING", "WOODCUTTING", "HERBALISM", "EXCAVATION", "FISHING",
                "SWORDS", "AXES", "ARCHERY", "UNARMED", "ACROBATICS",
                "TAMING", "REPAIR", "ALCHEMY"
        };
        for (String skill : skills) {
            map.put(skill, getSkillLevel(player, skill));
        }
        return map;
    }

    public void openSkillMenu(Player player) {
        if (!isAvailable()) {
            player.sendMessage(BaseMenu.colorizeItemText("&c伺服器目前未啟用 mcMMO 技能系統。"));
            return;
        }
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().isAvailableFor(player)) {
            plugin.getBedrockFormManager().openMcMmoForm(player);
            return;
        }
        new McMmoMenu(plugin, player).open();
    }

    /**
     * 透過反射讀取 mcMMO 資料庫全服戰力排行榜（相容在線＋離線玩家）；
     * 若 mcMMO 資料庫介面版本不同，自動降級為讀取目前在線玩家戰力，確保永不報錯。
     */
    public Map<String, Long> readPowerLeaderboard(int limit) {
        Map<String, Long> result = new LinkedHashMap<>();
        if (!isAvailable() || limit <= 0) {
            return result;
        }
        try {
            Class<?> mcmmoCls = Class.forName("com.gmail.nossr50.mcMMO");
            Object dbMgr = mcmmoCls.getMethod("getDatabaseManager").invoke(null);
            if (dbMgr != null) {
                Method readLb = null;
                for (Method m : dbMgr.getClass().getMethods()) {
                    if ("readLeaderboard".equals(m.getName()) && m.getParameterCount() == 3) {
                        readLb = m;
                        break;
                    }
                }
                if (readLb != null) {
                    Object rawList = readLb.invoke(dbMgr, null, 1, Math.max(10, limit));
                    if (rawList instanceof java.util.List<?> stats) {
                        for (Object stat : stats) {
                            if (stat == null) continue;
                            String name = extractFieldOrGetterString(stat, "name", "getName");
                            long val = extractFieldOrGetterLong(stat, "statVal", "getStatVal");
                            if (name != null && !name.isBlank() && val > 0L) {
                                result.put(name, val);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        // 補上／覆蓋最新在線玩家戰力，確保即時性與降級備援
        for (Player p : Bukkit.getOnlinePlayers()) {
            int pw = getPowerLevel(p);
            if (pw > 0) {
                result.put(p.getName(), (long) pw);
            }
        }
        return result;
    }

    private static String extractFieldOrGetterString(Object obj, String fieldName, String getterName) {
        try {
            var f = obj.getClass().getField(fieldName);
            Object v = f.get(obj);
            return v != null ? v.toString() : null;
        } catch (Throwable ignored) {
        }
        try {
            Object v = obj.getClass().getMethod(getterName).invoke(obj);
            return v != null ? v.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static long extractFieldOrGetterLong(Object obj, String fieldName, String getterName) {
        try {
            var f = obj.getClass().getField(fieldName);
            Object v = f.get(obj);
            if (v instanceof Number n) return n.longValue();
        } catch (Throwable ignored) {
        }
        try {
            Object v = obj.getClass().getMethod(getterName).invoke(obj);
            if (v instanceof Number n) return n.longValue();
        } catch (Throwable ignored) {
        }
        return 0L;
    }
}
