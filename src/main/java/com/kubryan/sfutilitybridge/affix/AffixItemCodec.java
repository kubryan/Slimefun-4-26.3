package com.kubryan.sfutilitybridge.affix;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.lore.LoreSectionCoordinator;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * 裝備詞綴 PDC 讀寫、決定性種子擲骰與 Lore 區段渲染工具。
 */
public final class AffixItemCodec {

    private static final int SCHEMA_VERSION = 1;

    private final NamespacedKey rarityKey;
    private final NamespacedKey entriesKey;
    private final NamespacedKey socketsKey;
    private final NamespacedKey gemsKey;
    private final NamespacedKey versionKey;
    private final AffixConfig config;

    public AffixItemCodec(SFUtilityBridge plugin, AffixConfig config) {
        this.rarityKey = new NamespacedKey(plugin, "sfu_affix_rarity");
        this.entriesKey = new NamespacedKey(plugin, "sfu_affix_entries");
        this.socketsKey = new NamespacedKey(plugin, "sfu_affix_sockets");
        this.gemsKey = new NamespacedKey(plugin, "sfu_affix_gems");
        this.versionKey = new NamespacedKey(plugin, "sfu_affix_version");
        this.config = config;
    }

    public AffixData read(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String rarityRaw = pdc.get(rarityKey, PersistentDataType.STRING);
        String entriesRaw = pdc.get(entriesKey, PersistentDataType.STRING);
        Integer sockets = pdc.get(socketsKey, PersistentDataType.INTEGER);
        String gemsRaw = pdc.get(gemsKey, PersistentDataType.STRING);

        if (rarityRaw == null && entriesRaw == null && sockets == null && gemsRaw == null) {
            return null;
        }

        AffixRarity rarity = AffixRarity.fromId(rarityRaw);
        List<AffixRoll> rolls = new ArrayList<>();
        if (entriesRaw != null && !entriesRaw.isBlank()) {
            for (String token : entriesRaw.split(",")) {
                AffixRoll roll = AffixRoll.deserialize(token);
                if (roll != null) {
                    rolls.add(roll);
                }
            }
        }

        List<AffixData.SocketedGem> gems = new ArrayList<>();
        if (gemsRaw != null && !gemsRaw.isBlank()) {
            for (String token : gemsRaw.split(",")) {
                AffixData.SocketedGem g = AffixData.SocketedGem.deserialize(token);
                if (g != null) {
                    gems.add(g);
                }
            }
        }

        int socketCount = sockets != null ? Math.clamp(sockets, 0, 3) : gems.size();
        AffixData data = new AffixData(rarity, rolls, Math.max(socketCount, gems.size()), gems);
        return data.isEmpty() ? null : data;
    }

    public boolean hasAffix(ItemStack item) {
        return read(item) != null;
    }

    public void write(ItemStack item, AffixData data) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        if (data == null || data.isEmpty()) {
            pdc.remove(rarityKey);
            pdc.remove(entriesKey);
            pdc.remove(socketsKey);
            pdc.remove(gemsKey);
            pdc.remove(versionKey);
            item.setItemMeta(meta);
            LoreSectionCoordinator.replaceSection(item, LoreSectionCoordinator.Section.AFFIX, List.of());
            return;
        }

        if (data.rarity() != null) {
            pdc.set(rarityKey, PersistentDataType.STRING, data.rarity().getId());
        } else {
            pdc.remove(rarityKey);
        }

        StringBuilder entriesSb = new StringBuilder();
        for (AffixRoll r : data.rolls()) {
            if (!entriesSb.isEmpty()) {
                entriesSb.append(',');
            }
            entriesSb.append(r.serialize());
        }
        pdc.set(entriesKey, PersistentDataType.STRING, entriesSb.toString());
        pdc.set(socketsKey, PersistentDataType.INTEGER, data.socketCount());

        StringBuilder gemsSb = new StringBuilder();
        for (AffixData.SocketedGem g : data.gems()) {
            if (!gemsSb.isEmpty()) {
                gemsSb.append(',');
            }
            gemsSb.append(g.serialize());
        }
        if (gemsSb.isEmpty()) {
            pdc.remove(gemsKey);
        } else {
            pdc.set(gemsKey, PersistentDataType.STRING, gemsSb.toString());
        }
        pdc.set(versionKey, PersistentDataType.INTEGER, SCHEMA_VERSION);
        item.setItemMeta(meta);

