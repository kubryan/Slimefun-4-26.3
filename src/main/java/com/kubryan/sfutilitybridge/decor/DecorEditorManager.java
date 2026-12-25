package com.kubryan.sfutilitybridge.decor;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Painting;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.EulerAngle;

/**
 * 盔甲座與隱形展示框編輯器（蹲下 + 空手右鍵開啟，整合領地保護與基岩版原生表單）。
 */
public final class DecorEditorManager implements Listener {

    private final SFUtilityBridge plugin;
    private boolean enabled;
    private boolean paintingSwitchEnabled;

    public DecorEditorManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("decor-editor.enabled", true);
        this.paintingSwitchEnabled = plugin.getConfig().getBoolean("painting-switch.enabled", true);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public boolean isPaintingSwitchEnabled() {
        return paintingSwitchEnabled;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractArmorStand(PlayerInteractAtEntityEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!(event.getRightClicked() instanceof ArmorStand stand)) {
            return;
        }
        // 排除座位／全息標記型與 NPC 盔甲座
        if (stand.isMarker() || stand.hasMetadata("NPC") || stand.isInvulnerable()) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isSneaking() || !player.getInventory().getItemInMainHand().getType().isAir()) {
            return;
        }
        if (!canEditEntity(player, stand)) {
            event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        player.playSound(stand.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(player)) {
            bedrock.openArmorStandEditorForm(player, stand);
        } else {
            new DecorEditorMenu(plugin, player, stand).open();
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractItemFrame(PlayerInteractEntityEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!(event.getRightClicked() instanceof ItemFrame frame)) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isSneaking() || !player.getInventory().getItemInMainHand().getType().isAir()) {
            return;
        }
        if (!canEditEntity(player, frame)) {
            event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        player.playSound(frame.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(player)) {
            bedrock.openItemFrameEditorForm(player, frame);
        } else {
            new DecorEditorMenu(plugin, player, frame).open();
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractPainting(PlayerInteractEntityEvent event) {
        if (!paintingSwitchEnabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!(event.getRightClicked() instanceof Painting painting)) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isSneaking() || !player.getInventory().getItemInMainHand().getType().isAir()) {
            return;
        }
        if (!canEditEntity(player, painting)) {
            event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        player.playSound(painting.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(player) && bedrock.openPaintingSwitchForm(player, painting)) {
            return;
        }
        new PaintingSwitchMenu(plugin, player, painting).open();
    }

    public boolean canEditEntity(Player player, Entity entity) {
        GameMode mode = player.getGameMode();
        if (mode == GameMode.ADVENTURE || mode == GameMode.SPECTATOR) {
            return false;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(entity.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.decor-no-land-permission",
                        "&c你在此領地沒有建築權限，無法編輯裝飾或畫作。");
                return false;
            }
        }
        return true;
    }

    public static boolean isArmorStandLocked(ArmorStand stand) {
        return stand.hasEquipmentLock(EquipmentSlot.CHEST, ArmorStand.LockType.REMOVING_OR_CHANGING);
    }

    public static void setArmorStandLocked(ArmorStand stand, boolean locked) {
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HAND, EquipmentSlot.OFF_HAND};
        for (EquipmentSlot s : slots) {
            if (locked) {
                stand.addEquipmentLock(s, ArmorStand.LockType.REMOVING_OR_CHANGING);
                stand.addEquipmentLock(s, ArmorStand.LockType.ADDING_OR_CHANGING);
            } else {
                stand.removeEquipmentLock(s, ArmorStand.LockType.REMOVING_OR_CHANGING);
                stand.removeEquipmentLock(s, ArmorStand.LockType.ADDING_OR_CHANGING);
            }
        }
    }

    public static void applyPresetPose(ArmorStand stand, String preset) {
        switch (preset) {
            case "default" -> {
                stand.setHeadPose(EulerAngle.ZERO);
                stand.setBodyPose(EulerAngle.ZERO);
                stand.setLeftArmPose(new EulerAngle(Math.toRadians(-10), 0, Math.toRadians(-10)));
                stand.setRightArmPose(new EulerAngle(Math.toRadians(-15), 0, Math.toRadians(10)));
                stand.setLeftLegPose(new EulerAngle(Math.toRadians(-1), 0, Math.toRadians(-1)));
                stand.setRightLegPose(new EulerAngle(Math.toRadians(1), 0, Math.toRadians(1)));
            }
            case "salute" -> {
                stand.setArms(true);
                stand.setHeadPose(new EulerAngle(Math.toRadians(-5), 0, 0));
                stand.setBodyPose(EulerAngle.ZERO);
                stand.setLeftArmPose(new EulerAngle(Math.toRadians(10), 0, Math.toRadians(-5)));
                stand.setRightArmPose(new EulerAngle(Math.toRadians(-125), Math.toRadians(-25), Math.toRadians(10)));
                stand.setLeftLegPose(EulerAngle.ZERO);
                stand.setRightLegPose(EulerAngle.ZERO);
            }
            case "combat" -> {
                stand.setArms(true);
                stand.setHeadPose(new EulerAngle(Math.toRadians(5), Math.toRadians(-10), 0));
                stand.setBodyPose(new EulerAngle(Math.toRadians(8), 0, 0));
                stand.setLeftArmPose(new EulerAngle(Math.toRadians(-60), Math.toRadians(35), 0));
                stand.setRightArmPose(new EulerAngle(Math.toRadians(-95), Math.toRadians(-15), Math.toRadians(15)));
                stand.setLeftLegPose(new EulerAngle(Math.toRadians(-25), 0, Math.toRadians(-5)));
                stand.setRightLegPose(new EulerAngle(Math.toRadians(25), 0, Math.toRadians(5)));
            }
            case "sit" -> {
                stand.setArms(true);
                stand.setHeadPose(new EulerAngle(Math.toRadians(10), 0, 0));
                stand.setBodyPose(EulerAngle.ZERO);
                stand.setLeftArmPose(new EulerAngle(Math.toRadians(-35), 0, Math.toRadians(-5)));
                stand.setRightArmPose(new EulerAngle(Math.toRadians(-35), 0, Math.toRadians(5)));
                stand.setLeftLegPose(new EulerAngle(Math.toRadians(-85), Math.toRadians(-10), 0));
                stand.setRightLegPose(new EulerAngle(Math.toRadians(-85), Math.toRadians(10), 0));
            }
            case "run" -> {
                stand.setArms(true);
                stand.setHeadPose(new EulerAngle(Math.toRadians(8), 0, 0));
                stand.setBodyPose(new EulerAngle(Math.toRadians(15), 0, 0));
                stand.setLeftArmPose(new EulerAngle(Math.toRadians(-55), 0, Math.toRadians(-10)));
                stand.setRightArmPose(new EulerAngle(Math.toRadians(50), 0, Math.toRadians(10)));
                stand.setLeftLegPose(new EulerAngle(Math.toRadians(45), 0, 0));
                stand.setRightLegPose(new EulerAngle(Math.toRadians(-45), 0, 0));
            }
            default -> {
            }
        }
    }
}
