package com.kubryan.sfutilitybridge.flux;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxAccessMode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNetwork;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNodeType;
import com.kubryan.sfutilitybridge.flux.FluxModels.NetworkRuntimeState;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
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

/**
 * 通量輸入點（Plug）／輸出點（Point）54 格雙色主題化單擊設定介面（含網路挑選子視圖）。
 */
public final class FluxNodeMenu extends BaseMenu {

    private static final int[] PICKER_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final String nodeBlockKey;
    private final @Nullable Runnable onBack;
    private boolean selectingNetwork = false;
    private int pickerPage = 0;
    private final Map<Integer, Runnable> handlers = new HashMap<>();

    public FluxNodeMenu(SFUtilityBridge plugin, Player viewer, String nodeBlockKey) {
        this(plugin, viewer, nodeBlockKey, null);
    }

    public FluxNodeMenu(SFUtilityBridge plugin, Player viewer, String nodeBlockKey, @Nullable Runnable onBack) {
        super(plugin, viewer, "gui.flux-node", "&8&lSFUtilityBridge &7| &b通量節點設定", 54);
        this.nodeBlockKey = nodeBlockKey;
        this.onBack = onBack;
    }

    @Override
    protected void setupItems() {
        handlers.clear();
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack canvas = theme.createCanvasItem();

        FluxEnergyManager mgr = plugin.getFluxEnergyManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            for (int i = 0; i < 54; i++) inventory.setItem(i, bezel);
            placeButton(22, Material.BARRIER, "&c通量無線電力目前已停用", List.of(), false, viewer::closeInventory);
            return;
        }

        FluxNode node = mgr.getNodeByKey(nodeBlockKey);
        if (node == null || node.getNodeType() == FluxNodeType.CONTROLLER) {
            for (int i = 0; i < 54; i++) inventory.setItem(i, bezel);
            placeButton(22, Material.BARRIER, "&c找不到此通量節點", List.of("&7方塊可能已被拆除"), false, viewer::closeInventory);
            return;
        }

        Material accent = (node.getNodeType() == FluxNodeType.PLUG)
                ? Material.LIME_STAINED_GLASS_PANE
                : Material.LIGHT_BLUE_STAINED_GLASS_PANE;
        ItemStack divider = theme.createTopDividerPane(accent);

        for (int i = 0; i < 54; i++) inventory.setItem(i, bezel);
        for (int i = 9; i <= 17; i++) inventory.setItem(i, divider);
        for (int i = 18; i <= 44; i++) {
            int col = i % 9;
            if (col >= 1 && col <= 7) {
                inventory.setItem(i, canvas);
            }
        }

        if (selectingNetwork) {
            renderNetworkPicker(mgr, node);
            return;
        }

        FluxNetwork net = (node.getNetworkId() != null) ? mgr.getNetwork(node.getNetworkId()) : null;
        boolean canEdit = mgr.canEditNode(viewer, node);

        // Slot 4: 節點總覽資訊卡
        List<String> statusLore = new ArrayList<>();
        statusLore.add("&7節點類型：" + node.getNodeType().displayName());
        statusLore.add("&7座標：&f" + node.getWorldName() + " (" + node.getX() + ", " + node.getY() + ", " + node.getZ() + ")");
        if (net != null) {
            NetworkRuntimeState state = mgr.evaluateRuntimeState(net);
            statusLore.add("&7綁定網路：" + net.getColoredName() + " &8(" + state.badge() + "&8)");
            statusLore.add("&7網路電量池：&b" + FluxModels.formatEnergy(net.getBufferEnergy())
                    + " &8/ &f" + FluxModels.formatEnergy(mgr.getNetworkBufferCapacity()));
        } else {
            statusLore.add("&7綁定網路：&c尚未綁定");
        }
        String ratePrefix = (node.getNodeType() == FluxNodeType.PLUG) ? "&a+" : "&c-";
        statusLore.add("&7即時流量：" + ratePrefix + FluxModels.formatRate(node.getTransferJPerSec()));
        if (node.getNodeType() == FluxNodeType.POINT) {
            statusLore.add("&7供電模式：" + (node.isDirectChargeMode() ? "&b單機 6 面直充" : "&a能源網自動供電"));
        } else if (node.getNodeType() == FluxNodeType.PLUG) {
            statusLore.add("&7收電模式：" + (node.isDirectChargeMode() ? "&b單機 6 面直抽發電機／電容" : "&a能源網自動收電"));
        }
        if (node.isLoopWarning()) {
            statusLore.add("");
            statusLore.add("&c⚠ 同一個 Slimefun 能源網同時存在同網路 Plug 與 Point");
            statusLore.add("&c為防止原地空轉，此節點已自動暫停回流！");
        }
        placeButton(
                4,
                node.getNodeType() == FluxNodeType.PLUG ? mgr.getPlugMaterial() : mgr.getPointMaterial(),
                "&f&l" + node.getLabel(),
                statusLore,
                net != null && node.isEnabled(),
                null
        );

