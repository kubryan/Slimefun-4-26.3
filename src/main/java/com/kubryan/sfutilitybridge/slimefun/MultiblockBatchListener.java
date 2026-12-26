package com.kubryan.sfutilitybridge.slimefun;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import io.github.thebusybiscuit.slimefun4.api.events.MultiBlockInteractEvent;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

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
    private final NamespacedKey playerToggleKey;
    private final Set<UUID> activeBatchPlayers = ConcurrentHashMap.newKeySet();

    public MultiblockBatchListener(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.playerToggleKey = new NamespacedKey(plugin, "multiblock_batch_enabled");
    }

    public boolean isFeatureEnabled() {
        return plugin.getConfig().getBoolean("multiblock-batch.enabled", true);
    }

    public int getMaxOperations() {
        return Math.clamp(plugin.getConfig().getInt("multiblock-batch.max-operations", 16), 2, 64);
    }

    public boolean isBatchEnabledFor(Player player) {
        if (!isFeatureEnabled() || player == null) {
            return false;
        }
        Byte val = player.getPersistentDataContainer().get(playerToggleKey, PersistentDataType.BYTE);
        return val == null || val == (byte) 1;
    }

    public boolean toggleBatch(Player player) {
        if (player == null) {
            return false;
        }
        boolean next = !isBatchEnabledFor(player);
        player.getPersistentDataContainer().set(playerToggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMultiBlockInteract(MultiBlockInteractEvent event) {
        if (!isFeatureEnabled()) {
            return;
        }

        Player player = event.getPlayer();
        if (!isBatchEnabledFor(player) || !player.isSneaking() || activeBatchPlayers.contains(player.getUniqueId())) {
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
        // 領地與 Slimefun 保護檢查：防止訪客透過多方塊批次合成消耗他人領地內發射器物品
        ClaimManager claimManager = plugin.getClaimManager();
        if (claimManager != null && claimManager.settings().isEnabled()) {
            Claim claim = claimManager.getClaimAt(clicked.getLocation());
            if (claim != null && !claimManager.flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_USE)) {
                event.setCancelled(true);
                return;
            }
        }
        if (!Slimefun.getProtectionManager().hasPermission(player, clicked, Interaction.INTERACT_BLOCK)) {
            event.setCancelled(true);
            return;
        }
        event.setCancelled(true);

        int maxBatch = Math.clamp(plugin.getConfig().getInt("multiblock-batch.max-operations", 16), 2, 64);
        UUID uuid = player.getUniqueId();
        activeBatchPlayers.add(uuid);

        int executed = 0;
        RecipeEquivalenceManager eq = plugin.getRecipeEquivalenceManager();
        try {
            for (int i = 0; i < maxBatch; i++) {
                int beforeState = computeInteractionStateHash(player, clicked);
                if (eq == null || !eq.isFeatureEnabled() || !eq.executeWithEquivalentIngredients(machine, player, clicked)) {
                    machine.onInteract(player, clicked);
                }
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