package com.kubryan.sfutilitybridge.afk;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 智慧 AFK 掛機保護事件監聽器：
 * <ul>
 *     <li>戰鬥記錄（供 15 秒戰鬥延遲防逃戰）</li>
 *     <li>取消怪物鎖定、免疫岩漿／火焰／窒息、攔截活塞推擠</li>
 *     <li>聊天室 [AFK] 前綴（自動避開與 EssentialsX 重複）</li>
 *     <li>備援模式（無 EssentialsX）之閒置活動偵測與密語自動提示</li>
 * </ul>
 */
public final class AfkProtectionListener implements Listener {

    private static final Set<String> WHISPER_COMMANDS = Set.of(
            "msg", "tell", "w", "whisper", "pm", "m", "emsg", "etell", "ewhisper"
    );

    private final AfkProtectionManager manager;
    private final Map<UUID, UUID> lastWhisperTarget = new ConcurrentHashMap<>();

    public AfkProtectionListener(AfkProtectionManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        manager.handleJoin(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        lastWhisperTarget.remove(uuid);
        lastWhisperTarget.values().removeIf(target -> target.equals(uuid));
        manager.handleQuit(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!manager.isEnabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        if (manager.config().protectLavaFireSuffocation()
                && AfkProtectionManager.isProtectedDamageCause(event.getCause())
                && manager.isProtected(player)) {
            event.setCancelled(true);
            if (event.getCause() == EntityDamageEvent.DamageCause.LAVA
                    || event.getCause() == EntityDamageEvent.DamageCause.FIRE
                    || event.getCause() == EntityDamageEvent.DamageCause.FIRE_TICK) {
                player.setFireTicks(0);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        if (event.getEntity() instanceof Player victim) {
            manager.recordCombat(victim);
        }
        Entity damager = event.getDamager();
        if (damager instanceof Player attacker) {
            manager.recordCombat(attacker);
        } else if (damager instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            manager.recordCombat(shooter);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityTarget(EntityTargetLivingEntityEvent event) {
        if (!manager.isEnabled() || !manager.config().protectMobTarget()) {
            return;
        }
        if (event.getTarget() instanceof Player player && manager.isProtected(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (shouldBlockPiston(event.getBlocks(), event.getDirection(), event.getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (shouldBlockPiston(event.getBlocks(), event.getDirection(), event.getBlock())) {
            event.setCancelled(true);
        }
    }

    private boolean shouldBlockPiston(List<Block> movedBlocks, BlockFace dir, Block piston) {
        if (!manager.isEnabled() || !manager.config().protectPush()) {
            return false;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.getWorld().equals(piston.getWorld()) || !manager.isProtected(player)) {
                continue;
            }
            Location pLoc = player.getLocation();
            for (Block b : movedBlocks) {
                if (isPlayerNearBlock(pLoc, b) || isPlayerNearBlock(pLoc, b.getRelative(dir))) {
                    return true;
                }
            }
            if (isPlayerNearBlock(pLoc, piston.getRelative(dir))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPlayerNearBlock(Location pLoc, Block block) {
        double dx = Math.abs(pLoc.getX() - (block.getX() + 0.5));
        double dz = Math.abs(pLoc.getZ() - (block.getZ() + 0.5));
        double dy = pLoc.getY() - block.getY();
        return dx < 0.85 && dz < 0.85 && dy >= -1.85 && dy <= 1.25;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!manager.isUsingEssentials()) {
            // AsyncChatEvent 執行於非同步執行緒，解除 AFK 需修改 playerListName／setCollidable，必須切回主執行緒
            var pluginInstance = com.kubryan.sfutilitybridge.SFUtilityBridge.getInstance();
            if (pluginInstance != null && pluginInstance.isEnabled()) {
                org.bukkit.Bukkit.getScheduler().runTask(pluginInstance, () -> {
                    if (player.isOnline()) {
                        manager.recordActivity(player);
                    }
                });
            }
            return;
        }
        if (!manager.isEnabled() || !manager.config().chatPrefixEnabled()) {
            return;
        }
        // 使用執行緒安全的記憶體快取狀態判斷，避免於非同步執行緒查詢 Essentials API
        if (!manager.isCachedAfk(player.getUniqueId())) {
            return;
        }
        ChatRenderer prev = event.renderer();
        event.renderer((source, sourceDisplayName, message, viewer) -> {
            Component prefix = manager.buildChatPrefixIfNeeded(source, sourceDisplayName);
            Component name = (prefix != null) ? prefix.append(sourceDisplayName) : sourceDisplayName;
            return prev.render(source, name, message, viewer);
        });
    }

    // ==================== 備援閒置偵測與密語自動提示 ====================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!manager.isEnabled() || manager.isUsingEssentials()) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()
                || from.getYaw() != to.getYaw() || from.getPitch() != to.getPitch()) {
            manager.recordActivity(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (manager.isEnabled() && !manager.isUsingEssentials()) {
            manager.recordActivity(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (manager.isEnabled() && !manager.isUsingEssentials()) {
            manager.recordActivity(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (manager.isEnabled() && !manager.isUsingEssentials()) {
            manager.recordActivity(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        if (!manager.isEnabled() || manager.isUsingEssentials()) {
            return;
        }
        Player sender = event.getPlayer();
        manager.recordActivity(sender);
        if (!manager.config().autoReplyWhisper()) {
            return;
        }
        String raw = event.getMessage();
        if (raw.length() < 2 || raw.charAt(0) != '/') {
            return;
        }
        String[] parts = raw.substring(1).split("\\s+", 3);
        if (parts.length == 0) {
            return;
        }
        String cmd = parts[0].toLowerCase(Locale.ROOT);
        int colon = cmd.indexOf(':');
        if (colon >= 0) {
            cmd = cmd.substring(colon + 1);
        }
        Player target = null;
        if (WHISPER_COMMANDS.contains(cmd) && parts.length >= 3) {
            target = Bukkit.getPlayerExact(parts[1]);
        } else if (("r".equals(cmd) || "reply".equals(cmd)) && parts.length >= 2) {
            UUID prev = lastWhisperTarget.get(sender.getUniqueId());
            if (prev != null) {
                target = Bukkit.getPlayer(prev);
            }
        }
        if (target != null && target.isOnline() && !target.getUniqueId().equals(sender.getUniqueId())) {
            lastWhisperTarget.put(sender.getUniqueId(), target.getUniqueId());
            lastWhisperTarget.put(target.getUniqueId(), sender.getUniqueId());
            manager.notifyWhisperToAfk(sender, target);
        }
    }
}
