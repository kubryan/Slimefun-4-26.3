package com.kubryan.sfutilitybridge.portal;

import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;

import java.util.Iterator;
import java.util.List;

/**
 * 科技傳送門框架與核心保護監聽器：
 * <ul>
 *     <li>禁止活塞推動或拉動 {@code SFU_PORTAL_FRAME} 與 {@code SFU_PORTAL_CORE}。</li>
 *     <li>免疫實體／方塊爆炸破壞，避免意外炸毀導致資料不一致。</li>
 *     <li>監聽方塊破壞（{@code MONITOR}）確保無論徒手或特殊工具拆除皆觸發節點解構與對端熄燈。</li>
 * </ul>
 */
public final class PortalProtectionListener implements Listener {

    private final PortalModule module;

    public PortalProtectionListener(PortalModule module) {
        this.module = module;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (!module.isEnabled()) {
            return;
        }
        if (containsPortalBlock(event.getBlocks())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (!module.isEnabled()) {
            return;
        }
        if (containsPortalBlock(event.getBlocks())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (!module.isEnabled()) {
            return;
        }
        stripPortalBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (!module.isEnabled()) {
            return;
        }
        stripPortalBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!module.isEnabled()) {
            return;
        }
        Block block = event.getBlock();
        if (isPortalBlock(block) || module.isTrackedFrameOrCore(block)) {
            module.handlePortalBlockBroken(block);
        }
    }

    private static boolean containsPortalBlock(List<Block> blocks) {
        for (Block block : blocks) {
            if (isPortalBlock(block)) {
                return true;
            }
        }
        return false;
    }

    private static void stripPortalBlocks(List<Block> blocks) {
        Iterator<Block> it = blocks.iterator();
        while (it.hasNext()) {
            if (isPortalBlock(it.next())) {
                it.remove();
            }
        }
    }

    static boolean isPortalBlock(Block block) {
        if (block == null) {
            return false;
        }
        String sfId = BlockStorage.checkID(block);
        return PortalFrameValidator.FRAME_ITEM_ID.equals(sfId)
                || PortalFrameValidator.CORE_ITEM_ID.equals(sfId);
    }
}