        // Row 3 (19 / 21 / 23 / 25): 核心單擊操作
        placeButton(
                19,
                net != null ? net.getColor().iconMaterial() : Material.ENDER_EYE,
                "&b&l切換綁定網路",
                List.of(
                        "&7目前網路：" + (net != null ? net.getColoredName() : "&c未綁定"),
                        "",
                        "&e▸ 點擊選擇要加入的無線電力網路"
                ),
                net == null,
                () -> {
                    playClickSound(viewer);
                    selectingNetwork = true;
                    pickerPage = 0;
                    setupItems();
                }
        );

        placeButton(
                21,
                node.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                node.isEnabled() ? "&a&l節點狀態：啟用中" : "&7&l節點狀態：已停用",
                List.of(
                        "&7單獨控制此節點是否參與收電／供電",
                        "",
                        canEdit ? "&e▸ 點擊切換啟用／停用" : "&8（無此節點編輯權限）"
                ),
                node.isEnabled(),
                () -> {
                    ServiceResult res = mgr.toggleNodeEnabled(viewer, node);
                    handleActionFeedback(res);
                    setupItems();
                }
        );

        int effLimit = FluxAllocationEngine.resolveEffectiveLimit(node.getTransferLimit(), mgr.getMaxTransferPerTick());
        placeButton(
                23,
                Material.REPEATER,
                "&e&l單 tick 傳輸上限",
                List.of(
                        "&7目前設定：" + (node.getTransferLimit() <= 0
                                ? "&b伺服器封頂 (" + mgr.getMaxTransferPerTick() + " J/tick)"
                                : "&b" + node.getTransferLimit() + " J/tick"),
                        "&7等效最大流量：&f" + FluxModels.formatRate(effLimit * 2.0),
                        "",
                        canEdit ? "&e▸ 點擊輪替檔位（512 → 2K → 4K → 8K → 16K → 封頂）" : "&8（無此節點編輯權限）"
                ),
                false,
                () -> {
                    ServiceResult res = mgr.cycleNodeTransferLimit(viewer, node);
                    handleActionFeedback(res);
                    setupItems();
                }
        );

        placeButton(
                25,
                Material.NAME_TAG,
                "&f&l重新命名此節點",
                List.of(
                        "&7目前名稱：&f" + node.getLabel(),
                        "&7方便於總控制台與 /flux 清單快速辨識基地用途",
                        "",
                        canEdit ? "&e▸ 點擊於聊天欄輸入新名稱" : "&8（無此節點編輯權限）"
                ),
                false,
                () -> {
                    if (!canEdit) {
                        playErrorSound(viewer);
                        sendResult(plugin, viewer, ServiceResult.noPermission());
                        return;
                    }
                    playClickSound(viewer);
                    plugin.getChatInputManager().requestInput(
                            viewer,
                            "messages.flux-prompt-node-rename",
                            "&e請於聊天欄輸入此節點的新名稱（最多 28 字，輸入 cancel 取消）：",
                            input -> {
                                ServiceResult res = mgr.renameNode(viewer, node, input);
                                sendResult(plugin, viewer, res);
                                new FluxNodeMenu(plugin, viewer, nodeBlockKey, onBack).open();
                            },
                            () -> new FluxNodeMenu(plugin, viewer, nodeBlockKey, onBack).open()
                    );
                }
        );

        // Row 4 (29 / 31 / 33): 優先級調整（兩顆獨立單擊按鈕＋中央歸零）
        placeButton(
                29,
                Material.RED_STAINED_GLASS_PANE,
                "&c&l優先級 -10",
                List.of(
                        "&7目前優先級：&e" + node.getPriority(),
                        "&7數字越大越優先收電／供電（範圍 -100 ~ +100）",
                        "",
                        canEdit ? "&e▸ 點擊降低 10 點優先級" : "&8（無權限）"
                ),
                false,
                () -> {
                    ServiceResult res = mgr.adjustNodePriority(viewer, node, -10);
                    handleActionFeedback(res);
                    setupItems();
                }
        );

        placeButton(
                31,
                Material.COMPARATOR,
                "&6&l目前優先級：&e" + node.getPriority(),
                List.of(
                        "&7高優先級節點在電量不足時會優先拿滿，",
                        "&7同優先級節點則按需求比例公平分攤。",
                        "",
                        canEdit ? "&e▸ 點擊重設為預設值 0" : "&8（唯讀）"
                ),
                false,
                () -> {
                    if (node.getPriority() != 0) {
                        ServiceResult res = mgr.adjustNodePriority(viewer, node, -node.getPriority());
                        handleActionFeedback(res);
                        setupItems();
                    }
                }
        );

        placeButton(
                33,
                Material.LIME_STAINED_GLASS_PANE,
                "&a&l優先級 +10",
                List.of(
                        "&7目前優先級：&e" + node.getPriority(),
                        "&7數字越大越優先收電／供電（範圍 -100 ~ +100）",
                        "",
                        canEdit ? "&e▸ 點擊提高 10 點優先級" : "&8（無權限）"
                ),
                false,
                () -> {
                    ServiceResult res = mgr.adjustNodePriority(viewer, node, 10);
                    handleActionFeedback(res);
                    setupItems();
                }
        );

