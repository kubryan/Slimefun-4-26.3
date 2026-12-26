package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.kinetic.KineticEnergyManager;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorRecord;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorType;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticUpgradeType;
import com.kubryan.sfutilitybridge.kinetic.KineticPowerMath;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 動能綠能工坊（風力風車／水力水車）基岩版 Floodgate 原生表單控制台與總覽。
 */
final class BedrockKineticForms {

    private final BedrockFormSupport support;
    private final SFUtilityBridge plugin;

    BedrockKineticForms(BedrockFormSupport support) {
        this.support = support;
        this.plugin = support.getPlugin();
    }

    boolean openKineticOverviewForm(Player player) {
        if (!support.isAvailableFor(player)) return false;
        KineticEnergyManager mgr = plugin.getKineticEnergyManager();
        if (mgr == null || !mgr.isFeatureEnabled()) return false;

        List<KineticGeneratorRecord> owned = mgr.getGeneratorsByOwner(player.getUniqueId());
        int totalJps = 0;
        for (KineticGeneratorRecord r : owned) {
            totalJps += r.currentOutputPerSec();
        }

        String summary = "§7擁有機組：§f" + owned.size() + " / " + mgr.getMaxPerPlayer() + " 座"
                + "\n§7合計即時發電：§e§l" + totalJps + " J/s"
                + "\n§8提示：點選下方機組可查看細節或遠端微調外觀與靜音";

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (KineticGeneratorRecord r : owned) {
            String key = r.blockKey();
            String badge = BedrockFormSupport.toBedrockSafeText(r.status().badge().replace("&", "§"));
            buttons.add("§b" + r.type().shortLabel() + " §f(" + r.x() + "," + r.y() + "," + r.z() + ")§r\n"
                    + badge + " §8｜ §e" + r.currentOutputPerSec() + " J/s §8｜ §7" + r.rotorCount() + "/8 枚");
            actions.add(() -> openKineticConsoleForm(player, key));
        }
        buttons.add("§7關閉");
        actions.add(() -> support.playClickSound(player));

        return support.sendSimpleForm(
                player,
                "§b§l⚙ 動能綠能工坊總覽",
                summary,
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    boolean openKineticConsoleForm(Player player, String blockKey) {
        if (!support.isAvailableFor(player)) return false;
        KineticEnergyManager mgr = plugin.getKineticEnergyManager();
        if (mgr == null || !mgr.isFeatureEnabled()) return false;
        KineticGeneratorRecord rec = mgr.getGenerator(blockKey);
        if (rec == null || !mgr.canOperate(player, rec)) return false;

        int maxCap = mgr.getMaxOutputPerSec(rec.type());
        double diam = rec.rotorCount() > 0
                ? KineticPowerMath.computeWheelRadius(rec.type(), rec.rotorCount()) * 2.0
                : 0.0;

        StringBuilder sb = new StringBuilder();
        sb.append("§7狀態：").append(BedrockFormSupport.toBedrockSafeText(rec.status().badge().replace("&", "§")));
        if (rec.rigError() != null) {
            sb.append("\n§c缺損：§f").append(rec.rigError());
        }
        sb.append("\n§7即時出力：§e§l").append(rec.currentOutputPerSec()).append(" J/s §8(上限 ").append(maxCap).append(" J/s)");
        sb.append("\n§7轉子數量：§f").append(rec.rotorCount()).append("/8 枚");
        if (diam > 0) {
            sb.append(" §8(直徑 §b").append(String.format(Locale.ROOT, "%.1fm", diam)).append("§8)");
        }
        sb.append("\n§7升級模組：§d").append(rec.upgrade().displayName());
        sb.append("\n§7外觀主題：§b").append(rec.theme().displayName());
        sb.append("\n§7空間通暢度：§f").append(Math.round(rec.clearanceRatio() * 100.0)).append("%");
        if (rec.type() == KineticGeneratorType.WATERWHEEL) {
            sb.append(" §8｜ §3水流：").append(String.format(Locale.ROOT, "%.1f", rec.waterWeightedCount()));
            if (rec.hasWaterfall()) sb.append(" §a(瀑布+)");
        } else if (rec.wakeNeighborCount() > 0) {
            sb.append(" §e(鄰近 ").append(rec.wakeNeighborCount()).append(" 座尾流)");
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add(rec.isEnabled() ? "§c[暫停] 停止發電與旋轉" : "§a[啟動] 開始旋轉發電");
        actions.add(() -> {
            KineticGeneratorRecord live = mgr.getGenerator(blockKey);
            if (live == null || !mgr.canOperate(player, live)) return;
            live.setEnabled(!live.isEnabled());
            mgr.evaluateSingleGenerator(live);
            mgr.saveAllAsync();
            support.playClickSound(player);
            openKineticConsoleForm(player, blockKey);
        });

        buttons.add("§a[裝配] 裝入 +1 枚" + rec.type().rotorLabel() + "§r\n§8從背包消耗 1 枚，增大 3D 巨輪與發電量");
        actions.add(() -> {
            KineticGeneratorRecord live = mgr.getGenerator(blockKey);
            if (live == null) return;
            mgr.installRotorFromPlayer(player, live, false);
            openKineticConsoleForm(player, blockKey);
        });

        if (rec.rotorCount() > 0) {
            buttons.add("§e[卸下] 卸下 -1 枚" + rec.type().rotorLabel() + "（無損退還）");
            actions.add(() -> {
                KineticGeneratorRecord live = mgr.getGenerator(blockKey);
                if (live == null) return;
                mgr.removeRotorToPlayer(player, live);
                openKineticConsoleForm(player, blockKey);
            });
        }

        if (rec.upgrade() == KineticUpgradeType.NONE) {
            buttons.add("§d[升級] 自動從背包裝入升級模組§r\n§8支援高速齒輪箱／暴風水力增幅軸承");
            actions.add(() -> {
                KineticGeneratorRecord live = mgr.getGenerator(blockKey);
                if (live == null) return;
                if (!mgr.installUpgradeFromPlayer(player, live, KineticUpgradeType.GEARBOX, false)) {
                    mgr.installUpgradeFromPlayer(player, live, KineticUpgradeType.TURBO_BEARING, false);
                }
                openKineticConsoleForm(player, blockKey);
            });
        } else {
            buttons.add("§c[卸升級] 卸下「" + rec.upgrade().displayName() + "」（無損退還）");
            actions.add(() -> {
                KineticGeneratorRecord live = mgr.getGenerator(blockKey);
                if (live == null) return;
                mgr.removeUpgradeToPlayer(player, live);
                openKineticConsoleForm(player, blockKey);
            });
        }

        buttons.add("§b[風格] 切換外觀：§f" + rec.theme().displayName());
        actions.add(() -> {
            KineticGeneratorRecord live = mgr.getGenerator(blockKey);
            if (live == null || !mgr.canOperate(player, live)) return;
            live.setTheme(live.theme().nextFor(live.type()));
            mgr.saveAllAsync();
            support.playClickSound(player);
            openKineticConsoleForm(player, blockKey);
        });

        buttons.add("§e[朝向] 旋轉出軸方向：§f" + rec.facing().displayName());
        actions.add(() -> {
            KineticGeneratorRecord live = mgr.getGenerator(blockKey);
            if (live == null || !mgr.canOperate(player, live)) return;
            live.setFacing(live.facing().rotateClockwise());
            mgr.evaluateSingleGenerator(live);
            mgr.saveAllAsync();
            support.playClickSound(player);
            openKineticConsoleForm(player, blockKey);
        });

        buttons.add("§6[診斷] 發射輪盤範圍／阻擋紅點粒子");
        actions.add(() -> {
            KineticGeneratorRecord live = mgr.getGenerator(blockKey);
            if (live == null || !mgr.canOperate(player, live)) return;
            mgr.showDiagnosticParticles(player, live);
        });

        buttons.add("§7[音效] 環境風聲／水聲：" + (rec.isSoundEnabled() ? "§a開" : "§c靜音"));
        actions.add(() -> {
            KineticGeneratorRecord live = mgr.getGenerator(blockKey);
            if (live == null || !mgr.canOperate(player, live)) return;
            live.setSoundEnabled(!live.isSoundEnabled());
            mgr.saveAllAsync();
            support.playClickSound(player);
            openKineticConsoleForm(player, blockKey);
        });

        buttons.add("§7關閉面板");
        actions.add(() -> support.playClickSound(player));

        return support.sendSimpleForm(
                player,
                BedrockFormSupport.toBedrockSafeText(rec.type().displayName().replace("&", "§")),
                sb.toString(),
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null
        );
    }
}
