package com.kubryan.sfutilitybridge.accessory;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Locale;

/**
 * 第一批具體飾品清單（探索寶物 ×5、機能手鐲 ×2、戰鬥飾品基底 ×2）。
 */
public enum AccessoryType {

    // ===== 探索寶物（5 件，不可合成，由結構個人戰利品箱與菁英怪掉落） =====
    NIGHT_GOGGLES("SFU_RELIC_NIGHT_GOGGLES", "night_goggles", "夜鷹目鏡", AccessorySlotType.ARTIFACT, Material.SPYGLASS, false,
            "常駐夜視（每次補套 ≥ 15 秒不閃爍）"),
    MAGMA_HEART("SFU_RELIC_MAGMA_HEART", "magma_heart", "熔岩護心墜", AccessorySlotType.ARTIFACT, Material.MAGMA_CREAM, false,
            "常駐抗火（不繞過 Galactifun 星球高溫／輻射環境傷害）"),
    FEATHER_CLOAK("SFU_RELIC_FEATHER_CLOAK", "feather_cloak", "羽落披羽", AccessorySlotType.ARTIFACT, Material.FEATHER, false,
            "常駐緩降（蹲下、鞘翅滑翔或噴射背包啟動時自動暫停）"),
    TIDAL_SHELL("SFU_RELIC_TIDAL_SHELL", "tidal_shell", "潮汐貝殼", AccessorySlotType.ARTIFACT, Material.NAUTILUS_SHELL, false,
            "常駐水下呼吸（不繞過 Galactifun 缺氧星球氧氣機制）"),
    STRIDER_ANKLET("SFU_RELIC_STRIDER_ANKLET", "strider_anklet", "疾步靴飾", AccessorySlotType.ARTIFACT, Material.HEART_OF_THE_SEA, false,
            "常駐水中海豚恩惠與輕量移速加成"),

    // ===== 機能手鐲（2 件，可合成） =====
    XP_RESONANCE_BRACELET("SFU_BRACELET_XP_RESONANCE", "xp_bracelet", "經驗共鳴手鐲", AccessorySlotType.BRACELET, Material.EXPERIENCE_BOTTLE, true,
            "拾取經驗球時自動分流 25% 存入經驗銀行"),
    RESTOCK_AMP_BRACELET("SFU_BRACELET_RESTOCK_AMP", "restock_bracelet", "補給強化手鐲", AccessorySlotType.BRACELET, Material.ENDER_CHEST, true,
            "食物與投擲消耗品自動補貨、功能冷卻 -25%"),

    // ===== 戰鬥飾品基底（2 件，可合成並送進詞綴重鑄台） =====
    MITHRIL_RING("SFU_COMBAT_MITHRIL_RING", "mithril_ring", "秘銀戒指", AccessorySlotType.RING, Material.GOLD_NUGGET, true,
            "可於詞綴重鑄台賦予輕量戰鬥詞綴（納入全身 caps 上限）"),
    OBSIDIAN_NECKLACE("SFU_COMBAT_OBSIDIAN_NECKLACE", "obsidian_necklace", "曜石項鍊", AccessorySlotType.NECKLACE, Material.NETHER_STAR, true,
            "可於詞綴重鑄台賦予輕量戰鬥詞綴（納入全身 caps 上限）");

    private final String slimefunId;
    private final String modelId;
    private final String displayName;
    private final AccessorySlotType slotType;
    private final Material material;
    private final boolean craftable;
    private final String description;

    AccessoryType(
            String slimefunId,
            String modelId,
            String displayName,
            AccessorySlotType slotType,
            Material material,
            boolean craftable,
            String description
    ) {
        this.slimefunId = slimefunId;
        this.modelId = modelId;
        this.displayName = displayName;
        this.slotType = slotType;
        this.material = material;
        this.craftable = craftable;
        this.description = description;
    }

    public String getSlimefunId() { return slimefunId; }
    public String getModelId() { return modelId; }
    public String getDisplayName() { return displayName; }
    public AccessorySlotType getSlotType() { return slotType; }
    public Material getMaterial() { return material; }
    public boolean isCraftable() { return craftable; }
    public String getDescription() { return description; }

    public boolean isCombatAccessory() {
        return slotType == AccessorySlotType.RING || slotType == AccessorySlotType.NECKLACE;
    }

    public boolean isRelic() {
        return slotType == AccessorySlotType.ARTIFACT;
    }

    public static List<AccessoryType> explorationRelics() {
        return List.of(NIGHT_GOGGLES, MAGMA_HEART, FEATHER_CLOAK, TIDAL_SHELL, STRIDER_ANKLET);
    }

    public static AccessoryType fromSlimefunId(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        String key = id.trim().toUpperCase(Locale.ROOT);
        for (AccessoryType t : values()) {
            if (t.slimefunId.equals(key)) {
                return t;
            }
        }
        return null;
    }

    public static AccessoryType fromItem(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            if (sf != null) {
                return fromSlimefunId(sf.getId());
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
