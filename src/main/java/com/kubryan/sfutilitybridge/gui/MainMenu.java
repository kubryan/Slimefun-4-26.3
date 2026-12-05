package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.WarpService;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class MainMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.main-menu";

    public MainMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &f主選單", 54);
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = plugin.getConfig().getConfigurationSection(MENU_PATH + ".items");
        ServiceManager services = plugin.getServiceManager();

        registerButton(
                itemsSection,
                "home",
                11,
                Material.RED_BED,
                "&a&l家園系統",
                services.getHomeService().isEnabled()
                        ? List.of("&7管理與傳送至個人家園", "&e點擊開啟家園管理選單")
                        : List.of("&7管理與傳送至個人家園", "&c（功能尚未啟用）")
        );

        registerTeleportButton(itemsSection, services);

        registerButton(
                itemsSection,
                "warp",
                15,
                Material.COMPASS,
                "&e&l地點管理",
                services.getWarpService().isEnabled()
                        ? List.of("&7瀏覽、傳送與創建公開傳送地標", "&e點擊開啟地點管理選單")
                        : List.of("&7瀏覽、傳送與創建公開傳送地標", "&c（功能尚未啟用）")
        );

        registerButton(
                itemsSection,
                "back",
                29,
                Material.RECOVERY_COMPASS,
                "&d&l返回系統",
                services.getBackService().isEnabled()
                        ? List.of("&7返回上一次傳送或死亡位置", "&e點擊立即返回")
                        : List.of("&7返回上一次傳送或死亡位置", "&c（功能尚未啟用）")
        );

        registerRtpButton(itemsSection);

        registerButton(
                itemsSection,
                "player-info",
                33,
                Material.PLAYER_HEAD,
                "&3&l玩家資訊",
                services.getPlayerInfoService().isEnabled()
                        ? List.of("&7檢視權限組、稱號與個人狀態", "&e點擊查看個人資訊")
                        : List.of("&7檢視權限組、稱號與個人狀態", "&c（功能尚未啟用）")
        );

        // 屏障左側：原版資訊顯示 (HUD) & 工具耐久防爆保護
        registerHudToggleButton(itemsSection);
        registerDurabilityGuardButton(itemsSection);

        // 正中央：關閉選單（屏障）
        registerButton(
                itemsSection,
                "close",
                49,
                Material.BARRIER,
                "&c&l關閉選單",
                List.of("&7點擊關閉介面")
        );

        // 屏障右側：科技研究助手 & 隨身雜物過濾器
        registerResearchButton(itemsSection);
        registerTrashFilterButton(itemsSection);

        fillBackground();
    }

    private void registerTeleportButton(ConfigurationSection itemsSection, ServiceManager services) {
        if (!services.getTeleportService().isEnabled()) {
            registerButton(
                    itemsSection,
                    "teleport",
                    13,
                    Material.ENDER_PEARL,
                    "&b&l傳送系統",
                    List.of("&7點擊線上玩家頭顱發送 TPA 請求", "&c（功能尚未啟用）")
            );
            return;
        }

        ConfigurationSection tpSection = (itemsSection != null) ? itemsSection.getConfigurationSection("teleport") : null;
        int slot = (tpSection != null) ? tpSection.getInt("slot", 13) : 13;
        String name = (tpSection != null) ? tpSection.getString("name", "&b&l傳送系統") : "&b&l傳送系統";

        List<String> lore = (tpSection != null && tpSection.contains("lore"))
                ? new ArrayList<>(tpSection.getStringList("lore"))
                : new ArrayList<>(List.of("&7點擊線上玩家頭顱發送或回應 TPA 請求", "&e點擊開啟玩家傳送選單"));

        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        if (tpaManager != null && tpaManager.isFeatureEnabled()) {
            int pendingCount = tpaManager.getPendingRequests(viewer.getUniqueId()).size();
            if (pendingCount > 0) {
                lore.add("");
                lore.add("&6&l✦ 目前有 &e" + pendingCount + " &6&l筆待回應的傳送請求！");
            }
        }

        registerButton(null, "teleport", slot, Material.ENDER_PEARL, name, lore);
    }

    private void registerHudToggleButton(ConfigurationSection itemsSection) {
        JadeHudManager hudManager = plugin.getJadeHudManager();
        ConfigurationSection hudSection = (itemsSection != null) ? itemsSection.getConfigurationSection("hud-toggle") : null;
        int slot = (hudSection != null) ? hudSection.getInt("slot", 47) : 47;

        if (hudManager == null || !hudManager.isFeatureEnabled()) {
            registerButton(
                    null,
                    "hud-toggle",
                    slot,
                    Material.GRAY_DYE,
                    "&7&l原版資訊顯示 (HUD)",
                    List.of("&7準心對準原版方塊、生物與掉落物時顯示資訊", "&c（伺服器管理員已停用此功能）")
            );
            return;
        }

        boolean enabled = hudManager.isHudEnabledFor(viewer);
        String name = (hudSection != null)
                ? hudSection.getString("name", "&b&l原版資訊顯示 (HUD)")
                : "&b&l原版資訊顯示 (HUD)";

        List<String> lore = (hudSection != null && hudSection.contains("lore"))
                ? new ArrayList<>(hudSection.getStringList("lore"))
                : new ArrayList<>(List.of(
                "&7準心對準原版方塊、生物與掉落物時顯示即時資訊",
                "&8（遇黏液科技方塊時自動交由 SlimeHUD 顯示）"
        ));

        lore.add("");
        lore.add("&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"));
        lore.add(enabled ? "&e▸ 點擊關閉顯示" : "&e▸ 點擊開啟顯示");

        registerButton(
                null,
                "hud-toggle",
                slot,
                enabled ? Material.SPYGLASS : Material.GRAY_DYE,
                name,
                lore
        );
    }

    private void registerDurabilityGuardButton(ConfigurationSection itemsSection) {
        DurabilityGuardManager guardManager = plugin.getDurabilityGuardManager();
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("durability-guard") : null;
        int slot = (section != null) ? section.getInt("slot", 48) : 48;

        if (guardManager == null || !guardManager.isFeatureEnabled()) {
            registerButton(
                    null,
                    "durability-guard",
                    slot,
                    Material.GRAY_DYE,
                    "&7&l工具耐久防爆保護",
                    List.of("&7防止高階工具與裝備手滑挖爆", "&c（伺服器管理員已停用此功能）")
            );
            return;
        }

        boolean enabled = guardManager.isGuardEnabledFor(viewer);
        String name = (section != null)
                ? section.getString("name", "&e&l工具耐久防爆保護")
                : "&e&l工具耐久防爆保護";

        List<String> lore = (section != null && section.contains("lore"))
                ? new ArrayList<>(section.getStringList("lore"))
                : new ArrayList<>(List.of(
                "&7耐久低於 &e" + guardManager.getWarnThresholdPercent() + "% &7時於 ActionBar 與音效警告",
                "&7工具僅剩 &c最後 1 點耐久&7時自動攔截挖礦與攻擊",
                "&8（完整支援黏液科技裝備，不影響開箱與操作機器）"
        ));

        lore.add("");
        lore.add("&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"));
        lore.add(enabled ? "&e▸ 點擊關閉保護" : "&e▸ 點擊開啟保護");

        registerButton(
                null,
                "durability-guard",
                slot,
                enabled ? Material.ANVIL : Material.GRAY_DYE,
                name,
                lore
        );
    }

    private void registerTrashFilterButton(ConfigurationSection itemsSection) {
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("trash-filter") : null;
        int slot = (section != null) ? section.getInt("slot", 51) : 51;
        TrashFilterManager filterManager = plugin.getTrashFilterManager();

        if (filterManager == null || !filterManager.isFeatureEnabled()) {
            registerButton(
                    null,
                    "trash-filter",
                    slot,
                    Material.HOPPER,
                    "&6&l隨身雜物過濾器",
                    List.of("&7自訂拾取時自動銷毀的雜物清單", "&c（此功能目前已停用）")
            );
            return;
        }

        boolean enabled = filterManager.isFilterEnabledFor(viewer);
        int count = filterManager.getEntries(viewer).size();

        registerButton(
                null,
                "trash-filter",
                slot,
                Material.HOPPER,
                "&6&l隨身雜物過濾器",
                List.of(
                        "&7自訂撿起物品時自動銷毀的過濾清單",
                        "&8（錄入黏液科技物品時會再次確認以防誤設）",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已暫停") + " &8(" + count + " 項規則)",
                        "&e▸ 點擊設定過濾清單"
                )
        );
    }

    private void registerRtpButton(ConfigurationSection itemsSection) {
        RtpService rtpService = plugin.getServiceManager().getRtpService();
        if (!rtpService.isEnabled()) {
            registerButton(
                    itemsSection,
                    "rtp",
                    31,
                    Material.FIREWORK_ROCKET,
                    "&6&l隨機傳送",
                    List.of("&7以自身位置為中心隨機傳送至安全地點", "&c（功能尚未啟用）")
            );
            return;
        }

        ConfigurationSection rtpSection = (itemsSection != null) ? itemsSection.getConfigurationSection("rtp") : null;
        int slot = (rtpSection != null) ? rtpSection.getInt("slot", 31) : 31;

        Material material = Material.FIREWORK_ROCKET;
        if (rtpSection != null) {
            String matName = rtpSection.getString("material");
            if (matName != null && !matName.isBlank()) {
                Material parsed = Material.matchMaterial(matName.trim());
                if (parsed != null) {
                    material = parsed;
                }
            }
        }

        String name = (rtpSection != null) ? rtpSection.getString("name", "&6&l隨機傳送") : "&6&l隨機傳送";
        List<String> lore = (rtpSection != null && rtpSection.contains("lore"))
                ? new ArrayList<>(rtpSection.getStringList("lore"))
                : new ArrayList<>(List.of("&7以自身位置為中心隨機傳送至安全地點"));

        int remainingFree = rtpService.getRemainingFreeUses(viewer);
        int maxFree = rtpService.getMaxFreeUses();
        int diamondCost = rtpService.getDiamondCost();

        lore.add("");
        if (remainingFree > 0) {
            lore.add("&a免費次數剩餘：&e" + remainingFree + "&7/&e" + maxFree + " &7次");
            lore.add("&7用完後每次消耗 &b" + diamondCost + " 顆原版鑽石");
        } else {
            lore.add("&7新手免費次數已用完");
            lore.add("&b本次費用：" + diamondCost + " 顆原版鑽石");
            lore.add("&8（不會扣除黏液科技或特殊物品）");
        }

        registerButton(null, "rtp", slot, material, name, lore);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        ServiceManager services = plugin.getServiceManager();

        switch (action) {
            case "home" -> {
                playClickSound(player);
                new HomeMenu(plugin, player).open();
            }
            case "teleport" -> {
                playClickSound(player);
                new TeleportMenu(plugin, player).open();
            }
            case "warp" -> {
                playClickSound(player);
                new WarpMenu(plugin, player).open();
            }
            case "back" -> executeServiceAction(player, "back", () -> services.getBackService().teleportBack(player), true);
            case "rtp" -> executeServiceAction(player, "rtp", () -> services.getRtpService().randomTeleport(player), true);
            case "player-info" -> executeServiceAction(player, services.getPlayerInfoService().showPlayerInfo(player), false);
            case "hud-toggle" -> handleHudToggle(player);
            case "durability-guard" -> handleDurabilityGuardToggle(player);
            case "research" -> {
                if (!plugin.getConfig().getBoolean("research.enabled", true)) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                new ResearchMenu(plugin, player).open();
            }
            case "trash-filter" -> {
                if (plugin.getTrashFilterManager() == null || !plugin.getTrashFilterManager().isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                new TrashFilterMenu(plugin, player).open();
            }
            case "close" -> {
                playClickSound(player);
                player.closeInventory();
            }
            default -> {
            }
        }
    }

    private void handleHudToggle(Player player) {
        JadeHudManager hudManager = plugin.getJadeHudManager();
        if (hudManager == null || !hudManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.feature-not-enabled",
                    "&e此功能目前已停用。"
            );
            return;
        }

        boolean nowEnabled = hudManager.toggleHud(player);
        playToggleSound(player, nowEnabled);
        if (nowEnabled) {
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.hud-enabled",
                    "&a已開啟原版資訊顯示 (HUD)。"
            );
        } else {
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.hud-disabled",
                    "&e已關閉原版資訊顯示 (HUD)。"
            );
        }
        new MainMenu(plugin, player).open();
    }

    private void handleDurabilityGuardToggle(Player player) {
        DurabilityGuardManager guardManager = plugin.getDurabilityGuardManager();
        if (guardManager == null || !guardManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.feature-not-enabled",
                    "&e此功能目前已停用。"
            );
            return;
        }

        boolean nowEnabled = guardManager.toggleGuard(player);
        playToggleSound(player, nowEnabled);
        if (nowEnabled) {
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.durability-guard-enabled",
                    "&a已開啟工具耐久防爆保護（剩餘最後 1 點耐久時將自動攔截）。"
            );
        } else {
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.durability-guard-disabled",
                    "&e已關閉工具耐久防爆保護。"
            );
        }
        new MainMenu(plugin, player).open();
    }

    private void registerResearchButton(ConfigurationSection itemsSection) {
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("research") : null;
        int slot = (section != null) ? section.getInt("slot", 50) : 50;

        if (!plugin.getConfig().getBoolean("research.enabled", true)) {
            registerButton(
                    null,
                    "research",
                    slot,
                    Material.ENCHANTED_BOOK,
                    "&d&l科技研究助手",
                    List.of("&7一鍵檢視並解鎖可研究的黏液科技", "&c（此功能目前已停用）")
            );
            return;
        }

        List<Research> all = Slimefun.getRegistry().getResearches().stream()
                .filter(Research::isEnabled)
                .toList();
        int total = all.size();
        Optional<PlayerProfile> profileOpt = PlayerProfile.find(viewer);

        List<String> lore = new ArrayList<>();
        lore.add("&7自動整理尚未解鎖的黏液科技研究");
        lore.add("&7支援一鍵篩選「目前等級可直接解鎖」項目");
        lore.add("");
        if (profileOpt.isPresent() && total > 0) {
            PlayerProfile profile = profileOpt.get();
            boolean creative = viewer.getGameMode() == GameMode.CREATIVE;
            int playerLevel = viewer.getLevel();
            int unlocked = 0;
            int unlockableNow = 0;
            for (Research r : all) {
                if (profile.hasUnlocked(r)) {
                    unlocked++;
                } else if (creative || playerLevel >= r.getCost()) {
                    unlockableNow++;
                }
            }
            int percent = Math.round((unlocked * 100.0f) / total);
            lore.add("&7研究進度：&a" + unlocked + " &7/ &e" + total + " &7(" + percent + "%)");
            if (unlockableNow > 0) {
                lore.add("&a目前等級可解鎖：&e" + unlockableNow + " &a項");
            }
        }
        lore.add("&e▸ 點擊開啟科技研究助手");

        registerButton(
                null,
                "research",
                slot,
                Material.ENCHANTED_BOOK,
                "&d&l科技研究助手",
                lore
        );
    }
}