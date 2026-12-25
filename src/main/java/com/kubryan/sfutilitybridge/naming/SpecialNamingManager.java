package com.kubryan.sfutilitybridge.naming;

import com.destroystokyo.paper.event.entity.EntityJumpEvent;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Wither;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 生物特化命名系統：
 * <ul>
 *     <li>{@code nd}：免疫任何傷害（限領地內，保留 {@code /kill}）</li>
 *     <li>{@code ned}：會受到傷害但不會死亡（限領地內，保留 {@code /kill}）</li>
 *     <li>{@code natk}：不會鎖定目標或主動攻擊（限領地內）</li>
 *     <li>{@code nbr}：移除 Boss 血條（預設限凋零怪）</li>
 *     <li>{@code silent}：生物完全靜音（無領地限制）</li>
 *     <li>{@code nmove}：不會自主移動，但仍受水流與重力影響（限領地內）</li>
 * </ul>
 * 採用獨立詞／符號邊界比對，避免 {@code Panda}、{@code Friend}、{@code SilentHill} 等一般名稱誤觸；
 * 改名移除標籤後會自動還原聲音、移動速度與 Boss 血條。
 */
public final class SpecialNamingManager implements Listener {

    private static final Pattern LEGACY_COLOR_PATTERN = Pattern.compile("[&§][0-9a-fA-Fk-oK-OrRxX]");

    private final SFUtilityBridge plugin;
    private final NamespacedKey nmoveModifierKey;
    private final NamespacedKey silentAppliedKey;
    private final NamespacedKey nbrAppliedKey;
    /** 僅追蹤實際套用過或含有特殊命名標籤的生物 UUID，避免每 5 秒掃描全服所有生物造成 TPS 損耗 */
    private final Set<java.util.UUID> trackedSpecialEntities = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private boolean enabled;
    private boolean nbrWitherOnly;
    private boolean requireClaimForClaimTags;

    private BukkitTask stateSyncTask;

    public SpecialNamingManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.nmoveModifierKey = new NamespacedKey(plugin, "special_naming_nmove");
        this.silentAppliedKey = new NamespacedKey(plugin, "special_naming_silent");
        this.nbrAppliedKey = new NamespacedKey(plugin, "special_naming_nbr");
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("special-naming.enabled", true);
        this.nbrWitherOnly = plugin.getConfig().getBoolean("special-naming.nbr-wither-only", true);
        this.requireClaimForClaimTags = plugin.getConfig().getBoolean("special-naming.require-claim", true);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public void start() {
        stopTask();
        // 每 5 秒巡檢一次已載入的命名生物，確保被推入／推出領地的 nmove 與 nbr 狀態即時同步
        this.stateSyncTask = Bukkit.getScheduler().runTaskTimer(plugin, this::syncLoadedNamedEntities, 100L, 100L);
    }

    public void shutdown() {
        stopTask();
    }

    private void stopTask() {
        if (stateSyncTask != null) {
            stateSyncTask.cancel();
            stateSyncTask = null;
        }
    }

    // ==================== 命名互動事件 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerNameEntity(PlayerInteractEntityEvent event) {
        if (!enabled) {
            return;
        }
        if (!(event.getRightClicked() instanceof LivingEntity living) || isExcludedEntity(living)) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack handItem = event.getHand() == EquipmentSlot.OFF_HAND
                ? player.getInventory().getItemInOffHand()
                : player.getInventory().getItemInMainHand();
        if (handItem.getType() != Material.NAME_TAG) {
            return;
        }
        ItemMeta meta = handItem.getItemMeta();
        if (meta == null || !meta.hasDisplayName() || meta.displayName() == null) {
            return;
        }

