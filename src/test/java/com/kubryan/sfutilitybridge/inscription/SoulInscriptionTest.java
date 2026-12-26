package com.kubryan.sfutilitybridge.inscription;

import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.ArmorSlot;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.ValidationError;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.ValidationResult;
import com.kubryan.sfutilitybridge.lore.LoreSectionCoordinator;
import com.kubryan.sfutilitybridge.multiblock.MultiblockStructure;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 離線單元測試：驗證鑄魂銘刻台部位校驗、黑名單、覆蓋規則、混穿 4 件套裝、3×3×2 多方塊結構與 Lore 區段排序。
 */
class SoulInscriptionTest {

    @Test
    void armorSlotRecognizesVanillaFourSlotsAndRejectsElytraAndTools() {
        assertEquals(ArmorSlot.HELMET, ArmorSlot.fromArmorMaterial(Material.DIAMOND_HELMET));
        assertEquals(ArmorSlot.HELMET, ArmorSlot.fromArmorMaterial(Material.TURTLE_HELMET));
        assertEquals(ArmorSlot.CHESTPLATE, ArmorSlot.fromArmorMaterial(Material.NETHERITE_CHESTPLATE));
        assertEquals(ArmorSlot.LEGGINGS, ArmorSlot.fromArmorMaterial(Material.IRON_LEGGINGS));
        assertEquals(ArmorSlot.BOOTS, ArmorSlot.fromArmorMaterial(Material.GOLDEN_BOOTS));

        assertNull(ArmorSlot.fromArmorMaterial(Material.ELYTRA));
        assertNull(ArmorSlot.fromArmorMaterial(Material.DIAMOND_SWORD));
        assertNull(ArmorSlot.fromArmorMaterial(Material.NETHERITE_PICKAXE));
        assertNull(ArmorSlot.fromArmorMaterial(Material.CARVED_PUMPKIN));
    }

    @Test
    void validationEnforcesSameSlotBlacklistOverwriteAndVanillaBase() {
        // 正常同部位原版胸甲 + Slimefun 胸甲
        ValidationResult ok = SoulInscriptionRules.validatePure(
                ArmorSlot.CHESTPLATE, false, null,
                ArmorSlot.CHESTPLATE, "HAZMAT_CHESTPLATE", "防化胸甲",
                false, true, "slimefun:hazmat_suit", "輻射免疫"
        );
        assertTrue(ok.valid());
        assertFalse(ok.willOverwriteExisting());

        // 跨部位阻擋（頭盔配胸甲）
        ValidationResult mismatch = SoulInscriptionRules.validatePure(
                ArmorSlot.HELMET, false, null,
                ArmorSlot.CHESTPLATE, "HAZMAT_CHESTPLATE", "防化胸甲",
                false, true, "slimefun:hazmat_suit", "輻射免疫"
        );
        assertFalse(mismatch.valid());
        assertEquals(ValidationError.SLOT_MISMATCH, mismatch.error());

        // Slimefun 裝備不可當基底
        ValidationResult sfBase = SoulInscriptionRules.validatePure(
                ArmorSlot.CHESTPLATE, true, null,
                ArmorSlot.CHESTPLATE, "HAZMAT_CHESTPLATE", "防化胸甲",
                false, true, "slimefun:hazmat_suit", "輻射免疫"
        );
        assertFalse(sfBase.valid());
        assertEquals(ValidationError.BASE_IS_SLIMEFUN, sfBase.error());

        // 黑名單（噴射背包／太空衣）阻擋
        assertTrue(SoulInscriptionModels.isBlacklistedId("CARBONADO_JETPACK", Set.of()));
        assertTrue(SoulInscriptionModels.isBlacklistedId("GALACTIFUN_SPACE_SUIT_CHEST", Set.of()));
        assertTrue(SoulInscriptionModels.isBlacklistedId("CUSTOM_FLIGHT_CHEST", Set.of("CUSTOM_FLIGHT_CHEST")));
        ValidationResult blocked = SoulInscriptionRules.validatePure(
                ArmorSlot.CHESTPLATE, false, null,
                ArmorSlot.CHESTPLATE, "CARBONADO_JETPACK", "黑金剛石噴射背包",
                true, true, null, ""
        );
        assertFalse(blocked.valid());
        assertEquals(ValidationError.SOURCE_BLACKLISTED, blocked.error());

        // 同來源重複銘刻阻擋，不同來源允許覆蓋並標記 willOverwriteExisting
        ValidationResult same = SoulInscriptionRules.validatePure(
                ArmorSlot.BOOTS, false, "FARMER_SHOES",
                ArmorSlot.BOOTS, "FARMER_SHOES", "農夫鞋",
                false, true, null, "防踩壞耕地"
        );
        assertFalse(same.valid());
        assertEquals(ValidationError.SAME_EFFECT_ALREADY, same.error());

        ValidationResult overwrite = SoulInscriptionRules.validatePure(
                ArmorSlot.BOOTS, false, "FARMER_SHOES",
                ArmorSlot.BOOTS, "LONG_FALL_BOOTS", "長墜靴",
                false, true, null, "摔落免傷"
        );
        assertTrue(overwrite.valid());
        assertTrue(overwrite.willOverwriteExisting());
    }

