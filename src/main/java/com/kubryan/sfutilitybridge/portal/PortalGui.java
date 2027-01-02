package com.kubryan.sfutilitybridge.portal;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.portal.PortalModels.BindTransition;
import com.kubryan.sfutilitybridge.portal.PortalModels.OpResult;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrequency;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalNode;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 科技傳送門核心 Java 版箱子管理介面（54 格）：
 * <ul>
 *     <li>頂部狀態欄：顯示目前綁定頻率、{@code 0/2 / 1/2 / 2/2} 狀態、色塊預覽與權限層級。</li>
 *     <li>中段清單：列出所有可見頻率；左鍵切換綁定，開啟「刪除模式」後左鍵（或電腦版 Shift+右鍵）附二次確認刪除。</li>
 *     <li>底部操作列：新增頻率、16 色選色子選單、切換權限層級、管理信任好友子選單、解除綁定。</li>
 * </ul>
 */
public final class PortalGui extends BaseMenu {

    private static final int PAGE_SIZE = 27;

    private final PortalModule module;
    private final String nodeId;
    private final int page;
    private final boolean deleteMode;
    private final String pendingDeleteFreqId;

    public PortalGui(SFUtilityBridge plugin, Player viewer, PortalModule module, String nodeId) {
        this(plugin, viewer, module, nodeId, 0, false, null);
    }

    private PortalGui(
            SFUtilityBridge plugin,
            Player viewer,
            PortalModule module,
            String nodeId,
            int page,
            boolean deleteMode,
            String pendingDeleteFreqId
    ) {
        super(plugin, viewer, "gui.portal-menu", "&8&lSFU 終端 &7| &3&l科技傳送門", 54);
        this.module = module;
        this.nodeId = nodeId;
        this.page = Math.max(0, page);
        this.deleteMode = deleteMode;
        this.pendingDeleteFreqId = pendingDeleteFreqId;
    }

