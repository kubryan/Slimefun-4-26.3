package com.kubryan.sfutilitybridge.crusher;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingUpgradeType;
import com.kubryan.sfutilitybridge.multiblock.AbstractSFUMultiblock;
import com.kubryan.sfutilitybridge.multiblock.MultiblockStructure;
import com.kubryan.sfutilitybridge.multiblock.MultiblockValidator;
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
import io.github.thebusybiscuit.slimefun4.core.networks.energy.EnergyNetComponentType;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * 巨型雙齒輪粉碎磨坊 Slimefun 註冊器（歸屬第 13 子分類 {@code HEAVY_INDUSTRY}「重工實景工廠」）：
 * <ul>
 *     <li>{@code SFU_CRUSHING_MILL_CORE}：5×5×4 中央驅動核心（實作 {@link EnergyNetComponent} CONSUMER, 8192 J）。</li>
 *     <li>{@code SFU_CRUSHER_OVERCLOCK}：⚡ 超頻液壓驅動軸（批次 4→12、轉速 1.8×、耗電 ×2.0）。</li>
 *     <li>{@code SFU_CRUSHER_FORTUNE}：🍀 精選磁力分選芯（礦業主線＆礦塊高機率暴擊額外礦粉、耗電 ×1.25）。</li>
 *     <li>{@code SFU_CRUSHER_SMELTER}：🔥 高溫電弧燒結模塊（礦粉自動熱熔成金屬錠：鐵/4K金/黏液銅/錫銀鉛鋁鋅鎂、耗電 ×1.4）。</li>
 *     <li>{@code SFU_CRUSHING_MILL_RIG}：自動註冊至 {@code /ponder} 3D 逐格組裝教學之 5×5×4 多方塊藍圖。</li>
 * </ul>
 */
public final class CrushingMillSlimefunRegistry {

    private final SFUtilityBridge plugin;
    private final CrushingMillManager manager;

    private CrushingCoreBlock coreBlock;
    private SlimefunItemStack overclockStack;
    private SlimefunItemStack fortuneStack;
    private SlimefunItemStack smelterStack;
    private boolean registered = false;

