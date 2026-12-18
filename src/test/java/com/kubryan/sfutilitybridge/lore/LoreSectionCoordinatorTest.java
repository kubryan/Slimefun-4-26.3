package com.kubryan.sfutilitybridge.lore;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LoreSectionCoordinatorTest {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    @Test
    void enforcesFixedSectionOrderAndIsIdempotent() {
        List<Component> base = List.of(Component.text("Slimefun 原生說明"));

        // 1. 先寫食物飽食度
        List<Component> afterFood = LoreSectionCoordinator.rebuildLoreList(
                base,
                LoreSectionCoordinator.Section.FOOD_TOOLTIP,
                List.of(Component.text("飽食度：+6 | 飽和度：+4"))
        );
        // 2. 再寫詞綴
        List<Component> afterAffix = LoreSectionCoordinator.rebuildLoreList(
                afterFood,
                LoreSectionCoordinator.Section.AFFIX,
                List.of(Component.text("✦ 詞綴品質：史詩"), Component.text("• 鋒銳 +2.5 近戰傷害"))
        );
        // 3. 最後寫特殊附魔
        List<Component> afterSpecial = LoreSectionCoordinator.rebuildLoreList(
                afterAffix,
                LoreSectionCoordinator.Section.SPECIAL_ENCHANT,
                List.of(Component.text("吸血 II"))
        );

        assertEquals(5, afterSpecial.size());
        assertTrue(PLAIN.serialize(afterSpecial.get(0)).contains("吸血 II"));
        assertEquals("Slimefun 原生說明", PLAIN.serialize(afterSpecial.get(1)));
        assertTrue(PLAIN.serialize(afterSpecial.get(2)).contains("詞綴品質：史詩"));
        assertTrue(PLAIN.serialize(afterSpecial.get(3)).contains("鋒銳"));
        assertTrue(PLAIN.serialize(afterSpecial.get(4)).contains("飽食度：+6"));

        // 4. 重複覆寫詞綴區段不應重複堆疊，且保留其他三區段
        List<Component> afterAffixRewrite = LoreSectionCoordinator.rebuildLoreList(
                afterSpecial,
                LoreSectionCoordinator.Section.AFFIX,
                List.of(Component.text("✦ 詞綴品質：神話"))
        );
        assertEquals(4, afterAffixRewrite.size());
        assertTrue(PLAIN.serialize(afterAffixRewrite.get(0)).contains("吸血 II"));
        assertEquals("Slimefun 原生說明", PLAIN.serialize(afterAffixRewrite.get(1)));
        assertTrue(PLAIN.serialize(afterAffixRewrite.get(2)).contains("詞綴品質：神話"));
        assertTrue(PLAIN.serialize(afterAffixRewrite.get(3)).contains("飽食度：+6"));
    }
}
