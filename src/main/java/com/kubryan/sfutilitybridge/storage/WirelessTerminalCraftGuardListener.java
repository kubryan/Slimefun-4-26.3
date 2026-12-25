package com.kubryan.sfutilitybridge.storage;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.events.MultiBlockInteractEvent;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.items.backpacks.SlimefunBackpack;
import io.github.thebusybiscuit.slimefun4.implementation.items.multiblocks.EnhancedCraftingTable;
import io.github.thebusybiscuit.slimefun4.utils.SlimefunUtils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 無線終端合成防誤吃背包監聽器：
 * <p>
 * Slimefun 增強型工作台在比對背包材料時會放寬 lore 檢查，導致已使用過（附有實際背包 ID）的最大階背包也會符合配方；
 * 但因產物（無線儲存／合成終端）並非背包，不會承接原背包 ID，直接合成會永久遺失所有背包內物品。
 * <p>
 * 本監聽器於 {@link MultiBlockInteractEvent} 預設優先級（早於 {@code MultiblockBatchListener} 的 {@code HIGH}
 * 與增強型工作台實際合成）讀取正下方發射器 9 格內容；僅在擺法符合兩個無線終端配方且任一背包材料已帶實際 ID 時取消合成並提示玩家，
 * 不影響粘液原版背包升級。
 */
public final class WirelessTerminalCraftGuardListener implements Listener {

    private final SFUtilityBridge plugin;
    private final ItemStack[] wirelessStorageRecipe;
    private final ItemStack[] wirelessCraftingRecipe;

    public WirelessTerminalCraftGuardListener(
            SFUtilityBridge plugin,
            ItemStack[] wirelessStorageRecipe,
            ItemStack[] wirelessCraftingRecipe
    ) {
        this.plugin = plugin;
        this.wirelessStorageRecipe = wirelessStorageRecipe;
        this.wirelessCraftingRecipe = wirelessCraftingRecipe;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onMultiBlockInteract(MultiBlockInteractEvent event) {
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.CRAFTING_TABLE) {
            return;
        }
        if (!(event.getMultiBlock().getSlimefunItem() instanceof EnhancedCraftingTable)) {
            return;
        }
        Block below = clicked.getRelative(BlockFace.DOWN);
        if (!(below.getState(false) instanceof Dispenser dispenser)) {
            return;
        }

        ItemStack[] contents = dispenser.getInventory().getContents();
        ItemStack[] matchedRecipe = null;
        if (matchesEnhancedTableRecipe(plugin, contents, wirelessStorageRecipe)) {
            matchedRecipe = wirelessStorageRecipe;
        } else if (matchesEnhancedTableRecipe(plugin, contents, wirelessCraftingRecipe)) {
            matchedRecipe = wirelessCraftingRecipe;
        }
        if (matchedRecipe == null) {
            return;
        }

        if (!containsUsedBackpack(contents, matchedRecipe)) {
            return;
        }

        event.setCancelled(true);
        Player player = event.getPlayer();
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
        BaseMenu.sendConfigMessage(
                plugin,
                player,
                "messages.wireless-terminal-used-backpack-blocked",
                "&c[無線終端合成防護] 偵測到發射器內有已使用過（附有背包 ID）的最大階背包！為避免背包內物品遺失，已取消本次合成，請改用未使用過的全新背包。"
        );
    }

    /**
     * 比對方式與 Slimefun {@code EnhancedCraftingTable#isCraftable} 完全一致：
     * 一般材料嚴格比對 lore，背包材料放寬 lore 比對。
     */
    private static boolean matchesEnhancedTableRecipe(SFUtilityBridge plugin, ItemStack[] contents, ItemStack[] recipe) {
        if (contents == null || recipe == null || contents.length < 9 || recipe.length < 9) {
            return false;
        }
        var eq = plugin.getRecipeEquivalenceManager();
        for (int i = 0; i < 9; i++) {
            ItemStack actual = contents[i];
            ItemStack expected = recipe[i];
            if (SlimefunUtils.isItemSimilar(actual, expected, true, true, false)) {
                continue;
            }
            if (eq != null && eq.areItemsEquivalent(actual, expected)) {
                continue;
            }
            if (SlimefunItem.getByItem(expected) instanceof SlimefunBackpack
                    && SlimefunUtils.isItemSimilar(actual, expected, false, true, false)) {
                continue;
            }
            return false;
        }
        return true;
    }

    private static boolean containsUsedBackpack(ItemStack[] contents, ItemStack[] matchedRecipe) {
        for (int i = 0; i < 9; i++) {
            if (SlimefunItem.getByItem(matchedRecipe[i]) instanceof SlimefunBackpack) {
                if (isUsedBackpack(contents[i])) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isUsedBackpack(@Nullable ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        List<Component> lore = meta.lore();
        if (lore == null || lore.isEmpty()) {
            return false;
        }
        for (Component line : lore) {
            if (line == null) {
                continue;
            }
            String plain = PlainTextComponentSerializer.plainText().serialize(line);
            if (isUsedBackpackIdLine(plain)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 與 Slimefun {@code AbstractCraftingTable#retrieveID} 一致的已使用背包判斷（純邏輯，可離線單元測試）：
     * 未使用背包為 {@code ID: <ID>}；已使用背包為 {@code ID: <玩家UUID>#<編號>}。
     */
    public static boolean isUsedBackpackIdLine(@Nullable String line) {
        if (line == null || line.isEmpty()) {
            return false;
        }
        String stripped = stripLegacyColors(line).trim();
        return stripped.startsWith("ID: ") && stripped.contains("#");
    }

    public static boolean hasUsedBackpackId(@Nullable List<String> loreLines) {
        if (loreLines == null || loreLines.isEmpty()) {
            return false;
        }
        for (String line : loreLines) {
            if (isUsedBackpackIdLine(line)) {
                return true;
            }
        }
        return false;
    }

    private static String stripLegacyColors(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if ((c == '§' || c == '&') && i + 1 < input.length()) {
                char next = input.charAt(i + 1);
                if (isColorCodeChar(next)) {
                    i++;
                    continue;
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private static boolean isColorCodeChar(char c) {
        return (c >= '0' && c <= '9')
                || (c >= 'a' && c <= 'f')
                || (c >= 'A' && c <= 'F')
                || (c >= 'k' && c <= 'o')
                || (c >= 'K' && c <= 'O')
                || c == 'r' || c == 'R'
                || c == 'x' || c == 'X';
    }
}