        // 底排：解綁＋返回／關閉
        if (net != null && canEdit) {
            placeButton(48, Material.SHEARS, "&e&l解除網路綁定",
                    List.of("&7將此節點移出目前網路並暫停運作"), false, () -> {
                        ServiceResult res = mgr.unbindNode(viewer, node.getBlockKey());
                        handleActionFeedback(res);
                        setupItems();
                    });
        }

        if (onBack != null) {
            placeButton(49, Material.ARROW, "&7&l返回上一頁", List.of("&7回到通量總控制台"), false, () -> {
                playClickSound(viewer);
                onBack.run();
            });
        }
        placeButton(53, Material.BARRIER, "&c&l關閉介面", List.of(), false, viewer::closeInventory);
    }

    private void renderNetworkPicker(FluxEnergyManager mgr, FluxNode node) {
        placeButton(4, Material.ENDER_EYE, "&b&l選擇要綁定的無線電力網路",
                List.of("&7點擊下方任一可用網路即可綁定", "&7密碼保護網路需於聊天欄驗證一次密碼"), true, null);

        List<FluxNetwork> candidates = mgr.getBindableNetworksForNode(viewer, node.getNodeType());
        int totalPages = Math.max(1, (int) Math.ceil(candidates.size() / (double) PICKER_SLOTS.length));
        if (pickerPage >= totalPages) {
            pickerPage = totalPages - 1;
        }

        if (candidates.isEmpty()) {
            placeButton(31, Material.PAPER, "&7目前沒有可綁定的無線電力網路",
                    List.of("&7請先放置並右鍵「通量總控制台」建立你的網路"), false, null);
        } else {
            int start = pickerPage * PICKER_SLOTS.length;
            for (int i = 0; i < PICKER_SLOTS.length && (start + i) < candidates.size(); i++) {
                FluxNetwork candidate = candidates.get(start + i);
                boolean selected = candidate.getNetworkId().equals(node.getNetworkId());
                boolean alreadyHasAccess = mgr.canAccessNetwork(viewer, candidate);
                boolean needsPassword = !alreadyHasAccess && candidate.getAccessMode() == FluxAccessMode.PASSWORD;
                NetworkRuntimeState state = mgr.evaluateRuntimeState(candidate);

                List<String> lore = new ArrayList<>();
                lore.add("&7擁有者：&f" + candidate.getOwnerName());
                lore.add("&7權限：" + candidate.getAccessMode().badge() + " &8｜ &7狀態：" + state.badge());
                lore.add("&7緩衝電量：&b" + FluxModels.formatEnergy(candidate.getBufferEnergy()));
                lore.add("");
                if (selected) {
                    lore.add("&a✔ 目前已綁定此網路");
                } else if (needsPassword) {
                    lore.add("&e▸ 點擊輸入密碼並驗證綁定");
                } else {
                    lore.add("&e▸ 點擊立即綁定至此網路");
                }

                placeButton(
                        PICKER_SLOTS[i],
                        candidate.getColor().iconMaterial(),
                        candidate.getColoredName() + (selected ? " &a[目前]" : ""),
                        lore,
                        selected,
                        () -> {
                            if (needsPassword) {
                                playClickSound(viewer);
                                plugin.getChatInputManager().requestInput(
                                        viewer,
                                        "messages.flux-prompt-join-password",
                                        "&e請於聊天欄輸入網路「" + candidate.getName() + "」的加入密碼（輸入 cancel 取消）：",
                                        input -> {
                                            ServiceResult res = mgr.bindNodeToNetwork(viewer, node, candidate.getNetworkId(), input);
                                            sendResult(plugin, viewer, res);
                                            new FluxNodeMenu(plugin, viewer, nodeBlockKey, onBack).open();
                                        },
                                        () -> new FluxNodeMenu(plugin, viewer, nodeBlockKey, onBack).open()
                                );
                            } else {
                                ServiceResult res = mgr.bindNodeToNetwork(viewer, node, candidate.getNetworkId(), null);
                                handleActionFeedback(res);
                                selectingNetwork = false;
                                setupItems();
                            }
                        }
                );
            }
        }

        if (pickerPage > 0) {
            placeButton(48, Material.ARROW, "&e« 上一頁", List.of(), false, () -> {
                playClickSound(viewer);
                pickerPage--;
                setupItems();
            });
        }
        placeButton(49, Material.ARROW, "&7&l返回節點設定", List.of(), false, () -> {
            playClickSound(viewer);
            selectingNetwork = false;
            setupItems();
        });
        if (pickerPage + 1 < totalPages) {
            placeButton(50, Material.ARROW, "&e下一頁 »", List.of(), false, () -> {
                playClickSound(viewer);
                pickerPage++;
                setupItems();
            });
        }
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
