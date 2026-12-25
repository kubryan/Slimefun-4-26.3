package com.kubryan.sfutilitybridge.flux;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNetwork;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNodeType;
import com.kubryan.sfutilitybridge.flux.FluxModels.NetworkRuntimeState;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 通量總控制台 Java 54 格雙色主題化管理介面（全面單擊友善，支援總覽／節點清單／授權成員 3 頁籤）。
 */
public final class FluxControllerMenu extends BaseMenu {

    public enum Tab {
        OVERVIEW,
        NODES,
        MEMBERS
    }

    private static final int[] LIST_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final String controllerBlockKey;
    private Tab currentTab;
    private int page;
    private boolean confirmDelete;
    private final Map<Integer, Runnable> handlers = new HashMap<>();

    public FluxControllerMenu(SFUtilityBridge plugin, Player viewer, String controllerBlockKey, Tab initialTab, int page) {
        super(plugin, viewer, "gui.flux-controller", "&8&lSFUtilityBridge &7| &c通量總控制台", 54);
        this.controllerBlockKey = controllerBlockKey;
        this.currentTab = (initialTab != null) ? initialTab : Tab.OVERVIEW;
        this.page = Math.max(0, page);
    }

    @Override
    protected void setupItems() {
        handlers.clear();
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack divider = theme.createTopDividerPane(Material.RED_STAINED_GLASS_PANE);
        ItemStack canvas = theme.createCanvasItem();

        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, bezel);
        }
        for (int i = 9; i <= 17; i++) {
            inventory.setItem(i, divider);
        }
        for (int i = 18; i <= 44; i++) {
            int col = i % 9;
            if (col >= 1 && col <= 7) {
                inventory.setItem(i, canvas);
            }
        }

        FluxEnergyManager mgr = plugin.getFluxEnergyManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            placeButton(22, Material.BARRIER, "&c通量無線電力目前已停用", List.of(), false, viewer::closeInventory);
            return;
        }

        FluxNode ctrlNode = mgr.getNodeByKey(controllerBlockKey);
        if (ctrlNode == null || ctrlNode.getNodeType() != FluxNodeType.CONTROLLER) {
            placeButton(22, Material.BARRIER, "&c找不到此通量總控制台", List.of("&7該方塊可能已被拆除"), false, viewer::closeInventory);
            return;
        }

        FluxNetwork net = (ctrlNode.getNetworkId() != null) ? mgr.getNetwork(ctrlNode.getNetworkId()) : null;
        if (net == null) {
            renderUnboundView(mgr, ctrlNode);
            return;
        }

        // 頂部 3 頁籤（2 / 4 / 6）＋正下方亮燈指示格
        placeButton(2, Material.NETHER_STAR,
                currentTab == Tab.OVERVIEW ? "&c&l● 網路總覽與設定" : "&7網路總覽與設定",
                List.of("&7檢視即時流量、電量池與權限設定"),
                currentTab == Tab.OVERVIEW,
                () -> switchTab(Tab.OVERVIEW));
        placeButton(4, Material.COMPARATOR,
                currentTab == Tab.NODES ? "&b&l● 節點清單與狀態" : "&7節點清單與狀態",
                List.of("&7檢視全部輸入點／輸出點即時流量與載入狀態"),
                currentTab == Tab.NODES,
                () -> switchTab(Tab.NODES));
        placeButton(6, Material.PLAYER_HEAD,
                currentTab == Tab.MEMBERS ? "&e&l● 授權成員管理" : "&7授權成員管理",
                List.of("&7新增或移除可綁定此網路的玩家"),
                currentTab == Tab.MEMBERS,
                () -> switchTab(Tab.MEMBERS));

        int indicatorSlot = switch (currentTab) {
            case OVERVIEW -> 11;
            case NODES -> 13;
            case MEMBERS -> 15;
        };
        inventory.setItem(indicatorSlot, theme.createIndicatorPane("&f▲ 當前分頁"));

        switch (currentTab) {
            case OVERVIEW -> renderOverviewTab(mgr, ctrlNode, net);
            case NODES -> renderNodesTab(mgr, net);
            case MEMBERS -> renderMembersTab(mgr, net);
        }

        placeButton(53, Material.BARRIER, "&c&l關閉介面", List.of("&7關閉通量總控制台介面"), false, viewer::closeInventory);
    }

    private void renderUnboundView(FluxEnergyManager mgr, FluxNode ctrlNode) {
        placeButton(4, Material.SCULK_CATALYST, "&c&l通量總控制台 &8[尚未綁定網路]",
                List.of(
                        "&7每條通量無線電力網路必須綁定 1 座運作中的總控制台。",
                        "&7你可以建立全新的無線電力網路，",
                        "&7或直接接管下方尚未放置總控制台的既有網路。"
                ), false, null);

        placeButton(22, Material.EMERALD_BLOCK, "&a&l＋ 建立新無線電力網路",
                List.of(
                        "&7點選後於聊天欄輸入網路名稱（最多 24 字）",
                        "&7建立完成後將自動綁定此總控制台並立即啟用",
                        "",
                        "&e▸ 點擊輸入網路名稱"
                ), true, () -> promptCreateNetwork(mgr, ctrlNode));

        List<FluxNetwork> bindable = mgr.getBindableNetworksForNode(viewer, FluxNodeType.CONTROLLER);
        if (bindable.isEmpty()) {
            placeButton(31, Material.GRAY_DYE, "&7目前沒有等待接管的既有網路",
                    List.of("&7點擊上方綠色方塊即可建立你的第一條無線電力網路"), false, null);
        } else {
            int idx = 0;
            int[] rowSlots = {28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
            for (FluxNetwork candidate : bindable) {
                if (idx >= rowSlots.length) {
                    break;
                }
                int slot = rowSlots[idx++];
                int nodeCount = mgr.countNonControllerNodes(candidate.getNetworkId());
                placeButton(
                        slot,
                        candidate.getColor().iconMaterial(),
                        candidate.getColoredName() + " &8[待接管]",
                        List.of(
                                "&7擁有者：&f" + candidate.getOwnerName(),
                                "&7保留緩衝電量：&b" + FluxModels.formatEnergy(candidate.getBufferEnergy()),
                                "&7已綁定節點數：&e" + nodeCount + " &7個",
                                "",
                                "&e▸ 點擊將此總控制台綁定並恢復供電"
                        ),
                        true,
                        () -> {
                            ServiceResult res = mgr.bindControllerToNetwork(viewer, ctrlNode, candidate.getNetworkId());
                            handleActionFeedback(res);
                            setupItems();
                        }
                );
            }
        }
        placeButton(53, Material.BARRIER, "&c&l關閉介面", List.of(), false, viewer::closeInventory);
    }

    private void renderOverviewTab(FluxEnergyManager mgr, FluxNode ctrlNode, FluxNetwork net) {
        boolean isManager = mgr.canManageNetwork(viewer, net);
        NetworkRuntimeState state = mgr.evaluateRuntimeState(net);
        FluxEnergyManager.NodeOnlineCounts counts = mgr.countLoadedNodes(net.getNetworkId());
        long cap = mgr.getNetworkBufferCapacity();
        double pct = cap > 0 ? Math.min(100.0, (net.getBufferEnergy() * 100.0) / cap) : 0.0;

        List<String> statLore = new ArrayList<>();
        statLore.add("&7網路名稱：" + net.getColoredName() + " &8(" + net.getAccessMode().badge() + "&8)");
        statLore.add("&7擁有者：&f" + net.getOwnerName());
        statLore.add("&7運作狀態：" + state.badge());
        statLore.add("");
        statLore.add("&7緩衝電量池：&b" + FluxModels.formatEnergy(net.getBufferEnergy())
                + " &8/ &f" + FluxModels.formatEnergy(cap) + String.format(" &7(%.1f%%)", pct));
        statLore.add("&7即時總輸入：&a+" + FluxModels.formatRate(net.getInputJPerSec()));
        statLore.add("&7即時總輸出：&c-" + FluxModels.formatRate(net.getOutputJPerSec()));
        statLore.add("&7發電節點（輸入點）：&a" + counts.plugsLoaded() + "&7/&f" + counts.plugsTotal() + " 在線");
        statLore.add("&7用電節點（輸出點）：&b" + counts.pointsLoaded() + "&7/&f" + counts.pointsTotal() + " 在線");
        if (counts.plugsTotal() > counts.plugsLoaded()) {
            statLore.add("&8提示：未載入的發電基地可搭配區塊加載器保持產電");
        }
        placeButton(20, Material.BEACON, "&6&l網路即時狀態與遙測", statLore, state.isOperational(), null);

        // Slot 22: 總開關
        placeButton(
                22,
                net.isControllerEnabled() ? Material.LIME_DYE : Material.RED_DYE,
                net.isControllerEnabled() ? "&a&l電力總開關：已開啟" : "&c&l電力總開關：已暫停",
                List.of(
                        "&7關閉總開關時，全網 Plug 停止抽電、Point 停止供電",
                        "&7所有設定與緩衝電量皆完整保留",
                        "",
                        isManager ? "&e▸ 點擊切換電力總開關" : "&8（僅網路擁有者可切換）"
                ),
                net.isControllerEnabled(),
                () -> {
                    ServiceResult res = mgr.toggleNetworkEnabled(viewer, net.getNetworkId());
                    handleActionFeedback(res);
                    setupItems();
                }
        );

        // Slot 24: 存取權限模式
        Material accessMat = switch (net.getAccessMode()) {
            case PRIVATE -> Material.IRON_DOOR;
            case SQUAD -> Material.CYAN_BANNER;
            case PASSWORD -> Material.TRIPWIRE_HOOK;
        };
        placeButton(
                24,
                accessMat,
                "&e&l存取模式：" + net.getAccessMode().label(),
                List.of(
                        "&7" + net.getAccessMode().description(),
                        net.hasPassword() ? "&a✔ 已設定加鹽密碼" : "&7尚未設定密碼",
                        "",
                        isManager ? "&e▸ 點擊輪替（私人 → 小隊 → 密碼）" : "&8（僅網路擁有者可修改）"
                ),
                false,
                () -> {
                    ServiceResult res = mgr.cycleAccessMode(viewer, net.getNetworkId());
                    handleActionFeedback(res);
                    setupItems();
                }
        );

        // Slot 29: 重新命名
        placeButton(
                29,
                Material.NAME_TAG,
                "&f&l重新命名網路",
                List.of(
                        "&7目前名稱：" + net.getColoredName(),
                        "",
                        isManager ? "&e▸ 點擊於聊天欄輸入新名稱" : "&8（僅網路擁有者可修改）"
                ),
                false,
                () -> {
                    if (!isManager) {
                        playErrorSound(viewer);
                        sendResult(plugin, viewer, ServiceResult.noPermission());
                        return;
                    }
                    playClickSound(viewer);
                    plugin.getChatInputManager().requestInput(
                            viewer,
                            "messages.flux-prompt-rename",
                            "&e請於聊天欄輸入新的無線電力網路名稱（最多 24 字，輸入 cancel 取消）：",
                            input -> {
                                ServiceResult res = mgr.renameNetwork(viewer, net.getNetworkId(), input);
                                sendResult(plugin, viewer, res);
                                new FluxControllerMenu(plugin, viewer, controllerBlockKey, Tab.OVERVIEW, 0).open();
                            },
                            () -> new FluxControllerMenu(plugin, viewer, controllerBlockKey, Tab.OVERVIEW, 0).open()
                    );
                }
        );

        // Slot 31: 切換代表色
        placeButton(
                31,
                net.getColor().iconMaterial(),
                net.getColor().legacyCode() + "&l切換網路代表色：" + net.getColor().displayName(),
                List.of(
                        "&7代表色會顯示於選單與 Jade HUD 提示中",
                        "",
                        isManager ? "&e▸ 點擊切換下一個顏色" : "&8（僅網路擁有者可修改）"
                ),
                false,
                () -> {
                    ServiceResult res = mgr.cycleNetworkColor(viewer, net.getNetworkId());
                    handleActionFeedback(res);
                    setupItems();
                }
        );

        // Slot 33: 設定密碼
        placeButton(
                33,
                Material.TRIPWIRE_HOOK,
                "&6&l設定／更新網路密碼",
                List.of(
                        "&7密碼以加鹽 SHA-256 雜湊儲存，不寫入明碼",
                        "&7設定後將自動切換為「密碼保護」模式",
                        "",
                        isManager ? "&e▸ 點擊於聊天欄設定密碼（3～32 字元）" : "&8（僅網路擁有者可修改）"
                ),
                false,
                () -> {
                    if (!isManager) {
                        playErrorSound(viewer);
                        sendResult(plugin, viewer, ServiceResult.noPermission());
                        return;
                    }
                    playClickSound(viewer);
                    plugin.getChatInputManager().requestInput(
                            viewer,
                            "messages.flux-prompt-password",
                            "&e請於聊天欄輸入網路密碼（3～32 字元，不會公開顯示，輸入 cancel 取消）：",
                            input -> {
                                ServiceResult res = mgr.setNetworkPassword(viewer, net.getNetworkId(), input);
                                sendResult(plugin, viewer, res);
                                new FluxControllerMenu(plugin, viewer, controllerBlockKey, Tab.OVERVIEW, 0).open();
                            },
                            () -> new FluxControllerMenu(plugin, viewer, controllerBlockKey, Tab.OVERVIEW, 0).open()
                    );
                }
        );

        // Slot 48: 解除此總控制台綁定（便於搬遷）
        if (isManager) {
            placeButton(
                    48,
                    Material.SHEARS,
                    "&e&l解除此總控制台綁定",
                    List.of(
                            "&7僅解綁總控制台以利搬家至新位置，",
                            "&7不會刪除網路、節點與緩衝電量。"
                    ),
                    false,
                    () -> {
                        ServiceResult res = mgr.unbindNode(viewer, ctrlNode.getBlockKey());
                        handleActionFeedback(res);
                        confirmDelete = false;
                        setupItems();
                    }
            );

            // Slot 50: 刪除整條網路（二次點擊確認）
            if (!confirmDelete) {
                placeButton(
                        50,
                        Material.TNT,
                        "&c&l刪除整條無線電力網路",
                        List.of(
                                "&c警告：將永久刪除此網路並清空殘餘緩衝電量！",
                                "&7所有已綁定節點會自動解除綁定。",
                                "",
                                "&e▸ 點擊進入刪除確認"
                        ),
                        false,
                        () -> {
                            playClickSound(viewer);
                            confirmDelete = true;
                            setupItems();
                        }
                );
            } else {
                placeButton(
                        50,
                        Material.RED_WOOL,
                        "&c&l⚠ 再次點擊確認永久刪除",
                        List.of(
                                "&c此操作不可復原，殘餘 &b" + FluxModels.formatEnergy(net.getBufferEnergy()) + " &c將一併清空！",
                                "",
                                "&c▸ 立即確認刪除"
                        ),
                        true,
                        () -> {
                            ServiceResult res = mgr.deleteNetwork(viewer, net.getNetworkId());
                            handleActionFeedback(res);
                            confirmDelete = false;
                            setupItems();
                        }
                );
            }
        }
    }

    private void renderNodesTab(FluxEnergyManager mgr, FluxNetwork net) {
        List<FluxNode> allNodes = new ArrayList<>();
        for (FluxNode node : mgr.getNodesInNetwork(net.getNetworkId(), null)) {
            if (node.getNodeType() != FluxNodeType.CONTROLLER) {
                allNodes.add(node);
            }
        }
        int totalPages = Math.max(1, (int) Math.ceil(allNodes.size() / (double) LIST_SLOTS.length));
        if (page >= totalPages) {
            page = totalPages - 1;
        }

        if (allNodes.isEmpty()) {
            placeButton(31, Material.PAPER, "&7尚無綁定任何輸入點或輸出點",
                    List.of("&7放置通量輸入點／輸出點後右鍵綁定至此網路即可開始傳電"), false, null);
        } else {
            int start = page * LIST_SLOTS.length;
            for (int i = 0; i < LIST_SLOTS.length && (start + i) < allNodes.size(); i++) {
                FluxNode node = allNodes.get(start + i);
                boolean loaded = mgr.isNodeChunkLoaded(node);
                Material icon = (node.getNodeType() == FluxNodeType.PLUG) ? mgr.getPlugMaterial() : mgr.getPointMaterial();
                String ratePrefix = (node.getNodeType() == FluxNodeType.PLUG) ? "&a+" : "&c-";
                List<String> lore = new ArrayList<>();
                lore.add("&7類型：" + node.getNodeType().displayName());
                lore.add("&7位置：&f" + node.getWorldName() + " (" + node.getX() + ", " + node.getY() + ", " + node.getZ() + ")");
                lore.add("&7狀態：" + (node.isEnabled() ? "&a啟用中" : "&7已停用")
                        + " &8｜ " + (loaded ? "&a區塊已載入" : "&8區塊未載入"));
                lore.add("&7即時流量：" + ratePrefix + FluxModels.formatRate(node.getTransferJPerSec()));
                lore.add("&7優先級：&e" + node.getPriority()
                        + " &8｜ &7上限：&b" + (node.getTransferLimit() <= 0 ? "封頂" : node.getTransferLimit() + " J/t"));
                if (node.getNodeType() == FluxNodeType.POINT && node.isDirectChargeMode()) {
                    lore.add("&b模式：單機 6 面直充");
                }
                if (node.isLoopWarning()) {
                    lore.add("&c⚠ 偵測到同能源網回流迴路，已自動暫停防空轉！");
                }
                lore.add("");
                lore.add("&e▸ 點擊開啟此節點細部設定／解綁");

                placeButton(LIST_SLOTS[i], icon, "&f" + node.getLabel(), lore, node.isEnabled() && loaded, () -> {
                    playClickSound(viewer);
                    new FluxNodeMenu(
                            plugin,
                            viewer,
                            node.getBlockKey(),
                            () -> new FluxControllerMenu(plugin, viewer, controllerBlockKey, Tab.NODES, page).open()
                    ).open();
                });
            }
        }

        if (page > 0) {
            placeButton(48, Material.ARROW, "&e« 上一頁", List.of("&7第 " + page + " / " + totalPages + " 頁"), false, () -> {
                playClickSound(viewer);
                page--;
                setupItems();
            });
        }
        if (page + 1 < totalPages) {
            placeButton(50, Material.ARROW, "&e下一頁 »", List.of("&7第 " + (page + 2) + " / " + totalPages + " 頁"), false, () -> {
                playClickSound(viewer);
                page++;
                setupItems();
            });
        }
    }

    private void renderMembersTab(FluxEnergyManager mgr, FluxNetwork net) {
        boolean isManager = mgr.canManageNetwork(viewer, net);
        List<UUID> members = new ArrayList<>(net.getAuthorizedMembersView());
        int totalPages = Math.max(1, (int) Math.ceil(members.size() / (double) LIST_SLOTS.length));
        if (page >= totalPages) {
            page = totalPages - 1;
        }

        if (members.isEmpty()) {
            placeButton(31, Material.PAPER, "&7目前無額外手動授權成員",
                    List.of(
                            net.getAccessMode() == FluxModels.FluxAccessMode.SQUAD
                                    ? "&b目前為小隊共用模式，同小隊成員自動享有存取權"
                                    : "&7點擊下方按鈕即可新增授權成員"
                    ), false, null);
        } else {
            int start = page * LIST_SLOTS.length;
            for (int i = 0; i < LIST_SLOTS.length && (start + i) < members.size(); i++) {
                UUID memberUuid = members.get(start + i);
                OfflinePlayer off = Bukkit.getOfflinePlayer(memberUuid);
                String name = (off.getName() != null && !off.getName().isBlank())
                        ? off.getName()
                        : memberUuid.toString().substring(0, 8);
                ItemStack head = new ItemStack(Material.PLAYER_HEAD);
                ItemMeta rawMeta = head.getItemMeta();
                if (rawMeta instanceof SkullMeta skull) {
                    skull.setOwningPlayer(off);
                    skull.displayName(colorizeItemText("&e" + name));
                    skull.lore(List.of(
                            colorizeItemText("&7已授權可綁定與檢視此無線電力網路"),
                            colorizeItemText(""),
                            colorizeItemText(isManager ? "&c▸ 點擊移除此成員授權" : "&8（僅擁有者可移除）")
                    ));
                    skull.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
                    head.setItemMeta(skull);
                }
                int slot = LIST_SLOTS[i];
                inventory.setItem(slot, head);
                if (isManager) {
                    handlers.put(slot, () -> {
                        ServiceResult res = mgr.removeAuthorizedMember(viewer, net.getNetworkId(), memberUuid);
                        handleActionFeedback(res);
                        setupItems();
                    });
                }
            }
        }

        if (isManager) {
            placeButton(49, Material.EMERALD, "&a&l＋ 新增授權成員",
                    List.of("&7點擊後於聊天欄輸入玩家 ID", "&7該玩家即可將節點綁定至此網路"), true, () -> {
                        playClickSound(viewer);
                        plugin.getChatInputManager().requestInput(
                                viewer,
                                "messages.flux-prompt-member",
                                "&e請於聊天欄輸入要授權的玩家 ID（輸入 cancel 取消）：",
                                input -> {
                                    ServiceResult res = mgr.addAuthorizedMemberByName(viewer, net.getNetworkId(), input);
                                    sendResult(plugin, viewer, res);
                                    new FluxControllerMenu(plugin, viewer, controllerBlockKey, Tab.MEMBERS, page).open();
                                },
                                () -> new FluxControllerMenu(plugin, viewer, controllerBlockKey, Tab.MEMBERS, page).open()
                        );
                    });
        }
    }

    private void promptCreateNetwork(FluxEnergyManager mgr, FluxNode ctrlNode) {
        playClickSound(viewer);
        plugin.getChatInputManager().requestInput(
                viewer,
                "messages.flux-prompt-create",
                "&e請於聊天欄輸入新無線電力網路的名稱（最多 24 字，輸入 cancel 取消）：",
                input -> {
                    ServiceResult res = mgr.createNetworkAndBindController(viewer, ctrlNode, input);
                    sendResult(plugin, viewer, res);
                    new FluxControllerMenu(plugin, viewer, controllerBlockKey, Tab.OVERVIEW, 0).open();
                },
                () -> new FluxControllerMenu(plugin, viewer, controllerBlockKey, Tab.OVERVIEW, 0).open()
        );
    }

    private void switchTab(Tab next) {
        playClickSound(viewer);
        this.currentTab = next;
        this.page = 0;
        this.confirmDelete = false;
        setupItems();
    }

    private void handleActionFeedback(ServiceResult res) {
        if (res.status() == ServiceResult.Status.SUCCESS) {
            playSuccessSound(viewer);
        } else {
            playErrorSound(viewer);
        }
        sendResult(plugin, viewer, res);
    }

    private void placeButton(int slot, Material mat, String name, List<String> lore, boolean glint, Runnable onClick) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (lore != null && !lore.isEmpty()) {
                List<Component> lines = new ArrayList<>(lore.size());
                for (String s : lore) {
                    lines.add(colorizeItemText(s));
                }
                meta.lore(lines);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }
            stack.setItemMeta(meta);
        }
        inventory.setItem(slot, stack);
        if (onClick != null) {
            handlers.put(slot, onClick);
        }
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        Runnable action = handlers.get(event.getRawSlot());
        if (action != null) {
            action.run();
        }
    }
}
