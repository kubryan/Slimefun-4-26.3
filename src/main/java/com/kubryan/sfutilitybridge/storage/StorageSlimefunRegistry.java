package com.kubryan.sfutilitybridge.storage;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.events.PlayerRightClickEvent;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockBreakHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockPlaceHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.ItemUseHandler;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun4.implementation.items.SimpleSlimefunItem;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

/**
 * 簡易儲物網路（仿 Tom's Simple Storage）Slimefun 分類與 7 種方塊／道具註冊器。
 * <ul>
 *     <li>容器連接方塊 ({@link StorageNodeType#CONNECTOR_ID})</li>
 *     <li>庫存線纜 ({@link StorageNodeType#CABLE_ID})</li>
 *     <li>無線網路收發器 ({@link StorageNodeType#WIRELESS_TRANSCEIVER_ID})</li>
 *     <li>儲存終端 ({@link StorageNodeType#STORAGE_TERMINAL_ID})</li>
 *     <li>合成終端 ({@link StorageNodeType#CRAFTING_TERMINAL_ID})</li>
 *     <li>無線儲存終端 ({@link StorageNodeType#WIRELESS_STORAGE_TERMINAL_ID})</li>
 *     <li>無線合成終端 ({@link StorageNodeType#WIRELESS_CRAFTING_TERMINAL_ID})</li>
 * </ul>
 */
public class StorageSlimefunRegistry {

    private final SFUtilityBridge plugin;
    private final StorageNetworkManager networkManager;

    public StorageSlimefunRegistry(SFUtilityBridge plugin, StorageNetworkManager networkManager) {
        this.plugin = plugin;
        this.networkManager = networkManager;
    }

    public void register() {
        ItemGroup storageGroup = com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry.SfuSubCategory.STORAGE
        );

        SlimefunItemStack connectorItem = new SlimefunItemStack(
                StorageNodeType.CONNECTOR_ID,
                Material.LODESTONE,
                "&6&l容器連接方塊",
                "&7簡易儲物網路核心（免電力）",
                "&7自動串連周圍相鄰的原版箱子、木桶與界伏盒",
                "&7（排除熔爐、漏斗等功能性方塊）",
                "",
                "&e▸ 右鍵查看已連接容器數與容量狀態"
        );

        SlimefunItemStack cableItem = new SlimefunItemStack(
                StorageNodeType.CABLE_ID,
                Material.WAXED_COPPER_GRATE,
                "&e&l庫存線纜",
                "&7用於延伸連接「容器連接方塊」",
                "&7可串連遠處的箱子、終端機與無線收發器",
                "",
                "&e▸ 免電力，擺放相鄰即可自動連通"
        );

        SlimefunItemStack transceiverItem = new SlimefunItemStack(
                StorageNodeType.WIRELESS_TRANSCEIVER_ID,
                Material.BEACON,
                "&b&l無線網路收發器",
                "&7無線終端專用訊號基站（免電力）",
                "&7必須與「容器連接方塊」相鄰或透過線纜連通",
                "&7使用無線終端遠端開啟時，須確保所在區塊保持加載",
                "",
                "&e▸ 手持無線終端按 &fShift + 右鍵 &e即可綁定"
        );

        SlimefunItemStack storageTerminalItem = new SlimefunItemStack(
                StorageNodeType.STORAGE_TERMINAL_ID,
                Material.SMITHING_TABLE,
                "&a&l儲存終端",
                "&7與「容器連接方塊」相連（直接或透過線纜）即可開啟",
                "&7提供統一存取、搜尋、排序與一鍵存入背包功能",
                "",
                "&e▸ 右鍵開啟儲存終端（支援 Java 與基岩版）"
        );
        StorageTerminalDisplayManager.applyItemModel(storageTerminalItem, StorageTerminalDisplayManager.MODEL_STORAGE_TERMINAL);

