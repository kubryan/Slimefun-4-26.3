package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 選擇在線玩家私密分享路徑點介面（僅顯示除自己以外的在線玩家，不公開廣播）。
 */
public class WaypointShareTargetMenu extends BaseMenu {

    private final String waypointId;
    private final String waypointName;

    public WaypointShareTargetMenu(SFUtilityBridge plugin, Player viewer, String waypointId, String waypointName) {
        super(plugin, viewer, "gui.waypoint-share-menu", "&8&lSFU 終端 &7| &b&l路徑點分享對象", 54);
        this.waypointId = waypointId;
        this.waypointName = waypointName;
    }

    @Override
    protected void setupItems() {
        List<Player> targets = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.getUniqueId().equals(viewer.getUniqueId()) && viewer.canSee(online)) {
                targets.add(online);
            }
        }
        targets.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));

        if (targets.isEmpty()) {
            registerButton(
                    null,
                    "no-players",
                    22,
                    Material.BARRIER,
                    "&7目前沒有其他在線玩家",
                    List.of("&7請等待其他玩家上線後再分享路徑點")
            );
        } else {
            int limit = Math.min(targets.size(), 45);
            for (int i = 0; i < limit; i++) {
                Player target = targets.get(i);
                ItemStack head = new ItemStack(Material.PLAYER_HEAD);
                if (head.getItemMeta() instanceof SkullMeta skull) {
                    skull.setOwningPlayer(target);
                    skull.displayName(colorizeItemText("&b&l" + target.getName()));
                    List<Component> lore = new ArrayList<>();
                    lore.add(colorizeItemText("&7即將私密分享：&f" + waypointName));
                    lore.add(colorizeItemText("&7對方接受後才會加入對方清單並導航"));
                    lore.add(Component.empty());
                    lore.add(colorizeItemText("&e▸ 點擊發送私密分享邀請"));
                    skull.lore(lore);
                    skull.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    head.setItemMeta(skull);
                }
                inventory.setItem(i, head);
                slotActions.put(i, "share:" + target.getUniqueId());
            }
        }

        registerButton(null, "back", 49, Material.ARROW, "&7&l返回路徑點清單", List.of());
        fillBackground();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }
        if ("back".equals(action)) {
            playClickSound(viewer);
            new WaypointMenu(plugin, viewer).open();
            return;
        }
        if (action.startsWith("share:")) {
            try {
                UUID targetUuid = UUID.fromString(action.substring("share:".length()));
                Player target = Bukkit.getPlayer(targetUuid);
                WaypointManager wm = plugin.getWaypointManager();
                if (target != null && target.isOnline() && wm != null) {
                    boolean sent = wm.sendShareInvite(viewer, waypointId, target);
                    if (sent) {
                        playSuccessSound(viewer);
                    } else {
                        playErrorSound(viewer);
                    }
                } else {
                    playErrorSound(viewer);
                    viewer.sendMessage(colorizeItemText("&c該玩家已離線，無法發送分享。"));
                }
            } catch (IllegalArgumentException ignored) {
            }
            new WaypointMenu(plugin, viewer).open();
        }
    }
}