    @Test
    void fullSetCheckSupportsMixedRealAndInscribedFourPieces() {
        List<String> fullFour = List.of("slimefun:hazmat_suit", "slimefun:hazmat_suit", "slimefun:hazmat_suit", "slimefun:hazmat_suit");
        assertTrue(SoulInscriptionRules.hasFullSet(fullFour, "slimefun:hazmat_suit"));

        List<String> mixedWrong = List.of("slimefun:hazmat_suit", "slimefun:hazmat_suit", "slimefun:hazmat_suit", "slimefun:bee_armor");
        assertFalse(SoulInscriptionRules.hasFullSet(mixedWrong, "slimefun:hazmat_suit"));
        assertFalse(SoulInscriptionRules.hasFullSet(mixedWrong, "slimefun:bee_armor"));
    }

    @Test
    void multiblockStructureIsValid3x3x2WithCoreTrigger() {
        MultiblockStructure s = SoulInscriptionSlimefunRegistry.buildForgeStructure();
        assertEquals(3, s.getWidth());
        assertEquals(2, s.getHeight());
        assertEquals(3, s.getDepth());
        assertEquals('F', s.getTriggerChar());
        assertEquals(1, s.getTriggerY());
        assertEquals(Material.SCULK_SHRIEKER, s.getTriggerMatcher().previewBlockMaterial());
        assertFalse(s.computeMaterialSummary().isEmpty());
    }

    @Test
    void loreSectionCoordinatorPlacesSoulInscriptionAfterNativeAndReplacesIdempotently() {
        List<Component> existing = List.of(Component.text("原生裝備說明"));
        Component line1 = Component.text("✦ 鑄魂銘刻：防化胸甲");
        List<Component> afterFirst = LoreSectionCoordinator.rebuildLoreList(
                existing, LoreSectionCoordinator.Section.SOUL_INSCRIPTION, List.of(line1)
        );
        assertEquals(2, afterFirst.size());
        assertEquals(LoreSectionCoordinator.SOUL_INSCRIPTION_INSERTION, afterFirst.get(1).insertion());

        Component line2 = Component.text("✦ 鑄魂銘刻：史萊姆胸甲");
        List<Component> afterReplace = LoreSectionCoordinator.rebuildLoreList(
                afterFirst, LoreSectionCoordinator.Section.SOUL_INSCRIPTION, List.of(line2)
        );
        assertEquals(2, afterReplace.size());
        assertEquals(LoreSectionCoordinator.SOUL_INSCRIPTION_INSERTION, afterReplace.get(1).insertion());
    }

