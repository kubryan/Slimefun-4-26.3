package com.kubryan.sfutilitybridge.multiblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 多方塊結構基底核心管理器：
 * <ul>
 *     <li>集中管理所有註冊的 {@link AbstractSFUMultiblock}。</li>
 *     <li>在 {@link EventPriority#LOWEST} 優先攔截 SFU 板手與 Fluffy Wrench，防止診斷時誤拆觸發方塊。</li>
 *     <li>在 {@link EventPriority#HIGH}（尊重其他保護插件取消結果）執行完整結構驗證、研究解鎖與領地權限檢查後觸發多方塊。</li>
 * </ul>
 */
public final class MultiblockManager implements Listener {

    private static final int MAX_PARTICLE_MISMATCHES = 24;
    private static final int MAX_CHAT_MISMATCHES = 5;

    private final SFUtilityBridge plugin;
    private final Map<String, AbstractSFUMultiblock> multiblocks = new LinkedHashMap<>();
    private final Map<UUID, Long> lastDismantleMs = new java.util.concurrent.ConcurrentHashMap<>();

    public MultiblockManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public void registerMultiblock(AbstractSFUMultiblock multiblock) {
        if (multiblock == null) {
            return;
        }
        multiblocks.put(multiblock.getId(), multiblock);
    }

    public List<AbstractSFUMultiblock> getAllMultiblocks() {
        return Collections.unmodifiableList(new ArrayList<>(multiblocks.values()));
    }

    public AbstractSFUMultiblock getById(String id) {
        return id == null ? null : multiblocks.get(id);
    }

    // ==================== 0. MEK 風格快速拆卸板手（Shift + 右鍵拆除任意 Slimefun 方塊／頭顱） ====================

    @EventHandler(priority = EventPriority.LOW)
    public void onDismantleWrench(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isSneaking()) {
            return;
        }
        if (!MultiblockWrenchItem.isDismantleWrench(event.getItem())) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null) {
            return;
        }

        SlimefunItem sfBlock;
        try {
            sfBlock = BlockStorage.check(clicked);
        } catch (Throwable ignored) {
            return;
        }
        if (sfBlock == null) {
            return;
        }

        // 取消原右鍵互動（不開啟機器 GUI）
        event.setCancelled(true);
        event.setUseItemInHand(Event.Result.DENY);
        event.setUseInteractedBlock(Event.Result.DENY);

        long now = System.currentTimeMillis();
        Long last = lastDismantleMs.get(player.getUniqueId());
        if (last != null && (now - last) < 150L) {
            return;
        }
        lastDismantleMs.put(player.getUniqueId(), now);

        // 領地機器破壞權限前置檢查
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(clicked.getLocation());
            if (claim != null
                    && (!cm.flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_BREAK)
                    || !cm.flagResolver().isAllowed(player, claim, LandFlag.DESTROY))) {
                player.playSound(clicked.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                BaseMenu.sendConfigMessage(plugin, player, "messages.dismantle-no-land-permission",
                        "&c你在此領地沒有拆除黏液科技機器的權限。");
                return;
            }
        }

        Location fxLoc = clicked.getLocation().add(0.5, 0.5, 0.5);
        // 透過 Paper 原生 player.breakBlock(block) 完整走完 BlockBreakEvent、保護插件、BlockBreakHandler 與 BlockStorage 清理
        boolean broken = player.breakBlock(clicked);
        if (broken) {
            clicked.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, fxLoc, 10, 0.25, 0.25, 0.25, 0.03);
            player.playSound(fxLoc, Sound.BLOCK_DISPENSER_DISPENSE, 0.7f, 1.4f);
        }
    }

    // ==================== 1. 板手診斷（LOWEST 優先攔截 Fluffy Wrench 原拆除行為） ====================

    @EventHandler(priority = EventPriority.LOWEST)
    public void onWrenchDiagnose(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || multiblocks.isEmpty()) {
            return;
        }
        ItemStack held = event.getItem();
        if (!MultiblockWrenchItem.isDiagnosticWrench(held)) {
            return;
        }
        // 若玩家正在等待錨定 3D 多方塊藍圖投影，優先禮讓給投影系統，不同時觸發結構診斷
        MultiblockHologramManager holo = plugin.getMultiblockHologramManager();
        if (holo != null && holo.hasPendingPlacement(event.getPlayer())) {
            return;
        }

        List<AbstractSFUMultiblock> candidates = findCandidatesForTrigger(clicked);
        if (candidates.isEmpty()) {
            return;
        }

        // 優先攔截並取消 Fluffy Wrench 的拆除行為與方塊原互動
        event.setCancelled(true);
        event.setUseItemInHand(Event.Result.DENY);
        event.setUseInteractedBlock(Event.Result.DENY);

        runDiagnostics(event.getPlayer(), clicked, candidates);
    }

    private void runDiagnostics(Player player, Block triggerBlock, List<AbstractSFUMultiblock> candidates) {
        AbstractSFUMultiblock bestMb = null;
        MultiblockValidator.ValidationResult bestResult = null;

        for (AbstractSFUMultiblock mb : candidates) {
            MultiblockValidator.ValidationResult res = MultiblockValidator.validate(
                    mb.getStructure(), triggerBlock, player.getFacing().getOppositeFace()
            );
            if (res.valid()) {
                bestMb = mb;
                bestResult = res;
                break;
            }
            if (bestResult == null || res.mismatches().size() < bestResult.mismatches().size()) {
                bestMb = mb;
                bestResult = res;
            }
        }

        if (bestMb == null || bestResult == null) {
            return;
        }

        String mbName = com.kubryan.sfutilitybridge.planner.MaterialKey.stripColors(bestMb.getItemName());
        String dirLabel = bestResult.bestRotation().label();
        if (bestResult.valid()) {
            player.playSound(triggerBlock.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
            spawnValidParticles(player, triggerBlock);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.multiblock-diagnose-valid",
                    "&a✔ 多方塊結構「&f%name%&a」完整正確！（朝向：%dir%）",
                    s -> s.replace("%name%", mbName).replace("%dir%", dirLabel)
            );
            return;
        }

        player.playSound(triggerBlock.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
        List<MultiblockValidator.BlockMismatch> mismatches = bestResult.mismatches();
        spawnMismatchParticles(player, mismatches);

        BaseMenu.sendConfigMessage(
                plugin,
                player,
                "messages.multiblock-diagnose-invalid",
                "&c✖ 多方塊「&f%name%&c」結構尚未完整（推測朝向：%dir%，共 &e%count% &c處不符，已以紅色粒子標記）：",
                s -> s.replace("%name%", mbName)
                        .replace("%dir%", dirLabel)
                        .replace("%count%", String.valueOf(mismatches.size()))
        );

        int shown = Math.min(MAX_CHAT_MISMATCHES, mismatches.size());
        for (int i = 0; i < shown; i++) {
            MultiblockValidator.BlockMismatch m = mismatches.get(i);
            Block wb = m.worldBlock();
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&7  ▪ 第 " + (m.layerY() + 1) + " 層 &f(" + wb.getX() + ", " + wb.getY() + ", " + wb.getZ() + ")"
                            + " &7應為 &e" + m.expected().displayName()
                            + " &8（目前：" + (m.actualMaterial().isAir() ? "空氣" : m.actualMaterial().name()) + "）"
            ));
        }
        if (mismatches.size() > shown) {
            player.sendMessage(BaseMenu.colorizeItemText("&8  …及其他 " + (mismatches.size() - shown) + " 處位置（請查看紅色粒子標記）"));
        }
    }

    // ==================== 2. 正式觸發互動（尊重其他保護插件、完整驗證 + 研究 + 領地） ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMultiblockTrigger(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || multiblocks.isEmpty()) {
            return;
        }
        if (MultiblockWrenchItem.isDiagnosticWrench(event.getItem())) {
            return;
        }

        List<AbstractSFUMultiblock> candidates = findCandidatesForTrigger(clicked);
        if (candidates.isEmpty()) {
            return;
        }

        Player player = event.getPlayer();
        AbstractSFUMultiblock almostMb = null;
        int almostMismatches = Integer.MAX_VALUE;

        for (AbstractSFUMultiblock mb : candidates) {
            MultiblockValidator.ValidationResult res = MultiblockValidator.validate(
                    mb.getStructure(), clicked, player.getFacing().getOppositeFace()
            );
            if (res.valid() && res.match() != null) {
                event.setCancelled(true);
                executeValidatedInteraction(player, clicked, mb, res.match());
                return;
            }
            if (res.mismatches().size() < almostMismatches) {
                almostMismatches = res.mismatches().size();
                almostMb = mb;
            }
        }

        // 若結構接近完成（缺少 <= 3 格），溫和提示可用板手診斷，避免干擾一般原版方塊使用
        if (almostMb != null && almostMismatches <= 3) {
            String mbName = com.kubryan.sfutilitybridge.planner.MaterialKey.stripColors(almostMb.getItemName());
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.multiblock-incomplete-hint",
                    "&e偵測到附近可能有未完成的多方塊「&f%name%&e」，可用 &bSFU 診斷板手 &e或 &bFluffy Wrench &e右鍵此方塊檢查錯誤位置。",
                    s -> s.replace("%name%", mbName)
            );
        }
    }

    /**
     * 供 {@link AbstractSFUMultiblock#onInteract(Player, Block)} 呼叫的單一目標觸發入口。
     */
    public void tryTriggerSpecific(Player player, Block triggerBlock, AbstractSFUMultiblock multiblock) {
        if (player == null || triggerBlock == null || multiblock == null) {
            return;
        }
        MultiblockValidator.ValidationResult res = MultiblockValidator.validate(
                multiblock.getStructure(), triggerBlock, player.getFacing().getOppositeFace()
        );
        if (!res.valid() || res.match() == null) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.multiblock-incomplete-hint",
                    "&e多方塊結構不完整，請使用 &bSFU 診斷板手 &e或 &bFluffy Wrench &e右鍵觸發方塊診斷。"
            );
            return;
        }
        executeValidatedInteraction(player, triggerBlock, multiblock, res.match());
    }

    private void executeValidatedInteraction(
            Player player,
            Block triggerBlock,
            AbstractSFUMultiblock multiblock,
            MultiblockValidator.MultiblockMatch match
    ) {
        // 1. 研究解鎖檢查（由 Slimefun 原生研究系統檢查並提示）
        if (!multiblock.canUse(player, true)) {
            return;
        }

        // 2. 基底統一領地權限檢查（涵蓋觸發方塊與整個結構所跨的所有領地）
        if (!canUseMultiblockInClaims(player, match)) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.multiblock-no-land-permission",
                    "&c你在此領地沒有使用多方塊機器的權限。"
            );
            return;
        }

        // 3. 呼叫子類別一般互動邏輯
        multiblock.onMultiblockInteract(player, triggerBlock, match);
    }

    /**
     * 統一檢查觸發方塊與整個多方塊結構涵蓋範圍內的所有領地權限（支援跨領地檢查）。
     */
    public boolean canUseMultiblockInClaims(Player player, MultiblockValidator.MultiblockMatch match) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Set<UUID> checkedClaims = new HashSet<>();
        for (Block block : match.allStructureBlocks()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim == null || !checkedClaims.add(claim.id())) {
                continue;
            }
            boolean allowedInteract = cm.flagResolver().isAllowed(player, claim, LandFlag.USE);
            boolean allowedMachine = cm.flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_USE);
            if (!allowedInteract || !allowedMachine) {
                return false;
            }
        }
        return true;
    }

    private List<AbstractSFUMultiblock> findCandidatesForTrigger(Block clicked) {
        List<AbstractSFUMultiblock> candidates = new ArrayList<>();
        for (AbstractSFUMultiblock mb : multiblocks.values()) {
            if (!mb.isDisabled() && mb.getStructure().getTriggerMatcher().matches(clicked)) {
                candidates.add(mb);
            }
        }
        return candidates;
    }

    // ==================== 粒子特效 ====================

    private void spawnValidParticles(Player player, Block triggerBlock) {
        Location center = triggerBlock.getLocation().add(0.5, 0.7, 0.5);
        player.spawnParticle(Particle.HAPPY_VILLAGER, center, 16, 0.5, 0.5, 0.5, 0.05);
    }

    private void spawnMismatchParticles(Player player, List<MultiblockValidator.BlockMismatch> mismatches) {
        int limit = Math.min(MAX_PARTICLE_MISMATCHES, mismatches.size());
        List<Location> points = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            points.add(mismatches.get(i).worldBlock().getLocation().add(0.5, 0.5, 0.5));
        }
        Particle.DustOptions redDust = new Particle.DustOptions(Color.fromRGB(255, 60, 60), 1.5f);
        final int[] pulse = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!player.isOnline() || pulse[0]++ >= 12) {
                task.cancel();
                return;
            }
            for (Location loc : points) {
                if (loc.getWorld() != null && loc.getWorld().equals(player.getWorld())) {
                    player.spawnParticle(Particle.DUST, loc, 4, 0.25, 0.25, 0.25, 0, redDust);
                }
            }
        }, 0L, 10L);
    }
}