    public CrushingMillSlimefunRegistry(SFUtilityBridge plugin, CrushingMillManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public boolean isRegistered() { return registered; }

    public @Nullable ItemStack createUpgradeItem(CrushingUpgradeType type) {
        if (type == CrushingUpgradeType.OVERCLOCK && overclockStack != null) return overclockStack.clone();
        if (type == CrushingUpgradeType.FORTUNE && fortuneStack != null) return fortuneStack.clone();
        if (type == CrushingUpgradeType.SMELTER && smelterStack != null) return smelterStack.clone();
        return null;
    }

    public int getCharge(Location loc) {
        if (coreBlock == null || loc == null) return 0;
        try {
            return coreBlock.getCharge(loc);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public void removeCharge(Location loc, int amount) {
        if (coreBlock == null || loc == null || amount <= 0) return;
        try {
            coreBlock.removeCharge(loc, amount);
        } catch (Throwable ignored) {
        }
    }

    public void register() {
        if (registered || !manager.isFeatureEnabled()) {
            return;
        }
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                SfuGuideCategoryRegistry.SfuSubCategory.HEAVY_INDUSTRY
        );

        // 1. 3 款可替換升級模組（純 Slimefun4 本體中後期材料，拆機 100% 無損退還）
        this.overclockStack = new SlimefunItemStack(
                CrushingMillModels.UPGRADE_OVERCLOCK_ID,
                Material.PISTON,
                "&e&l⚡ 超頻液壓驅動軸",
                "&7巨型雙齒輪粉碎磨坊專屬升級模組（可插於控制台升級槽）",
                "&a✦ 單週期處理批次 &f4 → 12 &a（速度 3×）",
                "&b✦ 巨齒輪視覺旋轉角速度 &f×1.8",
                "&c▪ 耗電倍率：×2.0",
                "&8拆機或卸下時 100% 無損退還"
        );
        new NotPlaceableSlimefunItem(group, overclockStack, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.REINFORCED_ALLOY_INGOT,
                SlimefunItems.ADVANCED_CIRCUIT_BOARD, new ItemStack(Material.PISTON), SlimefunItems.ADVANCED_CIRCUIT_BOARD,
                SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.REINFORCED_ALLOY_INGOT
        }).register(plugin);

        this.fortuneStack = new SlimefunItemStack(
                CrushingMillModels.UPGRADE_FORTUNE_ID,
                Material.COMPASS,
                "&a&l🍀 精選磁力分選芯",
                "&7巨型雙齒輪粉碎磨坊專屬升級模組（可插於控制台升級槽）",
                "&a✦ 礦業主線（原版礦／粗礦／篩礦／一條龍／OreChunks）",
                "&a  高機率暴擊額外 +1 礦粉（終局稀有擴充維持原版 1:1 防失衡）",
                "&c▪ 耗電倍率：×1.25",
                "&8拆機或卸下時 100% 無損退還"
        );
        new NotPlaceableSlimefunItem(group, fortuneStack, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRO_MAGNET, SlimefunItems.REINFORCED_ALLOY_INGOT,
                SlimefunItems.CARBON_CHUNK, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.CARBON_CHUNK,
                SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRO_MAGNET, SlimefunItems.REINFORCED_ALLOY_INGOT
        }).register(plugin);

        this.smelterStack = new SlimefunItemStack(
                CrushingMillModels.UPGRADE_SMELTER_ID,
                Material.BLAST_FURNACE,
                "&c&l🔥 高溫電弧燒結模塊",
                "&7巨型雙齒輪粉碎磨坊專屬升級模組（可插於控制台升級槽）",
                "&6✦ 將粉碎產出之金屬礦粉當場熱熔為對應金屬錠",
                "&7（鐵→原版鐵錠、金→4K金錠、銅→黏液銅錠、錫銀鉛鋁鋅鎂＋擴充粉）",
                "&c▪ 耗電倍率：×1.40",
                "&8拆機或卸下時 100% 無損退還"
        );
        new NotPlaceableSlimefunItem(group, smelterStack, RecipeType.ENHANCED_CRAFTING_TABLE, new ItemStack[]{
                SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.HEATING_COIL, SlimefunItems.REINFORCED_ALLOY_INGOT,
                SlimefunItems.HEATING_COIL, new ItemStack(Material.BLAST_FURNACE), SlimefunItems.HEATING_COIL,
                SlimefunItems.CARBON_CHUNK, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.CARBON_CHUNK
        }).register(plugin);

        // 2. 巨型雙齒輪粉碎磨坊中央驅動核心（5×5×4 多方塊中央，EnergyNetComponent CONSUMER）
        SlimefunItemStack coreStack = new SlimefunItemStack(
                CrushingMillModels.CORE_ID,
                Material.WAXED_CHISELED_COPPER,
                "&6&l⚙️ 巨型雙齒輪粉碎磨坊核心",
                "&75×5×4 巨型雙向咬合旋轉齒輪實景工廠之主驅動核心",
                "&7深度動態整合全服 Slimefun 擴充 &fORE_CRUSHER / GRIND_STONE",
                "&7支援 &e1×～5× 壓縮圓石&7分批連破、實景投料與 &fNetworks / SlimeAE",
                "&7內建 4 套免費跨風格外觀：工業／奧術／和風／未來科技",
                "&8蓄電容量：8,192 J（直連能源網與通量輸出點；相容 SlimeHUD）",
                "",
                "&e▸ 依 /ponder 蓋好 5×5×4 機座後右鍵核心開啟控制台"
        );
        applyItemModel(coreStack, "modular/controller_crusher");
        this.coreBlock = new CrushingCoreBlock(
                group,
                coreStack,
                RecipeType.ENHANCED_CRAFTING_TABLE,
                new ItemStack[]{
                        SlimefunItems.REINFORCED_ALLOY_INGOT, SlimefunItems.ELECTRIC_MOTOR, SlimefunItems.REINFORCED_ALLOY_INGOT,
                        SlimefunItems.STEEL_INGOT, SlimefunItems.ELECTRIC_ORE_GRINDER, SlimefunItems.STEEL_INGOT,
                        SlimefunItems.CARBON_CHUNK, SlimefunItems.ADVANCED_CIRCUIT_BOARD, SlimefunItems.CARBON_CHUNK
                }
        );
        this.coreBlock.register(plugin);

        // 3. 註冊 5×5×4 多方塊藍圖（自動接軌 /ponder 3D 教學與診斷扳手！）
        MultiblockStructure structure = CrushingMillStructure.buildMultiblockStructure();
        SlimefunItemStack rigStack = new SlimefunItemStack(
                CrushingMillModels.RIG_ID,
                Material.DEEPSLATE_BRICKS,
                "&6&l⚙️ 巨型雙齒輪粉碎磨坊 &8(5×5×4 機座藍圖)",
                "&7點擊展開查看 5×5×4 逐層建造圖與材料總表",
                "&7亦可輸入 &b/ponder &7開啟 3D 逐格動態組裝教學！",
                "&8中央 3×3 開放空間將懸浮兩顆 3.5m 反向咬合旋轉巨齒輪"
        );
        applyItemModel(rigStack, "modular/controller_crusher");
        new CrushingRigMultiblock(plugin, group, rigStack, structure).register(plugin);

        registered = true;
    }