        // 若生物位於他人領地，檢查玩家是否有該領地的使用／互動權限
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(living.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.USE)) {
                event.setCancelled(true);
                BaseMenu.sendConfigMessage(plugin, player, "messages.special-naming-no-land-permission",
                        "&c你在此領地沒有操作權限，無法為領地內的生物進行特化命名。");
                return;
            }
        }

        // 等 1 tick 讓原版命名牌實際寫入 customName 後，再同步所有特化效果並回報玩家
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!living.isValid() || living.isDead()) {
                return;
            }
            syncEntityState(living, player, true);
        });
    }

    // ==================== 戰鬥與行為攔截 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!enabled) {
            return;
        }
        if (!(event.getEntity() instanceof LivingEntity living) || isExcludedEntity(living)) {
            return;
        }
        // 永遠保留 /kill 避免管理員無法清除卡住的生物
        if (event.getCause() == EntityDamageEvent.DamageCause.KILL) {
            return;
        }

        Set<SpecialNamingTag> tags = getEntityTags(living);
        if (tags.isEmpty()) {
            return;
        }

        // nd：完全免疫傷害（限領地內）
        if (tags.contains(SpecialNamingTag.ND) && isTagEffective(living, SpecialNamingTag.ND)) {
            event.setCancelled(true);
            return;
        }

        // ned：會受到傷害與擊退，但不會死亡（最低維持 1.0 血量，限領地內）
        if (tags.contains(SpecialNamingTag.NED) && isTagEffective(living, SpecialNamingTag.NED)) {
            double health = living.getHealth();
            double finalDamage = event.getFinalDamage();
            if (health - finalDamage < 1.0) {
                event.setDamage(0.0);
                if (health > 1.0) {
                    living.setHealth(1.0);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityTarget(EntityTargetEvent event) {
        if (!enabled) {
            return;
        }
        if (!(event.getEntity() instanceof LivingEntity living) || isExcludedEntity(living)) {
            return;
        }
        if (hasEffectiveTag(living, SpecialNamingTag.NATK)) {
            event.setCancelled(true);
            if (living instanceof Mob mob) {
                mob.setTarget(null);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityAttack(EntityDamageByEntityEvent event) {
        if (!enabled) {
            return;
        }
        LivingEntity attacker = resolveLivingAttacker(event.getDamager());
        if (attacker == null || isExcludedEntity(attacker)) {
            return;
        }
        if (hasEffectiveTag(attacker, SpecialNamingTag.NATK)) {
            event.setCancelled(true);
            if (attacker instanceof Mob mob) {
                mob.setTarget(null);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityJump(EntityJumpEvent event) {
        if (!enabled) {
            return;
        }
        LivingEntity living = event.getEntity();
        if (isExcludedEntity(living)) {
            return;
        }
        if (hasEffectiveTag(living, SpecialNamingTag.NMOVE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityTeleport(EntityTeleportEvent event) {
        if (!enabled) {
            return;
        }
        if (!(event.getEntity() instanceof LivingEntity living) || isExcludedEntity(living)) {
            return;
        }
        if (hasEffectiveTag(living, SpecialNamingTag.NMOVE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        if (!enabled) {
            return;
        }
        for (Entity entity : event.getEntities()) {
            if (entity instanceof LivingEntity living && !isExcludedEntity(living)) {
                if (living.customName() != null || hasAnyAppliedMarker(living)) {
                    syncEntityState(living, null, false);
                }
            }
        }
    }

    // ==================== 狀態同步與屬性套用 ====================

    private void syncLoadedNamedEntities() {
        if (!enabled || trackedSpecialEntities.isEmpty()) {
            return;
        }
        java.util.Iterator<java.util.UUID> it = trackedSpecialEntities.iterator();
        while (it.hasNext()) {
            java.util.UUID id = it.next();
            Entity entity = Bukkit.getEntity(id);
            if (!(entity instanceof LivingEntity living) || !living.isValid() || living.isDead() || isExcludedEntity(living)) {
                it.remove();
                continue;
            }
            if (living.customName() != null || hasAnyAppliedMarker(living)) {
                syncEntityState(living, null, false);
            } else {
                it.remove();
            }
        }
    }

    /**
     * 根據生物目前的自訂名稱同步所有持久狀態（silent、nbr、nmove、natk 目標清除），
     * 若移除標籤則自動還原。
     */
    public void syncEntityState(LivingEntity living, Player feedbackPlayer, boolean notify) {
        Set<SpecialNamingTag> tags = getEntityTags(living);
        if (!tags.isEmpty() || hasAnyAppliedMarker(living)) {
            trackedSpecialEntities.add(living.getUniqueId());
        } else {
            trackedSpecialEntities.remove(living.getUniqueId());
        }
        PersistentDataContainer pdc = living.getPersistentDataContainer();

        List<String> activeList = new ArrayList<>();
        List<String> inactiveClaimList = new ArrayList<>();

        // 1. silent
        boolean wantSilent = tags.contains(SpecialNamingTag.SILENT);
        if (wantSilent) {
            living.setSilent(true);
            pdc.set(silentAppliedKey, PersistentDataType.BYTE, (byte) 1);
            activeList.add(SpecialNamingTag.SILENT.getKeyword());
        } else if (pdc.has(silentAppliedKey, PersistentDataType.BYTE)) {
            living.setSilent(false);
            pdc.remove(silentAppliedKey);
        }

        // 2. nbr（移除 Boss 血條，預設限凋零怪）
        boolean canApplyNbr = nbrWitherOnly ? (living instanceof Wither) : (living instanceof Boss);
        boolean wantNbr = tags.contains(SpecialNamingTag.NBR) && canApplyNbr;
        if (living instanceof Boss boss) {
            BossBar bar = boss.getBossBar();
            if (bar != null) {
                if (wantNbr) {
                    bar.setVisible(false);
                    pdc.set(nbrAppliedKey, PersistentDataType.BYTE, (byte) 1);
                    activeList.add(SpecialNamingTag.NBR.getKeyword());
                } else if (pdc.has(nbrAppliedKey, PersistentDataType.BYTE)) {
                    bar.setVisible(true);
                    pdc.remove(nbrAppliedKey);
                }
            }
        } else if (pdc.has(nbrAppliedKey, PersistentDataType.BYTE)) {
            pdc.remove(nbrAppliedKey);
        }

        // 3. nmove（限領地內，以速度屬性歸零保留水流與重力）
        boolean hasNmoveTag = tags.contains(SpecialNamingTag.NMOVE);
        boolean nmoveEffective = hasNmoveTag && isTagEffective(living, SpecialNamingTag.NMOVE);
        applyNoMoveAttribute(living, nmoveEffective);
        if (nmoveEffective) {
            if (living instanceof Mob mob) {
                mob.getPathfinder().stopPathfinding();
            }
            activeList.add(SpecialNamingTag.NMOVE.getKeyword());
        } else if (hasNmoveTag) {
            inactiveClaimList.add(SpecialNamingTag.NMOVE.getKeyword());
        }

        // 4. natk（清除當前目標）
        if (tags.contains(SpecialNamingTag.NATK)) {
            if (isTagEffective(living, SpecialNamingTag.NATK)) {
                if (living instanceof Mob mob) {
                    mob.setTarget(null);
                }
                activeList.add(SpecialNamingTag.NATK.getKeyword());
            } else {
                inactiveClaimList.add(SpecialNamingTag.NATK.getKeyword());
            }
        }

        // 5. nd / ned（由事件即時判定，此處僅彙整回報狀態）
        if (tags.contains(SpecialNamingTag.ND)) {
            if (isTagEffective(living, SpecialNamingTag.ND)) {
                activeList.add(SpecialNamingTag.ND.getKeyword());
            } else {
                inactiveClaimList.add(SpecialNamingTag.ND.getKeyword());
            }
        }
        if (tags.contains(SpecialNamingTag.NED)) {
            if (isTagEffective(living, SpecialNamingTag.NED)) {
                activeList.add(SpecialNamingTag.NED.getKeyword());
            } else {
                inactiveClaimList.add(SpecialNamingTag.NED.getKeyword());
            }
        }

        if (notify && feedbackPlayer != null && feedbackPlayer.isOnline()) {
            if (!activeList.isEmpty()) {
                String joined = String.join(", ", activeList);
                BaseMenu.sendConfigMessage(plugin, feedbackPlayer, "messages.special-naming-applied",
                        "&a已套用生物特化命名效果：&e%tags%",
                        s -> s.replace("%tags%", joined));
            }
            if (!inactiveClaimList.isEmpty()) {
                String joined = String.join(", ", inactiveClaimList);
                BaseMenu.sendConfigMessage(plugin, feedbackPlayer, "messages.special-naming-claim-required",
                        "&e提示：標籤 &f%tags% &e僅在領地內生效，請將此生物移入領地後自動啟用。",
                        s -> s.replace("%tags%", joined));
            }
            if (tags.contains(SpecialNamingTag.NBR) && !canApplyNbr) {
                BaseMenu.sendConfigMessage(plugin, feedbackPlayer, "messages.special-naming-nbr-wither-only",
                        "&e提示：標籤 &fnbr &e僅適用於凋零怪。");
            }
        }
    }

    private void applyNoMoveAttribute(LivingEntity living, boolean freeze) {
        updateZeroSpeedModifier(living.getAttribute(Attribute.MOVEMENT_SPEED), freeze);
        updateZeroSpeedModifier(living.getAttribute(Attribute.FLYING_SPEED), freeze);
    }

    private void updateZeroSpeedModifier(AttributeInstance attr, boolean apply) {
        if (attr == null) {
            return;
        }
        AttributeModifier existing = attr.getModifier(nmoveModifierKey);
        if (apply) {
            if (existing == null) {
                attr.addModifier(new AttributeModifier(
                        nmoveModifierKey,
                        -1.0,
                        AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                        EquipmentSlotGroup.ANY
                ));
            }
        } else if (existing != null) {
            attr.removeModifier(nmoveModifierKey);
        }
    }

    // ==================== 輔助判斷 ====================

    public Set<SpecialNamingTag> getEntityTags(LivingEntity living) {
        if (living == null) {
            return EnumSet.noneOf(SpecialNamingTag.class);
        }
        Component customName = living.customName();
        if (customName == null) {
            return EnumSet.noneOf(SpecialNamingTag.class);
        }
        String plain = PlainTextComponentSerializer.plainText().serialize(customName);
        plain = LEGACY_COLOR_PATTERN.matcher(plain).replaceAll("");
        return SpecialNamingTag.parseTags(plain);
    }

    public boolean hasEffectiveTag(LivingEntity living, SpecialNamingTag tag) {
        Set<SpecialNamingTag> tags = getEntityTags(living);
        return tags.contains(tag) && isTagEffective(living, tag);
    }

    private boolean isTagEffective(LivingEntity living, SpecialNamingTag tag) {
        if (!tag.isClaimRequired() || !requireClaimForClaimTags) {
            return true;
        }
        return isInsideAnyClaim(living.getLocation());
    }

    private boolean isInsideAnyClaim(Location location) {
        if (location == null) {
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return false;
        }
        return cm.getClaimAt(location) != null;
    }

    private boolean hasAnyAppliedMarker(LivingEntity living) {
        PersistentDataContainer pdc = living.getPersistentDataContainer();
        if (pdc.has(silentAppliedKey, PersistentDataType.BYTE) || pdc.has(nbrAppliedKey, PersistentDataType.BYTE)) {
            return true;
        }
        AttributeInstance move = living.getAttribute(Attribute.MOVEMENT_SPEED);
        return move != null && move.getModifier(nmoveModifierKey) != null;
    }

    private static boolean isExcludedEntity(LivingEntity living) {
        return living instanceof Player
                || living instanceof ArmorStand
                || living.hasMetadata("NPC");
    }

    private static LivingEntity resolveLivingAttacker(Entity damager) {
        if (damager instanceof LivingEntity living) {
            return living;
        }
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof LivingEntity shooter) {
            return shooter;
        }
        return null;
    }
}