        SlimefunItemStack craftingTerminalItem = new SlimefunItemStack(
                StorageNodeType.CRAFTING_TERMINAL_ID,
                Material.CRAFTING_TABLE,
                "&a&l合成終端",
                "&7在儲存終端基礎上額外內建 &f3×3 原版合成台",
                "&7支援從儲物網路拉料合成並自動補料",
                "",
                "&e▸ 右鍵開啟合成終端（支援 Java 與基岩版）"
        );
        StorageTerminalDisplayManager.applyItemModel(craftingTerminalItem, StorageTerminalDisplayManager.MODEL_CRAFTING_TERMINAL);

        SlimefunItemStack wirelessStorageItem = new SlimefunItemStack(
                StorageNodeType.WIRELESS_STORAGE_TERMINAL_ID,
                Material.COMPASS,
                "&b&l無線儲存終端",
                "&7手持遠端存取儲物網路（僅存取，無合成台）",
                "&7需綁定已連通「容器連接方塊」的「無線網路收發器」",
                "&8※ 開啟時須確保連接方塊與收發器所在區塊已加載",
                "",
                "&e▸ Shift + 右鍵收發器綁定 &8| &e右鍵遠端開啟"
        );
        addGlint(wirelessStorageItem);
        StorageTerminalDisplayManager.applyItemModel(wirelessStorageItem, StorageTerminalDisplayManager.MODEL_WIRELESS_STORAGE);

        SlimefunItemStack wirelessCraftingItem = new SlimefunItemStack(
                StorageNodeType.WIRELESS_CRAFTING_TERMINAL_ID,
                Material.CLOCK,
                "&d&l無線合成終端",
                "&7手持遠端存取儲物網路並內建 &f3×3 合成台",
                "&7需綁定已連通「容器連接方塊」的「無線網路收發器」",
                "&8※ 開啟時須確保連接方塊與收發器所在區塊已加載",
                "",
                "&e▸ Shift + 右鍵收發器綁定 &8| &e右鍵遠端開啟"
        );
        addGlint(wirelessCraftingItem);
        StorageTerminalDisplayManager.applyItemModel(wirelessCraftingItem, StorageTerminalDisplayManager.MODEL_WIRELESS_CRAFTING);

        // 1. 容器連接方塊
        ItemStack[] connectorRecipe = {
                new ItemStack(Material.IRON_INGOT), new ItemStack(Material.CHEST), new ItemStack(Material.IRON_INGOT),
                new ItemStack(Material.CHEST), new ItemStack(Material.ENDER_PEARL), new ItemStack(Material.CHEST),
                new ItemStack(Material.IRON_INGOT), new ItemStack(Material.HOPPER), new ItemStack(Material.IRON_INGOT)
        };
        new ConnectorBlock(storageGroup, connectorItem, RecipeType.ENHANCED_CRAFTING_TABLE, connectorRecipe)
                .register(plugin);

        // 2. 庫存線纜（一次合成 8 個）
        ItemStack[] cableRecipe = {
                new ItemStack(Material.COPPER_INGOT), new ItemStack(Material.GLASS), new ItemStack(Material.COPPER_INGOT),
                new ItemStack(Material.GLASS), new ItemStack(Material.REDSTONE), new ItemStack(Material.GLASS),
                new ItemStack(Material.COPPER_INGOT), new ItemStack(Material.GLASS), new ItemStack(Material.COPPER_INGOT)
        };
        SlimefunItemStack cableOutput = new SlimefunItemStack(cableItem, 8);
        new CableBlock(storageGroup, cableItem, RecipeType.ENHANCED_CRAFTING_TABLE, cableRecipe, cableOutput)
                .register(plugin);

        // 3. 儲存終端
        ItemStack[] storageTerminalRecipe = {
                new ItemStack(Material.OAK_PLANKS), new ItemStack(Material.GLASS_PANE), new ItemStack(Material.OAK_PLANKS),
                new ItemStack(Material.CHEST), new ItemStack(Material.COMPARATOR), new ItemStack(Material.CHEST),
                new ItemStack(Material.IRON_INGOT), new ItemStack(Material.REDSTONE), new ItemStack(Material.IRON_INGOT)
        };
        new TerminalBlock(storageGroup, storageTerminalItem, RecipeType.ENHANCED_CRAFTING_TABLE, storageTerminalRecipe, false)
                .register(plugin);

