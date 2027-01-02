package com.kubryan.sfutilitybridge.elevator;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.cableway.CablewaySlimefunRegistry;
import com.kubryan.sfutilitybridge.slimefun.NotPlaceableSlimefunItem;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockBreakHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockPlaceHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.ItemUseHandler;
import io.github.thebusybiscuit.slimefun4.core.networks.energy.EnergyNetComponentType;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;

/**
 * 平滑實體電梯 4 件套 Slimefun 物品註冊器（掛入 {@code SfuSubCategory.SKY_TRANSIT}）：
 * <ol>
 *     <li>{@code SFU_ELEVATOR_PULLEY}：電梯捲揚機主機（實作 {@code EnergyNetComponent: CONSUMER}，免電基礎速＋接電 2× 超頻）</li>
 *     <li>{@code SFU_ELEVATOR_CALL_PANEL}：樓層呼叫面板（實心方塊，雙端點擊皆穩固）</li>
 *     <li>{@code SFU_ELEVATOR_CABIN_KIT}：轎廂主題套件（解鎖並切換 3 款主題轎廂）</li>
 *     <li>{@code SFU_ELEVATOR_WRENCH}：電梯調校扳手（綁定樓層、重設出口、檢視井道與開啟管理面板）</li>
 * </ol>
 */
public final class ElevatorSlimefunRegistry {

    private final SFUtilityBridge plugin;
    private final ElevatorManager manager;
    private boolean registered = false;

    public ElevatorSlimefunRegistry(SFUtilityBridge plugin, ElevatorManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public boolean isRegistered() {
        return registered;
    }

    public void register() {
        if (registered || !manager.isFeatureEnabled()) {
            return;
        }
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                SfuGuideCategoryRegistry.SfuSubCategory.SKY_TRANSIT
        );
        Material chainMat = CablewaySlimefunRegistry.chainMaterial();
        Material pulleyMat = resolveMaterial("CRAFTER", Material.IRON_BLOCK);
        Material panelMat = resolveMaterial("WAXED_CHISELED_COPPER", Material.CUT_COPPER);
        Material kitMat = resolveMaterial("COPPER_DOOR", Material.COPPER_INGOT);

        // 1. 電梯捲揚機主機（EnergyNetComponent CONSUMER）
        SlimefunItemStack pulleyItem = new SlimefunItemStack(
                ElevatorModels.PULLEY_ID,
                pulleyMat,
                "&b&l電梯捲揚機主機",
                "&7放置於電梯井最頂部中央，建立平滑實體電梯主控核心",
                "&7免電力可正常運作（基礎 4 格/秒）；接入 Slimefun 電網或",
                "&7相鄰放置 &c通量輸出點 (SFU_FLUX_POINT) &7即可升級 &e2× 超頻高速",
                "",
                "&e▸ 支援 3×3（4 人）與 2×2（2 人）規格，內外雙滑門同步開關"
        );
        applyOptionalItemModel(pulleyItem, ElevatorModels.MODEL_PULLEY);
        ItemStack[] pulleyRecipe = {
                new ItemStack(Material.IRON_BLOCK), new ItemStack(chainMat), new ItemStack(Material.IRON_BLOCK),
                SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.REINFORCED_ALLOY_INGOT,
                new ItemStack(Material.REDSTONE_BLOCK), new ItemStack(chainMat), new ItemStack(Material.REDSTONE_BLOCK)
        };
        new ElevatorPulleyBlock(group, pulleyItem, RecipeType.ENHANCED_CRAFTING_TABLE, pulleyRecipe)
                .register(plugin);

        // 2. 樓層呼叫面板
        SlimefunItemStack panelItem = new SlimefunItemStack(
                ElevatorModels.CALL_PANEL_ID,
                panelMat,
                "&e&l樓層呼叫面板",
                "&7嵌入各樓層電梯門旁壁面，點擊開啟樓層選擇與一鍵叫梯",
                "&7使用「&a電梯調校扳手&7」先點擊頂部捲揚機、再點擊此面板完成綁定",
                "&8系統自動偵測前方安全出口落腳點與開門朝向（可隨時重設）"
        );
        applyOptionalItemModel(panelItem, ElevatorModels.MODEL_CALL_PANEL);
        ItemStack[] panelRecipe = {
                new ItemStack(Material.POLISHED_DEEPSLATE), new ItemStack(Material.GLASS_PANE), new ItemStack(Material.POLISHED_DEEPSLATE),
                new ItemStack(Material.COPPER_INGOT), new ItemStack(Material.STONE_BUTTON), new ItemStack(Material.COPPER_INGOT),
                new ItemStack(Material.POLISHED_DEEPSLATE), new ItemStack(Material.REDSTONE), new ItemStack(Material.POLISHED_DEEPSLATE)
        };
        new ElevatorCallPanelBlock(group, panelItem, RecipeType.ENHANCED_CRAFTING_TABLE, panelRecipe)
                .register(plugin);

        // 3. 轎廂主題套件
        SlimefunItemStack kitItem = new SlimefunItemStack(
                ElevatorModels.CABIN_KIT_ID,
                kitMat,
                "&d&l轎廂主題套件",
                "&7用於為實體電梯解鎖並切換 3 款精選主題轎廂外觀：",
                "&8▪ &6胡桃木黃銅古典梯 &8（初始解鎖）",
                "&8▪ &b全景玻璃現代觀光梯 &8｜ &c切製銅工業貨梯",
                "",
                "&e▸ 首次解鎖新主題消耗 1 個套件，解鎖後該電梯永久免費切換！"
        );
        applyOptionalItemModel(kitItem, ElevatorModels.MODEL_CABIN_KIT);
        ItemStack[] kitRecipe = {
                new ItemStack(Material.DARK_OAK_PLANKS), new ItemStack(Material.GLASS), new ItemStack(Material.DARK_OAK_PLANKS),
                new ItemStack(Material.COPPER_INGOT), new ItemStack(Material.IRON_INGOT), new ItemStack(Material.COPPER_INGOT),
                new ItemStack(Material.DARK_OAK_PLANKS), new ItemStack(Material.LANTERN), new ItemStack(Material.DARK_OAK_PLANKS)
        };
        new NotPlaceableSlimefunItem(group, kitItem, RecipeType.ENHANCED_CRAFTING_TABLE, kitRecipe)
                .register(plugin);

        // 4. 電梯調校扳手
        SlimefunItemStack wrenchItem = new SlimefunItemStack(
                ElevatorModels.WRENCH_ID,
                Material.IRON_HOE,
                "&a&l電梯調校扳手",
                "&7綁定電梯捲揚機與各樓層呼叫面板、預覽井道淨空與管理設定",
                "&f▪ 點擊捲揚機 &7→ 選取目標電梯（並顯示粒子井道框線）",
                "&f▪ 再點擊樓層面板 &7→ 將該樓層綁定至已選電梯",
                "&f▪ 點擊空氣 &7→ 清除目前選取狀態（雙端免潛行鍵操作）"
        );
        applyOptionalItemModel(wrenchItem, ElevatorModels.MODEL_WRENCH);
        ItemStack[] wrenchRecipe = {
                null, new ItemStack(Material.COPPER_INGOT), new ItemStack(Material.IRON_INGOT),
                null, new ItemStack(Material.REDSTONE), new ItemStack(Material.COPPER_INGOT),
                new ItemStack(Material.IRON_INGOT), null, null
        };
        SlimefunItem wrenchSf = new NotPlaceableSlimefunItem(group, wrenchItem, RecipeType.ENHANCED_CRAFTING_TABLE, wrenchRecipe);
        wrenchSf.addItemHandler((ItemUseHandler) e -> {
            if (e.getClickedBlock().isEmpty()) {
                e.cancel();
                manager.handleWrenchAirUse(e.getPlayer());
            }
        });
        wrenchSf.register(plugin);

        registered = true;
    }

