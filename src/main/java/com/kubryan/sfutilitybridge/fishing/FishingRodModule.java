package com.kubryan.sfutilitybridge.fishing;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 自訂釣竿模組（Phase 2A 核心 8 種 + Phase 2B 便利 4 種）與五階槽位階梯（1 → 1 → 2 → 2 → 3）。
 */
public enum FishingRodModule {

    // ===== Phase 2A 核心模組（8 種） =====
    NIGHT("night", "夜釣模組", "夜間限定魚機率大增，白天小機率觸發夜釣池", true),
    DEEP_WATER("deep_water", "深水模組", "深水魚機率大增，淺水小機率出深水魚", true),
    RAIN("rain", "雨天模組", "雨天限定魚機率大增，晴天小機率觸發雨天池", true),
    BIOME("biome", "生態模組", "本生態域稀有度加權提升", true),
    DOUBLE_CATCH("double_catch", "雙釣模組", "小機率一次釣起兩條收集魚", true),
    CODEX("codex", "圖鑑模組", "尚未收集的魚種權重大幅提高", true),
    GIANT("giant", "巨物模組", "釣起魚的尺寸分佈整體偏大", true),
    SENSE_REEL("sense_reel", "感應收竿模組", "上鉤時自動提示與輔助收竿（連續無移動時自動暫停防掛機）", true),

    // ===== Phase 2B 便利模組（4 種） =====
    TREASURE("treasure", "寶藏模組", "提升原版釣魚寶藏額外出現機率", false),
    BAIT_SAVER("bait_saver", "魚餌回收模組", "消耗魚餌時 40% 機率不扣除", false),
    EXP_BOOST("exp_boost", "經驗模組", "釣魚獲得原版經驗大幅提升", false),
    PURIFY("purify", "淨化模組", "過濾垃圾魚獲，只保留魚類與寶藏", false);

    private final String id;
    private final String displayName;
    private final String description;
    private final boolean coreModule;

    FishingRodModule(String id, String displayName, String description, boolean coreModule) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
        this.coreModule = coreModule;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public String getDescription() { return description; }
    public boolean isCoreModule() { return coreModule; }

    public String slimefunId() {
        return "SFU_ROD_MODULE_" + name();
    }

    /**
     * 依規格定案之五階槽位階梯：{@code 1 → 1 → 2 → 2 → 3}。
     */
    public static int slotsForRodTier(int tier1to5) {
        return switch (Math.clamp(tier1to5, 1, 5)) {
            case 1, 2 -> 1;
            case 3, 4 -> 2;
            default -> 3;
        };
    }

    public static FishingRodModule fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (FishingRodModule m : values()) {
            if (m.id.equals(key) || m.name().equalsIgnoreCase(key)) {
                return m;
            }
        }
        return null;
    }

    public static int readRodTier(SFUtilityBridge plugin, ItemStack rod) {
        if (rod == null || !rod.hasItemMeta()) {
            return 0;
        }
        Integer t = rod.getItemMeta().getPersistentDataContainer()
                .get(new NamespacedKey(plugin, "sfu_rod_tier"), PersistentDataType.INTEGER);
        return t != null ? Math.clamp(t, 0, 5) : 0;
    }

    public static List<FishingRodModule> readRodModules(SFUtilityBridge plugin, ItemStack rod) {
        List<FishingRodModule> out = new ArrayList<>();
        if (rod == null || !rod.hasItemMeta()) {
            return out;
        }
        String raw = rod.getItemMeta().getPersistentDataContainer()
                .get(new NamespacedKey(plugin, "sfu_rod_modules"), PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return out;
        }
        for (String token : raw.split(",")) {
            FishingRodModule m = fromId(token);
            if (m != null) {
                out.add(m);
            }
        }
        return out;
    }

    public static void writeRodData(SFUtilityBridge plugin, ItemStack rod, int tier, List<FishingRodModule> modules) {
        if (rod == null) {
            return;
        }
        var meta = rod.getItemMeta();
        if (meta == null) {
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(new NamespacedKey(plugin, "sfu_rod_tier"), PersistentDataType.INTEGER, Math.clamp(tier, 1, 5));
        int cap = slotsForRodTier(tier);
        StringBuilder sb = new StringBuilder();
        int count = 0;
        if (modules != null) {
            for (FishingRodModule m : modules) {
                if (count >= cap) break;
                if (!sb.isEmpty()) sb.append(',');
                sb.append(m.getId());
                count++;
            }
        }
        if (sb.isEmpty()) {
            pdc.remove(new NamespacedKey(plugin, "sfu_rod_modules"));
        } else {
            pdc.set(new NamespacedKey(plugin, "sfu_rod_modules"), PersistentDataType.STRING, sb.toString());
        }
        rod.setItemMeta(meta);
    }
}