        // 4. 合成終端
        ItemStack[] craftingTerminalRecipe = {
                new ItemStack(Material.IRON_INGOT), new ItemStack(Material.CRAFTING_TABLE), new ItemStack(Material.IRON_INGOT),
                new ItemStack(Material.REDSTONE), storageTerminalItem, new ItemStack(Material.REDSTONE),
                new ItemStack(Material.IRON_INGOT), new ItemStack(Material.DIAMOND), new ItemStack(Material.IRON_INGOT)
        };
        new TerminalBlock(storageGroup, craftingTerminalItem, RecipeType.ENHANCED_CRAFTING_TABLE, craftingTerminalRecipe, true)
                .register(plugin);

        // 5. 無線網路收發器
        ItemStack[] transceiverRecipe = {
                new ItemStack(Material.GLASS), new ItemStack(Material.ENDER_EYE), new ItemStack(Material.GLASS),
                new ItemStack(Material.DIAMOND), connectorItem, new ItemStack(Material.DIAMOND),
                new ItemStack(Material.OBSIDIAN), SlimefunItems.BASIC_CIRCUIT_BOARD, new ItemStack(Material.OBSIDIAN)
        };
        new TransceiverBlock(storageGroup, transceiverItem, RecipeType.ENHANCED_CRAFTING_TABLE, transceiverRecipe)
                .register(plugin);

        // 6. 無線儲存終端（8 個最大階背包 RADIANT_BACKPACK + 中央進階電路板）
        ItemStack[] wirelessStorageRecipe = {
                SlimefunItems.RADIANT_BACKPACK, SlimefunItems.RADIANT_BACKPACK, SlimefunItems.RADIANT_BACKPACK,
                SlimefunItems.RADIANT_BACKPACK, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.RADIANT_BACKPACK,
                SlimefunItems.RADIANT_BACKPACK, SlimefunItems.RADIANT_BACKPACK, SlimefunItems.RADIANT_BACKPACK
        };
        new WirelessTerminalItem(storageGroup, wirelessStorageItem, RecipeType.ENHANCED_CRAFTING_TABLE, wirelessStorageRecipe, false)
                .register(plugin);

        // 7. 無線合成終端（四角最大階背包 + 工作台 + 2 鑽石 + 中央無線儲存終端 + 進階電路板）
        ItemStack[] wirelessCraftingRecipe = {
                SlimefunItems.RADIANT_BACKPACK, new ItemStack(Material.CRAFTING_TABLE), SlimefunItems.RADIANT_BACKPACK,
                new ItemStack(Material.DIAMOND), wirelessStorageItem, new ItemStack(Material.DIAMOND),
                SlimefunItems.RADIANT_BACKPACK, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.RADIANT_BACKPACK
        };
        new WirelessTerminalItem(storageGroup, wirelessCraftingItem, RecipeType.ENHANCED_CRAFTING_TABLE, wirelessCraftingRecipe, true)
                .register(plugin);