    private final class ElevatorPulleyBlock extends SlimefunItem implements EnergyNetComponent {

        private ElevatorPulleyBlock(ItemGroup group, SlimefunItemStack item, RecipeType rt, ItemStack[] recipe) {
            super(group, item, rt, recipe);
            addItemHandler(new BlockPlaceHandler(false) {
                @Override
                public void onPlayerPlace(@NotNull BlockPlaceEvent e) {
                    if (!manager.handlePulleyPlaced(e.getPlayer(), e.getBlockPlaced())) {
                        e.setCancelled(true);
                    }
                }
            });
            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent e, @NotNull ItemStack itemStack, @NotNull List<ItemStack> drops) {
                    if (!manager.canBreakElevatorBlock(e.getPlayer(), e.getBlock())) {
                        e.setCancelled(true);
                        return;
                    }
                    manager.handlePulleyBroken(e.getBlock(), e.getPlayer());
                }
            });
            addItemHandler((BlockUseHandler) e -> {
                Optional<Block> clicked = e.getClickedBlock();
                if (clicked.isEmpty()) return;
                // 蹲下且未持電梯工具時放行，方便在捲揚機 6 面貼放 SFU_FLUX_POINT／電纜／方塊
                if (e.getPlayer().isSneaking() && !isHoldingElevatorTool(e.getPlayer())) {
                    return;
                }
                e.cancel();
                manager.handlePulleyInteract(e.getPlayer(), clicked.get());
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

    private final class ElevatorCallPanelBlock extends SlimefunItem {

        private ElevatorCallPanelBlock(ItemGroup group, SlimefunItemStack item, RecipeType rt, ItemStack[] recipe) {
            super(group, item, rt, recipe);
            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent e, @NotNull ItemStack itemStack, @NotNull List<ItemStack> drops) {
                    if (!manager.canBreakElevatorBlock(e.getPlayer(), e.getBlock())) {
                        e.setCancelled(true);
                        return;
                    }
                    manager.handlePanelBroken(e.getBlock(), e.getPlayer());
                }
            });
            addItemHandler((BlockUseHandler) e -> {
                Optional<Block> clicked = e.getClickedBlock();
                if (clicked.isEmpty()) return;
                if (e.getPlayer().isSneaking() && !isHoldingElevatorTool(e.getPlayer())) {
                    return;
                }
                e.cancel();
                manager.handlePanelInteract(e.getPlayer(), clicked.get());
            });
        }
    }

    public static boolean isHoldingWrench(Player player) {
        SlimefunItem sf = SlimefunItem.getByItem(player.getInventory().getItemInMainHand());
        return sf != null && ElevatorModels.WRENCH_ID.equals(sf.getId());
    }

    public static boolean isHoldingCabinKit(Player player) {
        SlimefunItem sf = SlimefunItem.getByItem(player.getInventory().getItemInMainHand());
        return sf != null && ElevatorModels.CABIN_KIT_ID.equals(sf.getId());
    }

    private static boolean isHoldingElevatorTool(Player player) {
        return isHoldingWrench(player) || isHoldingCabinKit(player);
    }

    private void applyOptionalItemModel(ItemStack stack, String modelPath) {
        if (!manager.isUse3dPackModels()) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("sfutilitybridge", modelPath));
            stack.setItemMeta(meta);
        }
    }

    private static Material resolveMaterial(String name, Material fallback) {
        Material m = Material.matchMaterial(name);
        return (m != null) ? m : fallback;
    }
}
