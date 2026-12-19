package com.kubryan.sfutilitybridge.affix;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import io.github.thebusybiscuit.slimefun4.api.events.PlayerRightClickEvent;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun4.implementation.items.SimpleSlimefunItem;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

/**
 * 裝備詞綴與寶石系統的 Slimefun 實體方塊註冊器（玩家唯一開啟入口）：
 * <ul>
 *     <li>{@link #REFORGE_TABLE_ID}：SFU 詞綴重鑄台（{@code SMITHING_TABLE}，預留 {@code custom-model-data}）</li>
 *     <li>{@link #SOCKET_TABLE_ID}：SFU 寶石鑲嵌台（{@code GRINDSTONE}，預留 {@code custom-model-data}）</li>
 * </ul>
 */
public final class AffixSlimefunRegistry {

    public static final String REFORGE_TABLE_ID = "SFU_AFFIX_REFORGE_TABLE";
    public static final String SOCKET_TABLE_ID = "SFU_AFFIX_SOCKET_TABLE";
    public static final String SALVAGE_TABLE_ID = "SFU_AFFIX_SALVAGE_TABLE";

    private final SFUtilityBridge plugin;
    private final AffixManager affixManager;

    public AffixSlimefunRegistry(SFUtilityBridge plugin, AffixManager affixManager) {
        this.plugin = plugin;
        this.affixManager = affixManager;
    }

    public void register() {
        ItemGroup affixGroup = com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry.SfuSubCategory.GEAR
        );

        SlimefunItemStack reforgeItem = new SlimefunItemStack(
                REFORGE_TABLE_ID,
                Material.SMITHING_TABLE,
                "&5&lSFU 詞綴重鑄台",
                "&7為原版與白名單 Slimefun 裝備賦予／重鑄詞綴",
                "&7支援 3 選 1 決定性預覽與鏡像鎖格保護",
                "&7消耗青金石與經驗等級（免貨幣）",
                "",
                "&e▸ 放置後右鍵開啟詞綴重鑄介面"
        );
        applyCustomModelData(reforgeItem, "reforge_table");

        SlimefunItemStack socketItem = new SlimefunItemStack(
                SOCKET_TABLE_ID,
                Material.GRINDSTONE,
                "&b&lSFU 寶石鑲嵌台",
                "&7為裝備鑲嵌／拆卸詞綴寶石與擴充寶石槽",
                "&7支援 4 種寶石 × 5 階純度（3 合 1 工作台升階）",
                "",
                "&e▸ 放置後右鍵開啟寶石鑲嵌介面"
        );
        applyCustomModelData(socketItem, "socket_table");

        SlimefunItemStack salvageItem = new SlimefunItemStack(
                SALVAGE_TABLE_ID,
                Material.STONECUTTER,
                "&6&lSFU 詞綴拆解台",
                "&7分解不需要的詞綴裝備換取 3 階詞綴材料",
                "&7自動安全退回已鑲嵌寶石，支援寶石拆粉與 4 合 1 升階",
                "",
                "&e▸ 放置後右鍵開啟詞綴拆解介面"
        );
        applyCustomModelData(salvageItem, "salvage_table");

        ItemStack[] reforgeRecipe = new ItemStack[]{
                new ItemStack(Material.LAPIS_BLOCK), SlimefunItems.MAGIC_LUMP_2, new ItemStack(Material.LAPIS_BLOCK),
                new ItemStack(Material.AMETHYST_SHARD), new ItemStack(Material.SMITHING_TABLE), new ItemStack(Material.AMETHYST_SHARD),
                new ItemStack(Material.OBSIDIAN), new ItemStack(Material.ANVIL), new ItemStack(Material.OBSIDIAN)
        };

        ItemStack[] socketRecipe = new ItemStack[]{
                new ItemStack(Material.AMETHYST_SHARD), SlimefunItems.MAGIC_LUMP_2, new ItemStack(Material.AMETHYST_SHARD),
                new ItemStack(Material.GOLD_INGOT), new ItemStack(Material.GRINDSTONE), new ItemStack(Material.GOLD_INGOT),
                new ItemStack(Material.POLISHED_DEEPSLATE), new ItemStack(Material.AMETHYST_BLOCK), new ItemStack(Material.POLISHED_DEEPSLATE)
        };

        ItemStack[] salvageRecipe = new ItemStack[]{
                new ItemStack(Material.IRON_INGOT), SlimefunItems.MAGIC_LUMP_1, new ItemStack(Material.IRON_INGOT),
                new ItemStack(Material.FLINT), new ItemStack(Material.STONECUTTER), new ItemStack(Material.FLINT),
                new ItemStack(Material.POLISHED_DEEPSLATE), new ItemStack(Material.LAPIS_BLOCK), new ItemStack(Material.POLISHED_DEEPSLATE)
        };

        new AffixTableItem(affixGroup, reforgeItem, RecipeType.ENHANCED_CRAFTING_TABLE, reforgeRecipe, TableKind.REFORGE)
                .register(plugin);
        new AffixTableItem(affixGroup, socketItem, RecipeType.ENHANCED_CRAFTING_TABLE, socketRecipe, TableKind.SOCKET)
                .register(plugin);
        new AffixTableItem(affixGroup, salvageItem, RecipeType.ENHANCED_CRAFTING_TABLE, salvageRecipe, TableKind.SALVAGE)
                .register(plugin);
    }

    private void applyCustomModelData(ItemStack item, String key) {
        int cmd = affixManager.getConfig().getCustomModelData(key);
        if (cmd <= 0) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setCustomModelData(cmd);
            item.setItemMeta(meta);
        }
    }

    private enum TableKind {
        REFORGE,
        SOCKET,
        SALVAGE
    }

    private final class AffixTableItem extends SimpleSlimefunItem<BlockUseHandler> {

        private final TableKind kind;

        AffixTableItem(
                ItemGroup group,
                SlimefunItemStack item,
                RecipeType recipeType,
                ItemStack[] recipe,
                TableKind kind
        ) {
            super(group, item, recipeType, recipe);
            this.kind = kind;
        }

        @Override
        public @NotNull BlockUseHandler getItemHandler() {
            return this::onBlockUse;
        }

        private void onBlockUse(PlayerRightClickEvent event) {
            Player player = event.getPlayer();
            // 潛行時放行，方便在方塊旁放置火把／漏斗／方塊
            if (player.isSneaking()) {
                return;
            }
            event.cancel();
            if (!affixManager.getConfig().isEnabled()) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[詞綴] 裝備詞綴系統目前已停用。"));
                return;
            }
            Optional<Block> optBlock = event.getClickedBlock();
            if (optBlock.isPresent() && !canInteractInClaim(player, optBlock.get())) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[領地] 你沒有權限使用此領地內的詞綴工作台。"));
                return;
            }
            switch (kind) {
                case REFORGE -> affixManager.openReforgeTable(player);
                case SOCKET -> affixManager.openSocketTable(player);
                case SALVAGE -> affixManager.openSalvageTable(player);
            }
        }

        private boolean canInteractInClaim(Player player, Block block) {
            ClaimManager cm = plugin.getClaimManager();
            if (cm == null || !cm.settings().isEnabled()) {
                return true;
            }
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim == null) {
                return true;
            }
            return cm.flagResolver().isAllowed(player, claim, LandFlag.USE);
        }
    }
}
