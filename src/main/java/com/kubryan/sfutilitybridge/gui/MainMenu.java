package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.durability.HeadEquipGuardManager;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.service.WarpService;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuide;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuideMode;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class MainMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.main-menu";

    public MainMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &f主選單", 54);
    }

    @Override
    public void open() {
        super.open();
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = plugin.getConfig().getConfigurationSection(MENU_PATH + ".items");
        ServiceManager services = plugin.getServiceManager();

        registerHomeButton(itemsSection, services);
        registerTeleportButton(itemsSection, services);
        registerWarpButton(itemsSection, services);

        registerButton(
                itemsSection,
                "back",
                29,
                Material.RECOVERY_COMPASS,
                "&d&l返回系統",
                services.getBackService().isEnabled()
                        ? List.of("&7返回上一次傳送或死亡位置", "&e▸ 點擊立即返回")
                        : List.of("&7返回上一次傳送或死亡位置", "&c（功能尚未啟用）")
        );

        registerRtpButton(itemsSection);
        registerPlayerInfoButton(itemsSection, services);

        // 第 3 排（Slot 19 ~ 25）：任務書、記分板、路徑點、AE2終端、連鎖砍樹、連鎖挖礦、自動補貨
        registerQuestsButton(itemsSection);
        registerSidebarInfoButton(itemsSection);
        registerWaypointsButton(itemsSection);
        registerAeNetworkButton(itemsSection);
        registerTreeChopButton(itemsSection);
        registerVeinMinerButton(itemsSection);
        registerAutoRestockButton(itemsSection);

        // 屏障左側：黏液科技指南書、防誤戴頭飾保護、原版資訊顯示 (HUD) & 工具耐久防爆保護
        registerSlimefunGuideButton(itemsSection);
        registerHeadEquipGuardButton(itemsSection);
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

        // 屏障右側：科技研究助手、隨身雜物過濾器、科技研究同步 & 跨帳號背包
        registerResearchButton(itemsSection);
        registerTrashFilterButton(itemsSection);
        registerResearchSyncButton(itemsSection);
        registerLinkedInventoryButton(itemsSection);

        fillBackground();
    }

    private void registerVeinMinerButton(ConfigurationSection itemsSection) {
        com.kubryan.sfutilitybridge.mining.VeinMinerManager vm = plugin.getVeinMinerManager();
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("vein-miner") : null;
        int slot = (section != null) ? section.getInt("slot", 24) : 24;
        String name = (section != null) ? section.getString("name", "&b&l礦脈連鎖挖礦") : "&b&l礦脈連鎖挖礦";

        if (vm == null || !vm.isFeatureEnabled()) {
            registerButton(null, "vein-miner", slot, Material.GRAY_DYE, name, List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        boolean enabled = vm.isVeinMinerEnabledFor(viewer);
        String triggerHint = vm.isRequireSneak()
                ? "&7按住 &eShift + 鎬子 &7挖礦自動連鎖開採相連礦脈"
                : "&7手持 &e鎬子 &7挖礦自動連鎖開採相連礦脈";

        registerButton(
                null,
                "vein-miner",
                slot,
                enabled ? Material.DIAMOND_PICKAXE : Material.GRAY_DYE,
                name,
                List.of(
                        triggerHint,
                        "&7單次上限 &e" + vm.getMaxBlocksPerVein() + " &7格（支援時運、絲綢與耐久防爆保護）",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"),
                        enabled ? "&e▸ 點擊關閉連鎖挖礦" : "&e▸ 點擊開啟連鎖挖礦"
                )
        );
    }

    private void registerAutoRestockButton(ConfigurationSection itemsSection) {
        com.kubryan.sfutilitybridge.restock.AutoRestockManager arm = plugin.getAutoRestockManager();
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("auto-restock") : null;
        int slot = (section != null) ? section.getInt("slot", 25) : 25;
        String name = (section != null) ? section.getString("name", "&a&l快捷欄自動補貨") : "&a&l快捷欄自動補貨";

        if (arm == null || !arm.isFeatureEnabled()) {
            registerButton(null, "auto-restock", slot, Material.GRAY_DYE, name, List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        boolean enabled = arm.isRestockEnabledFor(viewer);
        registerButton(
                null,
                "auto-restock",
                slot,
                enabled ? Material.CHEST_MINECART : Material.GRAY_DYE,
                name,
                List.of(
                        "&7搭路用完手上最後一顆方塊時，自動從背包補滿",
                        "&7工具損壞時亦自動從背包切換同類備用工具",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"),
                        enabled ? "&e▸ 點擊關閉自動補貨" : "&e▸ 點擊開啟自動補貨"
                )
        );
    }

    private void handleAutoRestockToggle(Player player) {
        com.kubryan.sfutilitybridge.restock.AutoRestockManager arm = plugin.getAutoRestockManager();
        if (arm == null || !arm.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean nowEnabled = arm.toggleRestock(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.auto-restock-enabled" : "messages.auto-restock-disabled",
                nowEnabled ? "&a已開啟快捷欄自動補貨。" : "&e已關閉快捷欄自動補貨。"
        );
        new MainMenu(plugin, player).open();
    }

    private void handleVeinMinerToggle(Player player) {
        com.kubryan.sfutilitybridge.mining.VeinMinerManager vm = plugin.getVeinMinerManager();
        if (vm == null || !vm.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean nowEnabled = vm.toggleVeinMiner(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.vein-miner-enabled" : "messages.vein-miner-disabled",
                nowEnabled ? "&a已開啟礦脈連鎖挖礦。" : "&e已關閉礦脈連鎖挖礦。"
        );
        new MainMenu(plugin, player).open();
    }

    private void registerWaypointsButton(ConfigurationSection itemsSection) {
        com.kubryan.sfutilitybridge.waypoint.WaypointManager wm = plugin.getWaypointManager();
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("waypoints") : null;
        int slot = (section != null) ? section.getInt("slot", 21) : 21;
        String name = (section != null) ? section.getString("name", "&b&l個人探索路徑點") : "&b&l個人探索路徑點";

        if (wm == null || !wm.isFeatureEnabled()) {
            registerButton(null, "waypoints", slot, Material.GRAY_DYE, name, List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        int count = wm.getWaypoints(viewer.getUniqueId()).size();
        registerButton(
                null,
                "waypoints",
                slot,
                Material.LODESTONE,
                name,
                List.of(
                        "&7記錄石油群系、地底礦洞與特殊地標座標",
                        "&7提供 ActionBar 羅盤方位與距離導航",
                        "",
                        "&7已記錄座標：&b" + count + " &7/ &e" + wm.getMaxWaypointsPerPlayer() + " &7個",
                        "&e▸ 點擊管理探索路徑點"
                )
        );
    }

    private void registerQuestsButton(ConfigurationSection itemsSection) {
        com.kubryan.sfutilitybridge.quest.QuestManager qm = plugin.getQuestManager();
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("quests") : null;
        int slot = (section != null) ? section.getInt("slot", 19) : 19;
        String name = (section != null) ? section.getString("name", "&6&lSFU 任務書") : "&6&lSFU 任務書";

        if (qm == null || !qm.isFeatureEnabled()) {
            registerButton(null, "quests", slot, Material.GRAY_DYE, name, List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        int claimed = qm.getClaimedCount(viewer.getUniqueId());
        int total = qm.getTotalQuestCount();
        registerButton(
                null,
                "quests",
                slot,
                Material.WRITABLE_BOOK,
                name,
                List.of(
                        "&7黏液科技工業主線與大地探索支線導引",
                        "&7完成階段目標可領取經驗點數與開荒補給",
                        "",
                        "&7完成進度：&a" + claimed + " &7/ &e" + total + " &7項",
                        "&e▸ 點擊開啟 SFU 任務書"
                )
        );
    }

    private void registerSlimefunGuideButton(ConfigurationSection itemsSection) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }

        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("sf-guide") : null;
        int slot = (section != null) ? section.getInt("slot", 45) : 45;
        String name = (section != null)
                ? section.getString("name", "&a&l黏液科技指南書")
                : "&a&l黏液科技指南書";

        registerButton(
                null,
                "sf-guide",
                slot,
                Material.KNOWLEDGE_BOOK,
                name,
                List.of(
                        "&7開啟或返回黏液科技指南書介面",
                        "&7免攜帶實體指南書，節省背包空間",
                        "",
                        "&e▸ 點擊開啟指南書"
                )
        );
    }

    private void handleOpenSlimefunGuide(Player player) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }

        player.closeInventory();
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1.0f, 1.0f);

        if (InputValidator.isBedrockPlayer(player)) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    SlimefunGuide.openGuide(player, SlimefunGuideMode.SURVIVAL_MODE);
                }
            }, 2L);
        } else {
            SlimefunGuide.openGuide(player, SlimefunGuideMode.SURVIVAL_MODE);
        }
    }

    private void registerTeleportButton(ConfigurationSection itemsSection, ServiceManager services) {
        ConfigurationSection tpSection = (itemsSection != null) ? itemsSection.getConfigurationSection("teleport") : null;
        int slot = (tpSection != null) ? tpSection.getInt("slot", 13) : 13;
        String name = (tpSection != null) ? tpSection.getString("name", "&b&l傳送系統") : "&b&l傳送系統";

        if (!services.getTeleportService().isEnabled()) {
            registerButton(
                    null,
                    "teleport",
                    slot,
                    Material.ENDER_PEARL,
                    name,
                    List.of("&7點擊線上玩家頭顱發送 TPA 請求", "&c（功能尚未啟用）")
            );
            return;
        }

        long onlineOthers = Bukkit.getOnlinePlayers().stream()
                .filter(p -> !p.getUniqueId().equals(viewer.getUniqueId()))
                .filter(viewer::canSee)
                .count();

        List<String> lore = (tpSection != null && tpSection.contains("lore"))
                ? new ArrayList<>(tpSection.getStringList("lore"))
                : new ArrayList<>(List.of("&7點擊線上玩家頭顱發送或回應傳送請求"));

        lore.add("");
        lore.add("&7目前在線玩家：&b" + onlineOthers + " &7人");

        boolean hasPending = false;
        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        if (tpaManager != null && tpaManager.isFeatureEnabled()) {
            List<TpaRequestManager.PendingTpaRequest> pending = tpaManager.getPendingRequests(viewer.getUniqueId());
            if (!pending.isEmpty()) {
                hasPending = true;
                TpaRequestManager.PendingTpaRequest latest = pending.getFirst();
                String typeTag = latest.teleportHere() ? "TPAHere" : "TPA";
                lore.add("&6&l✦ 待回應請求：&e" + pending.size() + " &6筆");
                lore.add("&7最新來自：&f" + latest.requesterName() + " &8(" + typeTag + ")");
            }
        }
        lore.add("&e▸ 點擊開啟玩家傳送選單");

        ItemStack icon = new ItemStack(Material.ENDER_PEARL);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> coloredLore = new ArrayList<>(lore.size());
            for (String line : lore) {
                coloredLore.add(colorizeItemText(line));
            }
            meta.lore(coloredLore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (hasPending) {
                meta.setEnchantmentGlintOverride(true);
            }
            icon.setItemMeta(meta);
        }

        getInventory().setItem(slot, icon);
        slotActions.put(slot, "teleport");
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
        int ownedDiamonds = countPlainVanillaDiamonds(viewer);

        lore.add("");
        if (remainingFree > 0) {
            lore.add("&a免費次數剩餘：&e" + remainingFree + "&7/&e" + maxFree + " &7次");
            lore.add("&7用完後每次消耗 &b" + diamondCost + " 顆原版鑽石");
            lore.add("&7背包可用原版鑽石：&b" + ownedDiamonds + " &7顆");
        } else {
            lore.add("&7新手免費次數已用完");
            lore.add("&b本次費用：" + diamondCost + " 顆原版鑽石");
            if (ownedDiamonds >= diamondCost) {
                lore.add("&a✔ 背包原版鑽石充足 &8(目前 " + ownedDiamonds + " 顆)");
            } else {
                lore.add("&c✘ 背包原版鑽石不足 &8(目前僅 " + ownedDiamonds + " 顆)");
            }
        }
        lore.add("&e▸ 點擊開始隨機傳送");

        registerButton(null, "rtp", slot, material, name, lore);
    }

    private void registerHomeButton(ConfigurationSection itemsSection, ServiceManager services) {
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("home") : null;
        int slot = (section != null) ? section.getInt("slot", 11) : 11;
        String name = (section != null) ? section.getString("name", "&a&l家園系統") : "&a&l家園系統";
        HomeService homeService = services.getHomeService();

        if (!homeService.isEnabled()) {
            registerButton(
                    null,
                    "home",
                    slot,
                    Material.RED_BED,
                    name,
                    List.of("&7管理與傳送至個人家園", "&c（功能尚未啟用）")
            );
            return;
        }

        List<HomeService.HomeEntry> homes = homeService.getHomeEntries(viewer);
        List<String> lore = new ArrayList<>();
        lore.add("&7管理與傳送至個人家園");
        lore.add("");
        lore.add("&7已設定家園：&a" + homes.size() + " &7個");

        int previewLimit = Math.min(3, homes.size());
        for (int i = 0; i < previewLimit; i++) {
            HomeService.HomeEntry entry = homes.get(i);
            String worldDisplay = formatWorldDisplay(plugin, entry.worldName(), entry.validWorld());
            lore.add("&8▪ &f" + entry.name() + " &7(" + worldDisplay + "&7)");
        }
        if (homes.size() > previewLimit) {
            lore.add("&8  ...等共 " + homes.size() + " 個家園");
        }
        lore.add("&e▸ 點擊開啟家園管理選單");

        registerButton(null, "home", slot, Material.RED_BED, name, lore);
    }

    private void registerWarpButton(ConfigurationSection itemsSection, ServiceManager services) {
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("warp") : null;
        int slot = (section != null) ? section.getInt("slot", 15) : 15;
        String name = (section != null) ? section.getString("name", "&e&l地點管理") : "&e&l地點管理";
        WarpService warpService = services.getWarpService();

        if (!warpService.isEnabled()) {
            registerButton(
                    null,
                    "warp",
                    slot,
                    Material.COMPASS,
                    name,
                    List.of("&7瀏覽、傳送與創建公開傳送地標", "&c（功能尚未啟用）")
            );
            return;
        }

        int totalWarps = warpService.getWarpEntries(viewer).size();
        boolean admin = warpService.isWarpAdmin(viewer);
        int owned = warpService.getOwnedWarpCount(viewer);
        int max = warpService.getMaxWarpsPerPlayer();

        List<String> lore = new ArrayList<>();
        lore.add("&7瀏覽、傳送與創建公開傳送地標");
        lore.add("");
        lore.add("&7可用公開地標：&e" + totalWarps + " &7個");
        lore.add(admin
                ? "&7個人建立額度：&d管理員無限制"
                : "&7個人建立額度：&e" + owned + "&7/&e" + max + " &7個");
        lore.add("&e▸ 點擊開啟地點管理選單");

        registerButton(null, "warp", slot, Material.COMPASS, name, lore);
    }

    private void registerPlayerInfoButton(ConfigurationSection itemsSection, ServiceManager services) {
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("player-info") : null;
        int slot = (section != null) ? section.getInt("slot", 33) : 33;
        String name = (section != null) ? section.getString("name", "&3&l玩家資訊") : "&3&l玩家資訊";

        if (!services.getPlayerInfoService().isEnabled()) {
            registerButton(
                    null,
                    "player-info",
                    slot,
                    Material.PLAYER_HEAD,
                    name,
                    List.of("&7檢視權限組、稱號與個人狀態", "&c（功能尚未啟用）")
            );
            return;
        }

        String worldDisplay = formatWorldDisplay(plugin, viewer.getWorld().getName(), true);
        int ping = Math.max(0, viewer.getPing());

        registerButton(
                null,
                "player-info",
                slot,
                Material.PLAYER_HEAD,
                name,
                List.of(
                        "&7檢視權限組、稱號與個人狀態",
                        "",
                        "&7目前世界：&b" + worldDisplay,
                        "&7連線延遲：&a" + ping + "ms",
                        "&e▸ 點擊查看完整個人資訊"
                )
        );
    }

    private int countPlainVanillaDiamonds(Player player) {
        int total = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item != null
                    && item.getType() == Material.DIAMOND
                    && !item.hasItemMeta()
                    && item.getEnchantments().isEmpty()) {
                total += item.getAmount();
            }
        }
        return total;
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
            case "sf-guide" -> handleOpenSlimefunGuide(player);
            case "home" -> {
                playClickSound(player);
                openSubMenu(player, () -> new HomeMenu(plugin, player).open());
            }
            case "teleport" -> {
                playClickSound(player);
                openSubMenu(player, () -> new TeleportMenu(plugin, player).open());
            }
            case "warp" -> {
                playClickSound(player);
                openSubMenu(player, () -> new WarpMenu(plugin, player).open());
            }
            case "back" -> executeServiceAction(player, "back", () -> services.getBackService().teleportBack(player), true);
            case "rtp" -> executeServiceAction(player, "rtp", () -> services.getRtpService().randomTeleport(player), true);
            case "player-info" -> executeServiceAction(player, services.getPlayerInfoService().showPlayerInfo(player), false);
            case "head-equip-guard" -> handleHeadEquipGuardToggle(player);
            case "hud-toggle" -> handleHudToggle(player);
            case "durability-guard" -> handleDurabilityGuardToggle(player);
            case "quests" -> {
                if (plugin.getQuestManager() == null || !plugin.getQuestManager().isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> new QuestMenu(plugin, player).open());
            }
            case "sidebar-info" -> handleSidebarInfoToggle(player);
            case "waypoints" -> {
                if (plugin.getWaypointManager() == null || !plugin.getWaypointManager().isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> new WaypointMenu(plugin, player).open());
            }
            case "tree-chop" -> handleTreeChopToggle(player);
            case "vein-miner" -> handleVeinMinerToggle(player);
            case "auto-restock" -> handleAutoRestockToggle(player);
            case "research" -> {
                if (!plugin.getConfig().getBoolean("research.enabled", true)) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> new ResearchMenu(plugin, player).open());
            }
            case "trash-filter" -> {
                if (plugin.getTrashFilterManager() == null || !plugin.getTrashFilterManager().isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> new TrashFilterMenu(plugin, player).open());
            }
            case "research-sync" -> handleResearchSyncClick(player, event.isRightClick());
            case "linked-inventory" -> handleLinkedInventoryClick(player, event.isRightClick());
            case "close" -> {
                playClickSound(player);
                player.closeInventory();
            }
            case "ae-network" -> {
                if (!Bukkit.getPluginManager().isPluginEnabled("Networks") || plugin.getNetworkTerminalMenu() == null) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                if (InputValidator.isBedrockPlayer(player)) {
                    player.closeInventory();
                }
                plugin.getNetworkTerminalMenu().open(player);
            }
            default -> {
            }
        }
    }



    private void registerLinkedInventoryButton(ConfigurationSection itemsSection) {
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("linked-inventory") : null;
        int slot = (section != null) ? section.getInt("slot", 53) : 53;
        LinkedInventoryManager invManager = plugin.getLinkedInventoryManager();
        ResearchSyncManager syncManager = plugin.getResearchSyncManager();

        if (invManager == null || !invManager.isFeatureEnabled() || syncManager == null) {
            registerButton(
                    null,
                    "linked-inventory",
                    slot,
                    Material.CHEST,
                    "&e&l跨帳號背包",
                    List.of("&7互相開啟雙向綁定帳號的線上／離線背包", "&c（此功能目前已停用）")
            );
            return;
        }

        boolean bedrock = InputValidator.isBedrockPlayer(viewer);
        Optional<ResearchSyncManager.LinkedAccount> linkedOpt = syncManager.getLinkedAccount(viewer.getUniqueId());
        ItemStack icon = new ItemStack(linkedOpt.isPresent() ? Material.ENDER_CHEST : Material.CHEST);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            List<Component> lore = new ArrayList<>();
            if (linkedOpt.isPresent()) {
                UUID partnerUuid = linkedOpt.get().partnerUuid();
                String partnerName = syncManager.getPartnerName(viewer.getUniqueId());
                boolean online = Bukkit.getPlayer(partnerUuid) != null;

                meta.displayName(colorizeItemText("&e&l跨帳號背包 &a[已綁定]"));
                meta.setEnchantmentGlintOverride(true);
                lore.add(colorizeItemText("&7與「科技研究同步」共用雙向綁定帳號"));
                lore.add(Component.empty());
                lore.add(colorizeItemText("&7綁定帳號：&f&l" + partnerName));
                if (online) {
                    lore.add(colorizeItemText("&7對方狀態：&a● 在線（即時同步）"));
                } else if (invManager.isOfflineEnabled()) {
                    lore.add(colorizeItemText("&7對方狀態：&6● 離線（快取存取）"));
                } else {
                    lore.add(colorizeItemText("&7對方狀態：&c● 離線（未開放離線存取）"));
                }
                lore.add(Component.empty());
                lore.add(colorizeItemText(bedrock
                        ? "&e▸ 點擊：&7開啟跨帳號背包表單"
                        : "&a▸ 點擊：&7直接開啟 &f" + partnerName + " &7的背包"));
            } else {
                meta.displayName(colorizeItemText("&e&l跨帳號背包 &7[未綁定]"));
                lore.add(colorizeItemText("&7綁定另一帳號後即可互相存取線上／離線背包"));
                lore.add(colorizeItemText("&8（與「科技研究同步」共用同一組配對關係）"));
                lore.add(Component.empty());
                if (bedrock) {
                    lore.add(colorizeItemText("&e▸ 點擊：&7開啟配對與綁定表單"));
                } else {
                    lore.add(colorizeItemText("&e▸ 左鍵點擊：&7產生 6 位數配對碼"));
                    lore.add(colorizeItemText("&b▸ 右鍵點擊：&7輸入另一帳號的配對碼"));
                }
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }

        getInventory().setItem(slot, icon);
        slotActions.put(slot, "linked-inventory");
    }

    private void handleLinkedInventoryClick(Player player, boolean rightClick) {
        LinkedInventoryManager invManager = plugin.getLinkedInventoryManager();
        ResearchSyncManager syncManager = plugin.getResearchSyncManager();
        if (invManager == null || !invManager.isFeatureEnabled() || syncManager == null) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }

        if (InputValidator.isBedrockPlayer(player) && plugin.getBedrockFormManager() != null) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                if (!plugin.getBedrockFormManager().openLinkedInventoryForm(player)) {
                    handleFallbackLinkedInventoryClick(player, invManager, syncManager, rightClick);
                }
            }, 2L);
            return;
        }

        handleFallbackLinkedInventoryClick(player, invManager, syncManager, rightClick);
    }

    private void handleFallbackLinkedInventoryClick(
            Player player,
            LinkedInventoryManager invManager,
            ResearchSyncManager syncManager,
            boolean rightClick
    ) {
        if (syncManager.isLinked(player.getUniqueId())) {
            playClickSound(player);
            if (!invManager.openPartnerInventory(player)) {
                playErrorSound(player);
            }
            return;
        }

        if (rightClick) {
            playClickSound(player);
            syncManager.promptCodeInput(player);
        } else {
            String code = syncManager.generatePairingCode(player);
            playSuccessSound(player);
            player.closeInventory();
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.research-sync-code-generated",
                    "&a已產生帳號配對碼：&e&l%code% &7（3 分鐘內有效）\n&7請登入你的另一個（Java 或基岩版）帳號，開啟主選單「跨帳號背包」或「科技研究同步」輸入此配對碼即可完成雙向綁定。",
                    text -> text.replace("%code%", code)
            );
        }
    }

    private void openSubMenu(Player player, Runnable opener) {
        if (InputValidator.isBedrockPlayer(player)) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    opener.run();
                }
            }, 2L);
            return;
        }
        opener.run();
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

    private void registerResearchSyncButton(ConfigurationSection itemsSection) {
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("research-sync") : null;
        int slot = (section != null) ? section.getInt("slot", 52) : 52;
        ResearchSyncManager syncManager = plugin.getResearchSyncManager();

        if (syncManager == null || !syncManager.isFeatureEnabled()) {
            registerButton(
                    null,
                    "research-sync",
                    slot,
                    Material.ENDER_EYE,
                    "&5&l科技研究同步",
                    List.of("&7同步 Java 版與基岩版帳號的黏液科技研究", "&c（此功能目前已停用）")
            );
            return;
        }

        Optional<ResearchSyncManager.LinkedAccount> linkedOpt = syncManager.getLinkedAccount(viewer.getUniqueId());
        ItemStack icon = new ItemStack(Material.ENDER_EYE);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            List<Component> lore = new ArrayList<>();
            if (linkedOpt.isPresent()) {
                ResearchSyncManager.LinkedAccount linked = linkedOpt.get();
                meta.displayName(colorizeItemText("&5&l科技研究同步 &a[已綁定]"));
                meta.setEnchantmentGlintOverride(true);
                lore.add(colorizeItemText("&7同步 Java 版與基岩版帳號的黏液科技研究"));
                lore.add(Component.empty());
                lore.add(colorizeItemText("&7已綁定帳號：&f&l" + linked.partnerName()));
                lore.add(colorizeItemText("&7自動同步：&a已開啟（上線與解鎖時自動雙向同步）"));
                lore.add(Component.empty());
                lore.add(colorizeItemText("&a▸ 左鍵點擊：&7立即執行雙向研究同步"));
                lore.add(colorizeItemText("&c▸ 右鍵點擊：&7解除目前帳號綁定"));
            } else {
                meta.displayName(colorizeItemText("&5&l科技研究同步 &7[未綁定]"));
                lore.add(colorizeItemText("&7將你的 Java 版與基岩版帳號綁定配對"));
                lore.add(colorizeItemText("&7配對後兩邊已解鎖的科技研究將&a永久雙向同步"));
                lore.add(Component.empty());
                lore.add(colorizeItemText("&e▸ 左鍵點擊：&7產生 6 位數配對碼"));
                lore.add(colorizeItemText("&b▸ 右鍵點擊：&7輸入另一帳號的配對碼"));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }

        getInventory().setItem(slot, icon);
        slotActions.put(slot, "research-sync");
    }

    private void handleResearchSyncClick(Player player, boolean rightClick) {
        ResearchSyncManager syncManager = plugin.getResearchSyncManager();
        if (syncManager == null || !syncManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }

        if (InputValidator.isBedrockPlayer(player) && plugin.getBedrockFormManager() != null) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                if (!plugin.getBedrockFormManager().openResearchSyncForm(player)) {
                    handleFallbackResearchSyncClick(player, syncManager, rightClick);
                }
            }, 2L);
            return;
        }

        handleFallbackResearchSyncClick(player, syncManager, rightClick);
    }

    private void handleFallbackResearchSyncClick(Player player, ResearchSyncManager syncManager, boolean rightClick) {
        if (syncManager.isLinked(player.getUniqueId())) {
            if (rightClick) {
                syncManager.unlinkAccount(player);
                new MainMenu(plugin, player).open();
            } else {
                player.closeInventory();
                syncManager.syncBidirectional(player, true);
            }
        } else {
            if (rightClick) {
                playClickSound(player);
                syncManager.promptCodeInput(player);
            } else {
                String code = syncManager.generatePairingCode(player);
                playSuccessSound(player);
                player.closeInventory();
                sendConfigMessage(
                        plugin,
                        player,
                        "messages.research-sync-code-generated",
                        "&a已產生帳號配對碼：&e&l%code% &7（3 分鐘內有效）\n&7請登入你的另一個（Java 或基岩版）帳號，開啟主選單「科技研究同步」輸入此配對碼即可完成雙向綁定。",
                        text -> text.replace("%code%", code)
                );
            }
        }
    }

    private void registerHeadEquipGuardButton(ConfigurationSection itemsSection) {
        HeadEquipGuardManager headGuard = plugin.getHeadEquipGuardManager();
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("head-equip-guard") : null;
        int slot = (section != null) ? section.getInt("slot", 46) : 46;

        if (headGuard == null || !headGuard.isFeatureEnabled()) {
            return;
        }

        boolean enabled = headGuard.isGuardEnabledFor(viewer);
        String name = (section != null)
                ? section.getString("name", "&a&l防誤戴頭飾保護")
                : "&a&l防誤戴頭飾保護";

        registerButton(
                null,
                "head-equip-guard",
                slot,
                enabled ? Material.CARVED_PUMPKIN : Material.GRAY_DYE,
                name,
                List.of(
                        "&7整理背包按住 Shift 點擊頭顱類物品時",
                        "&7自動改為在背包與快捷列間移動，不再飛上頭盔格",
                        "&8（不影響正常穿戴頭盔與手動拖曳頭飾）",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"),
                        enabled ? "&e▸ 點擊關閉保護" : "&e▸ 點擊開啟保護"
                )
        );
    }

    private void registerSidebarInfoButton(ConfigurationSection itemsSection) {
        com.kubryan.sfutilitybridge.hud.SidebarInfoManager sidebarManager = plugin.getSidebarInfoManager();
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("sidebar-info") : null;
        int slot = (section != null) ? section.getInt("slot", 20) : 20;
        String name = (section != null) ? section.getString("name", "&3&l探索資訊記分板") : "&3&l探索資訊記分板";

        if (sidebarManager == null || !sidebarManager.isFeatureEnabled()) {
            registerButton(null, "sidebar-info", slot, Material.GRAY_DYE, name, List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        boolean enabled = sidebarManager.isSidebarEnabledFor(viewer);
        registerButton(
                null,
                "sidebar-info",
                slot,
                enabled ? Material.FILLED_MAP : Material.GRAY_DYE,
                name,
                List.of(
                        "&7右側即時顯示世界、座標方位、生態域名稱",
                        "&7並標註黏液科技可開採的地理資源與 TPS / 延遲",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"),
                        enabled ? "&e▸ 點擊關閉記分板" : "&e▸ 點擊開啟記分板"
                )
        );
    }

    private void handleSidebarInfoToggle(Player player) {
        com.kubryan.sfutilitybridge.hud.SidebarInfoManager sidebarManager = plugin.getSidebarInfoManager();
        if (sidebarManager == null || !sidebarManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean nowEnabled = sidebarManager.toggleSidebar(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.sidebar-info-enabled" : "messages.sidebar-info-disabled",
                nowEnabled ? "&a已開啟右側探索資訊記分板。" : "&e已關閉右側探索資訊記分板。"
        );
        new MainMenu(plugin, player).open();
    }

    private void registerTreeChopButton(ConfigurationSection itemsSection) {
        com.kubryan.sfutilitybridge.chop.TreeChopManager chopManager = plugin.getTreeChopManager();
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("tree-chop") : null;
        int slot = (section != null) ? section.getInt("slot", 23) : 23;
        String name = (section != null) ? section.getString("name", "&2&l漸進式連鎖砍樹") : "&2&l漸進式連鎖砍樹";

        if (chopManager == null || !chopManager.isFeatureEnabled()) {
            registerButton(null, "tree-chop", slot, Material.GRAY_DYE, name, List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        boolean enabled = chopManager.isChopEnabledFor(viewer);
        String modeHint = chopManager.isInvertSneak()
                ? "&7按住 &eShift + 斧頭 &7砍擊樹幹觸發整棵砍倒"
                : "&7手持 &e斧頭 &7正常砍擊觸發整棵砍倒（按住 Shift 單格精修）";

        registerButton(
                null,
                "tree-chop",
                slot,
                enabled ? Material.IRON_AXE : Material.GRAY_DYE,
                name,
                List.of(
                        modeHint,
                        "&7自動驗證自然樹葉（不誤砍木屋）並受耐久防爆保護",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"),
                        enabled ? "&e▸ 點擊關閉連鎖砍樹" : "&e▸ 點擊開啟連鎖砍樹"
                )
        );
    }

    private void handleTreeChopToggle(Player player) {
        com.kubryan.sfutilitybridge.chop.TreeChopManager chopManager = plugin.getTreeChopManager();
        if (chopManager == null || !chopManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean nowEnabled = chopManager.toggleChop(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.tree-chop-enabled" : "messages.tree-chop-disabled",
                nowEnabled ? "&a已開啟漸進式連鎖砍樹。" : "&e已關閉漸進式連鎖砍樹。"
        );
        new MainMenu(plugin, player).open();
    }

    private void registerAeNetworkButton(ConfigurationSection itemsSection) {
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("ae-network") : null;
        int slot = (section != null) ? section.getInt("slot", 22) : 22;
        String name = (section != null)
                ? section.getString("name", "&b&l網路便捷終端 &7[AE2]")
                : "&b&l網路便捷終端 &7[AE2]";

        boolean available = Bukkit.getPluginManager().isPluginEnabled("Networks");
        registerButton(
                null,
                "ae-network",
                slot,
                available ? Material.AMETHYST_CLUSTER : Material.GRAY_DYE,
                name,
                available
                        ? List.of(
                        "&7以 Networks 為基礎的便捷操作入口",
                        "&7支援物品查詢與一鍵補料至玩家背包",
                        "",
                        "&e▸ 點擊開啟網路便捷終端"
                )
                        : List.of(
                        "&7以 Networks 為基礎的便捷操作入口",
                        "&c（伺服器尚未啟用 Networks）"
                )
        );
    }



    private void handleHeadEquipGuardToggle(Player player) {
        HeadEquipGuardManager headGuard = plugin.getHeadEquipGuardManager();
        if (headGuard == null || !headGuard.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.feature-not-enabled",
                    "&e此功能目前已停用。"
            );
            return;
        }

        boolean nowEnabled = headGuard.toggleGuard(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.head-equip-guard-enabled" : "messages.head-equip-guard-disabled",
                nowEnabled
                        ? "&a已開啟防誤戴頭飾保護（Shift 點擊頭顱將正常整理至背包）。"
                        : "&e已關閉防誤戴頭飾保護。"
        );
        new MainMenu(plugin, player).open();
    }
}