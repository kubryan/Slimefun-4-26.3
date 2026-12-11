package com.kubryan.sfutilitybridge.slimefun;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.events.MultiBlockInteractEvent;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.multiblocks.MultiBlockMachine;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class MultiblockBatchListener implements Listener {

    private static final BlockFace[] NEIGHBOR_FACES = {
            BlockFace.DOWN, BlockFace.UP,
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private final SFUtilityBridge plugin;
    private final Set<UUID> activeBatchPlayers = ConcurrentHashMap.newKeySet();

    public MultiblockBatchListener(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMultiBlockInteract(MultiBlockInteractEvent event) {
        if (!plugin.getConfig().getBoolean("multiblock-batch.enabled", true)) {
            return;
        }

        Player player = event.getPlayer();
        if (!player.isSneaking() || activeBatchPlayers.contains(player.getUniqueId())) {
            return;
        }

        if (!(event.getMultiBlock().getSlimefunItem() instanceof MultiBlockMachine machine)) {
            return;
        }

        // 若玩家手持純原版方塊（例如想貼著機器放漏斗或箱子），不觸發批次合成以免干擾建築
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        if (!mainHand.getType().isAir()
                && mainHand.getType().isBlock()
                && SlimefunItem.getByItem(mainHand) == null) {
            return;
        }

        Block clicked = event.getClickedBlock();
        event.setCancelled(true);

        int maxBatch = Math.clamp(plugin.getConfig().getInt("multiblock-batch.max-operations", 16), 2, 64);
        UUID uuid = player.getUniqueId();
        activeBatchPlayers.add(uuid);

        int executed = 0;
        try {
            for (int i = 0; i < maxBatch; i++) {
                int beforeState = computeInteractionStateHash(player, clicked);
                machine.onInteract(player, clicked);
                int afterState = computeInteractionStateHash(player, clicked);

                if (beforeState == afterState) {
                    break;
                }
                executed++;
            }
        } finally {
            activeBatchPlayers.remove(uuid);
        }

        if (executed > 1) {
            player.sendActionBar(
                    Component.text("⚙ 多方塊批次執行完成（共執行 ", NamedTextColor.AQUA)
                            .append(Component.text(executed + " 次", NamedTextColor.YELLOW))
                            .append(Component.text("）", NamedTextColor.AQUA))
            );
        }
    }

    private int computeInteractionStateHash(Player player, Block clickedBlock) {
        int dispenserHash = 0;
        for (BlockFace face : NEIGHBOR_FACES) {
            Block rel = clickedBlock.getRelative(face);
            if (rel.getState() instanceof Dispenser dispenser) {
                dispenserHash = 31 * dispenserHash + Arrays.deepHashCode(dispenser.getInventory().getContents());
            }
        }
        int playerInvHash = Arrays.deepHashCode(player.getInventory().getStorageContents());
        int offHandHash = Objects.hashCode(player.getInventory().getItemInOffHand());
        return Objects.hash(dispenserHash, playerInvHash, offHandHash);
    }
}