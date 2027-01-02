package com.kubryan.sfutilitybridge.cableway;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.slimefun.NotPlaceableSlimefunItem;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockBreakHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.ItemUseHandler;
import io.github.thebusybiscuit.slimefun4.core.networks.energy.EnergyNetComponentType;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;

/**
 * 空中纜車 7 件套 Slimefun 物品註冊器（歸屬第 11 子分類 {@code SKY_TRANSIT}「空中交通工坊」）：
 * <ol>
 *     <li>{@code SFU_CABLEWAY_STATION}：纜車車站驅動核心（{@code EnergyNetComponent: CONSUMER}）</li>
 *     <li>{@code SFU_CABLEWAY_PYLON}：空中纜柱節點（×2）</li>
 *     <li>{@code SFU_CABLEWAY_CALL_PANEL}：月台候車終端</li>
 *     <li>{@code SFU_CABLEWAY_LINKER}：纜線架設連接器</li>
 *     <li>{@code SFU_CABLEWAY_CABLE_COIL}：高張力鋼索捲軸（×4）</li>
 *     <li>{@code SFU_CABLEWAY_GONDOLA}：觀光纜車車廂（1～4 人）</li>
 *     <li>{@code SFU_CABLEWAY_CARGO_BASKET}：貨運吊籃車廂（27 格）</li>
 * </ol>
 */
public final class CablewaySlimefunRegistry {

    private final SFUtilityBridge plugin;
    private final CablewayManager manager;

    private SlimefunItemStack coilStack;
    private SlimefunItemStack gondolaStack;
    private SlimefunItemStack cargoBasketStack;
    private boolean registered = false;

