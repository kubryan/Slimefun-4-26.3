package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.crusher.CrushingMillManager;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingMillRecord;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingUpgradeType;
import com.kubryan.sfutilitybridge.crusher.CrushingRecipeCatalog;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * 巨型雙齒輪粉碎磨坊（Giant Crushing Mill）Floodgate 基岩版原生表單介面。
 * 每次回呼皆重新向 {@link CrushingMillManager} 查驗 live 機組紀錄，杜絕拆機後過期引用刷物。
 */
final class BedrockCrushingMillForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;

    BedrockCrushingMillForms(SFUtilityBridge plugin, BedrockFormSupport support) {
        this.plugin = plugin;
        this.support = support;
    }

    boolean openConsoleForm(Player player, String blockKey) {
        if (!support.isAvailableFor(player)) return false;
        CrushingMillManager mgr = plugin.getCrushingMillManager();
        if (mgr == null || !mgr.isFeatureEnabled()) return false;
        CrushingMillRecord rec = mgr.getMill(blockKey);
        if (rec == null || !mgr.canOperate(player, rec)) return false;

        boolean hasOverclock = rec.hasUpgrade(CrushingUpgradeType.OVERCLOCK);
        boolean hasFortune = rec.hasUpgrade(CrushingUpgradeType.FORTUNE);
        boolean hasSmelter = rec.hasUpgrade(CrushingUpgradeType.SMELTER);
        int batch = CrushingRecipeCatalog.computeBatchSize(hasOverclock);
        int energyUnit = CrushingRecipeCatalog.computeEnergyPerUnit(
                rec.mode(), hasOverclock, hasFortune, hasSmelter, mgr.getEnergyMultiplier());

        StringBuilder content = new StringBuilder();
        content.append("§7狀態：").append(toSection(rec.status().badge()))
                .append("  §8｜  §7蓄電：§e").append(rec.lastCharge()).append(" / 8192 J\n")
                .append("§7模式：").append(toSection(rec.mode().displayName()))
                .append("  §8｜  §7速度：§b").append(batch).append(" 個/秒（§c").append(energyUnit).append(" J/個§7）\n")
                .append("§7外觀：").append(toSection(rec.theme().displayName()))
                .append("  §8｜  §7朝向：§f").append(rec.facing().displayName()).append("\n")
                .append("§7升級槽 #1：").append(toSection(rec.getUpgrade(0).displayName())).append("\n")
                .append("§7升級槽 #2：").append(toSection(rec.getUpgrade(1).displayName())).append("\n")
                .append("§7壓縮圓石待消化佇列：§e").append(rec.pendingCobbleQueue())
                .append(" §7顆  §8｜  §7累計粉碎：§a").append(rec.totalProcessed());
        if (rec.rigError() != null) {
            content.append("\n§c⚠ 機座異常：").append(rec.rigError());
        }

        List<String> buttons = List.of(
                "§e§l切換加工模式§r\n§8" + toSection(rec.mode().displayName()),
                "§d§l切換 4 套免費外觀主題§r\n§8" + toSection(rec.theme().displayName()),
                "§a§l一鍵領取全部成品§r\n§8領回 18 格出料槽全部產物",
                "§6§l開啟進／出料儲物介面§r\n§8手動投料或管理 18進 / 18出 槽位",
                "§b§l裝卸升級模組 (槽 #1 / #2)§r\n§8從背包安裝或無損卸下超頻／時運／電弧燒結",
                "§3§l旋轉雙輪朝向 90°§r\n§8" + rec.facing().displayName(),
                "§c§l診斷 5×5×4 機座結構§r\n§8以紅色粒子標示缺塊或阻擋座標",
                "§a§l📖 全服擴充配方橋接摘要§r\n§8已整合 " + mgr.addonBridge().integratedAddonNames().size() + " 個擴充插件",
                rec.isSoundEnabled() ? "§e§l機械音效：開啟§r\n§8點擊靜音" : "§7§l機械音效：靜音§r\n§8點擊開啟",
                rec.isEnabled() ? "§c§l暫停磨坊運作§r\n§8目前運作中" : "§a§l啟動磨坊運作§r\n§8目前已暫停"
        );

        return support.sendSimpleForm(
                player,
                "§6§l⚙️ 巨型雙齒輪粉碎磨坊控制台",
                content.toString(),
                buttons,
                idx -> {
                    CrushingMillRecord live = mgr.getMill(blockKey);
                    if (live == null || !mgr.canOperate(player, live)) return;
                    support.playClickSound(player);
                    switch (idx) {
                        case 0 -> {
                            live.setMode(live.mode().next());
                            mgr.saveAllAsync();
                            openConsoleForm(player, blockKey);
                        }
                        case 1 -> {
                            live.setTheme(live.theme().next());
                            mgr.saveAllAsync();
                            openConsoleForm(player, blockKey);
                        }
                        case 2 -> {
                            mgr.collectAllOutputs(player, live);
                            openConsoleForm(player, blockKey);
                        }
                        case 3 -> mgr.openConsole(player, live, true);
                        case 4 -> openUpgradeForm(player, blockKey);
                        case 5 -> {
                            live.setFacing(live.facing().rotateClockwise());
                            mgr.saveAllAsync();
                            openConsoleForm(player, blockKey);
                        }
                        case 6 -> mgr.showRigDiagnostics(player, live);
                        case 7 -> openAddonBridgeForm(player, blockKey);
                        case 8 -> {
                            live.setSoundEnabled(!live.isSoundEnabled());
                            mgr.saveAllAsync();
                            openConsoleForm(player, blockKey);
                        }
                        case 9 -> {
                            live.setEnabled(!live.isEnabled());
                            mgr.saveAllAsync();
                            openConsoleForm(player, blockKey);
                        }
                        default -> {
                        }
                    }
                },
                () -> {
                }
        );
    }

    private void openUpgradeForm(Player player, String blockKey) {
        CrushingMillManager mgr = plugin.getCrushingMillManager();
        if (mgr == null) return;
        CrushingMillRecord rec = mgr.getMill(blockKey);
        if (rec == null || !mgr.canOperate(player, rec)) return;

        List<String> buttons = List.of(
                "§e安裝：⚡ 超頻液壓驅動軸§r\n§8批次 4→12、轉速 ×1.8、耗電 ×2.0",
                "§a安裝：🍀 精選磁力分選芯§r\n§8礦業主線＆礦塊高機率暴擊、耗電 ×1.25",
                "§c安裝：🔥 高溫電弧燒結模塊§r\n§8礦粉直燒金屬錠（含 4K 金／黏液銅）、耗電 ×1.4",
                "§7卸下升級槽 #1§r\n§8目前：" + toSection(rec.getUpgrade(0).displayName()),
                "§7卸下升級槽 #2§r\n§8目前：" + toSection(rec.getUpgrade(1).displayName()),
                "§e◀ 返回控制台"
        );
        support.sendSimpleForm(
                player,
                "§b§l升級模組管理",
                "§7可直接從背包安裝升級模組，或無損卸下既有模組（2 格不可放重複同款）：",
                buttons,
                idx -> {
                    CrushingMillRecord live = mgr.getMill(blockKey);
                    if (live == null || !mgr.canOperate(player, live)) return;
                    support.playClickSound(player);
                    switch (idx) {
                        case 0 -> mgr.installUpgrade(player, live, CrushingUpgradeType.OVERCLOCK, false);
                        case 1 -> mgr.installUpgrade(player, live, CrushingUpgradeType.FORTUNE, false);
                        case 2 -> mgr.installUpgrade(player, live, CrushingUpgradeType.SMELTER, false);
                        case 3 -> mgr.removeUpgrade(player, live, 0);
                        case 4 -> mgr.removeUpgrade(player, live, 1);
                        default -> {
                            openConsoleForm(player, blockKey);
                            return;
                        }
                    }
                    openConsoleForm(player, blockKey);
                },
                () -> openConsoleForm(player, blockKey)
        );
    }

    private void openAddonBridgeForm(Player player, String blockKey) {
        CrushingMillManager mgr = plugin.getCrushingMillManager();
        if (mgr == null) return;
        var b = mgr.addonBridge();
        String names = b.integratedAddonNames().isEmpty() ? "（僅 Slimefun 本體）" : String.join("、", b.integratedAddonNames());
        String body = "§7系統已自動掃描本服 Slimefun Registry 並完成反循環防刷驗證：\n\n"
                + "§a▪ 已整合插件（" + b.integratedAddonNames().size() + " 個）：§f" + names + "\n\n"
                + "§e▪ ORE_CRUSHER 動態配方：§f" + b.oreCrusherRecipes().size() + " 條\n"
                + "§b▪ GRIND_STONE 動態研磨：§f" + b.grindStoneRecipes().size() + " 條（綜合精工模式）\n"
                + "§c▪ 擴充金屬粉直燒金屬錠：§f" + b.dynamicDustToIngot().size() + " 條\n"
                + "§6▪ 已偵測壓縮圓石階級：§f" + b.availableCompressedTiers().size() + " 階（支援 1×～5× 分批消化）";
        support.sendSimpleForm(
                player,
                "§a§l📖 全服擴充配方橋接摘要",
                body,
                List.of("§e◀ 返回磨坊控制台"),
                idx -> openConsoleForm(player, blockKey),
                () -> openConsoleForm(player, blockKey)
        );
    }

    boolean openOverviewForm(Player player) {
        if (!support.isAvailableFor(player)) return false;
        CrushingMillManager mgr = plugin.getCrushingMillManager();
        if (mgr == null || !mgr.isFeatureEnabled()) return false;

        List<CrushingMillRecord> owned = mgr.getMillsByOwner(player.getUniqueId());
        if (owned.isEmpty()) {
            return support.sendSimpleForm(
                    player,
                    "§6§l⚙️ 重工粉碎磨坊總覽",
                    "§7你目前尚未架設任何巨型雙齒輪粉碎磨坊。\n\n§f請於黏液指南「🏭 重工實景工廠」合成核心並依 §b/ponder §f蓋出 5×5×4 機座！",
                    List.of("§e關閉"),
                    idx -> {
                    },
                    () -> {
                    }
            );
        }

        long totalProcessed = 0L;
        List<String> buttons = new ArrayList<>();
        for (CrushingMillRecord r : owned) {
            totalProcessed += r.totalProcessed();
            buttons.add("§6§l磨坊 [" + r.x() + "," + r.y() + "," + r.z() + "]§r\n"
                    + toSection(r.status().badge()) + " §8｜ " + toSection(r.mode().displayName()) + " §8｜ §e" + r.lastCharge() + " J");
        }
        buttons.add("§e關閉");

        return support.sendSimpleForm(
                player,
                "§6§l⚙️ 重工粉碎磨坊總覽",
                "§7機組數量：§f" + owned.size() + " / " + mgr.getMaxPerPlayer() + " 座\n§7累計已粉碎總量：§a" + totalProcessed + " 單位",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < owned.size()) {
                        support.playClickSound(player);
                        openConsoleForm(player, owned.get(idx).blockKey());
                    }
                },
                () -> {
                }
        );
    }

    private static String toSection(String amp) {
        return amp == null ? "" : amp.replace('&', '§');
    }
}