        rebuildAffixLore(item, data);
    }

    /**
     * 重繪物品上的詞綴 Lore 區段（嚴格控制 ≤ 6 行：標題 1 行 + 最多 3 條詞綴 + 單行寶石摘要 1 行 = 最多 5 行）。
     */
    public void rebuildAffixLore(ItemStack item, AffixData data) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        if (data == null || data.isEmpty()) {
            LoreSectionCoordinator.replaceSection(item, LoreSectionCoordinator.Section.AFFIX, List.of());
            return;
        }
        EquipCategory cat = EquipCategory.fromMaterial(item.getType());
        List<Component> lines = renderAffixLoreLines(data, cat, config.getGlobalMultiplier());
        LoreSectionCoordinator.replaceSection(item, LoreSectionCoordinator.Section.AFFIX, lines);
    }

    /**
     * 純集合版本渲染（保證總行數 ≤ 6，且便於 JUnit 5 測試）。
     */
    public static List<Component> renderAffixLoreLines(AffixData data, EquipCategory category, double globalMultiplier) {
        if (data == null || data.isEmpty()) {
            return List.of();
        }
        List<Component> lines = new ArrayList<>(6);
        AffixRarity rarity = data.rarity() != null ? data.rarity() : AffixRarity.COMMON;
        lines.add(BaseMenu.colorizeItemText(rarity.getColorCode() + "✦ 詞綴品質：" + rarity.getDisplayName()));

        int maxRollsToShow = Math.min(3, data.rolls().size());
        for (int i = 0; i < maxRollsToShow; i++) {
            AffixRoll roll = data.rolls().get(i);
            lines.add(BaseMenu.colorizeItemText("&7• " + rarity.getColorCode() + roll.type().getDisplayName()
                    + " &f" + roll.type().formatValueText(roll.value())));
        }

        if (data.socketCount() > 0) {
            StringBuilder sb = new StringBuilder("&8寶石槽：");
            for (int i = 0; i < data.socketCount(); i++) {
                if (i > 0) {
                    sb.append(" ");
                }
                if (i < data.gems().size()) {
                    AffixData.SocketedGem g = data.gems().get(i);
                    AffixType t = g.type().resolveAffixFor(category);
                    double v = g.type().computeValue(category, g.purity(), globalMultiplier);
                    sb.append(g.type().getColorCode()).append("[")
                            .append(g.type().getIcon()).append(g.purity().getDisplayName())
                            .append(" ").append(t.getDisplayName()).append("+")
                            .append(formatCompactNumber(v)).append(t.isPercentage() ? "%" : "")
                            .append("]");
                } else {
                    sb.append("&7[◇空槽]");
                }
            }
            lines.add(BaseMenu.colorizeItemText(sb.toString()));
        }
        return lines;
    }

    private static String formatCompactNumber(double val) {
        if (Math.abs(val - Math.rint(val)) < 0.05) {
            return String.valueOf((long) Math.rint(val));
        }
        return String.format(java.util.Locale.ROOT, "%.1f", val);
    }

    /**
     * 依據決定性種子、裝備類型、重鑄檔位偏權與世界階級，骰出一組完整詞綴與槽位（保留既有寶石由呼叫端決定）。
     */
    public static AffixData rollDeterministic(
            long seed,
            EquipCategory category,
            Material material,
            AffixConfig config,
            double rarityBias,
            int worldTierBonus
    ) {
        Random rng = new Random(seed);
        AffixRarity rarity = rollRarity(rng, config, rarityBias, worldTierBonus);
        return rollWithRarity(rng, rarity, category, material, config);
    }

    public static AffixData rollWithRarity(
            Random rng,
            AffixRarity rarity,
            EquipCategory category,
            Material material,
            AffixConfig config
    ) {
        List<AffixType> pool = new ArrayList<>(AffixType.getEligibleTypes(category, material));
        Collections.shuffle(pool, rng);

        int count = rarity.getMinAffixes()
                + (rarity.getMaxAffixes() > rarity.getMinAffixes()
                ? rng.nextInt(rarity.getMaxAffixes() - rarity.getMinAffixes() + 1) : 0);
        count = Math.min(count, pool.size());

        List<AffixRoll> rolls = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            AffixType type = pool.get(i);
            double value = type.rollValue(rarity, config.getGlobalMultiplier(), rng.nextDouble());
            value = config.clampToCap(type, value);
            rolls.add(new AffixRoll(type, value));
        }

        int sockets = rarity.getMinSockets()
                + (rarity.getMaxSockets() > rarity.getMinSockets()
                ? rng.nextInt(rarity.getMaxSockets() - rarity.getMinSockets() + 1) : 0);
        return new AffixData(rarity, rolls, sockets, List.of());
    }

    public static AffixRarity rollRarity(Random rng, AffixConfig config, double rarityBias, int worldTierBonus) {
        double effectiveBias = Math.max(0.1, rarityBias) * (1.0 + Math.max(0, worldTierBonus) * 0.25);
        double[] weights = new double[AffixRarity.values().length];
        double total = 0.0;
        for (AffixRarity r : AffixRarity.values()) {
            int base = config.getRarityWeight(r);
            double scale = Math.pow(effectiveBias, r.ordinal() * 0.55);
            double w = base * scale;
            weights[r.ordinal()] = w;
            total += w;
        }
        if (total <= 0.0) {
            return AffixRarity.COMMON;
        }
        double pick = rng.nextDouble() * total;
        double acc = 0.0;
        for (AffixRarity r : AffixRarity.values()) {
            acc += weights[r.ordinal()];
            if (pick <= acc) {
                return r;
            }
        }
        return AffixRarity.COMMON;
    }
}