    public CablewaySlimefunRegistry(SFUtilityBridge plugin, CablewayManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public boolean isRegistered() { return registered; }

    public ItemStack createCableCoilItem(int amount) {
        ItemStack s = (coilStack != null) ? coilStack.clone() : new ItemStack(chainMaterial());
        s.setAmount(Math.max(1, amount));
        return s;
    }

    public ItemStack createGondolaItem() {
        return (gondolaStack != null) ? gondolaStack.clone() : new ItemStack(Material.MINECART);
    }

    public ItemStack createCargoBasketItem() {
        return (cargoBasketStack != null) ? cargoBasketStack.clone() : new ItemStack(Material.CHEST_MINECART);
    }

    /** 相容 Minecraft 1.21.4～26.3（26.3 起原版 CHAIN 更名為 IRON_CHAIN） */
    public static Material chainMaterial() {
        Material m = Material.matchMaterial("IRON_CHAIN");
        if (m == null) m = Material.matchMaterial("CHAIN");
        return (m != null) ? m : Material.IRON_BARS;
    }

    public void register() {
        if (registered || !manager.isFeatureEnabled()) {
            return;
        }
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                SfuGuideCategoryRegistry.SfuSubCategory.SKY_TRANSIT
        );
        Material chainMat = chainMaterial();

        // 1. 纜車車站驅動核心
        SlimefunItemStack stationItem = new SlimefunItemStack(
                CablewayModels.STATION_ID,
                Material.LODESTONE,
                "&b&l纜車車站驅動核心",
                "&7架設於月台上方鋼索高度之驅動與停靠核心",
                "&7基礎觀光完全&a免電力&7；接入 Slimefun 能源網或通量電力",
                "&7即可解鎖 &e2× 超頻高速 &7與 &627 格自動貨運排程",
                "",
                "&e▸ 用「纜線連接器」串聯車站與纜柱，再掛載車廂即可發車"
        );
        applyItemModel(stationItem, CablewayModels.MODEL_STATION);
        ItemStack[] stationRecipe = {
                SlimefunItems.DAMASCUS_STEEL_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.DAMASCUS_STEEL_INGOT,
                SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.MEDIUM_CAPACITOR, SlimefunItems.BASIC_CIRCUIT_BOARD,
                SlimefunItems.DAMASCUS_STEEL_INGOT, new ItemStack(chainMat), SlimefunItems.DAMASCUS_STEEL_INGOT
        };
        new CablewayStationBlock(group, stationItem, RecipeType.ENHANCED_CRAFTING_TABLE, stationRecipe)
                .register(plugin);

        // 2. 空中纜柱節點 (×2)
        SlimefunItemStack pylonItem = new SlimefunItemStack(
                CablewayModels.PYLON_ID,
                Material.DEEPSLATE_BRICK_WALL,
                "&7&l空中纜柱節點",
                "&7放置於塔頂用於拉長跨距（每段最高 96 格）與空中轉彎",
                "&7每條路線最多串接 20 個節點，支援自然懸鏈線與筆直鋼索",
                "",
                "&e▸ 以「纜線連接器」依序右鍵串聯即可（一次合成 2 顆）"
        );
        applyItemModel(pylonItem, CablewayModels.MODEL_PYLON);
        ItemStack[] pylonRecipe = {
                SlimefunItems.DAMASCUS_STEEL_INGOT, new ItemStack(chainMat), SlimefunItems.DAMASCUS_STEEL_INGOT,
                new ItemStack(Material.COPPER_BLOCK), new ItemStack(chainMat), new ItemStack(Material.COPPER_BLOCK),
                SlimefunItems.HARDENED_METAL_INGOT, new ItemStack(chainMat), SlimefunItems.HARDENED_METAL_INGOT
        };
        SlimefunItemStack pylonOutput = new SlimefunItemStack(pylonItem, 2);
        applyItemModel(pylonOutput, CablewayModels.MODEL_PYLON);
        new CablewaySimpleNodeBlock(group, pylonItem, RecipeType.ENHANCED_CRAFTING_TABLE, pylonRecipe, pylonOutput)
                .register(plugin);

        // 3. 月台候車終端
        SlimefunItemStack callPanelItem = new SlimefunItemStack(
                CablewayModels.CALL_PANEL_ID,
                Material.LECTERN,
                "&e&l月台候車終端",
                "&7擺放於月台地板並綁定頭頂的「車站核心」",
                "&7玩家站上月台右鍵即可一鍵叫車、共乘上車與查看即時班次",
                "&8同時作為該站乘客抵達時的安全下車著陸點",
                "",
                "&e▸ 用「纜線連接器」先右鍵頭頂車站、再右鍵此終端完成綁定"
        );
        applyItemModel(callPanelItem, CablewayModels.MODEL_CALL_PANEL);
        ItemStack[] callPanelRecipe = {
                new ItemStack(Material.GLASS), new ItemStack(Material.OAK_SIGN), new ItemStack(Material.GLASS),
                SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.HARDENED_METAL_INGOT,
                new ItemStack(Material.STONE_BUTTON), new ItemStack(Material.OAK_SIGN), new ItemStack(Material.STONE_BUTTON)
        };
        new CablewaySimpleNodeBlock(group, callPanelItem, RecipeType.ENHANCED_CRAFTING_TABLE, callPanelRecipe, callPanelItem)
                .register(plugin);

        // 4. 纜線架設連接器
        SlimefunItemStack linkerItem = new SlimefunItemStack(
                CablewayModels.LINKER_ID,
                Material.TRIPWIRE_HOOK,
                "&a&l纜線架設連接器",
                "&7用來串聯車站與纜柱架設空中纜車路線、以及綁定月台終端",
                "&f▪ 右鍵車站／纜柱 &7→ 依序加入路線節點",
                "&f▪ 蹲下+右鍵終點站 &7→ 扣除鋼索捲軸並完成建線",
                "&f▪ 蹲下+右鍵空氣 &7→ 清空目前選取草稿"
        );
        applyItemModel(linkerItem, CablewayModels.MODEL_LINKER);
        ItemStack[] linkerRecipe = {
                new ItemStack(chainMat), new ItemStack(Material.COMPASS), new ItemStack(chainMat),
                SlimefunItems.HARDENED_METAL_INGOT, SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.HARDENED_METAL_INGOT,
                new ItemStack(Material.REDSTONE), null, new ItemStack(Material.REDSTONE)
        };
        SlimefunItem linkerSf = new NotPlaceableSlimefunItem(group, linkerItem, RecipeType.ENHANCED_CRAFTING_TABLE, linkerRecipe);
        linkerSf.addItemHandler((ItemUseHandler) e -> {
            if (e.getClickedBlock().isEmpty() && e.getPlayer().isSneaking()) {
                e.cancel();
                manager.handleLinkerClear(e.getPlayer());
            }
        });
        linkerSf.register(plugin);

        // 5. 高張力鋼索捲軸 (×4)
        this.coilStack = new SlimefunItemStack(
                CablewayModels.CABLE_COIL_ID,
                chainMat,
                "&f&l高張力鋼索捲軸",
                "&7架設空中纜線專用鋼索（每 16 格跨距消耗 1 捲）",
                "&7拆除路線時所有消耗之鋼索捲軸皆會&a全額無損退還"
        );
        applyItemModel(coilStack, CablewayModels.MODEL_CABLE_COIL);
        ItemStack[] coilRecipe = {
                new ItemStack(Material.IRON_INGOT), new ItemStack(chainMat), new ItemStack(Material.IRON_INGOT),
                new ItemStack(chainMat), SlimefunItems.STEEL_INGOT, new ItemStack(chainMat),
                new ItemStack(Material.IRON_INGOT), new ItemStack(chainMat), new ItemStack(Material.IRON_INGOT)
        };
        SlimefunItemStack coilOutput = new SlimefunItemStack(coilStack, 4);
        applyItemModel(coilOutput, CablewayModels.MODEL_CABLE_COIL);
        new NotPlaceableSlimefunItem(group, coilStack, RecipeType.ENHANCED_CRAFTING_TABLE, coilRecipe, coilOutput)
                .register(plugin);

        // 6. 觀光纜車車廂
        this.gondolaStack = new SlimefunItemStack(
                CablewayModels.GONDOLA_ITEM_ID,
                Material.MINECART,
                "&b&l觀光纜車車廂 &7(1～4 人共乘)",
                "&7手持右鍵已建好的車站或月台終端即可掛載上線",
                "&7支援 4 套免費主題外觀、進站報站與路線觀光 BGM",
                "&8卸載或拆除路線時 100% 無損退回背包"
        );
        applyItemModel(gondolaStack, CablewayModels.MODEL_GONDOLA_ITEM);
        ItemStack[] gondolaRecipe = {
                new ItemStack(Material.GLASS), new ItemStack(chainMat), new ItemStack(Material.GLASS),
                SlimefunItems.DAMASCUS_STEEL_INGOT, new ItemStack(Material.OAK_BOAT), SlimefunItems.DAMASCUS_STEEL_INGOT,
                new ItemStack(Material.GLASS), new ItemStack(chainMat), new ItemStack(Material.GLASS)
        };
        SlimefunItem gondolaSf = new NotPlaceableSlimefunItem(group, gondolaStack, RecipeType.ENHANCED_CRAFTING_TABLE, gondolaRecipe);
        gondolaSf.addItemHandler(buildPreventVanillaVehiclePlaceHandler());
        gondolaSf.register(plugin);

        // 7. 貨運吊籃車廂
        this.cargoBasketStack = new SlimefunItemStack(
                CablewayModels.CARGO_BASKET_ITEM_ID,
                Material.CHEST_MINECART,
                "&6&l貨運吊籃車廂 &7(27 格自動裝卸)",
                "&7手持右鍵已建好的車站或月台終端即可掛載上線",
                "&7自動對接起終點相鄰箱子／簡易儲物網路，中途 0 區塊加載",
                "&8卸載或拆除路線時 100% 無損退回吊籃與所有貨物"
        );
        applyItemModel(cargoBasketStack, CablewayModels.MODEL_CARGO_BASKET_ITEM);
        ItemStack[] cargoRecipe = {
                new ItemStack(Material.BARREL), new ItemStack(chainMat), new ItemStack(Material.BARREL),
                SlimefunItems.DAMASCUS_STEEL_INGOT, SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.DAMASCUS_STEEL_INGOT,
                new ItemStack(Material.HOPPER), new ItemStack(chainMat), new ItemStack(Material.HOPPER)
        };
        SlimefunItem cargoSf = new NotPlaceableSlimefunItem(group, cargoBasketStack, RecipeType.ENHANCED_CRAFTING_TABLE, cargoRecipe);
        cargoSf.addItemHandler(buildPreventVanillaVehiclePlaceHandler());
        cargoSf.register(plugin);

        registered = true;
    }