    @Override
    protected void setupItems() {
        PortalRepository repo = module.getRepository();
        Optional<PortalNode> nodeOpt = repo.getNodeById(nodeId);
        if (nodeOpt.isEmpty()) {
            placeIcon(22, "close", Material.BARRIER, "&c此傳送門節點已不存在或已被拆除", List.of("&7點擊關閉"), false);
            fillBackground();
            return;
        }
        PortalNode node = nodeOpt.get();
        boolean isAdmin = viewer.hasPermission(PortalModule.ADMIN_PERMISSION);
        Optional<PortalFrequency> boundFreqOpt = node.isBound() ? repo.getFrequency(node.frequencyId()) : Optional.empty();
        int linkedCount = boundFreqOpt.map(f -> repo.getNodesByFrequency(f.id()).size()).orElse(0);

        // 1. 頂部狀態欄
        if (boundFreqOpt.isPresent()) {
            PortalFrequency f = boundFreqOpt.get();
            String statusColor = linkedCount >= 2 ? "&a" : "&e";
            placeIcon(
                    4,
                    "status",
                    f.color().getStainedGlass(),
                    "&b&l目前頻率：&f" + f.name(),
                    List.of(
                            "&7尺寸：&f" + node.innerWidth() + "×" + node.innerHeight() + " &7（軸向：" + node.axis().name() + "）",
                            "&7連線狀態：" + statusColor + linkedCount + "/2 " + (linkedCount >= 2 ? "（連線就緒）" : "（等待另一端配對）"),
                            "&7權限層級：&e" + f.visibility().getLabel(),
                            "&7門膜顏色：&f" + f.color().getLabel(),
                            "&7建立者：&f" + resolvePlayerName(f.ownerUuid())
                    ),
                    linkedCount >= 2
            );
        } else {
            placeIcon(
                    4,
                    "status",
                    Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                    "&7&l目前頻率：&e尚未綁定",
                    List.of(
                            "&7尺寸：&f" + node.innerWidth() + "×" + node.innerHeight() + " &7（軸向：" + node.axis().name() + "）",
                            "&7請點擊下方頻率清單進行配對，或點「新增頻率」建立"
                    ),
                    false
            );
        }

        // 2. 分隔線
        ItemStack sep = createPane(deleteMode ? Material.RED_STAINED_GLASS_PANE : Material.BLACK_STAINED_GLASS_PANE,
                deleteMode ? "&c▲ 刪除模式已開啟" : " ");
        for (int s = 9; s <= 17; s++) {
            getInventory().setItem(s, sep);
        }

        // 3. 可見頻率清單（槽位 18..44）
        List<PortalFrequency> visible = repo.listVisibleFrequencies(viewer.getUniqueId(), isAdmin);
        int start = page * PAGE_SIZE;
        int end = Math.min(visible.size(), start + PAGE_SIZE);
        for (int i = start; i < end; i++) {
            PortalFrequency f = visible.get(i);
            int slot = 18 + (i - start);
            int count = repo.getNodesByFrequency(f.id()).size();
            boolean isBoundHere = f.id().equals(node.frequencyId());
            boolean canManage = f.canManage(viewer.getUniqueId(), isAdmin);
            boolean awaitingConfirm = f.id().equals(pendingDeleteFreqId);

            List<String> lore = new ArrayList<>();
            lore.add("&7權限：&e" + f.visibility().getLabel() + " &8｜ &7顏色：&f" + f.color().getLabel());
            lore.add("&7建立者：&f" + resolvePlayerName(f.ownerUuid()));
            lore.add("&7連線數：" + (count >= 2 ? "&c" : "&a") + count + "/2");
            if (f.visibility() == PortalVisibility.TRUSTED) {
                lore.add("&7信任好友：&f" + f.trustedUuids().size() + " 人");
            }
            lore.add("");
            if (awaitingConfirm) {
                lore.add("&c&l▸ 再點一次確認永久刪除此頻率！");
                lore.add("&7（會同步解除所有已綁定傳送門）");
            } else if (deleteMode) {
                lore.add(canManage ? "&c▸ 左鍵點擊刪除（需再次點擊確認）" : "&8✘ 只有建立者可刪除此頻率");
            } else if (isBoundHere) {
                lore.add("&a✔ 此傳送門目前已綁定此頻率");
            } else if (count >= 2) {
                lore.add("&c✘ 已達連線上限（2/2）");
            } else {
                lore.add("&e▸ 左鍵綁定至此頻率");
            }
            if (canManage && !deleteMode && !awaitingConfirm) {
                lore.add("&8Shift+右鍵可快速刪除頻率");
            }

            Material icon = awaitingConfirm ? Material.TNT : f.color().getStainedGlass();
            String title = (isBoundHere ? "&a✔ " : "&f") + f.name() + (awaitingConfirm ? " &c[確認刪除?]" : "");
            placeIcon(slot, "freq:" + f.id(), icon, title, lore, isBoundHere || awaitingConfirm);
        }

        // 4. 底部操作列（45..53）
        placeIcon(45, "close", Material.BARRIER, "&c關閉選單", List.of("&7點擊返回遊戲"), false);

        placeIcon(
                46,
                "toggle-delete",
                deleteMode ? Material.REDSTONE_BLOCK : Material.SHEARS,
                deleteMode ? "&c&l刪除模式：&a開啟中" : "&7刪除模式：&c關閉",
                List.of(
                        "&7開啟後左鍵點擊自己建立的頻率即可刪除",
                        "&7（附二次點擊確認防止誤刪）"
                ),
                deleteMode
        );

        if (page > 0) {
            placeIcon(47, "page:" + (page - 1), Material.ARROW, "&e上一頁", List.of(), false);
        }

        placeIcon(
                48,
                "create",
                Material.EMERALD,
                "&a&l新增頻率",
                List.of(
                        "&7於聊天欄輸入新頻率名稱（1～32 字元）",
                        "&7預設權限為私人，建立後可自由切換與換色"
                ),
                false
        );

        boolean canManageBound = boundFreqOpt.map(f -> f.canManage(viewer.getUniqueId(), isAdmin)).orElse(false);
        placeIcon(
                49,
                "color-menu",
                boundFreqOpt.map(f -> f.color().getDyeMaterial()).orElse(Material.CYAN_DYE),
                "&b&l更換 16 色門膜",
                List.of(canManageBound
                        ? "&e▸ 點擊開啟 16 色選色盤（雙端即時同步）"
                        : "&7須先綁定由你建立的頻率才能更換顏色"),
                false
        );

        placeIcon(
                50,
                "cycle-visibility",
                Material.OAK_SIGN,
                "&e&l切換權限層級",
                List.of(canManageBound
                        ? "&7目前：&f" + boundFreqOpt.get().visibility().getLabel() + "\n&e▸ 點擊切換：私人 → 信任好友 → 公開"
                        : "&7須先綁定由你建立的頻率才能變更權限"),
                false
        );

        placeIcon(
                51,
                "trusted-menu",
                Material.PLAYER_HEAD,
                "&d&l管理信任好友",
                List.of(canManageBound
                        ? "&7目前名單：&f" + boundFreqOpt.get().trustedUuids().size() + " 人"
                        : "&7須先綁定由你建立的頻率才能管理好友"),
                false
        );

        if (end < visible.size()) {
            placeIcon(52, "page:" + (page + 1), Material.ARROW, "&e下一頁", List.of(), false);
        }

        placeIcon(
                53,
                "unbind",
                Material.IRON_DOOR,
                "&c&l解除目前綁定",
                List.of(node.isBound()
                        ? "&7將此傳送門設回未綁定狀態（對端降回 1/2）"
                        : "&8目前尚未綁定任何頻率"),
                false
        );

        fillBackground();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        // 嚴格防止 Q / 數字鍵 / F 副手交換等誤操作
        ClickType click = event.getClick();
        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP
                || click == ClickType.NUMBER_KEY || click == ClickType.SWAP_OFFHAND
                || click == ClickType.DOUBLE_CLICK) {
            event.setCancelled(true);
            return;
        }
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }
        Player player = (Player) event.getWhoClicked();
        PortalRepository repo = module.getRepository();
        boolean isAdmin = player.hasPermission(PortalModule.ADMIN_PERMISSION);

        if (action.equals("close")) {
            playClickSound(player);
            player.closeInventory();
            return;
        }
        if (action.equals("status")) {
            return;
        }
        if (action.equals("toggle-delete")) {
            playToggleSound(player, !deleteMode);
            new PortalGui(plugin, player, module, nodeId, page, !deleteMode, null).open();
            return;
        }
        if (action.startsWith("page:")) {
            int nextPage = Integer.parseInt(action.substring(5));
            playClickSound(player);
            new PortalGui(plugin, player, module, nodeId, nextPage, deleteMode, null).open();
            return;
        }
        if (action.equals("create")) {
            playClickSound(player);
            plugin.getChatInputManager().requestInput(
                    player,
                    "messages.portal-input-freq-name",
                    "&b[傳送門] &f請輸入新頻率名稱（1～32 字元，輸入 cancel 取消）：",
                    input -> {
                        OpResult<PortalFrequency> res = repo.createFrequency(
                                player.getUniqueId(),
                                input,
                                PortalVisibility.PRIVATE,
                                module.getConfig().getDefaultColor(),
                                module.getConfig().getMaxFrequenciesPerPlayer()
                        );
                        player.sendMessage(colorizeItemText((res.success() ? "&a" : "&c") + "[傳送門] " + res.message()));
                        if (res.success() && res.value() != null) {
                            OpResult<BindTransition> bindRes = repo.bindNodeToFrequency(nodeId, res.value().id(), player.getUniqueId(), isAdmin);
                            if (bindRes.success() && bindRes.value() != null) {
                                module.notifyBindTransition(bindRes.value());
                                player.sendMessage(colorizeItemText("&a[傳送門] " + bindRes.message()));
                            }
                            playSuccessSound(player);
                        } else {
                            playErrorSound(player);
                        }
                        new PortalGui(plugin, player, module, nodeId).open();
                    },
                    () -> new PortalGui(plugin, player, module, nodeId).open()
            );
            return;
        }
        if (action.equals("unbind")) {
            OpResult<BindTransition> res = repo.unbindNode(nodeId);
            if (res.success() && res.value() != null) {
                module.notifyBindTransition(res.value());
                playSuccessSound(player);
            } else {
                playErrorSound(player);
            }
            player.sendMessage(colorizeItemText((res.success() ? "&e" : "&c") + "[傳送門] " + res.message()));
            new PortalGui(plugin, player, module, nodeId, page, false, null).open();
            return;
        }
        if (action.equals("color-menu") || action.equals("cycle-visibility") || action.equals("trusted-menu")) {
            Optional<PortalNode> nodeOpt = repo.getNodeById(nodeId);
            Optional<PortalFrequency> freqOpt = nodeOpt.filter(PortalNode::isBound)
                    .flatMap(n -> repo.getFrequency(n.frequencyId()));
            if (freqOpt.isEmpty() || !freqOpt.get().canManage(player.getUniqueId(), isAdmin)) {
                playErrorSound(player);
                player.sendMessage(colorizeItemText("&c[傳送門] 須先綁定由你建立的頻率才能進行此操作。"));
                return;
            }
            PortalFrequency freq = freqOpt.get();
            if (action.equals("color-menu")) {
                playClickSound(player);
                new ColorPickerGui(plugin, player, module, nodeId, freq.id()).open();
            } else if (action.equals("cycle-visibility")) {
                PortalVisibility next = switch (freq.visibility()) {
                    case PRIVATE -> PortalVisibility.TRUSTED;
                    case TRUSTED -> PortalVisibility.PUBLIC;
                    case PUBLIC -> PortalVisibility.PRIVATE;
                };
                OpResult<PortalFrequency> res = repo.updateVisibility(freq.id(), player.getUniqueId(), isAdmin, next);
                player.sendMessage(colorizeItemText((res.success() ? "&a" : "&c") + "[傳送門] " + res.message()));
                if (res.success()) playSuccessSound(player); else playErrorSound(player);
                new PortalGui(plugin, player, module, nodeId, page, false, null).open();
            } else {
                playClickSound(player);
                new TrustedPlayersGui(plugin, player, module, nodeId, freq.id()).open();
            }
            return;
        }
        if (action.startsWith("freq:")) {
            String freqId = action.substring(5);
            boolean wantsDelete = deleteMode || click == ClickType.SHIFT_RIGHT;
            if (wantsDelete) {
                Optional<PortalFrequency> freqOpt = repo.getFrequency(freqId);
                if (freqOpt.isEmpty() || !freqOpt.get().canManage(player.getUniqueId(), isAdmin)) {
                    playErrorSound(player);
                    player.sendMessage(colorizeItemText("&c[傳送門] 只有頻率建立者或管理員可以刪除此頻率。"));
                    return;
                }
                if (!freqId.equals(pendingDeleteFreqId)) {
                    playClickSound(player);
                    new PortalGui(plugin, player, module, nodeId, page, deleteMode, freqId).open();
                    return;
                }
                OpResult<List<PortalNode>> delRes = repo.deleteFrequency(freqId, player.getUniqueId(), isAdmin);
                if (delRes.success() && delRes.value() != null) {
                    module.notifyNodesChanged(delRes.value());
                    playSuccessSound(player);
                } else {
                    playErrorSound(player);
                }
                player.sendMessage(colorizeItemText((delRes.success() ? "&a" : "&c") + "[傳送門] " + delRes.message()));
                new PortalGui(plugin, player, module, nodeId, page, false, null).open();
                return;
            }

            OpResult<BindTransition> res = repo.bindNodeToFrequency(nodeId, freqId, player.getUniqueId(), isAdmin);
            if (res.success() && res.value() != null) {
                module.notifyBindTransition(res.value());
                playSuccessSound(player);
            } else {
                playErrorSound(player);
            }
            player.sendMessage(colorizeItemText((res.success() ? "&a" : "&c") + "[傳送門] " + res.message()));
            new PortalGui(plugin, player, module, nodeId, page, false, null).open();
        }
    }

    private void placeIcon(int slot, String actionKey, Material mat, String name, List<String> loreLines, boolean glint) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            for (String raw : loreLines) {
                for (String line : raw.split("\n")) {
                    lore.add(colorizeItemText(line));
                }
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        getInventory().setItem(slot, item);
        slotActions.put(slot, actionKey);
    }

    private static ItemStack createPane(Material mat, String name) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            pane.setItemMeta(meta);
        }
        return pane;
    }

    static String resolvePlayerName(UUID uuid) {
        if (uuid == null) return "未知";
        OfflinePlayer off = Bukkit.getOfflinePlayer(uuid);
        return (off.getName() != null && !off.getName().isBlank()) ? off.getName() : uuid.toString().substring(0, 8);
    }

    /** 16 色門膜選色盤子介面。 */
    private static final class ColorPickerGui extends BaseMenu {
        private final PortalModule module;
        private final String nodeId;
        private final String frequencyId;

        private ColorPickerGui(SFUtilityBridge plugin, Player viewer, PortalModule module, String nodeId, String frequencyId) {
            super(plugin, viewer, "gui.portal-colors", "&8&lSFU 終端 &7| &b&l傳送門顏色", 27);
            this.module = module;
            this.nodeId = nodeId;
            this.frequencyId = frequencyId;
        }

        @Override
        protected void setupItems() {
            PortalColor current = module.getRepository().getFrequency(frequencyId)
                    .map(PortalFrequency::color).orElse(PortalColor.CYAN);
            PortalColor[] colors = PortalColor.values();
            for (int i = 0; i < colors.length && i < 18; i++) {
                PortalColor c = colors[i];
                boolean selected = (c == current);
                ItemStack icon = new ItemStack(c.getStainedGlass());
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    meta.displayName(colorizeItemText((selected ? "&a✔ " : "&f") + c.getLabel()));
                    meta.lore(List.of(colorizeItemText(selected ? "&a目前使用的顏色" : "&e▸ 點擊套用（雙端即時同步）")));
                    if (selected) meta.setEnchantmentGlintOverride(true);
                    icon.setItemMeta(meta);
                }
                getInventory().setItem(i, icon);
                slotActions.put(i, "color:" + c.name());
            }
            ItemStack back = new ItemStack(Material.ARROW);
            ItemMeta bm = back.getItemMeta();
            if (bm != null) {
                bm.displayName(colorizeItemText("&e← 返回頻率管理"));
                back.setItemMeta(bm);
            }
            getInventory().setItem(22, back);
            slotActions.put(22, "back");
            fillBackground();
        }

        @Override
        public void handleClick(InventoryClickEvent event) {
            String action = slotActions.get(event.getSlot());
            if (action == null) return;
            Player player = (Player) event.getWhoClicked();
            if (action.equals("back")) {
                playClickSound(player);
                new PortalGui(plugin, player, module, nodeId).open();
                return;
            }
            if (action.startsWith("color:")) {
                PortalColor col = PortalColor.fromNameOrDefault(action.substring(6), PortalColor.CYAN);
                boolean isAdmin = player.hasPermission(PortalModule.ADMIN_PERMISSION);
                OpResult<PortalFrequency> res = module.getRepository().updateColor(frequencyId, player.getUniqueId(), isAdmin, col);
                if (res.success()) {
                    module.notifyColorChanged(frequencyId, col);
                    playSuccessSound(player);
                } else {
                    playErrorSound(player);
                }
                player.sendMessage(colorizeItemText((res.success() ? "&a" : "&c") + "[傳送門] " + res.message()));
                new PortalGui(plugin, player, module, nodeId).open();
            }
        }
    }

    /** 信任好友名單管理子介面。 */
    private static final class TrustedPlayersGui extends BaseMenu {
        private final PortalModule module;
        private final String nodeId;
        private final String frequencyId;

        private TrustedPlayersGui(SFUtilityBridge plugin, Player viewer, PortalModule module, String nodeId, String frequencyId) {
            super(plugin, viewer, "gui.portal-trusted", "&8&lSFU 終端 &7| &d&l信任好友名單", 36);
            this.module = module;
            this.nodeId = nodeId;
            this.frequencyId = frequencyId;
        }

        @Override
        protected void setupItems() {
            Optional<PortalFrequency> freqOpt = module.getRepository().getFrequency(frequencyId);
            if (freqOpt.isPresent()) {
                int slot = 0;
                for (UUID u : freqOpt.get().trustedUuids()) {
                    if (slot >= 27) break;
                    ItemStack head = new ItemStack(Material.PLAYER_HEAD);
                    ItemMeta meta = head.getItemMeta();
                    if (meta != null) {
                        meta.displayName(colorizeItemText("&f" + resolvePlayerName(u)));
                        meta.lore(List.of(colorizeItemText("&c▸ 點擊移除此信任玩家")));
                        head.setItemMeta(meta);
                    }
                    getInventory().setItem(slot, head);
                    slotActions.put(slot, "remove:" + u);
                    slot++;
                }
            }
            ItemStack add = new ItemStack(Material.EMERALD);
            ItemMeta am = add.getItemMeta();
            if (am != null) {
                am.displayName(colorizeItemText("&a&l+ 新增信任玩家"));
                am.lore(List.of(colorizeItemText("&7點擊後於聊天欄輸入玩家 ID")));
                add.setItemMeta(am);
            }
            getInventory().setItem(30, add);
            slotActions.put(30, "add");

            var sqModule = plugin.getSquadModule();
            if (freqOpt.isPresent()
                    && freqOpt.get().isOwner(viewer.getUniqueId())
                    && sqModule != null
                    && sqModule.getManager().isModuleIntegrationEnabled(
                            com.kubryan.sfutilitybridge.squad.SquadLinkModule.PORTAL)) {
                boolean sqLinked = sqModule.getManager().getOwnLinkGrantLevel(
                        com.kubryan.sfutilitybridge.squad.SquadLinkModule.PORTAL,
                        frequencyId, viewer.getUniqueId()).isPresent();
                ItemStack sqBtn = new ItemStack(sqLinked ? Material.CYAN_BANNER : Material.WHITE_BANNER);
                ItemMeta sqm = sqBtn.getItemMeta();
                if (sqm != null) {
                    sqm.displayName(colorizeItemText("&b&l允許小隊成員使用：" + (sqLinked ? "&a開啟" : "&7關閉")));
                    sqm.lore(List.of(
                            colorizeItemText("&7開啟後，頻率設為「信任好友 (TRUSTED)」時"),
                            colorizeItemText("&7你的小隊成員也會被放行使用此傳送門"),
                            colorizeItemText("&e▸ 單擊切換開啟／關閉")
                    ));
                    if (sqLinked) {
                        sqm.setEnchantmentGlintOverride(true);
                    }
                    sqBtn.setItemMeta(sqm);
                }
                getInventory().setItem(31, sqBtn);
                slotActions.put(31, "toggle-squad");
            }

            ItemStack back = new ItemStack(Material.ARROW);
            ItemMeta bm = back.getItemMeta();
            if (bm != null) {
                bm.displayName(colorizeItemText("&e← 返回頻率管理"));
                back.setItemMeta(bm);
            }
            getInventory().setItem(32, back);
            slotActions.put(32, "back");
            fillBackground();
        }

        @Override
        public void handleClick(InventoryClickEvent event) {
            String action = slotActions.get(event.getSlot());
            if (action == null) return;
            Player player = (Player) event.getWhoClicked();
            boolean isAdmin = player.hasPermission(PortalModule.ADMIN_PERMISSION);

            if (action.equals("toggle-squad")) {
                var sqModule = plugin.getSquadModule();
                if (sqModule == null || !sqModule.getManager().isModuleIntegrationEnabled(
                        com.kubryan.sfutilitybridge.squad.SquadLinkModule.PORTAL)) {
                    playErrorSound(player);
                    player.sendMessage(colorizeItemText("&e統一小隊傳送門整合目前尚未啟用。"));
                    return;
                }
                var sqMgr = sqModule.getManager();
                boolean sqLinked = sqMgr.getOwnLinkGrantLevel(
                        com.kubryan.sfutilitybridge.squad.SquadLinkModule.PORTAL,
                        frequencyId, player.getUniqueId()).isPresent();
                var res = sqLinked
                        ? sqMgr.unlinkResource(player.getUniqueId(),
                                com.kubryan.sfutilitybridge.squad.SquadLinkModule.PORTAL, frequencyId)
                        : sqMgr.bindResource(player.getUniqueId(),
                                com.kubryan.sfutilitybridge.squad.SquadLinkModule.PORTAL, frequencyId,
                                com.kubryan.sfutilitybridge.squad.SquadModels.GRANT_VIEW);
                com.kubryan.sfutilitybridge.squad.SquadCommand.sendResult(player, res);
                playToggleSound(player, !sqLinked);
                new TrustedPlayersGui(plugin, player, module, nodeId, frequencyId).open();
                return;
            }
            if (action.equals("back")) {
                playClickSound(player);
                new PortalGui(plugin, player, module, nodeId).open();
                return;
            }
            if (action.equals("add")) {
                playClickSound(player);
                plugin.getChatInputManager().requestInput(
                        player,
                        "messages.portal-input-trusted-name",
                        "&d[傳送門] &f請輸入要加入信任名單的玩家 ID（輸入 cancel 取消）：",
                        raw -> {
                            OfflinePlayer target = com.kubryan.sfutilitybridge.input.InputValidator.resolveCachedOfflinePlayer(raw);
                            if (target == null || target.getUniqueId() == null) {
                                player.sendMessage(colorizeItemText("&c[傳送門] 找不到曾上線過的玩家：" + raw.trim()));
                                new TrustedPlayersGui(plugin, player, module, nodeId, frequencyId).open();
                                return;
                            }
                            OpResult<PortalFrequency> res = module.getRepository().addTrusted(
                                    frequencyId, player.getUniqueId(), isAdmin,
                                    target.getUniqueId(), module.getConfig().getMaxTrustedPerFrequency()
                            );
                            player.sendMessage(colorizeItemText((res.success() ? "&a" : "&c") + "[傳送門] " + res.message()));
                            if (res.success()) playSuccessSound(player); else playErrorSound(player);
                            new TrustedPlayersGui(plugin, player, module, nodeId, frequencyId).open();
                        },
                        () -> new TrustedPlayersGui(plugin, player, module, nodeId, frequencyId).open()
                );
                return;
            }
            if (action.startsWith("remove:")) {
                UUID targetId = UUID.fromString(action.substring(7));
                OpResult<PortalFrequency> res = module.getRepository().removeTrusted(
                        frequencyId, player.getUniqueId(), isAdmin, targetId);
                player.sendMessage(colorizeItemText((res.success() ? "&e" : "&c") + "[傳送門] " + res.message()));
                if (res.success()) playSuccessSound(player); else playErrorSound(player);
                new TrustedPlayersGui(plugin, player, module, nodeId, frequencyId).open();
            }
        }
    }
}
