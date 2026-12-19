package com.kubryan.sfutilitybridge.xp;

import com.destroystokyo.paper.event.player.PlayerPickupExperienceEvent;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.enchant.SpecialEnchantManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 經驗球自動合併與智慧經驗修補管理器：
 * <ul>
 *     <li>經驗球合併：於生成時在指定半徑內合併為單顆經驗球（上限可配置，預設 2000 XP），並於球體上方顯示總 XP 浮字。</li>
 *     <li>智慧經驗修補：拾取經驗球時，依「目前耐久比例從低到高」依序修滿主手／副手／護甲上帶有經驗修補且受損的裝備，
 *     剩餘經驗值全數歸入經驗條不浪費，並同步解除「耐久保險・待修復」狀態。</li>
 * </ul>
 */
public final class XpOrbManager implements Listener {

    private static final EquipmentSlot[] MENDING_SLOTS = {
            EquipmentSlot.HAND,
            EquipmentSlot.OFF_HAND,
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET
    };

    private final SFUtilityBridge plugin;

    private volatile boolean enabled;
    private volatile double mergeRadius;
    private volatile int maxExperience;
    private volatile boolean showLabel;
    private volatile boolean smartMending;

    public XpOrbManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        reload();
    }

    public void reload() {
        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("xp-orb.enabled", true);
        this.mergeRadius = Math.clamp(cfg.getDouble("xp-orb.merge-radius", 3.0), 0.5, 12.0);
        this.maxExperience = Math.clamp(cfg.getInt("xp-orb.max-experience", 2000), 10, 100_000);
        this.showLabel = cfg.getBoolean("xp-orb.show-label", true);
        this.smartMending = cfg.getBoolean("xp-orb.smart-mending", true);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOrbSpawn(EntitySpawnEvent event) {
        if (!enabled || !(event.getEntity() instanceof ExperienceOrb incoming)) {
            return;
        }
        int incomingXp = totalOrbExperience(incoming);
        if (incomingXp <= 0) {
            return;
        }
        // 將 count 正規化為 1，避免智慧修補或二次合併重複倍乘
        if (incoming.getCount() != 1) {
            incoming.setExperience(incomingXp);
            incoming.setCount(1);
        }

        double r = mergeRadius;
        int cap = maxExperience;
        Collection<Entity> nearby = incoming.getWorld().getNearbyEntities(
                incoming.getLocation(), r, r, r, e -> e instanceof ExperienceOrb
        );

        int remaining = incomingXp;
        boolean mergedAny = false;
        for (Entity entity : nearby) {
            if (remaining <= 0) {
                break;
            }
            if (!(entity instanceof ExperienceOrb existing)
                    || existing.equals(incoming)
                    || !existing.isValid()
                    || existing.isDead()) {
                continue;
            }
            int existingXp = totalOrbExperience(existing);
            if (existingXp <= 0 || existingXp >= cap) {
                continue;
            }
            MergeResult merged = computeMergedExperience(existingXp, remaining, cap);
            if (merged.newExistingXp() > existingXp) {
                existing.setExperience(merged.newExistingXp());
                existing.setCount(1);
                applyOrbLabel(existing, merged.newExistingXp());
                remaining = merged.leftoverIncomingXp();
                mergedAny = true;
            }
        }

        if (remaining <= 0) {
            event.setCancelled(true);
            return;
        }
        if (mergedAny) {
            incoming.setExperience(remaining);
            incoming.setCount(1);
            applyOrbLabel(incoming, remaining);
        } else if (showLabel && remaining > 1) {
            applyOrbLabel(incoming, remaining);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickupExperience(PlayerPickupExperienceEvent event) {
        if (!enabled || !smartMending) {
            return;
        }
        ExperienceOrb orb = event.getExperienceOrb();
        int totalXp = totalOrbExperience(orb);
        if (totalXp <= 0) {
            return;
        }

        Player player = event.getPlayer();
        PlayerInventory inv = player.getInventory();
        List<MendingCandidate> candidates = new ArrayList<>(MENDING_SLOTS.length);
        for (EquipmentSlot slot : MENDING_SLOTS) {
            ItemStack item = getSlotItem(inv, slot);
            if (item == null || item.getType().isAir() || item.getMaxStackSize() != 1) {
                continue;
            }
            ItemMeta meta = item.getItemMeta();
            if (!(meta instanceof Damageable damageable) || !meta.hasEnchant(Enchantment.MENDING)) {
                continue;
            }
            int damage = damageable.getDamage();
            int maxDamage = damageable.hasMaxDamage()
                    ? damageable.getMaxDamage()
                    : item.getType().getMaxDurability();
            if (damage <= 0 || maxDamage <= 0) {
                continue;
            }
            candidates.add(new MendingCandidate(slot, damage, maxDamage));
        }

        if (candidates.isEmpty()) {
            return;
        }

        MendingPlan plan = computeSmartMendingPlan(candidates, totalXp);
        if (plan.totalXpSpent() <= 0) {
            return;
        }

        SpecialEnchantManager sem = plugin.getSpecialEnchantManager();
        for (MendingStep step : plan.steps()) {
            ItemStack item = getSlotItem(inv, step.slot());
            if (item == null || !(item.getItemMeta() instanceof Damageable damageable)) {
                continue;
            }
            int newDamage = Math.max(0, damageable.getDamage() - step.repairedDurability());
            damageable.setDamage(newDamage);
            item.setItemMeta(damageable);

            int maxDamage = damageable.hasMaxDamage()
                    ? damageable.getMaxDamage()
                    : item.getType().getMaxDurability();
            if (sem != null && sem.getUtil().isInsuredBroken(item) && newDamage < maxDamage - 1) {
                sem.getUtil().setInsuredBroken(item, false);
            }
            setSlotItem(inv, step.slot(), item);
        }

        // 所有受損修補裝皆已處理完畢：剩餘 XP 交由原版安全灌入經驗條（若仍有受損裝則 remainingXp 必為 0，不會重複修補）
        orb.setExperience(plan.remainingXp());
        orb.setCount(1);
        if (plan.remainingXp() == 0) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.25f, 1.15f);
        }
    }

    private void applyOrbLabel(ExperienceOrb orb, int xp) {
        if (!showLabel) {
            return;
        }
        orb.customName(BaseMenu.colorizeItemText(formatOrbLabel(xp)));
        orb.setCustomNameVisible(true);
    }

    private static int totalOrbExperience(ExperienceOrb orb) {
        long total = (long) Math.max(0, orb.getExperience()) * Math.max(1, orb.getCount());
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    private static ItemStack getSlotItem(PlayerInventory inv, EquipmentSlot slot) {
        return switch (slot) {
            case HAND -> inv.getItemInMainHand();
            case OFF_HAND -> inv.getItemInOffHand();
            case HEAD -> inv.getHelmet();
            case CHEST -> inv.getChestplate();
            case LEGS -> inv.getLeggings();
            case FEET -> inv.getBoots();
            default -> null;
        };
    }

    private static void setSlotItem(PlayerInventory inv, EquipmentSlot slot, ItemStack item) {
        switch (slot) {
            case HAND -> inv.setItemInMainHand(item);
            case OFF_HAND -> inv.setItemInOffHand(item);
            case HEAD -> inv.setHelmet(item);
            case CHEST -> inv.setChestplate(item);
            case LEGS -> inv.setLeggings(item);
            case FEET -> inv.setBoots(item);
            default -> {}
        }
    }

    // ==================== 純邏輯 Helper（便於 JUnit 5 直接測試） ====================

    public static String formatOrbLabel(int xp) {
        return "&a✦ &f" + Math.max(0, xp) + " XP";
    }

    public static MergeResult computeMergedExperience(int existingXp, int incomingXp, int maxExperience) {
        int safeExisting = Math.max(0, existingXp);
        int safeIncoming = Math.max(0, incomingXp);
        int safeCap = Math.max(1, maxExperience);
        if (safeExisting >= safeCap || safeIncoming == 0) {
            return new MergeResult(safeExisting, safeIncoming);
        }
        int room = safeCap - safeExisting;
        int transfer = Math.min(room, safeIncoming);
        return new MergeResult(safeExisting + transfer, safeIncoming - transfer);
    }

    public static MendingPlan computeSmartMendingPlan(List<MendingCandidate> candidates, int availableXp) {
        if (candidates == null || candidates.isEmpty() || availableXp <= 0) {
            return new MendingPlan(List.of(), 0, Math.max(0, availableXp));
        }

        List<MendingCandidate> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator.comparingDouble(MendingCandidate::remainingRatio));

        int remainingXp = availableXp;
        int totalSpent = 0;
        List<MendingStep> steps = new ArrayList<>(sorted.size());

        for (MendingCandidate c : sorted) {
            if (remainingXp <= 0) {
                break;
            }
            if (c.damage() <= 0 || c.maxDamage() <= 0) {
                continue;
            }
            int xpNeeded = (c.damage() + 1) / 2; // 原版 1 XP 修 2 點耐久（向上取整確保修滿至 0）
            if (remainingXp >= xpNeeded) {
                steps.add(new MendingStep(c.slot(), c.damage(), xpNeeded));
                remainingXp -= xpNeeded;
                totalSpent += xpNeeded;
            } else {
                int repaired = Math.min(c.damage(), remainingXp * 2);
                steps.add(new MendingStep(c.slot(), repaired, remainingXp));
                totalSpent += remainingXp;
                remainingXp = 0;
            }
        }

        return new MendingPlan(steps, totalSpent, remainingXp);
    }

    public record MergeResult(int newExistingXp, int leftoverIncomingXp) {}

    public record MendingCandidate(EquipmentSlot slot, int damage, int maxDamage) {
        public double remainingRatio() {
            if (maxDamage <= 0) {
                return 1.0;
            }
            return Math.max(0.0, (double) (maxDamage - damage) / maxDamage);
        }
    }

    public record MendingStep(EquipmentSlot slot, int repairedDurability, int xpSpent) {}

    public record MendingPlan(List<MendingStep> steps, int totalXpSpent, int remainingXp) {}
}
