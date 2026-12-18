package com.kubryan.sfutilitybridge.teleport;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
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
 * 多主題傳送動畫切換與 3 秒原地預覽選單（Java 36 格 GUI）。
 */
public final class TeleportAnimationMenu extends BaseMenu {

    private final Map<Integer, String> actions = new HashMap<>();

    public TeleportAnimationMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "teleport-anim-menu", "&b&l✦ 傳送動畫主題與配色", 36);
    }

    @Override
    protected void setupItems() {
        actions.clear();
        HomeTeleportAnimationManager mgr = plugin.getHomeTeleportAnimationManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            setBtn(13, "back", Material.BARRIER, "&c傳送動畫系統目前已停用", List.of("&e▸ 點擊返回主選單"), false);
            return;
        }

        TeleportAnimationTheme currentTheme = mgr.getTheme(viewer);
        RiftColorPreset currentRiftColor = mgr.getRiftColor(viewer);
        StepStylePreset currentStepStyle = mgr.getStepStyle(viewer);

        // 第 1 排標題資訊（槽位 4）
        setBtn(4, "noop", currentTheme.icon(),
                "&b&l目前主題：&f" + currentTheme.displayName(),
                List.of(
                        "&7適用範圍：&f/home、/warp、/spawn、/tpa、/back、領地、RTP",
                        "&7裂隙配色：&e" + currentRiftColor.displayName(),
                        "&7瞬身風格：&d" + currentStepStyle.displayName()
                ), false);

        // 第 2 排（槽位 11..15）：4 大主題 ＋ 關閉
        TeleportAnimationTheme[] themes = TeleportAnimationTheme.values();
        int[] themeSlots = {11, 12, 13, 14, 15};
        for (int i = 0; i < themes.length && i < themeSlots.length; i++) {
            TeleportAnimationTheme theme = themes[i];
            boolean selected = (theme == currentTheme);
            setBtn(themeSlots[i], "theme:" + theme.id(), theme.icon(),
                    (selected ? "&a&l✔ " : "&f&l") + theme.displayName(),
                    List.of(
                            "&7" + theme.description(),
                            "",
                            selected ? "&a目前使用中" : "&e▸ 點擊切換為此主題"
                    ),
                    selected);
        }

        // 第 3 排左側（槽位 19..22）：次元裂隙 4 種配色
        RiftColorPreset[] riftColors = RiftColorPreset.values();
        int[] riftSlots = {19, 20, 21, 22};
        for (int i = 0; i < riftColors.length && i < riftSlots.length; i++) {
            RiftColorPreset preset = riftColors[i];
            boolean selected = (preset == currentRiftColor);
            setBtn(riftSlots[i], "rift:" + preset.id(), preset.icon(),
                    (selected ? "&6&l✔ " : "&7") + "裂隙配色：" + preset.displayName(),
                    List.of(
                            "&7適用於「次元裂隙（奇異博士傳送門）」主題",
                            "",
                            selected ? "&a目前配色" : "&e▸ 點擊切換配色"
                    ),
                    selected);
        }

        // 第 3 排右側（槽位 24..25）：櫻花／暗影瞬身 2 種風格
        StepStylePreset[] stepStyles = StepStylePreset.values();
        int[] stepSlots = {24, 25};
        for (int i = 0; i < stepStyles.length && i < stepSlots.length; i++) {
            StepStylePreset style = stepStyles[i];
            boolean selected = (style == currentStepStyle);
            setBtn(stepSlots[i], "step:" + style.id(), style.icon(),
                    (selected ? "&d&l✔ " : "&7") + "瞬身風格：" + style.displayName(),
                    List.of(
                            "&7適用於「櫻花忍術／暗影瞬身」主題",
                            "",
                            selected ? "&a目前風格" : "&e▸ 點擊切換風格"
                    ),
                    selected);
        }

        // 第 4 排底部操作列
        setBtn(27, "back", Material.ARROW, "&7« 返回橋接終端", List.of(), false);
        setBtn(31, "preview", Material.SPYGLASS, "&e&l▶ 原地預覽目前特效（3 秒）",
                List.of(
                        "&7關閉選單並在你面前直接演示目前所選主題與配色",
                        "&8（不傳送、不消耗冷卻）",
                        "",
                        "&e▸ 點擊立即預覽"
                ),
                currentTheme != TeleportAnimationTheme.NONE);
    }

    private void setBtn(int slot, String action, Material mat, String name, List<String> loreLines, boolean glow) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String l : loreLines) lore.add(colorizeItemText(l));
                meta.lore(lore);
            }
            if (glow) {
                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        inventory.setItem(slot, item);
        actions.put(slot, action);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = actions.get(event.getRawSlot());
        if (action == null || action.equals("noop")) {
            return;
        }
        HomeTeleportAnimationManager mgr = plugin.getHomeTeleportAnimationManager();
        if (mgr == null) {
            return;
        }
        if (action.equals("back")) {
            playClickSound(viewer);
            new MainMenu(plugin, viewer, MainMenu.Category.TELEPORT).open();
            return;
        }
        if (action.equals("preview")) {
            playClickSound(viewer);
            viewer.closeInventory();
            mgr.startPreview(viewer, mgr.getTheme(viewer), mgr.getRiftColor(viewer), mgr.getStepStyle(viewer));
            return;
        }
        if (action.startsWith("theme:")) {
            TeleportAnimationTheme theme = TeleportAnimationTheme.fromId(action.substring(6), TeleportAnimationTheme.TECH_ANCHOR);
            mgr.setTheme(viewer, theme);
            playToggleSound(viewer, theme != TeleportAnimationTheme.NONE);
            viewer.sendMessage(colorizeItemText("&a已切換傳送動畫主題為：&f" + theme.displayName()));
            new TeleportAnimationMenu(plugin, viewer).open();
            return;
        }
        if (action.startsWith("rift:")) {
            RiftColorPreset preset = RiftColorPreset.fromId(action.substring(5), RiftColorPreset.GOLD_SPARK);
            mgr.setRiftColor(viewer, preset);
            playClickSound(viewer);
            viewer.sendMessage(colorizeItemText("&6已切換次元裂隙配色為：&e" + preset.displayName()));
            new TeleportAnimationMenu(plugin, viewer).open();
            return;
        }
        if (action.startsWith("step:")) {
            StepStylePreset style = StepStylePreset.fromId(action.substring(5), StepStylePreset.BLOSSOM);
            mgr.setStepStyle(viewer, style);
            playClickSound(viewer);
            viewer.sendMessage(colorizeItemText("&d已切換瞬身風格為：&f" + style.displayName()));
            new TeleportAnimationMenu(plugin, viewer).open();
        }
    }
}
