package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.chop.TreeChopManager;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkRepository;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.harvest.RightClickHarvestManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.HomeMenu;
import com.kubryan.sfutilitybridge.gui.LandDetailMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.gui.QuestMenu;
import com.kubryan.sfutilitybridge.durability.HeadEquipGuardManager;
import com.kubryan.sfutilitybridge.land.*;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuide;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuideMode;
import com.kubryan.sfutilitybridge.gui.ResearchMenu;
import com.kubryan.sfutilitybridge.gui.ScoreboardSettingsMenu;
import com.kubryan.sfutilitybridge.hud.ScoreboardModule;
import com.kubryan.sfutilitybridge.gui.AutoSortMenu;
import com.kubryan.sfutilitybridge.sort.AutoSortManager;
import com.kubryan.sfutilitybridge.sort.SortCategory;
import com.kubryan.sfutilitybridge.gui.TeleportMenu;
import com.kubryan.sfutilitybridge.gui.TrashFilterMenu;
import com.kubryan.sfutilitybridge.gui.WarpMenu;
import com.kubryan.sfutilitybridge.gui.WaypointMenu;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.mining.VeinMinerManager;
import com.kubryan.sfutilitybridge.quest.QuestManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import com.kubryan.sfutilitybridge.restock.AutoRestockManager;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.TeleportService;
import com.kubryan.sfutilitybridge.service.WarpService;
import com.kubryan.sfutilitybridge.slimefun.MultiblockBatchListener;
import com.kubryan.sfutilitybridge.system.AutoRestartManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialModels;
import com.kubryan.sfutilitybridge.tutorial.TutorialProgressManager;
import com.kubryan.sfutilitybridge.planner.MaterialKey;
import com.kubryan.sfutilitybridge.planner.MaterialPlannerManager;
import com.kubryan.sfutilitybridge.planner.PlannerModels;
import com.kubryan.sfutilitybridge.planner.RecipeCalculator;
import com.kubryan.sfutilitybridge.debugstick.DebugStickManager;
import com.kubryan.sfutilitybridge.debugstick.DebugStickProperty;
import com.kubryan.sfutilitybridge.backpack.BackpackQuickService;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import com.kubryan.sfutilitybridge.xp.XpBankManager;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * 工具與裝飾原生表單（調試棒、快捷背包、盔甲座編輯器、展示框編輯器）。
 */
