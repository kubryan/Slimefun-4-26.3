package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.apotheosis.EnchantingTableStats;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * 基岩版（Geyser / Floodgate）Apotheosis 擴充包原生表單（附魔台三屬性明細）。
 */
final class BedrockApotheosisForms {

    private final BedrockFormSupport support;

    BedrockApotheosisForms(BedrockFormSupport support) {
        this.support = support;
    }

    boolean openEnchantingStatsForm(Player player, EnchantingTableStats stats) {
        if (stats == null || !support.isAvailableFor(player)) {
            return false;
        }
        int unlock = support.getPlugin().getApotheosisManager() != null
                ? support.getPlugin().getApotheosisManager().getConfig().getEnchantingSpecialUnlockPower()
                : 30;
        int bonusPct = (int) Math.round(stats.specialEnchantBonusChance(unlock) * 100.0);

        String content = "力量（Eterna）：" + stats.power() + " / " + stats.maxPower()
                + "（等級上限 " + stats.effectiveLevelCap() + " 級）\n"
                + "奧秘（Arcana）：" + stats.arcana() + "%（特殊附魔額外觸發率 " + bonusPct + "%）\n"
                + "穩定（Stability）：" + stats.stability() + "%（詛咒抵銷率 " + stats.stability() + "%）\n\n"
                + (stats.unlocksSpecialEnchants(unlock)
                ? "✔ 已達力量門檻，特殊附魔已解鎖進池！"
                : "✖ 放置更多書架使力量達 " + unlock + " 可解鎖特殊附魔進池。");

        return support.sendSimpleForm(
                player,
                "✦ 附魔台三屬性明細",
                content,
                List.of("關閉"),
                idx -> {},
                null
        );
    }
}
