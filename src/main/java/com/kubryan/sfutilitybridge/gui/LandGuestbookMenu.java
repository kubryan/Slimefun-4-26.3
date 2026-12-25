package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 領地訪客留言板（54 格單擊友善 GUI，套用個人 {@link GuiTheme}）：
 * <ul>
 *     <li>支援訪客閱讀全部留言、單擊簽下新留言、刪除自己留下的訊息。</li>
 *     <li>領地主人／管理員可切換留言板開關與單擊刪除任何不當留言。</li>
 * </ul>
 */
public final class LandGuestbookMenu extends BaseMenu {

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private final UUID claimId;
    private final @Nullable Runnable onBack;
    private final Map<Integer, Runnable> handlers = new HashMap<>();

    public LandGuestbookMenu(SFUtilityBridge plugin, Player viewer, UUID claimId, @Nullable Runnable onBack) {
        super(plugin, viewer, "gui.land-guestbook", "&8&lSFUtilityBridge &7| &b領地訪客留言板", 54);
        this.claimId = claimId;
        this.onBack = onBack;
    }

    @Override
    protected void setupItems() {
        handlers.clear();
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack divider = theme.createTopDividerPane(Material.LIGHT_BLUE_STAINED_GLASS_PANE);
        ItemStack canvas = theme.createCanvasItem();

        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, bezel);
        }
        for (int i = 9; i <= 17; i++) {
            inventory.setItem(i, divider);
        }
        for (int i = 18; i <= 44; i++) {
            inventory.setItem(i, canvas);
        }

        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (cm == null || claim == null) {
            placeButton(31, Material.BARRIER, "&c找不到此領地", List.of("&7領地可能已被刪除"), false, viewer::closeInventory);
            return;
        }

        boolean isManager = cm.flagResolver().canManageClaim(viewer, claim);
        List<Claim.GuestbookEntry> entries = claim.getGuestbookView();
        String ownerName = resolveOwnerName(claim.owner());

        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7領地擁有者：&f" + ownerName);
        infoLore.add("&7留言板狀態：" + (claim.isGuestbookEnabled() ? "&a開放留言中" : "&c目前關閉"));
        infoLore.add("&7留言總數：&e" + entries.size() + " &7/ &f" + Claim.MAX_GUESTBOOK_ENTRIES);
        if (claim.enterMessage() != null && !claim.enterMessage().isBlank()) {
            infoLore.add("&7歡迎語：&f" + claim.enterMessage());
        }
        placeButton(4, Material.WRITABLE_BOOK, "&b&l" + claim.name() + " · 訪客留言板", infoLore, true, null);

        if (entries.isEmpty()) {
            placeButton(31, Material.PAPER, "&7還沒有任何訪客留言",
                    List.of("&7點擊下方羽毛成為第一位簽名的訪客吧！"), false, null);
        } else {
            for (int i = 0; i < entries.size() && i < 27; i++) {
                Claim.GuestbookEntry entry = entries.get(i);
                int slot = 18 + i;
                boolean canDelete = isManager || entry.authorUuid().equals(viewer.getUniqueId());
                String timeText = TIME_FMT.format(Instant.ofEpochMilli(entry.createdAt()));
                List<String> lore = new ArrayList<>();
                lore.add("&f" + entry.message());
                lore.add("");
                lore.add("&8時間：" + timeText);
                if (canDelete) {
                    lore.add("&c▸ 單擊刪除此則留言");
                }
                placeSkullButton(slot, entry.authorUuid(), "&e&l" + entry.authorName(), lore, canDelete ? () -> {
                    Claim latest = cm.getClaimById(claimId);
                    if (latest != null) {
                        ServiceResult res = cm.deleteGuestbookMessage(viewer, latest, entry.id());
                        sendResult(plugin, viewer, res);
                        if (res.status() == ServiceResult.Status.SUCCESS) playClickSound(viewer); else playErrorSound(viewer);
                    }
                    new LandGuestbookMenu(plugin, viewer, claimId, onBack).open();
                } : null);
            }
        }

        if (claim.isGuestbookEnabled() || isManager) {
            placeButton(47, Material.FEATHER, "&a&l✍ 寫下訪客留言",
                    List.of(
                            "&7支援安全色碼（&0~&f），最多 60 字",
                            "&8每位訪客在單一領地最多保留 3 則留言",
                            "",
                            "&e▸ 單擊輸入留言內容"
                    ), true, () -> {
                        viewer.closeInventory();
                        plugin.getChatInputManager().requestInput(
                                viewer,
                                "messages.land-input-guestbook",
                                "&b[領地留言板] &f請輸入要留在「&a" + claim.name() + "&f」的留言（輸入 &ecancel &f取消）：",
                                input -> {
                                    Claim latest = cm.getClaimById(claimId);
                                    if (latest != null) {
                                        ServiceResult res = cm.addGuestbookMessage(viewer, latest, input);
                                        sendResult(plugin, viewer, res);
                                        if (res.status() == ServiceResult.Status.SUCCESS) playSuccessSound(viewer); else playErrorSound(viewer);
                                    }
                                    new LandGuestbookMenu(plugin, viewer, claimId, onBack).open();
                                },
                                () -> new LandGuestbookMenu(plugin, viewer, claimId, onBack).open()
                        );
                    });
        } else {
            placeButton(47, Material.GRAY_DYE, "&7訪客留言板已關閉",
                    List.of("&7領地主人暫停了新留言功能"), false, null);
        }

        placeButton(49, Material.ARROW, "&e◀ 返回", List.of("&7回到上一頁"), false, () -> {
            if (onBack != null) {
                onBack.run();
            } else {
                new LandMenu(plugin, viewer).open();
            }
        });

        if (isManager) {
            boolean open = claim.isGuestbookEnabled();
            placeButton(51, open ? Material.LIME_DYE : Material.RED_DYE,
                    open ? "&a&l留言板狀態：開放中" : "&c&l留言板狀態：已關閉",
                    List.of("&7控制訪客是否可在此領地簽名留言", "", "&e▸ 單擊切換開關"), open, () -> {
                        Claim latest = cm.getClaimById(claimId);
                        if (latest != null) {
                            ServiceResult res = cm.toggleGuestbook(viewer, latest);
                            sendResult(plugin, viewer, res);
                            playToggleSound(viewer, latest.isGuestbookEnabled());
                        }
                        new LandGuestbookMenu(plugin, viewer, claimId, onBack).open();
                    });
        }

        placeButton(53, Material.BARRIER, "&c&l關閉選單", List.of(), false, viewer::closeInventory);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        Runnable r = handlers.get(event.getRawSlot());
        if (r != null) {
            playClickSound(viewer);
            r.run();
        }
    }

    private void placeButton(int slot, Material mat, String name, List<String> loreLines, boolean glint, @Nullable Runnable onClick) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(colorizeItemText(line));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        inventory.setItem(slot, item);
        if (onClick != null) {
            handlers.put(slot, onClick);
        }
    }

    private void placeSkullButton(int slot, UUID ownerUuid, String name, List<String> loreLines, @Nullable Runnable onClick) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof SkullMeta sm) {
            sm.setOwningPlayer(Bukkit.getOfflinePlayer(ownerUuid));
            sm.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(colorizeItemText(line));
                }
                sm.lore(lore);
            }
            sm.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(sm);
        }
        inventory.setItem(slot, item);
        if (onClick != null) {
            handlers.put(slot, onClick);
        }
    }

    private static String resolveOwnerName(UUID ownerUuid) {
        String name = Bukkit.getOfflinePlayer(ownerUuid).getName();
        return (name != null && !name.isBlank()) ? name : "領地主人";
    }
}
