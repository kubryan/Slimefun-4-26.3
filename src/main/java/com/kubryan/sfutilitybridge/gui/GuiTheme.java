package com.kubryan.sfutilitybridge.gui;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.Locale;

/**
 * 玩家自訂選單外觀主題（全站 6 大選單共用：主選單、便利指南、個人總控、畫作切換、漏斗過濾、漏斗計數器）。
 * 儲存於玩家 PersistentDataContainer，重啟與更新插件不遺失。
 */
public enum GuiTheme {

    PRISM(
            "prism",
            "&d&l星彩動態",
            "頂部分隔條隨頁籤切換主題色＋黑框＋淺灰畫布＋發光白 ▲",
            Material.AMETHYST_SHARD,
            Material.BLACK_STAINED_GLASS_PANE,
            Material.LIGHT_BLUE_STAINED_GLASS_PANE,
            Material.LIGHT_GRAY_STAINED_GLASS_PANE,
            Material.WHITE_STAINED_GLASS_PANE,
            true
    ),
    MINIMAL_AIR(
            "minimal_air",
            "&f&l極簡留白",
            "深黑外框分隔＋功能區空白格完全留空（對比最強、最乾淨）",
            Material.GLASS_PANE,
            Material.BLACK_STAINED_GLASS_PANE,
            Material.BLACK_STAINED_GLASS_PANE,
            null,
            Material.WHITE_STAINED_GLASS_PANE,
            false
    ),
    OBSIDIAN(
            "obsidian",
            "&8&l曜石雙色",
            "深黑外框分隔＋超淡淺灰畫布＋發光白 ▲（耐看經典）",
            Material.OBSIDIAN,
            Material.BLACK_STAINED_GLASS_PANE,
            Material.BLACK_STAINED_GLASS_PANE,
            Material.LIGHT_GRAY_STAINED_GLASS_PANE,
            Material.WHITE_STAINED_GLASS_PANE,
            false
    ),
    FROST_CYAN(
            "frost_cyan",
            "&b&l琉璃冰藍",
            "青藍分隔條＋深藍外框＋淺灰畫布＋發光白 ▲（清涼科技感）",
            Material.PRISMARINE_CRYSTALS,
            Material.BLUE_STAINED_GLASS_PANE,
            Material.CYAN_STAINED_GLASS_PANE,
            Material.LIGHT_GRAY_STAINED_GLASS_PANE,
            Material.WHITE_STAINED_GLASS_PANE,
            false
    ),
    IVORY_DARK(
            "ivory_dark",
            "&e&l霜白暗底",
            "純白外框分隔＋深灰暗底畫布＋發光金黃 ▲（明亮高對比）",
            Material.QUARTZ,
            Material.WHITE_STAINED_GLASS_PANE,
            Material.WHITE_STAINED_GLASS_PANE,
            Material.GRAY_STAINED_GLASS_PANE,
            Material.YELLOW_STAINED_GLASS_PANE,
            false
    );

    public static final String PDC_KEY_NAME = "gui_theme";

    private final String id;
    private final String displayName;
    private final String description;
    private final Material icon;
    private final Material bezelMaterial;
    private final Material defaultTopDividerMaterial;
    private final Material canvasMaterial;
    private final Material indicatorMaterial;
    private final boolean dynamicTopDivider;

    GuiTheme(
            String id,
            String displayName,
            String description,
            Material icon,
            Material bezelMaterial,
            Material defaultTopDividerMaterial,
            Material canvasMaterial,
            Material indicatorMaterial,
            boolean dynamicTopDivider
    ) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
        this.icon = icon;
        this.bezelMaterial = bezelMaterial;
        this.defaultTopDividerMaterial = defaultTopDividerMaterial;
        this.canvasMaterial = canvasMaterial;
        this.indicatorMaterial = indicatorMaterial;
        this.dynamicTopDivider = dynamicTopDivider;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String plainName() {
        return displayName.replaceAll("&[0-9a-fA-Fk-oK-OrR]", "");
    }

    public String description() {
        return description;
    }

    public Material icon() {
        return icon;
    }

    public boolean isEmptyCanvas() {
        return canvasMaterial == null;
    }

    public boolean isDynamicTopDivider() {
        return dynamicTopDivider;
    }

    public GuiTheme next() {
        GuiTheme[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public Material resolveTopDividerMaterial(Material tabAccentOrNull) {
        if (dynamicTopDivider && tabAccentOrNull != null) {
            return tabAccentOrNull;
        }
        return defaultTopDividerMaterial;
    }

    public ItemStack createBezelPane() {
        return buildPane(bezelMaterial, " ", false);
    }

    public ItemStack createTopDividerPane(Material tabAccentOrNull) {
        return buildPane(resolveTopDividerMaterial(tabAccentOrNull), " ", false);
    }

    /**
     * 內畫布空白格填充物；「極簡留白」主題回傳 null（留空不放玻璃）。
     */
    public ItemStack createCanvasItem() {
        if (canvasMaterial == null) {
            return null;
        }
        return buildPane(canvasMaterial, " ", false);
    }

    /**
     * 選中頁籤正下方的發光指示格（▲），全主題一律附帶附魔光澤強化辨識。
     */
    public ItemStack createIndicatorPane(String title) {
        return buildPane(indicatorMaterial, title, true);
    }

    public static GuiTheme fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return PRISM;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (GuiTheme theme : values()) {
            if (theme.id.equals(normalized) || theme.name().equalsIgnoreCase(normalized)) {
                return theme;
            }
        }
        return PRISM;
    }

    public static GuiTheme readFor(Plugin plugin, Player player) {
        if (plugin == null || player == null) {
            return PRISM;
        }
        String stored = player.getPersistentDataContainer().get(
                new NamespacedKey(plugin, PDC_KEY_NAME),
                PersistentDataType.STRING
        );
        return fromId(stored);
    }

    public static void saveFor(Plugin plugin, Player player, GuiTheme theme) {
        if (plugin == null || player == null || theme == null) {
            return;
        }
        player.getPersistentDataContainer().set(
                new NamespacedKey(plugin, PDC_KEY_NAME),
                PersistentDataType.STRING,
                theme.id
        );
    }

    public static GuiTheme cycleFor(Plugin plugin, Player player) {
        GuiTheme next = readFor(plugin, player).next();
        saveFor(plugin, player, next);
        return next;
    }

    private static ItemStack buildPane(Material mat, String name, boolean glint) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(BaseMenu.colorizeItemText(name));
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }
            pane.setItemMeta(meta);
        }
        return pane;
    }
}