    @Test
    void supportsVanillaElytraFusionMutualExclusionAndOverwriteWarning() {
        // 來源部位解析：純原版鞘翅 -> 胸甲；Slimefun 鞘翅 -> 拒絕 (null)；PLAYER_HEAD 擴充頭盔 -> 頭盔
        assertEquals(ArmorSlot.CHESTPLATE, ArmorSlot.fromSourceMaterial(Material.ELYTRA, false, false));
        assertNull(ArmorSlot.fromSourceMaterial(Material.ELYTRA, true, true));
        assertEquals(ArmorSlot.HELMET, ArmorSlot.fromSourceMaterial(Material.PLAYER_HEAD, true, true));
        assertNull(ArmorSlot.fromSourceMaterial(Material.PLAYER_HEAD, true, false));
        assertNull(ArmorSlot.fromSourceMaterial(Material.PLAYER_HEAD, false, false));

        // 原版胸甲 + 原版鞘翅 -> 合法
        ValidationResult elytraOk = SoulInscriptionRules.validatePure(
                ArmorSlot.CHESTPLATE, false, null,
                ArmorSlot.CHESTPLATE, SoulInscriptionModels.ELYTRA_GLIDER_SOURCE_ID, SoulInscriptionModels.ELYTRA_GLIDER_DISPLAY_NAME,
                false, true, null, "原版鞘翅滑翔"
        );
        assertTrue(elytraOk.valid());
        assertFalse(elytraOk.willOverwriteExisting());
        assertFalse(elytraOk.willRemoveExistingElytra());

        // 原版頭盔 + 原版鞘翅 -> 部位不符
        ValidationResult wrongSlot = SoulInscriptionRules.validatePure(
                ArmorSlot.HELMET, false, null,
                ArmorSlot.CHESTPLATE, SoulInscriptionModels.ELYTRA_GLIDER_SOURCE_ID, SoulInscriptionModels.ELYTRA_GLIDER_DISPLAY_NAME,
                false, true, null, "原版鞘翅滑翔"
        );
        assertFalse(wrongSlot.valid());
        assertEquals(ValidationError.SLOT_MISMATCH, wrongSlot.error());

        // 已融合鞘翅的胸甲再銘刻其他黏液胸甲 -> 允許覆寫但標記 willRemoveExistingElytra = true
        ValidationResult overwriteElytra = SoulInscriptionRules.validatePure(
                ArmorSlot.CHESTPLATE, false, SoulInscriptionModels.ELYTRA_GLIDER_SOURCE_ID,
                ArmorSlot.CHESTPLATE, "HAZMAT_CHESTPLATE", "防化胸甲",
                false, true, "slimefun:hazmat_suit", "輻射免疫"
        );
        assertTrue(overwriteElytra.valid());
        assertTrue(overwriteElytra.willOverwriteExisting());
        assertTrue(overwriteElytra.willRemoveExistingElytra());

        // 重複融合鞘翅 -> 阻擋
        ValidationResult dupElytra = SoulInscriptionRules.validatePure(
                ArmorSlot.CHESTPLATE, false, SoulInscriptionModels.ELYTRA_GLIDER_SOURCE_ID,
                ArmorSlot.CHESTPLATE, SoulInscriptionModels.ELYTRA_GLIDER_SOURCE_ID, SoulInscriptionModels.ELYTRA_GLIDER_DISPLAY_NAME,
                false, true, null, "原版鞘翅滑翔"
        );
        assertFalse(dupElytra.valid());
        assertEquals(ValidationError.SAME_EFFECT_ALREADY, dupElytra.error());
    }

    @Test
    void blacklistsCustomEventArmorAddonsWhileAllowingInfinityExpansion() {
        assertTrue(SoulInscriptionModels.isBlacklistedAddon("SlimeTinker", "io.github.sefiraat.slimetinker.Armor", Set.of()));
        assertTrue(SoulInscriptionModels.isBlacklistedAddon("FoxyMachines", "me.gallowsdove.foxymachines.Armor", Set.of()));
        assertTrue(SoulInscriptionModels.isBlacklistedAddon("Obsidian-Armor", "com.example.ObsidianArmor", Set.of()));
        assertTrue(SoulInscriptionModels.isBlacklistedAddon("SomeCustomAddon", "com.example.Custom", Set.of("somecustomaddon")));

        // InfinityExpansion 無盡甲允許銘刻並正確顯示套裝標籤
        assertFalse(SoulInscriptionModels.isBlacklistedAddon("InfinityExpansion", "io.github.mooy1.infinityexpansion.items.gear.InfinityArmor", Set.of()));
        assertEquals("無盡套裝 4件", SoulInscriptionRules.friendlySetLabel("infinityexpansion:infinity_armor"));
    }
}