    private static void applyItemModel(ItemStack stack, String modelPath) {
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("sfutilitybridge", modelPath));
            stack.setItemMeta(meta);
        }
    }

    private final class CrushingCoreBlock extends SlimefunItem implements EnergyNetComponent {

        private CrushingCoreBlock(
                ItemGroup itemGroup,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe
        ) {
            super(itemGroup, item, recipeType, recipe);

            addItemHandler(new BlockPlaceHandler(false) {
                @Override
                public void onPlayerPlace(@NotNull BlockPlaceEvent event) {
                    if (!manager.canPlaceCore(event.getPlayer(), event.getBlockPlaced())) {
                        event.setCancelled(true);
                        return;
                    }
                    manager.handleCorePlaced(event.getPlayer(), event.getBlockPlaced());
                }
            });

            addItemHandler(new BlockBreakHandler(false, false) {
                @Override
                public void onPlayerBreak(@NotNull BlockBreakEvent event, @NotNull ItemStack item, @NotNull List<ItemStack> drops) {
                    if (!manager.canBreakCore(event.getPlayer(), event.getBlock())) {
                        event.setCancelled(true);
                        return;
                    }
                    manager.handleCoreBroken(event.getBlock(), event.getPlayer());
                }
            });

            addItemHandler((BlockUseHandler) event -> {
                Player player = event.getPlayer();
                Optional<Block> opt = event.getClickedBlock();
                if (opt.isEmpty()) return;
                // 蹲下手持非升級方塊（如接電容、通量輸出點、箱子）放行原版放置
                if (player.isSneaking() && !manager.isUpgradeItemInHand(player)) {
                    return;
                }
                event.cancel();
                manager.handleCoreInteract(player, opt.get());
            });
        }

        @Override
        public @NotNull EnergyNetComponentType getEnergyComponentType() {
            return EnergyNetComponentType.CONSUMER;
        }

        @Override
        public int getCapacity() {
            return CrushingMillModels.ENERGY_CAPACITY;
        }
    }

    private final class CrushingRigMultiblock extends AbstractSFUMultiblock {

        private CrushingRigMultiblock(
                SFUtilityBridge ownerPlugin,
                ItemGroup itemGroup,
                SlimefunItemStack item,
                MultiblockStructure structure
        ) {
            super(ownerPlugin, itemGroup, item, structure);
        }

        @Override
        public void onMultiblockInteract(
                Player player,
                Block triggerBlock,
                MultiblockValidator.MultiblockMatch match
        ) {
            manager.handleCoreInteract(player, triggerBlock);
        }
    }
}
