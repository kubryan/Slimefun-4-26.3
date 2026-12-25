package com.kubryan.sfutilitybridge.cardboard;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 方塊打包箱設定快照（對應 {@code gameplay/cardboard-box.yml}）。
 */
public record CardboardBoxConfig(
        boolean enabled,
        boolean returnEmptyBox,
        boolean allowWilderness,
        Material wrappedBlockMaterial,
        int maxSerializedBytes,
        boolean protectPackedDropFromFire,
        Set<Material> allowedMaterials,
        Set<String> blockedItemIds
) {

    public static Set<Material> defaultAllowedMaterials() {
        return EnumSet.of(
                Material.CHEST,
                Material.TRAPPED_CHEST,
                Material.BARREL,
                Material.FURNACE,
                Material.BLAST_FURNACE,
                Material.SMOKER,
                Material.HOPPER,
                Material.DISPENSER,
                Material.DROPPER,
                Material.BREWING_STAND,
                Material.CHISELED_BOOKSHELF
        );
    }

    public static CardboardBoxConfig from(FileConfiguration cfg) {
        String p = "cardboard-box.";
        Material wrappedMat = Material.matchMaterial(cfg.getString(p + "wrapped-block-material", "BROWN_WOOL"));
        if (wrappedMat == null || !wrappedMat.isBlock() || wrappedMat.isAir()) {
            wrappedMat = Material.BROWN_WOOL;
        }

        Set<Material> allowed = EnumSet.noneOf(Material.class);
        List<String> rawAllowed = cfg.getStringList(p + "allowed-materials");
        if (rawAllowed.isEmpty()) {
            allowed.addAll(defaultAllowedMaterials());
        } else {
            for (String s : rawAllowed) {
                if (s == null || s.isBlank()) continue;
                Material m = Material.matchMaterial(s.trim());
                if (m != null && m.isBlock() && defaultAllowedMaterials().contains(m)) {
                    allowed.add(m);
                }
            }
            if (allowed.isEmpty()) {
                allowed.addAll(defaultAllowedMaterials());
            }
        }

        Set<String> blocked = new HashSet<>();
        for (String s : cfg.getStringList(p + "blocked-item-ids")) {
            if (s != null && !s.isBlank()) {
                blocked.add(s.trim().toUpperCase(Locale.ROOT));
            }
        }

        return new CardboardBoxConfig(
                cfg.getBoolean(p + "enabled", true),
                cfg.getBoolean(p + "return-empty-box", false),
                cfg.getBoolean(p + "allow-wilderness", false),
                wrappedMat,
                Math.clamp(cfg.getInt(p + "max-serialized-bytes", 262_144), 4_096, 1_048_576),
                cfg.getBoolean(p + "protect-packed-drop-from-fire", true),
                Set.copyOf(allowed),
                Set.copyOf(blocked)
        );
    }
}
