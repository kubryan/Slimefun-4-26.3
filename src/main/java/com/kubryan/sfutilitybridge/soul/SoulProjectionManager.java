package com.kubryan.sfutilitybridge.soul;

import com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 靈魂出竅系統管理器：
 * - 真身留於原位（具玩家頭顱、裝備與名稱的假身體 ArmorStand，相容 Java 與 Geyser 基岩版）。
 * - 玩家實體切換為旁觀者於 64 格球形範圍內自由飛行查看建築、地形與只讀容器。
 * - 假身體受傷立即強制回魂並結算真實傷害；任何傳送、登出、死亡、卸載或關服皆自動安全回魂清理。
 */
public final class SoulProjectionManager implements Listener {

    public enum ReturnReason {
        MANUAL,
        DAMAGE,
        TELEPORT,
        QUIT,
        DEATH,
        WORLD_UNLOAD,
        BODY_MISSING,
        ADMIN,
        SHUTDOWN
    }

    private static final long BOUNDARY_WARN_COOLDOWN_MS = 1500L;
    private static final long DOUBLE_SNEAK_STARTUP_GRACE_MS = 800L;
    private static final Particle.DustOptions SOUL_DUST =
            new Particle.DustOptions(Color.fromRGB(90, 230, 255), 1.15f);

    private static final Set<String> TELEPORT_COMMANDS = Set.of(
            "home", "ehome", "sethome", "esethome", "warp", "ewarp", "setwarp", "esetwarp", "createwarp",
            "tpa", "etpa", "tpahere", "etpahere", "tpaccept", "etpaccept", "tpyes", "etpyes",
            "back", "eback", "return", "ereturn",
            "rtp", "wild", "tpr", "spawn", "espawn", "tp", "etp", "top", "etop"
    );

    private final SFUtilityBridge plugin;
    private final NamespacedKey bodyOwnerKey;
    private final Map<UUID, SoulProjectionSession> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> bodyEntityToOwner = new ConcurrentHashMap<>();
    private final Set<UUID> internalTeleports = ConcurrentHashMap.newKeySet();

    private boolean enabled;
    private double maxDistance;
    private double maxDistanceSquared;
    private boolean soundsEnabled;
    private boolean particlesEnabled;
    private boolean doubleSneakReturnEnabled;
    private long doubleSneakWindowMs;
    private boolean clickBodyReturnEnabled;
    private BukkitTask monitorTask;