        // 8. 註冊已使用背包防誤吃防護監聽（攔截增強型工作台消耗帶 ID 背包）
        Bukkit.getPluginManager().registerEvents(
                new WirelessTerminalCraftGuardListener(plugin, wirelessStorageRecipe, wirelessCraftingRecipe),
                plugin
        );
    }

    private static void addGlint(SlimefunItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            item.setItemMeta(meta);
        }
    }

    // ==================== 內部 Slimefun 方塊／道具類別 ====================

    private final class ConnectorBlock extends SimpleSlimefunItem<BlockUseHandler> {

        private ConnectorBlock(ItemGroup group, SlimefunItemStack item, RecipeType recipeType, ItemStack[] recipe) {
            super(group, item, recipeType, recipe);
        }

        @Override
        public @NotNull BlockUseHandler getItemHandler() {
            return e -> {
                if (e.getPlayer().isSneaking()) {
                    return;
                }
                e.cancel();
                Optional<Block> clickedOpt = e.getClickedBlock();
                if (clickedOpt.isEmpty()) {
                    return;
                }
                Player player = e.getPlayer();
                Block block = clickedOpt.get();
                if (!networkManager.canAccessLocation(player, block.getLocation())) {
                    BaseMenu.sendConfigMessage(plugin, player, "messages.storage-no-land-permission",
                            "&c你在此領地沒有容器存取權限。");
                    return;
                }
                StorageNetworkManager.StorageNetwork net = networkManager.scanNetwork(block);
                if (net == null) {
                    return;
                }
                BaseMenu.sendConfigMessage(plugin, player, "messages.storage-connector-status",
                        "&6[容器連接方塊] &7已連接 &e%containers% &7個容器，空間使用：&a%used%&7/&f%total% &7格。",
                        s -> s.replace("%containers%", String.valueOf(net.containerCount()))
                                .replace("%used%", String.valueOf(net.usedSlots()))
                                .replace("%total%", String.valueOf(net.totalSlots())));
            };
        }
    }

    private final class CableBlock extends SimpleSlimefunItem<BlockUseHandler> {

        private CableBlock(
                ItemGroup group,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe,
                ItemStack recipeOutput
        ) {
            super(group, item, recipeType, recipe, recipeOutput);
        }

        @Override
        public @NotNull BlockUseHandler getItemHandler() {
            return e -> {
                Player player = e.getPlayer();
                if (!player.isSneaking()) {
                    return;
                }
                Optional<Block> clickedOpt = e.getClickedBlock();
                if (clickedOpt.isEmpty()) {
                    return;
                }
                // 僅空手 Shift+右鍵檢查線纜連線狀態，避免干擾玩家貼著線纜放方塊
                if (!e.getItem().getType().isAir()) {
                    return;
                }
                e.cancel();
                Block connector = networkManager.findConnectedConnector(clickedOpt.get());
                if (connector != null) {
                    BaseMenu.sendConfigMessage(plugin, player, "messages.storage-cable-connected",
                            "&a[庫存線纜] 已連通至容器連接方塊 &7(%x%, %y%, %z%)。",
                            s -> s.replace("%x%", String.valueOf(connector.getX()))
                                    .replace("%y%", String.valueOf(connector.getY()))
                                    .replace("%z%", String.valueOf(connector.getZ())));
                } else {
                    BaseMenu.sendConfigMessage(plugin, player, "messages.storage-cable-disconnected",
                            "&e[庫存線纜] 尚未連通至任何容器連接方塊。");
                }
            };
        }
    }

    private final class TerminalBlock extends SimpleSlimefunItem<BlockUseHandler> {

        private final boolean craftingMode;

        private TerminalBlock(
                ItemGroup group,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe,
                boolean craftingMode
        ) {
            super(group, item, recipeType, recipe);
            this.craftingMode = craftingMode;
            addItemHandler(new BlockPlaceHandler(false) {
                @Override
                public void onPlayerPlace(@NotNull BlockPlaceEvent e) {
                    StorageTerminalDisplayManager dm = plugin.getStorageTerminalDisplayManager();
                    if (dm != null) {
                        dm.onTerminalPlaced(e.getBlockPlaced(), craftingMode, e.getPlayer().getFacing().getOppositeFace());
                    }
                }
            });
            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent e, @NotNull ItemStack itemStack, @NotNull java.util.List<ItemStack> drops) {
                    StorageTerminalDisplayManager dm = plugin.getStorageTerminalDisplayManager();
                    if (dm != null) {
                        dm.removeDisplay(e.getBlock());
                    }
                }
            });
        }

        @Override
        public @NotNull BlockUseHandler getItemHandler() {
            return e -> {
                if (e.getPlayer().isSneaking()) {
                    // 阻擋開啟底層鍛造台／合成台的原版介面，同時保留貼牆放方塊與工具使用
                    e.setUseBlock(Event.Result.DENY);
                    return;
                }
                e.cancel();
                Optional<Block> clickedOpt = e.getClickedBlock();
                if (clickedOpt.isEmpty()) {
                    return;
                }
                StorageTerminalDisplayManager dm = plugin.getStorageTerminalDisplayManager();
                if (dm != null) {
                    dm.ensureDisplayForBlock(clickedOpt.get(), craftingMode, e.getPlayer());
                }
                networkManager.openBlockTerminal(e.getPlayer(), clickedOpt.get(), craftingMode);
            };
        }
    }

    private final class TransceiverBlock extends SimpleSlimefunItem<BlockUseHandler> {

        private TransceiverBlock(ItemGroup group, SlimefunItemStack item, RecipeType recipeType, ItemStack[] recipe) {
            super(group, item, recipeType, recipe);
        }

        @Override
        public @NotNull BlockUseHandler getItemHandler() {
            return e -> {
                Optional<Block> clickedOpt = e.getClickedBlock();
                if (clickedOpt.isEmpty()) {
                    return;
                }
                Player player = e.getPlayer();
                Block block = clickedOpt.get();
                // 若玩家手持無線終端並按住 Shift，改交由綁定處理（避免未觸發 ItemUseHandler 時漏綁）
                SlimefunItem heldSf = SlimefunItem.getByItem(e.getItem());
                if (player.isSneaking()) {
                    if (heldSf != null
                            && (StorageNodeType.WIRELESS_STORAGE_TERMINAL_ID.equals(heldSf.getId())
                            || StorageNodeType.WIRELESS_CRAFTING_TERMINAL_ID.equals(heldSf.getId()))) {
                        e.cancel();
                        networkManager.bindWirelessTerminal(player, e.getItem(), block);
                    }
                    // 蹲下且非手持無線終端時僅阻擋開啟原版烽火台介面，保留貼著收發器放方塊或用扳手拆除
                    e.setUseBlock(Event.Result.DENY);
                    return;
                }
                e.cancel();

                Block connector = networkManager.findConnectedConnector(block);
                if (connector != null) {
                    BaseMenu.sendConfigMessage(plugin, player, "messages.storage-transceiver-online",
                            "&b[無線網路收發器] &a訊號正常！&7已連通至容器連接方塊 (%x%, %y%, %z%)，請手持無線終端按 &fShift+右鍵 &7進行綁定。",
                            s -> s.replace("%x%", String.valueOf(connector.getX()))
                                    .replace("%y%", String.valueOf(connector.getY()))
                                    .replace("%z%", String.valueOf(connector.getZ())));
                } else {
                    BaseMenu.sendConfigMessage(plugin, player, "messages.storage-transceiver-not-connected",
                            "&c此無線網路收發器尚未連接至「容器連接方塊」（可直接相鄰或透過庫存線纜連接）。");
                }
            };
        }
    }

    private final class WirelessTerminalItem extends SimpleSlimefunItem<ItemUseHandler> {

        private final boolean craftingMode;

        private WirelessTerminalItem(
                ItemGroup group,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe,
                boolean craftingMode
        ) {
            super(group, item, recipeType, recipe);
            this.craftingMode = craftingMode;
        }

        @Override
        public @NotNull ItemUseHandler getItemHandler() {
            return (PlayerRightClickEvent e) -> {
                e.cancel();
                // 舊版已合成的無線終端使用時自動補齊專屬手持終端模型
                StorageTerminalDisplayManager.applyItemModel(
                        e.getItem(),
                        craftingMode
                                ? StorageTerminalDisplayManager.MODEL_WIRELESS_CRAFTING
                                : StorageTerminalDisplayManager.MODEL_WIRELESS_STORAGE
                );
                Player player = e.getPlayer();
                Optional<Block> clickedOpt = e.getClickedBlock();
                if (clickedOpt.isPresent()) {
                    Block clicked = clickedOpt.get();
                    if (StorageNodeType.WIRELESS_TRANSCEIVER_ID.equals(networkManager.getSlimefunBlockId(clicked))) {
                        if (player.isSneaking()) {
                            networkManager.bindWirelessTerminal(player, e.getItem(), clicked);
                            return;
                        }
                    }
                }
                networkManager.openWirelessTerminal(player, e.getItem(), craftingMode);
            };
        }
    }
}
