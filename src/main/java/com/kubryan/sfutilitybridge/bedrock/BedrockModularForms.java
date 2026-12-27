package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.modular.ModularControllerMenu;
import com.kubryan.sfutilitybridge.modular.ModularMachineryManager;
import com.kubryan.sfutilitybridge.modular.ModularModels;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
import com.kubryan.sfutilitybridge.modular.ModularModels.ModularMachineRecord;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * SFU 模塊化工業機械系統 Floodgate 基岩版原生表單介面。
 */
final class BedrockModularForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;

    BedrockModularForms(SFUtilityBridge plugin, BedrockFormSupport support) {
        this.plugin = plugin;
        this.support = support;
    }

    boolean openControllerForm(Player player, String blockKey) {
        if (!support.isAvailableFor(player)) return false;
        ModularMachineryManager mgr = plugin.getModularMachineryManager();
        if (mgr == null || !mgr.isFeatureEnabled()) return false;
        ModularMachineRecord rec = mgr.getMachine(blockKey);
        if (rec == null) return false;

        World w = Bukkit.getWorld(rec.worldName());
        if (w == null || !mgr.canOperate(player, rec.ownerUuid(), w.getBlockAt(rec.x(), rec.y(), rec.z()).getLocation())) {
            return false;
        }

        StringBuilder content = new StringBuilder();
        content.append("§7機台：§f").append(rec.machineType().displayName()).append("\n")
                .append("§7狀態：").append(toSection(rec.status().badge())).append("\n");
        if (rec.machineType() == MachineType.ASSEMBLY_LINE) {
            content.append("§7中央核心：§b").append(mgr.formatCoreDisplay(rec)).append("\n");
        } else if (rec.machineType() == MachineType.BLAST_FURNACE) {
            content.append("§7熱源：").append(rec.isActiveLavaBoosted() ? "§6🔥 岩漿助燃 (1.5×)" : "§e⚡ 純電熔煉 (1.0×)").append("\n");
        } else if (rec.machineType() == MachineType.ORE_WASHER) {
            content.append("§7模式：").append(rec.isDirectGravelWash() ? "§b🌊 礫石直洗 (2×水電)" : "§3🌊 原版濕洗").append(" §8｜ §7水：§b")
                    .append(mgr.getBoundWaterMb(rec)).append(" mB\n");
        } else if (rec.machineType() == MachineType.HYDROPONIC_GREENHOUSE) {
            content.append("§7母株：§a").append(mgr.collectGreenhousePlants(rec).size()).append("/4 §8｜ §7水：§b")
                    .append(mgr.getBoundWaterMb(rec)).append(" mB\n");
        } else if (rec.machineType() == MachineType.SOUL_SIMULATOR) {
            content.append("§7模擬生物：§d").append(rec.activeSoulEntityName() != null ? rec.activeSoulEntityName() : "未裝入核心").append("\n");
        }
        content.append("§7倉室：")
                .append(rec.machineType().requiresInputBus() ? "§a進 " + rec.cachedInputBusCount() + " §8｜ " : "")
                .append("§6出 ").append(rec.cachedOutputBusCount())
                .append(" §8｜ §e電 ").append(rec.cachedEnergyHatchCount());
        if (rec.machineType().requiresFluidHatch() || rec.cachedFluidHatchCount() > 0) {
            content.append(" §8｜ §9流 ").append(rec.cachedFluidHatchCount());
        }
        content.append("\n§7電量：§e").append(rec.cachedEnergyStored()).append(" / ").append(rec.cachedEnergyCapacity())
                .append(" J §8｜ §7並行：§d").append(rec.cachedParallelMultiplier()).append("×\n")
                .append("§7累計產出：§a").append(rec.totalCrafted());
        if (rec.structureError() != null) {
            content.append("\n§c⚠ 異常：").append(rec.structureError());
        }

        String primaryBtn = rec.machineType().usesRecipeMemorySlots()
                ? "§e§l管理 9 格配方記憶槽§r\n§8開啟完整箱子介面挑選或錄製配方"
                : "§e§l開啟主控面板（母株／核心／模式）§r\n§8開啟完整箱子介面進行操作";
        List<String> buttons = List.of(
                primaryBtn,
                "§c§l診斷 " + rec.machineType().dimensionsLabel() + " 結構§r\n§8重新掃描外殼、倉室與中央腔室",
                "§d§l切換 4 套免費主題§r\n§8" + toSection(rec.theme().displayName()),
                "§b§l旋轉廠房朝向 90°§r\n§8" + rec.facing().displayName(),
                rec.isSoundEnabled() ? "§e§l音效：開啟§r\n§8點擊靜音" : "§7§l音效：靜音§r\n§8點擊開啟",
                rec.isEnabled() ? "§c§l暫停工廠運作§r\n§8目前運作中" : "§a§l啟動工廠運作§r\n§8目前已暫停"
        );

        return support.sendSimpleForm(
                player,
                "§b§l🏭 " + rec.machineType().displayName(),
                content.toString(),
                buttons,
                idx -> {
                    ModularMachineRecord live = mgr.getMachine(blockKey);
                    if (live == null) return;
                    support.playClickSound(player);
                    switch (idx) {
                        case 0 -> new ModularControllerMenu(plugin, mgr, player, live).open();
                        case 1 -> {
                            mgr.showStructureDiagnostics(player, live);
                            openControllerForm(player, blockKey);
                        }
                        case 2 -> {
                            live.setTheme(live.theme().next());
                            mgr.saveAllAsync();
                            openControllerForm(player, blockKey);
                        }
                        case 3 -> {
                            live.setFacing(live.facing().nextClockwise());
                            World liveW = Bukkit.getWorld(live.worldName());
                            if (liveW != null) mgr.revalidateMachine(live, liveW.getBlockAt(live.x(), live.y(), live.z()));
                            mgr.saveAllAsync();
                            openControllerForm(player, blockKey);
                        }
                        case 4 -> {
                            live.setSoundEnabled(!live.isSoundEnabled());
                            mgr.saveAllAsync();
                            openControllerForm(player, blockKey);
                        }
                        case 5 -> {
                            live.setEnabled(!live.isEnabled());
                            mgr.saveAllAsync();
                            openControllerForm(player, blockKey);
                        }
                        default -> { }
                    }
                },
                () -> { }
        );
    }

    boolean openOverviewForm(Player player) {
        if (!support.isAvailableFor(player)) return false;
        ModularMachineryManager mgr = plugin.getModularMachineryManager();
        if (mgr == null || !mgr.isFeatureEnabled()) return false;
        List<ModularMachineRecord> owned = mgr.getMachinesByOwner(player.getUniqueId());
        StringBuilder content = new StringBuilder();
        content.append("§7你已架設 §f").append(owned.size()).append(" §7座模塊化工廠控制器\n")
                .append("§7已動態整合 §a").append(mgr.recipeBridge().integratedAddons().size())
                .append(" §7個插件，共 §e").append(mgr.recipeBridge().totalRecipeCount()).append(" §7條合法配方");

        List<String> buttons = new ArrayList<>();
        for (ModularMachineRecord r : owned) {
            buttons.add("§b" + r.machineType().displayName() + " §8[" + r.x() + "," + r.y() + "," + r.z() + "]\n"
                    + toSection(r.status().badge()) + " §8｜ 並行 " + r.cachedParallelMultiplier() + "×");
        }
        buttons.add("§7關閉");

        return support.sendSimpleForm(
                player,
                "§b§l🏭 SFU 模塊化工業機械總覽",
                content.toString(),
                buttons,
                idx -> {
                    if (idx >= 0 && idx < owned.size()) {
                        openControllerForm(player, owned.get(idx).blockKey());
                    }
                },
                () -> { }
        );
    }

    private static String toSection(String raw) {
        return raw == null ? "" : raw.replace('&', '§');
    }
}
