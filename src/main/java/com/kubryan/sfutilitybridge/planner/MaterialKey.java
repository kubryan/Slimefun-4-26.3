package com.kubryan.sfutilitybridge.planner;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Locale;
import java.util.Objects;

/**
 * 規劃器內部的標準材料身分鍵：
 * - Slimefun 物品一律以 Slimefun ID 辨識（不受名稱顏色碼或改名干擾）
 * - 原版物品以 Material 辨識
 */
public final class MaterialKey {

    private final boolean slimefun;
    private final String slimefunId;
    private final Material vanillaMaterial;

    private MaterialKey(boolean slimefun, String slimefunId, Material vanillaMaterial) {
        this.slimefun = slimefun;
        this.slimefunId = slimefunId;
        this.vanillaMaterial = vanillaMaterial;
    }

    public static MaterialKey slimefun(String id) {
        return new MaterialKey(true, Objects.requireNonNull(id, "id").toUpperCase(Locale.ROOT), null);
    }

    public static MaterialKey vanilla(Material material) {
        return new MaterialKey(false, null, Objects.requireNonNull(material, "material"));
    }

    public static MaterialKey fromItemStack(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return null;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(stack);
            if (sf != null) {
                return slimefun(sf.getId());
            }
        } catch (Throwable ignored) {
        }
        return vanilla(stack.getType());
    }

    public boolean isSlimefun() {
        return slimefun;
    }

    public String getSlimefunId() {
        return slimefunId;
    }

    public Material getVanillaMaterial() {
        return vanillaMaterial;
    }

    public SlimefunItem resolveSlimefunItem() {
        if (!slimefun || slimefunId == null) {
            return null;
        }
        try {
            return SlimefunItem.getById(slimefunId);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public ItemStack toDisplayItem() {
        if (slimefun) {
            SlimefunItem sf = resolveSlimefunItem();
            if (sf != null) {
                return sf.getItem().clone();
            }
            return new ItemStack(Material.BARRIER);
        }
        return new ItemStack(vanillaMaterial != null && vanillaMaterial.isItem() ? vanillaMaterial : Material.STONE);
    }

    public String getPlainDisplayName() {
        if (slimefun) {
            SlimefunItem sf = resolveSlimefunItem();
            if (sf != null) {
                return stripColors(sf.getItemName());
            }
            return slimefunId;
        }
        return vanillaMaterial != null ? formatVanillaName(vanillaMaterial) : "Unknown";
    }

    public static String stripColors(String raw) {
        if (raw == null) {
            return "";
        }
        String stripped = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', raw));
        return stripped != null ? stripped.trim() : raw.trim();
    }

    public static String plainDisplayNameOf(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return "";
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            String plain = PlainTextComponentSerializer.plainText().serialize(meta.displayName()).trim();
            if (!plain.isEmpty()) {
                return plain;
            }
        }
        return formatVanillaName(stack.getType());
    }

    private static String formatVanillaName(Material mat) {
        String[] parts = mat.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof MaterialKey that)) return false;
        return slimefun == that.slimefun
                && Objects.equals(slimefunId, that.slimefunId)
                && vanillaMaterial == that.vanillaMaterial;
    }

    @Override
    public int hashCode() {
        return Objects.hash(slimefun, slimefunId, vanillaMaterial);
    }

    @Override
    public String toString() {
        return slimefun ? "sf:" + slimefunId : "mc:" + (vanillaMaterial != null ? vanillaMaterial.name() : "AIR");
    }
}
