package com.kubryan.sfutilitybridge.teleport;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 多主題傳送動畫切換與 3 秒原地預覽選單（Java 45 格 GUI）。
 * <p>
 * 子選項（顏色／風格）列採「條件顯示」設計：僅在目前選中的主題擁有多種配色／風格時才會出現，避免常駐擁擠。
 * </p>
 */
public final class TeleportAnimationMenu extends BaseMenu {

    private static final int[] THEME_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            20, 21, 23, 24
    };

    private final Map<Integer, String> actions = new HashMap<>();

    public TeleportAnimationMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "teleport-anim-menu", "&8&lSFU 終端 &7| &3&l傳送動畫主題", 45);
    }

    @Override
    protected void setupItems() {
        actions.clear();
        ItemStack darkPane = makePlainPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack grayPane = makePlainPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < inventory.getSize(); i++) {
            int row = i / 9;
            int col = i % 9;
            boolean border = (row == 0 || row == 4 || col == 0 || col == 8);
            inventory.setItem(i, border ? darkPane : grayPane);
        }

        HomeTeleportAnimationManager mgr = plugin.getHomeTeleportAnimationManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            setBtn(22, "back", Material.BARRIER, "&c傳送動畫系統目前已停用", List.of("&e▸ 點擊返回主選單"), false);
            return;
        }

        TeleportAnimationTheme currentTheme = mgr.getTheme(viewer);
        RiftColorPreset currentRiftColor = mgr.getRiftColor(viewer);
        StepStylePreset currentStepStyle = mgr.getStepStyle(viewer);

        // 第 1 排中央：目前主題總覽（僅在有子選項時顯示子選項欄位）
        List<String> headerLore = new ArrayList<>();
        headerLore.add("&7適用：&f/home、/warp、/spawn、/tpa、/back、領地、RTP");
        if (currentTheme == TeleportAnimationTheme.DIMENSIONAL_RIFT) {
            headerLore.add("&7目前配色：&e" + currentRiftColor.displayName());
        } else if (currentTheme == TeleportAnimationTheme.BLOSSOM_SHADOW_STEP) {
            headerLore.add("&7目前風格：&d" + currentStepStyle.displayName());
        } else {
            headerLore.add("&8此主題為固定特效配色（無額外子選項）");
        }
        setBtn(4, "noop", currentTheme.icon(), "&3&l目前主題：&f" + currentTheme.displayName(), headerLore, currentTheme != TeleportAnimationTheme.NONE);

        // 第 2～3 排：10 大主題 ＋ 關閉（對稱置中）
        TeleportAnimationTheme[] themes = TeleportAnimationTheme.values();
        for (int i = 0; i < themes.length && i < THEME_SLOTS.length; i++) {
            TeleportAnimationTheme theme = themes[i];
            boolean selected = (theme == currentTheme);
            List<String> lore = new ArrayList<>();
            lore.add("&7" + theme.description());
            if (theme.hasVariants()) {
                lore.add("&b✦ 支援多種配色／風格（選中後於下方展開）");
            }
            lore.add("");
            lore.add(selected ? "&a✔ 目前使用中" : "&e▸ 點擊切換為此主題");

            setBtn(THEME_SLOTS[i], "theme:" + theme.id(), theme.icon(),
                    (selected ? "&a&l✔ " : "&f&l") + theme.displayName(),
                    lore, selected);
        }

        // 第 4 排：動態子選項列（僅在目前選中主題支援多種顏色／風格時才出現！）
        if (currentTheme == TeleportAnimationTheme.DIMENSIONAL_RIFT) {
            fillRowDivider(3, Material.LIGHT_BLUE_STAINED_GLASS_PANE);
            RiftColorPreset[] riftColors = RiftColorPreset.values();
            int[] riftSlots = {29, 30, 32, 33};
            for (int i = 0; i < riftColors.length && i < riftSlots.length; i++) {
                RiftColorPreset preset = riftColors[i];
                boolean selected = (preset == currentRiftColor);
                setBtn(riftSlots[i], "rift:" + preset.id(), preset.icon(),
                        (selected ? "&6&l✔ " : "&f") + "裂隙配色：" + preset.displayName(),
                        List.of(selected ? "&a目前使用的裂隙顏色" : "&e▸ 點擊切換此配色"),
                        selected);
            }
        } else if (currentTheme == TeleportAnimationTheme.BLOSSOM_SHADOW_STEP) {
            fillRowDivider(3, Material.PINK_STAINED_GLASS_PANE);
            StepStylePreset[] stepStyles = StepStylePreset.values();
            int[] stepSlots = {30, 32};
            for (int i = 0; i < stepStyles.length && i < stepSlots.length; i++) {
                StepStylePreset style = stepStyles[i];
                boolean selected = (style == currentStepStyle);
                setBtn(stepSlots[i], "step:" + style.id(), style.icon(),
                        (selected ? "&d&l✔ " : "&f") + "瞬身風格：" + style.displayName(),
                        List.of(selected ? "&a目前使用的瞬身風格" : "&e▸ 點擊切換此風格"),
                        selected);
            }
        }

        // 第 5 排：底部操作列
        setBtn(36, "back", Material.ARROW, "&7« 返回橋接終端", List.of(), false);
        setBtn(40, "preview", Material.SPYGLASS, "&e&l▶ 原地預覽目前特效（3 秒）",
                List.of(
                        "&7關閉選單並在你面前演示目前所選主題",
                        "&8（不傳送、不消耗冷卻）",
                        "",
                        "&e▸ 點擊立即預覽"
                ),
                currentTheme != TeleportAnimationTheme.NONE);
        setBtn(44, "close", Material.BARRIER, "&c關閉選單", List.of(), false);
    }

    private void fillRowDivider(int row, Material paneMat) {
        ItemStack pane = makePlainPane(paneMat);
        int start = row * 9;
        for (int col = 1; col < 8; col++) {
            inventory.setItem(start + col, pane);
        }
    }

    private static ItemStack makePlainPane(Material mat) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private void setBtn(int slot, String action, Material mat, String name, List<String> loreLines, boolean glow) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String l : loreLines) {
                    lore.add(colorizeItemText(l));
                }
                meta.lore(lore);
            }
            if (glow) {
                meta.setEnchantmentGlintOverride(true);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            item.setItemMeta(meta);
        }
        inventory.setItem(slot, item);
        actions.put(slot, action);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = actions.get(event.getRawSlot());
        if (action == null || "noop".equals(action)) {
            return;
        }
        HomeTeleportAnimationManager mgr = plugin.getHomeTeleportAnimationManager();
        if ("back".equals(action)) {
            playClickSound(viewer);
            new MainMenu(plugin, viewer, MainMenu.Category.LIFESTYLE).open();
            return;
        }
        if ("close".equals(action)) {
            playClickSound(viewer);
            viewer.closeInventory();
            return;
        }
        if (mgr == null) {
            return;
        }
        if ("preview".equals(action)) {
            playClickSound(viewer);
            viewer.closeInventory();
            mgr.startPreview(viewer, mgr.getTheme(viewer), mgr.getRiftColor(viewer), mgr.getStepStyle(viewer));
            return;
        }
        if (action.startsWith("theme:")) {
            TeleportAnimationTheme theme = TeleportAnimationTheme.fromId(action.substring("theme:".length()), TeleportAnimationTheme.TECH_ANCHOR);
            mgr.setTheme(viewer, theme);
            playClickSound(viewer);
            viewer.sendMessage(colorizeItemText("&a已切換傳送動畫主題為：&f" + theme.displayName()));
            setupItems();
            return;
        }
        if (action.startsWith("rift:")) {
            RiftColorPreset preset = RiftColorPreset.fromId(action.substring("rift:".length()), RiftColorPreset.GOLD_SPARK);
            mgr.setRiftColor(viewer, preset);
            playClickSound(viewer);
            viewer.sendMessage(colorizeItemText("&6已切換次元裂隙配色為：&e" + preset.displayName()));
            setupItems();
            return;
        }
        if (action.startsWith("step:")) {
            StepStylePreset style = StepStylePreset.fromId(action.substring("step:".length()), StepStylePreset.BLOSSOM);
            mgr.setStepStyle(viewer, style);
            playClickSound(viewer);
            viewer.sendMessage(colorizeItemText("&d已切換瞬身風格為：&f" + style.displayName()));
            setupItems();
        }
    }
}