final class BedrockToolDecorForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;
    private final BedrockFormManager manager;

    BedrockToolDecorForms(BedrockFormSupport support, BedrockFormManager manager) {
        this.plugin = support.getPlugin();
        this.support = support;
        this.manager = manager;
    }

    boolean openDebugStickForm(Player player, org.bukkit.block.Block block) {
        DebugStickManager mgr = plugin.getDebugStickManager();
        if (mgr == null || !mgr.isFeatureEnabled() || block == null || !support.isAvailableFor(player)) {
            return false;
        }
        String err = mgr.validateEditableBlock(player, block);
        if (err != null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c✖ " + err));
            return false;
        }
        org.bukkit.block.data.BlockData data = block.getBlockData();
        List<DebugStickProperty> props = DebugStickProperty.resolveSafeProperties(data);
        if (props.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("&7此方塊沒有可供生存模式微調的外觀屬性。"));
            return false;
        }

        List<String> buttons = new ArrayList<>();
        for (DebugStickProperty prop : props) {
            buttons.add("§b§l" + prop.displayName() + "§r\n§7目前：§e" + prop.formatValue(data) + " §8(點擊切換下一個值)");
        }
        buttons.add("§7完成並關閉");

        return support.sendSimpleForm(
                player,
                "§d§lSFU 生存調試棒",
                "§7目標方塊：§f" + block.getType().name() + " §8(" + block.getX() + ", " + block.getY() + ", " + block.getZ() + ")\n§7點擊下方屬性即可立即切換外觀狀態：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < props.size()) {
                        if (mgr.applyPropertyCycle(player, block, props.get(idx), false)) {
                            openDebugStickForm(player, block);
                        }
                    }
                },
                null
        );
    }

    boolean openBackpackQuickForm(Player player, List<BackpackQuickService.FoundBackpack> backpacks) {
        if (backpacks == null || backpacks.isEmpty() || !support.isAvailableFor(player)) {
            return false;
        }
        List<String> buttons = new ArrayList<>();
        for (BackpackQuickService.FoundBackpack bp : backpacks) {
            buttons.add("§6§l" + BedrockFormSupport.toBedrockSafeText(bp.displayName()) + " §7(" + bp.size() + " 格)§r\n§8位置：" + bp.slotLabel() + " · 點擊直接開啟");
        }
        buttons.add("§7返回分類選單");

        return support.sendSimpleForm(
                player,
                "§6§l快速開啟黏液背包",
                "§7偵測到物品欄內共有 §e" + backpacks.size() + " §7個黏液科技背包，請選擇要開啟的背包：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < backpacks.size()) {
                        support.playClickSound(player);
                        BackpackQuickService.openSpecificSlot(plugin, player, backpacks.get(idx).slot());
                    } else {
                        support.playClickSound(player);
                        manager.openCategoryForm(player, MainMenu.Category.SLIMEFUN);
                    }
                },
                () -> manager.openCategoryForm(player, MainMenu.Category.SLIMEFUN)
        );
    }

    boolean openArmorStandEditorForm(Player player, org.bukkit.entity.ArmorStand stand) {
        if (stand == null || !stand.isValid() || !support.isAvailableFor(player) || !support.hasCustomToggleSupport()) {
            return false;
        }
        try {
            Object builder = support.newCustomFormBuilder("");
            builder = support.newCustomFormBuilder("§6§l盔甲座編輯器");
            support.addCustomToggle(builder, "§f顯示雙手（Arms）", stand.hasArms());
            support.addCustomToggle(builder, "§f顯示底部石板（BasePlate）", stand.hasBasePlate());
            support.addCustomToggle(builder, "§f迷你尺寸（Small）", stand.isSmall());
            support.addCustomToggle(builder, "§f重力影響（Gravity）", stand.hasGravity());
            support.addCustomToggle(builder, "§c鎖定裝備防誤拿", com.kubryan.sfutilitybridge.decor.DecorEditorManager.isArmorStandLocked(stand));
            support.addCustomToggle(builder, "§b順時針旋轉 45°", false);

            Consumer<Object> validHandler = response -> {
                try {
                    boolean arms = support.readCustomToggle(response, 0);
                    boolean plate = support.readCustomToggle(response, 1);
                    boolean small = support.readCustomToggle(response, 2);
                    boolean gravity = support.readCustomToggle(response, 3);
                    boolean locked = support.readCustomToggle(response, 4);
                    boolean rotate = support.readCustomToggle(response, 5);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline() || !stand.isValid()) return;
                        stand.setArms(arms);
                        stand.setBasePlate(plate);
                        stand.setSmall(small);
                        stand.setGravity(gravity);
                        com.kubryan.sfutilitybridge.decor.DecorEditorManager.setArmorStandLocked(stand, locked);
                        if (rotate) {
                            org.bukkit.Location loc = stand.getLocation();
                            loc.setYaw(loc.getYaw() + 45f);
                            stand.teleport(loc);
                        }
                        support.playClickSound(player);
                        player.sendActionBar(BaseMenu.colorizeItemText("&a已更新盔甲座外觀設定！"));
                    });
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "處理盔甲座編輯表單失敗", t);
                }
            };
            support.sendCustomForm(player, builder, validHandler, null);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "發送盔甲座編輯表單失敗", t);
            return false;
        }
    }

    boolean openItemFrameEditorForm(Player player, org.bukkit.entity.ItemFrame frame) {
        if (frame == null || !frame.isValid() || !support.isAvailableFor(player) || !support.hasCustomToggleSupport()) {
            return false;
        }
        try {
            Object builder = support.newCustomFormBuilder("");
            builder = support.newCustomFormBuilder("§b§l展示框編輯器");
            support.addCustomToggle(builder, "§b隱形展示框（隱藏外框只顯示物品）", !frame.isVisible());
            support.addCustomToggle(builder, "§c鎖定防誤拆與防旋轉", frame.isFixed());
            support.addCustomToggle(builder, "§e將內部物品順時針旋轉 45°", false);

            Consumer<Object> validHandler = response -> {
                try {
                    boolean invisible = support.readCustomToggle(response, 0);
                    boolean fixed = support.readCustomToggle(response, 1);
                    boolean rotate = support.readCustomToggle(response, 2);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline() || !frame.isValid()) return;
                        frame.setVisible(!invisible);
                        frame.setFixed(fixed);
                        if (rotate) {
                            org.bukkit.Rotation[] rots = org.bukkit.Rotation.values();
                            frame.setRotation(rots[(frame.getRotation().ordinal() + 1) % rots.length]);
                        }
                        support.playClickSound(player);
                        player.sendActionBar(BaseMenu.colorizeItemText("&a已更新展示框設定！"));
                    });
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "處理展示框編輯表單失敗", t);
                }
            };
            support.sendCustomForm(player, builder, validHandler, null);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "發送展示框編輯表單失敗", t);
            return false;
        }
    }

    boolean openPaintingSwitchForm(Player player, org.bukkit.entity.Painting painting) {
        if (painting == null || !painting.isValid() || painting.isDead() || !support.isAvailableFor(player)) {
            return false;
        }
        List<Art> allArts = com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.loadAllArtsSorted();
        java.util.Map<Art, com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.FitFailure> fitCache = new java.util.HashMap<>(allArts.size());
        int totalFit = 0;
        for (Art art : allArts) {
            var fit = com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.evaluateFit(plugin, player, painting, art);
            fitCache.put(art, fit);
            if (fit.isFit()) {
                totalFit++;
            }
        }

        Art current = painting.getArt();
        String currentName = com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.formatDisplayName(
                com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.resolveKeyValue(current));
        String currentSize = com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.formatSizeLabel(current.getBlockWidth(), current.getBlockHeight());

        com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.SizeFilter[] filters =
                com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.SizeFilter.values();
        List<String> buttons = new ArrayList<>(filters.length + 1);
        for (var filter : filters) {
            int matchCount = 0;
            int fitCount = 0;
            for (Art art : allArts) {
                if (filter.matches(art.getBlockWidth(), art.getBlockHeight())) {
                    matchCount++;
                    if (fitCache.get(art).isFit()) {
                        fitCount++;
                    }
                }
            }
            String color = fitCount > 0 ? "§b§l" : "§8";
            buttons.add(color + filter.displayName() + "§r\n§7可放入 §a" + fitCount + " §7/ §f" + matchCount + " 幅");
        }
        buttons.add("§7關閉選單");

        String content = "§7目前畫作：§e" + currentName + " §7(" + currentSize + ")\n"
                + "§7牆面朝向：§f" + com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.formatFacingZh(painting.getFacing())
                + " §8| §7可放入：§a" + totalFit + " §7/ §f" + allArts.size() + " 幅\n"
                + "§7請選擇尺寸分類：";

        return support.sendSimpleForm(
                player,
                "§6§l畫作切換器",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < filters.length) {
                        support.playClickSound(player);
                        openPaintingCategoryForm(player, painting, filters[idx]);
                    }
                },
                null
        );
    }

    private boolean openPaintingCategoryForm(
            Player player,
            org.bukkit.entity.Painting painting,
            com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.SizeFilter filter
    ) {
        if (painting == null || !painting.isValid() || painting.isDead()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.painting-gone",
                    "&c目標畫作已消失或被拆除，已關閉畫作切換器。");
            return false;
        }
        if (!support.isAvailableFor(player)) {
            return false;
        }

        List<Art> allArts = com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.loadAllArtsSorted();
        List<Art> fittingArts = new ArrayList<>();
        int blockedCount = 0;
        for (Art art : allArts) {
            if (!filter.matches(art.getBlockWidth(), art.getBlockHeight())) {
                continue;
            }
            var fit = com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.evaluateFit(plugin, player, painting, art);
            if (fit.isFit()) {
                fittingArts.add(art);
            } else {
                blockedCount++;
            }
        }

        Art current = painting.getArt();
        String currentName = com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.formatDisplayName(
                com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.resolveKeyValue(current));
        String currentSize = com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.formatSizeLabel(current.getBlockWidth(), current.getBlockHeight());

        List<String> buttons = new ArrayList<>(fittingArts.size() + 1);
        for (Art art : fittingArts) {
            String name = com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.formatDisplayName(
                    com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.resolveKeyValue(art));
            String size = com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.formatSizeLabel(art.getBlockWidth(), art.getBlockHeight());
            if (art.equals(current)) {
                buttons.add("§a§l★ " + name + " §7[" + size + "]§r\n§a目前使用中");
            } else {
                buttons.add("§f§l" + name + " §7[" + size + "]§r\n§e點擊立即套用");
            }
        }
        buttons.add("§7返回尺寸分類");

        StringBuilder content = new StringBuilder();
        content.append("§7目前畫作：§e").append(currentName).append(" §7(").append(currentSize).append(")\n");
        content.append("§7分類：§b").append(filter.displayName())
                .append(" §8| §7可選：§a").append(fittingArts.size()).append(" 幅");
        if (blockedCount > 0) {
            content.append(" §8（已隱藏 ").append(blockedCount).append(" 幅空間不足畫作）");
        }

        return support.sendSimpleForm(
                player,
                "§6§l畫作切換 · " + filter.displayName(),
                content.toString(),
                buttons,
                idx -> {
                    if (idx >= 0 && idx < fittingArts.size()) {
                        Art chosen = fittingArts.get(idx);
                        if (!painting.isValid() || painting.isDead()) {
                            BaseMenu.sendConfigMessage(plugin, player, "messages.painting-gone",
                                    "&c目標畫作已消失或被拆除，已關閉畫作切換器。");
                            return;
                        }
                        com.kubryan.sfutilitybridge.decor.PaintingSwitchSupport.applyArt(plugin, player, painting, chosen);
                        if (painting.isValid() && !painting.isDead()) {
                            openPaintingCategoryForm(player, painting, filter);
                        }
                    } else {
                        support.playClickSound(player);
                        openPaintingSwitchForm(player, painting);
                    }
                },
                () -> openPaintingSwitchForm(player, painting)
        );
    }

    boolean openLightBlockHeldForm(Player player, int currentLevel) {
        var mgr = plugin.getLightBlockManager();
        if (mgr == null || !mgr.isFeatureEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        int clamped = com.kubryan.sfutilitybridge.lightblock.LightBlockPolicy.clampLevel(currentLevel);
        boolean visionOn = mgr.isVisionEnabled(player);

        List<String> buttons = new ArrayList<>(18);
        buttons.add(visionOn
                ? "§a§l[顯示] 周圍光源顯示：§a開啟中§r\n§8點擊關閉（半徑 " + mgr.getVisionRadius() + " 格）"
                : "§b§l[顯示] 周圍光源顯示：§7已關閉§r\n§8點擊開啟標示周圍光源（/sfu light）");
        for (int lv = 15; lv >= 0; lv--) {
            String prefix = (lv == clamped) ? "§a§l✔ " : "§e§l";
            String suffix = (lv == clamped) ? "§r\n§a目前預設亮度" : "§r\n§8點擊設為此疊預設放置亮度";
            buttons.add(prefix + "亮度 " + lv + suffix);
        }
        buttons.add("§7關閉");

        return support.sendSimpleForm(
                player,
                "§e§l光源方塊 · 預設亮度",
                "§7目前主手此疊預設亮度：§e§l" + clamped + " §7/ 15\n§7點擊下方亮度即可套用至此疊光源方塊（不同亮度分開堆疊）：",
                buttons,
                idx -> {
                    if (idx == 0) {
                        mgr.toggleVision(player);
                        int refreshed = mgr.readItemLevel(player.getInventory().getItemInMainHand());
                        openLightBlockHeldForm(player, refreshed);
                    } else if (idx >= 1 && idx <= 16) {
                        int chosen = 15 - (idx - 1);
                        if (mgr.updateHeldStackLevel(player, chosen)) {
                            openLightBlockHeldForm(player, chosen);
                        }
                    }
                },
                null
        );
    }

    boolean openLightBlockPlacedForm(Player player, org.bukkit.block.Block block) {
        var mgr = plugin.getLightBlockManager();
        if (mgr == null || !mgr.isFeatureEnabled() || block == null || !support.isAvailableFor(player)) {
            return false;
        }
        if (!mgr.isValidReachableLightBlock(player, block)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[光源方塊] 目標光源方塊已失效或距離過遠。"));
            return false;
        }
        int currentLevel = com.kubryan.sfutilitybridge.lightblock.LightBlockPolicy.DEFAULT_LEVEL;
        boolean waterlogged = false;
        if (block.getBlockData() instanceof org.bukkit.block.data.type.Light lightData) {
            currentLevel = lightData.getLevel();
            waterlogged = lightData.isWaterlogged();
        }
        boolean visionOn = mgr.isVisionEnabled(player);

        List<String> buttons = new ArrayList<>(19);
        buttons.add("§c§l[回收] 拆下並回收光源方塊§r\n§8移除此格光源並退還 1 個預設亮度 15 光源方塊");
        buttons.add(visionOn
                ? "§a§l[顯示] 周圍光源顯示：§a開啟中§r\n§8點擊關閉（半徑 " + mgr.getVisionRadius() + " 格）"
                : "§b§l[顯示] 周圍光源顯示：§7已關閉§r\n§8點擊開啟標示周圍光源（/sfu light）");
        for (int lv = 15; lv >= 0; lv--) {
            String prefix = (lv == currentLevel) ? "§a§l✔ " : "§e§l";
            String suffix = (lv == currentLevel) ? "§r\n§a目前亮度" : "§r\n§8點擊立即套用此亮度";
            buttons.add(prefix + "亮度 " + lv + suffix);
        }
        buttons.add("§7關閉");

        String content = "§7座標：§f(" + block.getX() + ", " + block.getY() + ", " + block.getZ() + ")"
                + "\n§7目前亮度：§e§l" + currentLevel + " §7/ 15"
                + (waterlogged ? " §8| §b含水中" : "");

        return support.sendSimpleForm(
                player,
                "§e§l光源方塊編輯器",
                content,
                buttons,
                idx -> {
                    if (idx == 0) {
                        mgr.retrievePlacedBlock(player, block);
                    } else if (idx == 1) {
                        mgr.toggleVision(player);
                        if (block.getType() == Material.LIGHT) {
                            openLightBlockPlacedForm(player, block);
                        }
                    } else if (idx >= 2 && idx <= 17) {
                        int chosen = 15 - (idx - 2);
                        if (mgr.updatePlacedBlockLevel(player, block, chosen)) {
                            openLightBlockPlacedForm(player, block);
                        }
                    }
                },
                null
        );
    }
}