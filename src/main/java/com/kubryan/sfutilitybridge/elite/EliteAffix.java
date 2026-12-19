package com.kubryan.sfutilitybridge.elite;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 30 種菁英怪詞綴（含圖鑑分類、說明、反制提示與對稱互斥組）。
 */
public enum EliteAffix {
    // ===== 既有基礎與元素詞條（18） =====
    SWIFT("swift", "迅捷", "&b", CodexCategory.MOBILITY,
            "移動速度 +30%", "善用緩速、冰霜附魔或拉開高低差風箏", Set.of()),
    TANK("tank", "重甲", "&7", CodexCategory.DEFENSE,
            "最大生命 ×1.35、護甲 +6、抗擊退 +0.5", "搭配「破甲／追命斬」詞綴與附魔有效削血", Set.of()),
    BERSERK("berserk", "狂暴", "&c", CodexCategory.OFFENSE,
            "血量低於 45% 時傷害倍率 ×1.35", "後半段注意走位或用「處決」快速收掉", Set.of()),
    THORNS("thorns", "反傷", "&2", CodexCategory.DEFENSE,
            "受玩家攻擊時反彈 15% 傷害（單次上限 5 點）", "避免殘血硬拚，改用吸血或拉開回血", Set.of()),
    LIFESTEAL("lifesteal", "嗜血", "&4", CodexCategory.OFFENSE,
            "命中時回復造成傷害的 25%（單次上限 6 點）", "善用盾牌格擋或遠程拉打減少被命中次數", Set.of()),
    VENOM("venom", "劇毒", "&a", CodexCategory.OFFENSE,
            "命中施加中毒 I（3 秒）", "準備牛奶，或穿戴「淨化體質」詞綴抵銷", Set.of()),
    VOLATILE("volatile", "爆裂", "&6", CodexCategory.MECHANIC,
            "死亡時引發純傷害爆炸（半徑 4 格，上限 10 點，不破方塊）", "擊殺瞬間立即後退或改用遠程收尾", Set.of()),
    SUMMONER("summoner", "召喚", "&d", CodexCategory.MECHANIC,
            "受擊冷卻 15 秒召喚 2 隻僕從殭屍（無掉落／無經驗）", "優先集火本體，無視無掉落的僕從", Set.of()),
    FROST("frost", "寒霜", "&3", CodexCategory.OFFENSE,
            "命中施加緩速 I（2.5 秒）與冰晶粒子", "可用「淨化體質」抵銷或用遠程保持距離", Set.of("webber")),
    WITHERING("withering", "凋零", "&8", CodexCategory.OFFENSE,
            "命中 45% 機率施加凋零 I（2.5 秒）", "可用牛奶或「淨化體質」抵銷負面效果", Set.of()),
    IGNITE("ignite", "熾焰", "&6", CodexCategory.OFFENSE,
            "命中點燃目標 3 秒（不引燃方塊）", "穿戴「烈焰護佑」或火焰保護大幅減傷", Set.of()),
    SHIELDED("shielded", "護盾", "&e", CodexCategory.DEFENSE,
            "生成及破盾 20 秒後獲得 20% 生命護盾（最少 6 點）", "破盾後有 20 秒空窗，趁機集中輸出", Set.of("regenerating")),
    BLINK("blink", "瞬影", "&5", CodexCategory.MOBILITY,
            "受擊冷卻 10 秒，30% 機率安全瞬移至玩家身側 3～5 格", "留意傳送紫光粒子與音效並轉身應對", Set.of("phasing")),
    GRAVITY("gravity", "磁引", "&9", CodexCategory.MOBILITY,
            "冷卻 12 秒，將 1.5～6 格內玩家輕微拉近", "被拉近時立即舉盾格擋或用擊退拉開", Set.of("repel")),
    WEAKENING("weakening", "衰弱", "&7", CodexCategory.OFFENSE,
            "命中 35% 機率施加虛弱 I（3 秒）", "可使用「淨化體質」詞綴機率免疫", Set.of()),
    REGENERATING("regenerating", "再生", "&a", CodexCategory.DEFENSE,
            "每 0.75 秒穩定回復 1.5% 最大生命", "保持穩定壓制火力，避免停手過久", Set.of("shielded")),
    SHADOW("shadow", "暗影", "&8", CodexCategory.OFFENSE,
            "命中 30% 機率施加黑暗 I（3 秒）", "搭配夜視或「淨化體質」降低干擾", Set.of()),
    SPLITTER("splitter", "分裂", "&e", CodexCategory.MECHANIC,
            "死亡時分裂出 2 隻迷你分裂體（無掉落／無經驗）", "殘血分裂體血量較低，用範圍濺射清理", Set.of()),

