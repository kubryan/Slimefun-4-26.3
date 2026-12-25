package com.kubryan.sfutilitybridge.flux;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNetwork;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNodeType;
import com.kubryan.sfutilitybridge.flux.FluxModels.NetworkRuntimeState;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 通量無線電力遠端監控面板（{@code /flux} 與主選單「黏液科技」入口）：
 * <ul>
 *     <li>可遠端檢視所有具存取權之無線電力網路即時流量、緩衝電量與節點區塊在線數。</li>
 *     <li>網路擁有者可遠端「緊急切換總開關」與「遠端解綁節點」（建立網路、綁定新方塊與調節點限流／優先級維持於實體方塊操作）。</li>
 * </ul>
 */
public final class FluxRemoteMenu extends BaseMenu {

    private static final int[] LIST_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private @Nullable UUID selectedNetworkId;
    private int page;
    private @Nullable String pendingUnbindKey;
    private final Map<Integer, Runnable> handlers = new HashMap<>();

    public FluxRemoteMenu(SFUtilityBridge plugin, Player viewer, @Nullable UUID selectedNetworkId, int page) {
        super(plugin, viewer, "gui.flux-remote", "&8&lSFUtilityBridge &7| &c通量無線電力遠端監控", 54);
        this.selectedNetworkId = selectedNetworkId;
        this.page = Math.max(0, page);
    }

    @Override
    protected void setupItems() {
        handlers.clear();
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack divider = theme.createTopDividerPane(Material.RED_STAINED_GLASS_PANE);
        ItemStack canvas = theme.createCanvasItem();

        for (int i = 0; i < 54; i++) inventory.setItem(i, bezel);
        for (int i = 9; i <= 17; i++) inventory.setItem(i, divider);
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

        if (selectedNetworkId == null) {
            renderNetworkList(mgr);
        } else {
            FluxNetwork net = mgr.getNetwork(selectedNetworkId);
            if (net == null || !mgr.canAccessNetwork(viewer, net)) {
                selectedNetworkId = null;
                pendingUnbindKey = null;
                renderNetworkList(mgr);
            } else {
                renderNetworkDetail(mgr, net);
            }
        }
    }

    private void renderNetworkList(FluxEnergyManager mgr) {
        List<FluxNetwork> accessible = mgr.getAccessibleNetworks(viewer);
        placeButton(4, Material.SCULK_CATALYST, "&c&l通量無線電力遠端監控",
                List.of(
                        "&7即時檢視可存取的無線電力網路流量與載入狀態",
                        "&7擁有者可遠端緊急開關電力與解綁節點",
                        "&8建立網路與綁定新方塊請右鍵實體通量方塊",
                        "",
                        "&7可檢視網路數：&e" + accessible.size() + " &7條"
                ), true, null);

        if (accessible.isEmpty()) {
            placeButton(31, Material.PAPER, "&7目前尚無可檢視的無線電力網路",
                    List.of(
                            "&7請至 Slimefun 指南「通量無線電力」解鎖並合成：",
                            "&8• &c通量總控制台 &8/ &a通量輸入點 &8/ &b通量輸出點",
                            "&7放置總控制台並右鍵建立你的第一條無線電力網路！"
                    ), false, null);
        } else {
            int totalPages = Math.max(1, (int) Math.ceil(accessible.size() / (double) LIST_SLOTS.length));
            if (page >= totalPages) page = totalPages - 1;
            int start = page * LIST_SLOTS.length;
            for (int i = 0; i < LIST_SLOTS.length && (start + i) < accessible.size(); i++) {
                FluxNetwork net = accessible.get(start + i);
                NetworkRuntimeState state = mgr.evaluateRuntimeState(net);
                FluxEnergyManager.NodeOnlineCounts counts = mgr.countLoadedNodes(net.getNetworkId());

                List<String> lore = new ArrayList<>();
                lore.add("&7擁有者：&f" + net.getOwnerName() + " &8(" + net.getAccessMode().badge() + "&8)");
                lore.add("&7狀態：" + state.badge());
                lore.add("&7緩衝電量：&b" + FluxModels.formatEnergy(net.getBufferEnergy())
                        + " &8/ &f" + FluxModels.formatEnergy(mgr.getNetworkBufferCapacity()));
                lore.add("&7即時流量：&a+" + FluxModels.formatRate(net.getInputJPerSec())
                        + " &8/ &c-" + FluxModels.formatRate(net.getOutputJPerSec()));
                lore.add("&7在線節點：&a輸入 " + counts.plugsLoaded() + "/" + counts.plugsTotal()
                        + " &8｜ &b輸出 " + counts.pointsLoaded() + "/" + counts.pointsTotal());
                lore.add("");
                lore.add("&e▸ 點擊檢視節點詳情與遠端控制");

                placeButton(LIST_SLOTS[i], net.getColor().iconMaterial(), net.getColoredName(), lore,
                        state.isOperational(), () -> {
                            playClickSound(viewer);
                            selectedNetworkId = net.getNetworkId();
                            page = 0;
                            pendingUnbindKey = null;
                            setupItems();
                        });
            }
        }

        placeButton(49, Material.ARROW, "&7&l返回主選單", List.of("&7回到黏液科技分類"), false, () -> {
            playClickSound(viewer);
            new MainMenu(plugin, viewer, MainMenu.Category.SLIMEFUN).open();
        });
        placeButton(53, Material.BARRIER, "&c&l關閉介面", List.of(), false, viewer::closeInventory);
    }