    public SoulProjectionManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.bodyOwnerKey = new NamespacedKey(plugin, "soul_body_owner");
        reload();
    }

    public void start() {
        stopMonitor();
        cleanupOrphanedBodiesInLoadedWorlds();
        if (!enabled) {
            return;
        }
        this.monitorTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllSessions, 2L, 2L);
    }

    public void reload() {
        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("soul-projection.enabled", true);
        this.maxDistance = Math.clamp(cfg.getDouble("soul-projection.max-distance", 64.0), 8.0, 256.0);
        this.maxDistanceSquared = maxDistance * maxDistance;
        this.soundsEnabled = cfg.getBoolean("soul-projection.sounds", true);
        this.particlesEnabled = cfg.getBoolean("soul-projection.particles", true);
        this.doubleSneakReturnEnabled = cfg.getBoolean("soul-projection.double-sneak-return", true);
        this.doubleSneakWindowMs = Math.clamp(cfg.getLong("soul-projection.double-sneak-window-ms", 400L), 150L, 1000L);
        this.clickBodyReturnEnabled = cfg.getBoolean("soul-projection.click-body-return", true);

        if (!enabled) {
            returnAll(ReturnReason.SHUTDOWN);
            stopMonitor();
        } else if (monitorTask == null || monitorTask.isCancelled()) {
            this.monitorTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllSessions, 2L, 2L);
        }
    }

    public void shutdown() {
        stopMonitor();
        returnAll(ReturnReason.SHUTDOWN);
    }

    private void stopMonitor() {
        if (monitorTask != null) {
            monitorTask.cancel();
            monitorTask = null;
        }
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public double getMaxDistance() {
        return maxDistance;
    }

    public boolean isProjecting(Player player) {
        return player != null && sessions.containsKey(player.getUniqueId());
    }

    public boolean isProjecting(UUID playerUuid) {
        return playerUuid != null && sessions.containsKey(playerUuid);
    }

    public boolean toggle(Player player) {
        if (player == null || !player.isOnline()) {
            return false;
        }
        if (plugin.getAffixManager() != null
                && plugin.getAffixManager().getLockedSlots().hasActiveLock(player.getUniqueId())) {
            return false;
        }
        if (isProjecting(player)) {
            returnToBody(player, ReturnReason.MANUAL);
            return false;
        }
        return startProjection(player);
    }

    public boolean startProjection(Player player) {
        if (player == null || !player.isOnline()) {
            return false;
        }
        if (plugin.getAffixManager() != null
                && plugin.getAffixManager().getLockedSlots().hasActiveLock(player.getUniqueId())) {
            return false;
        }
        if (plugin.getDungeonManager() != null
                && plugin.getDungeonManager().isDungeonWorld(player.getWorld())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[地牢] 地牢實例內禁止使用靈魂出竅。"));
            return false;
        }
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return false;
        }
        if (isProjecting(player)) {
            return true;
        }
        if (plugin.getHomeTeleportAnimationManager() != null
                && plugin.getHomeTeleportAnimationManager().isAnimating(player)) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.soul-blocked-teleporting",
                    "&c傳送動畫進行中，無法啟動靈魂出竅。"
            );
            return false;
        }
        if (player.isDead() || player.isSleeping()) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.soul-invalid-state",
                    "&c目前狀態無法啟動靈魂出竅。"
            );
            return false;
        }
        if (player.isInsideVehicle()) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.soul-in-vehicle",
                    "&c乘坐載具時無法啟動靈魂出竅，請先離開載具。"
            );
            return false;
        }

        Location bodyLoc = player.getLocation().clone();
        World world = bodyLoc.getWorld();
        if (world == null) {
            return false;
        }

        ArmorStand body = spawnFakeBody(player, bodyLoc);
        SoulProjectionSession session = new SoulProjectionSession(
                player.getUniqueId(),
                bodyLoc,
                player.getGameMode(),
                player.getAllowFlight(),
                player.isFlying(),
                player.getFlySpeed(),
                player.getFallDistance(),
                body
        );

        sessions.put(player.getUniqueId(), session);
        bodyEntityToOwner.put(body.getUniqueId(), player.getUniqueId());

        player.closeInventory();
        player.setGameMode(GameMode.SPECTATOR);
        player.setSpectatorTarget(null);

        if (soundsEnabled) {
            player.playSound(bodyLoc, Sound.BLOCK_SOUL_SAND_BREAK, 0.85f, 1.35f);
            player.playSound(bodyLoc, Sound.PARTICLE_SOUL_ESCAPE, 1.0f, 1.15f);
        }
        if (particlesEnabled) {
            spawnSoulBurst(bodyLoc);
        }

        BaseMenu.sendConfigMessage(
                plugin,
                player,
                "messages.soul-started",
                "&b已啟動靈魂出竅！&7靈魂最遠可離真身 &e%distance% &7格；&f連按兩下蹲下&7、&f點擊真身&7、&f/sfbridge 立即回魂&7 或輸入 &f/soul &7即可回魂。",
                text -> text.replace("%distance%", String.valueOf((int) Math.round(maxDistance)))
        );
        return true;
    }

    /**
     * 供傳送模組（Home / Warp / TPA / RTP / Back / Land）在執行傳送前呼叫：
     * 若玩家正處於靈魂出竅狀態，先強制回魂並恢復遊戲模式，再進行傳送。
     */
    public boolean forceReturnBeforeTeleport(Player player) {
        if (!isProjecting(player)) {
            return false;
        }
        return returnToBody(player, ReturnReason.TELEPORT);
    }

    public boolean returnToBody(Player player, ReturnReason reason) {
        if (player == null) {
            return false;
        }
        SoulProjectionSession session = sessions.remove(player.getUniqueId());
        if (session == null || session.isEnding()) {
            return false;
        }
        session.markEnding();

        removeFakeBody(session);

        if (player.isOnline()) {
            if (player.getGameMode() == GameMode.SPECTATOR) {
                player.setSpectatorTarget(null);
            }
            // 若非因死亡或選單主動關閉，確保回魂後不會殘留開啟中的只讀容器
            if (reason != ReturnReason.TELEPORT) {
                player.closeInventory();
            }

            Location targetBody = session.bodyLocation();
            if (targetBody.getWorld() != null && Bukkit.getWorld(targetBody.getWorld().getUID()) != null) {
                internalTeleport(player, targetBody);
            }

            restorePlayerState(player, session);

            if (soundsEnabled && reason != ReturnReason.QUIT && reason != ReturnReason.SHUTDOWN) {
                player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.4f);
            }
            if (particlesEnabled && reason != ReturnReason.QUIT && reason != ReturnReason.SHUTDOWN) {
                spawnSoulBurst(player.getLocation());
            }

            sendReturnMessage(player, reason);
        }
        return true;
    }

    public void returnAll(ReturnReason reason) {
        for (UUID uuid : new ArrayList<>(sessions.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                returnToBody(player, reason);
            } else {
                SoulProjectionSession session = sessions.remove(uuid);
                if (session != null) {
                    session.markEnding();
                    removeFakeBody(session);
                }
            }
        }
        sessions.clear();
        bodyEntityToOwner.clear();
    }

    private void sendReturnMessage(Player player, ReturnReason reason) {
        switch (reason) {
            case MANUAL -> BaseMenu.sendConfigMessage(
                    plugin, player, "messages.soul-returned",
                    "&a靈魂已返回真身位置。"
            );
            case DAMAGE -> BaseMenu.sendConfigMessage(
                    plugin, player, "messages.soul-forced-damage",
                    "&c你的真身受到傷害，已強制回魂！"
            );
            case TELEPORT -> BaseMenu.sendConfigMessage(
                    plugin, player, "messages.soul-forced-teleport",
                    "&e偵測到傳送操作，已先強制回魂再執行傳送。"
            );
            case WORLD_UNLOAD, BODY_MISSING -> BaseMenu.sendConfigMessage(
                    plugin, player, "messages.soul-forced-invalid",
                    "&c真身狀態異常或所在世界已卸載，已強制回魂。"
            );
            case ADMIN -> BaseMenu.sendConfigMessage(
                    plugin, player, "messages.soul-forced-admin",
                    "&e管理員已結束你的靈魂出竅狀態。"
            );
            default -> {
            }
        }
    }

    private void restorePlayerState(Player player, SoulProjectionSession session) {
        player.setGameMode(session.originalGameMode());
        player.setAllowFlight(session.originalAllowFlight());
        if (session.originalAllowFlight()) {
            player.setFlying(session.originalFlying());
        } else {
            player.setFlying(false);
        }
        player.setFlySpeed(session.originalFlySpeed());
        player.setFallDistance(session.originalFallDistance());
        player.setVelocity(new Vector(0.0, 0.0, 0.0));
    }

    private ArmorStand spawnFakeBody(Player player, Location loc) {
        World world = Objects.requireNonNull(loc.getWorld());
        return world.spawn(loc, ArmorStand.class, stand -> {
            stand.setArms(true);
            stand.setBasePlate(false);
            stand.setGravity(false);
            stand.setPersistent(false);
            stand.setCanPickupItems(false);
            stand.setInvulnerable(false);
            stand.setSilent(true);
            stand.setCustomNameVisible(true);
            stand.customName(BaseMenu.colorizeItemText("&b[靈魂出竅] &f" + player.getName()));
            stand.getPersistentDataContainer().set(bodyOwnerKey, PersistentDataType.STRING, player.getUniqueId().toString());

            EntityEquipment eq = stand.getEquipment();
            PlayerInventory inv = player.getInventory();
            if (eq != null) {
                ItemStack helmet = inv.getHelmet();
                if (helmet != null && !helmet.getType().isAir()) {
                    eq.setHelmet(helmet.clone());
                } else {
                    ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
                    if (skull.getItemMeta() instanceof SkullMeta skullMeta) {
                        skullMeta.setPlayerProfile(player.getPlayerProfile());
                        skull.setItemMeta(skullMeta);
                    }
                    eq.setHelmet(skull);
                }
                if (inv.getChestplate() != null) eq.setChestplate(inv.getChestplate().clone());
                if (inv.getLeggings() != null) eq.setLeggings(inv.getLeggings().clone());
                if (inv.getBoots() != null) eq.setBoots(inv.getBoots().clone());
                eq.setItemInMainHand(inv.getItemInMainHand().clone());
                eq.setItemInOffHand(inv.getItemInOffHand().clone());
            }
        });
    }

    private void removeFakeBody(SoulProjectionSession session) {
        ArmorStand body = session.bodyEntity();
        session.setBodyEntity(null);
        if (body != null) {
            bodyEntityToOwner.remove(body.getUniqueId());
            if (!body.isDead()) {
                body.remove();
            }
        }
    }

    private void cleanupOrphanedBodiesInLoadedWorlds() {
        for (World world : Bukkit.getWorlds()) {
            for (ArmorStand stand : world.getEntitiesByClass(ArmorStand.class)) {
                if (stand.getPersistentDataContainer().has(bodyOwnerKey, PersistentDataType.STRING)
                        && !bodyEntityToOwner.containsKey(stand.getUniqueId())) {
                    stand.remove();
                }
            }
        }
    }

    private void internalTeleport(Player player, Location location) {
        UUID uuid = player.getUniqueId();
        internalTeleports.add(uuid);
        try {
            player.teleport(location, PlayerTeleportEvent.TeleportCause.UNKNOWN);
        } finally {
            internalTeleports.remove(uuid);
        }
    }

    private void spawnSoulBurst(Location loc) {
        World world = loc.getWorld();
        if (world == null) {
            return;
        }
        world.spawnParticle(Particle.DUST, loc.clone().add(0, 1.0, 0), 14, 0.35, 0.6, 0.35, 0.0, SOUL_DUST);
        world.spawnParticle(Particle.SOUL, loc.clone().add(0, 1.1, 0), 6, 0.3, 0.4, 0.3, 0.02);
    }

    // =========================================================================
    // 狀態巡檢（假身體存活檢查、距離兜底與 ActionBar 距離提示）
    // =========================================================================

    private void tickAllSessions() {
        if (sessions.isEmpty()) {
            return;
        }
        for (SoulProjectionSession session : new ArrayList<>(sessions.values())) {
            Player player = Bukkit.getPlayer(session.playerUuid());
            if (player == null || !player.isOnline()) {
                sessions.remove(session.playerUuid());
                removeFakeBody(session);
                continue;
            }
            ArmorStand body = session.bodyEntity();
            Location bodyLoc = session.bodyLocation();
            if (body == null || body.isDead() || !body.isValid()
                    || bodyLoc.getWorld() == null
                    || Bukkit.getWorld(bodyLoc.getWorld().getUID()) == null) {
                returnToBody(player, ReturnReason.BODY_MISSING);
                continue;
            }

            if (player.getGameMode() != GameMode.SPECTATOR) {
                player.setGameMode(GameMode.SPECTATOR);
            }
            if (player.getSpectatorTarget() != null) {
                player.setSpectatorTarget(null);
            }

            Location current = player.getLocation();
            if (current.getWorld() == null || !current.getWorld().equals(bodyLoc.getWorld())) {
                returnToBody(player, ReturnReason.TELEPORT);
                continue;
            }

            double minAllowedY = current.getWorld().getMinHeight() + 1.0;
            if (current.getY() < minAllowedY) {
                Location safeY = current.clone();
                safeY.setY(minAllowedY);
                internalTeleport(player, safeY);
                player.setVelocity(new Vector(0.0, 0.0, 0.0));
                current = safeY;
            }

            double distSq = current.distanceSquared(bodyLoc);
            if (distSq > maxDistanceSquared) {
                clampSoulInsideBoundary(player, session, current, bodyLoc);
            } else if (!session.isBoundaryWarnActive(System.currentTimeMillis(), BOUNDARY_WARN_COOLDOWN_MS)) {
                int dist = (int) Math.round(Math.sqrt(distSq));
                player.sendActionBar(BaseMenu.colorizeItemText(
                        "&b✦ 靈魂出竅中 &8| &7距離：&e" + dist + "&7/&f" + (int) Math.round(maxDistance) + " 格 &8| &7雙擊蹲下／點真身／&f/soul &7回魂"
                ));
            }
        }
    }

    private void clampSoulInsideBoundary(Player player, SoulProjectionSession session, Location current, Location bodyLoc) {
        Vector offset = current.toVector().subtract(bodyLoc.toVector());
        double len = offset.length();
        if (len > 0.001) {
            double clampedRadius = Math.max(1.0, maxDistance - 0.6);
            offset.multiply(clampedRadius / len);
            Location clamped = bodyLoc.clone().add(offset);
            clamped.setYaw(current.getYaw());
            clamped.setPitch(current.getPitch());
            internalTeleport(player, clamped);
            player.setVelocity(new Vector(0.0, 0.0, 0.0));
        }

        if (session.canWarnBoundary(System.currentTimeMillis(), BOUNDARY_WARN_COOLDOWN_MS)) {
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&e⚠ 已達靈魂出竅最遠範圍（" + (int) Math.round(maxDistance) + " 格），無法再往外移動！"
            ));
            if (soundsEnabled) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.7f);
            }
        }
    }

    // =========================================================================
    // 事件監聽：距離限制、假身體受傷結算、只讀容器、阻擋作弊與安全清理
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        SoulProjectionSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        Location to = event.getTo();
        Location bodyLoc = session.bodyLocation();
        if (to.getWorld() == null || bodyLoc.getWorld() == null || !to.getWorld().equals(bodyLoc.getWorld())) {
            returnToBody(player, ReturnReason.TELEPORT);
            return;
        }
        double minAllowedY = to.getWorld().getMinHeight() + 1.0;
        if (to.getY() < minAllowedY) {
            Location safeY = to.clone();
            safeY.setY(minAllowedY);
            // 使用 cancel + internalTeleport（加入 internalTeleports 保護），
            // 避免 Paper 把 event.setTo() 當作外部 PlayerTeleportEvent 誤觸發「偵測到傳送操作」而把玩家切回生存掉進虛空！
            event.setCancelled(true);
            internalTeleport(player, safeY);
            player.setVelocity(new Vector(0.0, 0.0, 0.0));
            return;
        }
        if (to.distanceSquared(bodyLoc) > maxDistanceSquared) {
            event.setCancelled(true);
            clampSoulInsideBoundary(player, session, to, bodyLoc);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFakeBodyDamaged(EntityDamageEvent event) {
        UUID ownerUuid = bodyEntityToOwner.get(event.getEntity().getUniqueId());
        if (ownerUuid == null) {
            return;
        }
        // 阻止 ArmorStand 被破壞或掉落裝備，改由真身承受真實傷害
        event.setCancelled(true);

        Player owner = Bukkit.getPlayer(ownerUuid);
        if (owner == null || !owner.isOnline()) {
            SoulProjectionSession orphan = sessions.remove(ownerUuid);
            if (orphan != null) {
                removeFakeBody(orphan);
            }
            return;
        }

        double damageAmount = Math.max(0.0, event.getDamage());
        Entity damager = null;
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            damager = byEntity.getDamager();
            if (damager instanceof Projectile proj && proj.getShooter() instanceof Entity shooter) {
                damager = shooter;
            }
            // 不允許玩家自己誤傷自己的假身體（旁觀者原本也不能攻擊）
            if (owner.equals(damager)) {
                return;
            }
        }

        returnToBody(owner, ReturnReason.DAMAGE);

        if (damageAmount > 0.0 && owner.isOnline() && !owner.isDead()) {
            Entity finalDamager = damager;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (owner.isOnline() && !owner.isDead()) {
                    if (finalDamager != null) {
                        owner.damage(damageAmount, finalDamager);
                    } else {
                        owner.damage(damageAmount);
                    }
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        if (bodyEntityToOwner.containsKey(event.getRightClicked().getUniqueId())
                || event.getRightClicked().getPersistentDataContainer().has(bodyOwnerKey, PersistentDataType.STRING)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !isProjecting(player)) {
            return;
        }
        InventoryHolder topHolder = event.getView().getTopInventory().getHolder();
        // 放行 SFUtilityBridge 自家選單（由 GUIListener 處理）
        if (topHolder instanceof BaseMenu) {
            return;
        }
        // 所有容器與機器介面嚴格只讀：禁止拿取、放入、交換、快捷鍵與操作機器按鈕
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !isProjecting(player)) {
            return;
        }
        InventoryHolder topHolder = event.getView().getTopInventory().getHolder();
        if (topHolder instanceof BaseMenu) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onStartSpectatingEntity(PlayerStartSpectatingEntityEvent event) {
        Player player = event.getPlayer();
        SoulProjectionSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        event.setCancelled(true);
        if (clickBodyReturnEnabled && isOwnFakeBody(session, event.getNewSpectatorTarget())) {
            returnToBody(player, ReturnReason.MANUAL);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onToggleSneak(PlayerToggleSneakEvent event) {
        if (!doubleSneakReturnEnabled || !event.isSneaking()) {
            return;
        }
        Player player = event.getPlayer();
        SoulProjectionSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        if (session.registerSneakPress(System.currentTimeMillis(), doubleSneakWindowMs, DOUBLE_SNEAK_STARTUP_GRACE_MS)) {
            returnToBody(player, ReturnReason.MANUAL);
        }
    }

    private boolean isOwnFakeBody(SoulProjectionSession session, Entity entity) {
        if (session == null || entity == null) {
            return false;
        }
        ArmorStand body = session.bodyEntity();
        if (body != null && body.getUniqueId().equals(entity.getUniqueId())) {
            return true;
        }
        String ownerStr = entity.getPersistentDataContainer().get(bodyOwnerKey, PersistentDataType.STRING);
        return session.playerUuid().toString().equals(ownerStr);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSoulAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player && isProjecting(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSoulPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && isProjecting(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSoulDrop(PlayerDropItemEvent event) {
        if (isProjecting(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSoulInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        SoulProjectionSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        event.setCancelled(true);
        if (clickBodyReturnEnabled && isOwnFakeBody(session, event.getRightClicked())) {
            returnToBody(player, ReturnReason.MANUAL);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSoulBlockBreak(BlockBreakEvent event) {
        if (isProjecting(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSoulBlockPlace(BlockPlaceEvent event) {
        if (isProjecting(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTeleportCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isProjecting(player)) {
            return;
        }
        String raw = event.getMessage();
        if (raw.length() < 2 || raw.charAt(0) != '/') {
            return;
        }
        String label = raw.substring(1).trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':');
        if (colon >= 0) {
            label = label.substring(colon + 1);
        }
        if (TELEPORT_COMMANDS.contains(label)) {
            forceReturnBeforeTeleport(player);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        if (!isProjecting(player) || internalTeleports.contains(player.getUniqueId())) {
            return;
        }
        // 禁止透過旁觀者快捷傳送或誤觸傳送門繞過靈魂出竅安全邊界
        PlayerTeleportEvent.TeleportCause cause = event.getCause();
        if (cause == PlayerTeleportEvent.TeleportCause.SPECTATE
                || cause == PlayerTeleportEvent.TeleportCause.END_PORTAL
                || cause == PlayerTeleportEvent.TeleportCause.NETHER_PORTAL
                || cause == PlayerTeleportEvent.TeleportCause.END_GATEWAY) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExternalTeleportCommitted(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        if (!isProjecting(player) || internalTeleports.contains(player.getUniqueId())) {
            return;
        }
        PlayerTeleportEvent.TeleportCause cause = event.getCause();
        if (cause == PlayerTeleportEvent.TeleportCause.SPECTATE
                || cause == PlayerTeleportEvent.TeleportCause.END_PORTAL
                || cause == PlayerTeleportEvent.TeleportCause.NETHER_PORTAL
                || cause == PlayerTeleportEvent.TeleportCause.END_GATEWAY) {
            return;
        }
        // 雙重保險：若目的地為世界底部虛空邊界（如 UNKNOWN 校正封包），強制送回真身而非原地解除切回生存
        Location to = event.getTo();
        if (cause == PlayerTeleportEvent.TeleportCause.UNKNOWN
                && to != null && to.getWorld() != null
                && to.getY() <= to.getWorld().getMinHeight() + 2.0) {
            returnToBody(player, ReturnReason.TELEPORT);
            return;
        }
        // 僅在外部傳送確定未被其他插件取消時，才解除靈魂出竅狀態，防止穿牆落地
        SoulProjectionSession session = sessions.remove(player.getUniqueId());
        if (session != null && !session.isEnding()) {
            session.markEnding();
            removeFakeBody(session);
            if (player.getGameMode() == GameMode.SPECTATOR) {
                player.setSpectatorTarget(null);
            }
            restorePlayerState(player, session);
            sendReturnMessage(player, ReturnReason.TELEPORT);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerQuit(PlayerQuitEvent event) {
        if (isProjecting(event.getPlayer())) {
            returnToBody(event.getPlayer(), ReturnReason.QUIT);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (isProjecting(event.getEntity())) {
            returnToBody(event.getEntity(), ReturnReason.DEATH);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldUnload(WorldUnloadEvent event) {
        World unloaded = event.getWorld();
        for (SoulProjectionSession session : new ArrayList<>(sessions.values())) {
            if (unloaded.equals(session.bodyLocation().getWorld())) {
                Player player = Bukkit.getPlayer(session.playerUuid());
                if (player != null) {
                    returnToBody(player, ReturnReason.WORLD_UNLOAD);
                } else {
                    sessions.remove(session.playerUuid());
                    removeFakeBody(session);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        for (Entity entity : event.getChunk().getEntities()) {
            if (entity instanceof ArmorStand stand
                    && stand.getPersistentDataContainer().has(bodyOwnerKey, PersistentDataType.STRING)
                    && !bodyEntityToOwner.containsKey(stand.getUniqueId())) {
                stand.remove();
            }
        }
    }
}