    // ===== 第二波戰術擴充詞條（+12，總計 30） =====
    PIERCING("piercing", "破甲", "&c", CodexCategory.OFFENSE,
            "命中追加 12% 額外傷害（封頂 +3.5）", "多撐生命上限與護甲韌性，並善用盾牌", Set.of()),
    FAMINE("famine", "飢荒", "&6", CodexCategory.OFFENSE,
            "命中 40% 機率施加飢餓 II（4 秒）", "隨身攜帶高飽食度食物，或用「淨化體質」抵銷", Set.of()),
    DISORIENT("disorient", "迷亂", "&d", CodexCategory.OFFENSE,
            "命中 25% 機率施加反胃 I（3 秒）", "可飲用牛奶或以「淨化體質」詞綴抵銷", Set.of()),
    BULWARK("bulwark", "堅壁", "&7", CodexCategory.DEFENSE,
            "受到遠程投射物傷害降低 40%", "不要死磕弓箭，直接切換近戰武器進攻", Set.of("iron_skin")),
    IRON_SKIN("iron_skin", "鐵膚", "&f", CodexCategory.DEFENSE,
            "受到近戰傷害降低 25%", "建議拉開距離改用弓箭／弩／三叉戟輸出", Set.of("bulwark")),
    PHASING("phasing", "虛化", "&b", CodexCategory.DEFENSE,
            "受擊冷卻 12 秒，25% 機率閃避該次攻擊", "閃避後有 12 秒冷卻，可立即繼續追擊", Set.of("blink")),
    REPEL("repel", "震退", "&e", CodexCategory.MOBILITY,
            "受近戰冷卻 10 秒，將半徑 4.5 格玩家彈開", "避開懸崖邊緣作戰，或搭配抗擊退詞綴", Set.of("gravity")),
    LEAPER("leaper", "飛躍", "&a", CodexCategory.MOBILITY,
            "冷卻 9 秒，朝 4～10 格外玩家躍撲", "看見跳起時往側邊走位並準備格擋", Set.of()),
    THUNDER_AURA("thunder_aura", "雷雲", "&b", CodexCategory.MECHANIC,
            "冷卻 14 秒，於目標腳下預警 1.2 秒後落雷（4 傷，不破方塊）", "看到火花環與 ActionBar 預警立即離開原地", Set.of()),
    DEATH_CLOUD("death_cloud", "毒霧", "&2", CodexCategory.MECHANIC,
            "死亡後留下半徑 3 格、持續 5 秒的中毒 I 煙霧", "擊殺後不要馬上衝過去撿戰利品", Set.of()),
    WAR_CRY("war_cry", "戰吼", "&c", CodexCategory.MECHANIC,
            "首次血量 ≤ 50% 時强化 8 格內怪物速度 I／力量 I（6 秒）", "聽到號角聲後留意周圍小怪，優先收掉本體", Set.of()),
    WEBBER("webber", "縛網", "&f", CodexCategory.OFFENSE,
            "命中 25% 機率施加緩速 III（1.2 秒，不放置方塊）", "被定身時立即舉盾或等待 1.2 秒解除", Set.of("frost"));

    public enum CodexCategory {
        ALL("全部"),
        OFFENSE("進攻壓制"),
        DEFENSE("防禦反制"),
        MOBILITY("領域機動"),
        MECHANIC("死亡與光環");

        private final String label;

        CodexCategory(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private final String id;
    private final String displayName;
    private final String colorCode;
    private final CodexCategory category;
    private final String description;
    private final String counterHint;
    private final Set<String> conflictIds;

    EliteAffix(
            String id,
            String displayName,
            String colorCode,
            CodexCategory category,
            String description,
            String counterHint,
            Set<String> conflictIds
    ) {
        this.id = id;
        this.displayName = displayName;
        this.colorCode = colorCode;
        this.category = category;
        this.description = description;
        this.counterHint = counterHint;
        this.conflictIds = conflictIds;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getColorCode() {
        return colorCode;
    }

    public CodexCategory getCategory() {
        return category;
    }

    public String getDescription() {
        return description;
    }

    public String getCounterHint() {
        return counterHint;
    }

    /**
     * 對稱檢查兩個菁英詞條是否互斥。
     */
    public boolean conflictsWith(EliteAffix other) {
        if (other == null || other == this) {
            return false;
        }
        return conflictIds.contains(other.id) || other.conflictIds.contains(this.id);
    }

    public List<String> getConflictNames() {
        Set<String> names = new LinkedHashSet<>();
        for (EliteAffix other : values()) {
            if (other != this && conflictsWith(other)) {
                names.add(other.displayName);
            }
        }
        return new ArrayList<>(names);
    }

    public static EliteAffix fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (EliteAffix a : values()) {
            if (a.id.equals(key) || a.name().equalsIgnoreCase(key)) {
                return a;
            }
        }
        return null;
    }
}