    private final class CablewayStationBlock extends SlimefunItem implements EnergyNetComponent {

        private CablewayStationBlock(ItemGroup group, SlimefunItemStack item, RecipeType rt, ItemStack[] recipe) {
            super(group, item, rt, recipe);
            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent e, @NotNull ItemStack itemStack, @NotNull List<ItemStack> drops) {
                    if (!manager.canBreakCablewayBlock(e.getPlayer(), e.getBlock())) {
                        e.setCancelled(true);
                        return;
                    }
                    manager.handleBlockBroken(e.getBlock(), e.getPlayer());
                }
            });
            addItemHandler((BlockUseHandler) e -> {
                Optional<Block> clicked = e.getClickedBlock();
                if (clicked.isEmpty()) return;
                // 蹲下右鍵且未手持纜線連接器時，放行讓玩家可在車站旁貼放箱子／漏斗／通量點／電纜
                if (e.getPlayer().isSneaking() && !isHoldingLinker(e.getPlayer())) {
                    return;
                }
                e.cancel();
                manager.handleStationOrPanelInteract(e.getPlayer(), clicked.get());
            });
        }

        @Override
        public @NotNull EnergyNetComponentType getEnergyComponentType() {
            return EnergyNetComponentType.CONSUMER;
        }

        @Override
        public int getCapacity() {
            return 16_384;
        }
    }

    private final class CablewaySimpleNodeBlock extends SlimefunItem {

        private CablewaySimpleNodeBlock(
                ItemGroup group,
                SlimefunItemStack item,
                RecipeType rt,
                ItemStack[] recipe,
                SlimefunItemStack output
        ) {
            super(group, item, rt, recipe, output);
            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent e, @NotNull ItemStack itemStack, @NotNull List<ItemStack> drops) {
                    if (!manager.canBreakCablewayBlock(e.getPlayer(), e.getBlock())) {
                        e.setCancelled(true);
                        return;
                    }
                    manager.handleBlockBroken(e.getBlock(), e.getPlayer());
                }
            });
            addItemHandler((BlockUseHandler) e -> {
                Optional<Block> clicked = e.getClickedBlock();
                if (clicked.isEmpty()) return;
                if (e.getPlayer().isSneaking() && !isHoldingLinker(e.getPlayer())) {
                    return;
                }
                e.cancel();
                manager.handleStationOrPanelInteract(e.getPlayer(), clicked.get());
            });
        }
    }

    private static ItemUseHandler buildPreventVanillaVehiclePlaceHandler() {
        return e -> {
            // 若右鍵的不是 Slimefun 方塊（如原版鐵軌、地面），直接攔截防止礦車車廂被當成原版礦車放出去
            if (e.getClickedBlock().map(b -> !BlockStorage.hasBlockInfo(b)).orElse(true)) {
                e.cancel();
            }
        };
    }

    private static boolean isHoldingLinker(org.bukkit.entity.Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        SlimefunItem sf = SlimefunItem.getByItem(hand);
        return sf != null && CablewayModels.LINKER_ID.equals(sf.getId());
    }

    private static void applyItemModel(ItemStack stack, String modelPath) {
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("sfutilitybridge", modelPath));
            stack.setItemMeta(meta);
        }
    }
}
