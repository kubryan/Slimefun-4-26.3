package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerManager;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerMenu;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.DestroyerMachine;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerModels.MiningMode;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerStructure;
import com.kubryan.sfutilitybridge.chunkdestroyer.ChunkDestroyerTier;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 區塊破壞器（Chunk Destroyer）基岩版 Floodgate 原生表單控制台。
 */
final class BedrockChunkDestroyerForms {

    private final BedrockFormSupport support;
    private final SFUtilityBridge plugin;

    BedrockChunkDestroyerForms(BedrockFormSupport support) {
        this.support = support;
        this.plugin = support.getPlugin();
    }

    boolean openChunkDestroyerForm(Player player, String blockKey) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        ChunkDestroyerManager mgr = plugin.getChunkDestroyerManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            return false;
        }
        DestroyerMachine m = mgr.getMachine(blockKey);
        if (m == null) {
            return false;
        }

        ChunkDestroyerTier tier = m.tier();
        World w = Bukkit.getWorld(m.worldName());
        String rigErr = (w != null && w.isChunkLoaded(m.chunkX(), m.chunkZ()))
                ? ChunkDestroyerStructure.validateLiveRig(w.getBlockAt(m.x(), m.y(), m.z()), tier)
                : null;
        int charge = mgr.getCurrentEnergy(m);
        int cap = mgr.getCapacity(tier);
        int speed = mgr.getBlocksPerBatch(tier) * 2;

        String summary = "§7狀態：" + BedrockFormSupport.toBedrockSafeText(m.status().badge().replace("&", "§"))
                + "\n§7結構：" + (rigErr == null ? "§a✔ 5×5×4 完整" : "§c✘ " + rigErr)
                + "\n§7區塊：§f(" + m.chunkX() + ", " + m.chunkZ() + ") §8(固定 1×1)"
                + "\n§7範圍：§eY=" + m.yMax() + " → " + m.yMin() + " §8｜ §7目前：§bY=" + m.cursor().y()
                + "\n§7進度：§a" + String.format(Locale.ROOT, "%.1f%%", m.progressPercent())
                + " §8｜ §7已挖：§f" + String.format(Locale.ROOT, "%,d", m.totalMined()) + " 格"
                + "\n§7電量：§b" + String.format(Locale.ROOT, "%,d", charge) + " / " + String.format(Locale.ROOT, "%,d", cap)
                + " J §8(" + speed + " 格/秒)";

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        // 啟停
        buttons.add(m.isRunning() ? "§c§l[暫停] 停止機器並收回活塞" : "§a§l[啟動] 開始／續挖本區塊");
        actions.add(() -> {
            DestroyerMachine live = mgr.getMachine(blockKey);
            if (live == null) return;
            mgr.toggleRunning(player, live);
            openChunkDestroyerForm(player, blockKey);
        });

        // 一鍵領取輸出
        buttons.add("§a§l[領取] 一鍵領取全部輸出槽物品§r\n§8把 27 格輸出槽物品全數收進背包");
        actions.add(() -> {
            DestroyerMachine live = mgr.getMachine(blockKey);
            if (live == null) return;
            int moved = mgr.collectAllOutputToPlayer(player, live);
            player.sendMessage(BaseMenu.colorizeItemText(
                    moved > 0 ? "&a[區塊破壞器] 已領取 &f" + moved + " &a個物品！" : "&7[區塊破壞器] 輸出槽為空或背包已滿。"
            ));
            openChunkDestroyerForm(player, blockKey);
        });

        // 開啟箱子視圖（拿單獨物品或設定 T4 過濾名單）
        buttons.add("§b§l[快取] 開啟 27 格輸出槽與過濾視圖§r\n§8使用箱子介面直接拿取物品或拖放設定過濾");
        actions.add(() -> {
            if (mgr.getMachine(blockKey) == null) return;
            support.playClickSound(player);
            new ChunkDestroyerMenu(plugin, mgr, player, blockKey, false).open();
        });

        // 模式切換 (T2+)
        if (tier.supportsOreOnlyMode()) {
            buttons.add("§e§l[模式] 目前：" + m.mode().displayName() + "§r\n§8點擊切換「整地挖空 ↔ 精準採礦」");
            actions.add(() -> {
                DestroyerMachine live = mgr.getMachine(blockKey);
                if (live == null) return;
                live.setMode(live.mode() == MiningMode.CLEAR ? MiningMode.ORE_ONLY : MiningMode.CLEAR);
                mgr.saveDirtyAsync();
                support.playClickSound(player);
                openChunkDestroyerForm(player, blockKey);
            });
        }

        // 雜物虛空
        buttons.add("§6§l[雜物] 基礎雜物虛空：" + (m.isVoidDefaultTrash() ? "§a開" : "§c關"));
        actions.add(() -> {
            DestroyerMachine live = mgr.getMachine(blockKey);
            if (live == null) return;
            live.setVoidDefaultTrash(!live.isVoidDefaultTrash());
            mgr.saveDirtyAsync();
            support.playClickSound(player);
            openChunkDestroyerForm(player, blockKey);
        });

        // 抽液與邊緣防倒灌 (T2+)
        if (tier.supportsLiquidDrain()) {
            buttons.add("§b§l[抽液] 抽乾水／岩漿：" + (m.isDrainLiquids() ? "§a開" : "§c關"));
            actions.add(() -> {
                DestroyerMachine live = mgr.getMachine(blockKey);
                if (live == null) return;
                live.setDrainLiquids(!live.isDrainLiquids());
                mgr.saveDirtyAsync();
                support.playClickSound(player);
                openChunkDestroyerForm(player, blockKey);
            });
            buttons.add("§3§l[防灌] 邊緣自動補玻璃牆：" + (m.isSealLiquidWalls() ? "§a開" : "§c關"));
            actions.add(() -> {
                DestroyerMachine live = mgr.getMachine(blockKey);
                if (live == null) return;
                live.setSealLiquidWalls(!live.isSealLiquidWalls());
                mgr.saveDirtyAsync();
                support.playClickSound(player);
                openChunkDestroyerForm(player, blockKey);
            });
        }

        // 絲綢之觸 (T3+)
        if (tier.supportsSilkTouch()) {
            buttons.add("§d§l[絲綢] 絲綢之觸採集：" + (m.isSilkTouch() ? "§a開" : "§c關"));
            actions.add(() -> {
                DestroyerMachine live = mgr.getMachine(blockKey);
                if (live == null) return;
                live.setSilkTouch(!live.isSilkTouch());
                mgr.saveDirtyAsync();
                support.playClickSound(player);
                openChunkDestroyerForm(player, blockKey);
            });
        }

        // 特效靜音
        buttons.add("§e§l[特效] 碎裂粒子與音效：" + (m.isEffectsEnabled() ? "§a開" : "§c靜音"));
        actions.add(() -> {
            DestroyerMachine live = mgr.getMachine(blockKey);
            if (live == null) return;
            live.setEffectsEnabled(!live.isEffectsEnabled());
            mgr.saveDirtyAsync();
            support.playClickSound(player);
            openChunkDestroyerForm(player, blockKey);
        });

        // 重置斷點
        buttons.add("§c§l[重置] 重新從頂層開始掃描");
        actions.add(() -> {
            DestroyerMachine live = mgr.getMachine(blockKey);
            if (live == null) return;
            live.resetCursor();
            mgr.saveDirtyAsync();
            player.sendMessage(BaseMenu.colorizeItemText("&a[區塊破壞器] 已重置掃描斷點至 Y=" + live.yMax() + "。"));
            openChunkDestroyerForm(player, blockKey);
        });

        buttons.add("§7關閉面板");
        actions.add(() -> support.playClickSound(player));

        return support.sendSimpleForm(
                player,
                BedrockFormSupport.toBedrockSafeText(tier.coreDisplayName().replace("&", "§")),
                summary,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null
        );
    }
}