    private void renderNetworkDetail(FluxEnergyManager mgr, FluxNetwork net) {
        boolean isManager = mgr.canManageNetwork(viewer, net);
        NetworkRuntimeState state = mgr.evaluateRuntimeState(net);
        FluxEnergyManager.NodeOnlineCounts counts = mgr.countLoadedNodes(net.getNetworkId());

        List<String> headLore = new ArrayList<>();
        headLore.add("&7擁有者：&f" + net.getOwnerName() + " &8(" + net.getAccessMode().badge() + "&8)");
        headLore.add("&7狀態：" + state.badge());
        headLore.add("&7緩衝池：&b" + FluxModels.formatEnergy(net.getBufferEnergy())
                + " &8/ &f" + FluxModels.formatEnergy(mgr.getNetworkBufferCapacity()));
        headLore.add("&7即時總覽：&a+" + FluxModels.formatRate(net.getInputJPerSec())
                + " &8/ &c-" + FluxModels.formatRate(net.getOutputJPerSec()));
        headLore.add("&7在線節點：&a輸入 " + counts.plugsLoaded() + "/" + counts.plugsTotal()
                + " &8｜ &b輸出 " + counts.pointsLoaded() + "/" + counts.pointsTotal());
        if (counts.plugsTotal() > counts.plugsLoaded()) {
            headLore.add("&8提示：未載入的發電端可搭配區塊加載器維持常駐產電");
        }
        placeButton(4, net.getColor().iconMaterial(), net.getColoredName() + " &8[遠端監控]", headLore, state.isOperational(), null);

        // Slot 6: 擁有者可遠端緊急切換總開關
        if (isManager) {
            placeButton(
                    6,
                    net.isControllerEnabled() ? Material.LIME_DYE : Material.RED_DYE,
                    net.isControllerEnabled() ? "&a&l遠端緊急開關：運作中" : "&c&l遠端緊急開關：已暫停",
                    List.of(
                            "&7無須回到總控制台旁即可緊急切斷或恢復全網供電",
                            "",
                            "&e▸ 點擊切換總開關"
                    ),
                    net.isControllerEnabled(),
                    () -> {
                        ServiceResult res = mgr.toggleNetworkEnabled(viewer, net.getNetworkId());
                        if (res.status() == ServiceResult.Status.SUCCESS) playSuccessSound(viewer);
                        else playErrorSound(viewer);
                        sendResult(plugin, viewer, res);
                        setupItems();
                    }
            );
        }

        // Slot 2: 立即重新整理遙測
        placeButton(2, Material.CLOCK, "&e&l重新整理即時流量",
                List.of("&7點擊刷新最新緩衝電量與各節點 J/s 數據"), false, () -> {
                    playClickSound(viewer);
                    setupItems();
                });

        List<FluxNode> nodes = mgr.getNodesInNetwork(net.getNetworkId(), null);
        int totalPages = Math.max(1, (int) Math.ceil(nodes.size() / (double) LIST_SLOTS.length));
        if (page >= totalPages) page = totalPages - 1;

        if (nodes.isEmpty()) {
            placeButton(31, Material.PAPER, "&7此網路目前沒有綁定節點", List.of(), false, null);
        } else {
            int start = page * LIST_SLOTS.length;
            for (int i = 0; i < LIST_SLOTS.length && (start + i) < nodes.size(); i++) {
                FluxNode node = nodes.get(start + i);
                boolean loaded = mgr.isNodeChunkLoaded(node);
                boolean confirming = node.getBlockKey().equals(pendingUnbindKey);
                Material icon = confirming
                        ? Material.RED_WOOL
                        : switch (node.getNodeType()) {
                            case CONTROLLER -> mgr.getControllerMaterial();
                            case PLUG -> mgr.getPlugMaterial();
                            case POINT -> mgr.getPointMaterial();
                        };

                List<String> lore = new ArrayList<>();
                lore.add("&7類型：" + node.getNodeType().displayName());
                lore.add("&7位置：&f" + node.getWorldName() + " (" + node.getX() + ", " + node.getY() + ", " + node.getZ() + ")");
                lore.add("&7區塊：" + (loaded ? "&a已載入" : "&8未載入")
                        + (node.getNodeType() == FluxNodeType.CONTROLLER ? "" : (" &8｜ " + (node.isEnabled() ? "&a啟用" : "&7停用"))));
                if (node.getNodeType() != FluxNodeType.CONTROLLER) {
                    String prefix = node.getNodeType() == FluxNodeType.PLUG ? "&a+" : "&c-";
                    lore.add("&7即時流量：" + prefix + FluxModels.formatRate(node.getTransferJPerSec()));
                    lore.add("&7優先級：&e" + node.getPriority());
                }
                if (node.isLoopWarning()) {
                    lore.add("&c⚠ 同能源網回流迴路警告（已自動暫停）");
                }
                if (isManager && node.getNodeType() != FluxNodeType.CONTROLLER) {
                    lore.add("");
                    lore.add(confirming
                            ? "&c⚠ 再次點擊立即遠端解除此節點綁定！"
                            : "&e▸ 點擊遠端解除綁定（需二次確認）");
                }

                placeButton(LIST_SLOTS[i], icon,
                        confirming ? "&c&l確認解綁：" + node.getLabel() : "&f" + node.getLabel(),
                        lore, confirming || (loaded && node.isEnabled()),
                        (isManager && node.getNodeType() != FluxNodeType.CONTROLLER) ? () -> {
                            if (!confirming) {
                                playClickSound(viewer);
                                pendingUnbindKey = node.getBlockKey();
                                setupItems();
                            } else {
                                ServiceResult res = mgr.unbindNode(viewer, node.getBlockKey());
                                if (res.status() == ServiceResult.Status.SUCCESS) playSuccessSound(viewer);
                                else playErrorSound(viewer);
                                sendResult(plugin, viewer, res);
                                pendingUnbindKey = null;
                                setupItems();
                            }
                        } : null);
            }
        }

        if (page > 0) {
            placeButton(48, Material.ARROW, "&e« 上一頁", List.of(), false, () -> {
                playClickSound(viewer);
                page--;
                pendingUnbindKey = null;
                setupItems();
            });
        }
        placeButton(49, Material.ARROW, "&7&l返回網路清單", List.of(), false, () -> {
            playClickSound(viewer);
            selectedNetworkId = null;
            page = 0;
            pendingUnbindKey = null;
            setupItems();
        });
        if (page + 1 < totalPages) {
            placeButton(50, Material.ARROW, "&e下一頁 »", List.of(), false, () -> {
                playClickSound(viewer);
                page++;
                pendingUnbindKey = null;
                setupItems();
            });
        }
        placeButton(53, Material.BARRIER, "&c&l關閉介面", List.of(), false, viewer::closeInventory);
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
