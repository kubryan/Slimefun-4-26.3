package com.kubryan.sfutilitybridge.multiblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.planner.MaterialKey;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Ponder 組裝教學目錄：自動整合所有 SFU 自訂多方塊，並內建 Slimefun 本體常用核心多方塊教學。
 */
public final class PonderCatalog {

    private static final List<PonderStep.PonderEntry> BUILTIN_SLIMEFUN = buildBuiltinSlimefunEntries();

    private PonderCatalog() {
    }

    public static List<PonderStep.PonderEntry> builtinSlimefunEntries() {
        return BUILTIN_SLIMEFUN;
    }

    public static List<PonderStep.PonderEntry> collectAll(SFUtilityBridge plugin) {
        List<PonderStep.PonderEntry> out = new ArrayList<>();
        MultiblockManager mgr = (plugin != null) ? plugin.getMultiblockManager() : null;
        if (mgr != null) {
            for (AbstractSFUMultiblock mb : mgr.getAllMultiblocks()) {
                out.add(fromSfuMultiblock(mb));
            }
        }
        out.addAll(BUILTIN_SLIMEFUN);
        return out;
    }

    public static PonderStep.PonderEntry fromSfuMultiblock(AbstractSFUMultiblock mb) {
        Material icon = (mb.getItem() != null && mb.getItem().getType().isItem())
                ? mb.getItem().getType()
                : Material.LODESTONE;
        String name = MaterialKey.stripColors(mb.getItemName());
        return new PonderStep.PonderEntry(
                mb.getId().toLowerCase(Locale.ROOT),
                name,
                "SFU 自訂多方塊（觸發：" + mb.getStructure().getTriggerMatcher().displayName() + "）",
                icon,
                mb.getStructure(),
                false
        );
    }

    public static @Nullable PonderStep.PonderEntry findById(SFUtilityBridge plugin, String rawId) {
        if (rawId == null || rawId.isBlank()) {
            return null;
        }
        String key = rawId.trim().toLowerCase(Locale.ROOT);
        for (PonderStep.PonderEntry e : collectAll(plugin)) {
            if (e.id().equalsIgnoreCase(key)) {
                return e;
            }
        }
        return null;
    }

    private static List<PonderStep.PonderEntry> buildBuiltinSlimefunEntries() {
        Map<String, PonderStep.PonderEntry> map = new LinkedHashMap<>();

        add(map, "sf_enhanced_crafting_table", "強化工作台", "最常用的 Slimefun 進階合成工作台", Material.CRAFTING_TABLE,
                MultiblockStructure.builder()
                        .layer("D")
                        .layer("C")
                        .key('D', BlockMatcher.material(Material.DISPENSER, "發射器"))
                        .key('C', BlockMatcher.material(Material.CRAFTING_TABLE, "工作台"))
                        .trigger('C')
                        .build());

        add(map, "sf_grind_stone", "磨石機", "研磨礦物、骨粉與粉末材料", Material.OAK_FENCE,
                MultiblockStructure.builder()
                        .layer("D")
                        .layer("F")
                        .key('D', BlockMatcher.material(Material.DISPENSER, "發射器"))
                        .key('F', BlockMatcher.material(Material.OAK_FENCE, "橡木柵欄"))
                        .trigger('F')
                        .build());

        add(map, "sf_armor_forge", "裝甲鍛造台", "鍛造 Slimefun 特殊裝備與防具", Material.ANVIL,
                MultiblockStructure.builder()
                        .layer("D")
                        .layer("A")
                        .key('D', BlockMatcher.material(Material.DISPENSER, "發射器"))
                        .key('A', BlockMatcher.material(Material.ANVIL, "鐵砧"))
                        .trigger('A')
                        .build());

        add(map, "sf_ore_crusher", "碎礦機", "將原礦碎成雙倍礦粉", Material.IRON_BARS,
                MultiblockStructure.builder()
                        .layer("BDB")
                        .layer(" I ")
                        .key('B', BlockMatcher.material(Material.NETHER_BRICKS, "地獄磚"))
                        .key('D', BlockMatcher.material(Material.DISPENSER, "發射器"))
                        .key('I', BlockMatcher.material(Material.IRON_BARS, "鐵欄杆"))
                        .trigger('I')
                        .build());

        add(map, "sf_compressor", "壓縮機", "壓縮碳塊、強化錠與高密度材料", Material.PISTON,
                MultiblockStructure.builder()
                        .layer("BDB")
                        .layer(" P ")
                        .key('B', BlockMatcher.material(Material.NETHER_BRICKS, "地獄磚"))
                        .key('D', BlockMatcher.material(Material.DISPENSER, "發射器"))
                        .key('P', BlockMatcher.material(Material.PISTON, "活塞"))
                        .trigger('P')
                        .build());

        add(map, "sf_smeltery", "冶煉廠", "熔煉合金與各類金屬錠（發射器內放材料）", Material.FURNACE,
                MultiblockStructure.builder()
                        .layer("BBB", "BFB", "BBB")
                        .layer("BBB", "BDB", "BBB")
                        .key('B', BlockMatcher.material(Material.NETHER_BRICKS, "地獄磚"))
                        .key('F', BlockMatcher.material(Material.FURNACE, "熔爐"))
                        .key('D', BlockMatcher.material(Material.DISPENSER, "發射器"))
                        .trigger('D')
                        .build());

        add(map, "sf_magic_workbench", "魔法工作台", "合成魔法與符文道具", Material.BOOKSHELF,
                MultiblockStructure.builder()
                        .layer("BCS")
                        .key('B', BlockMatcher.material(Material.BOOKSHELF, "書櫃"))
                        .key('C', BlockMatcher.material(Material.CRAFTING_TABLE, "工作台"))
                        .key('S', BlockMatcher.material(Material.DISPENSER, "發射器"))
                        .trigger('C')
                        .build());

        add(map, "sf_ore_washer", "洗礦機", "清洗過篩礦石與沙礫取得金屬粉", Material.CAULDRON,
                MultiblockStructure.builder()
                        .layer("C")
                        .layer("D")
                        .layer("F")
                        .key('C', BlockMatcher.material(Material.CAULDRON, "鍋釜"))
                        .key('D', BlockMatcher.material(Material.DISPENSER, "發射器"))
                        .key('F', BlockMatcher.material(Material.OAK_FENCE, "橡木柵欄"))
                        .trigger('F')
                        .build());

        add(map, "sf_pressure_chamber", "高壓艙", "製造強化合金與高壓材料", Material.GLASS,
                MultiblockStructure.builder()
                        .layer("SDS", "S S", "SGS")
                        .layer("   ", "SCS", "   ")
                        .key('S', BlockMatcher.material(Material.SMOOTH_STONE, "平滑石頭"))
                        .key('D', BlockMatcher.material(Material.DISPENSER, "發射器"))
                        .key('G', BlockMatcher.material(Material.GLASS, "玻璃"))
                        .key('C', BlockMatcher.material(Material.CAULDRON, "鍋釜"))
                        .trigger('C')
                        .build());

        add(map, "sf_automated_panning_machine", "自動淘金機", "搭配鐵活板門與鍋釜快速淘洗沙礫", Material.IRON_TRAPDOOR,
                MultiblockStructure.builder()
                        .layer("C")
                        .layer("T")
                        .key('C', BlockMatcher.material(Material.CAULDRON, "鍋釜"))
                        .key('T', BlockMatcher.material(Material.IRON_TRAPDOOR, "鐵活板門"))
                        .trigger('T')
                        .build());

        return List.copyOf(map.values());
    }

    private static void add(
            Map<String, PonderStep.PonderEntry> map,
            String id,
            String displayName,
            String desc,
            Material icon,
            MultiblockStructure structure
    ) {
        map.put(id, new PonderStep.PonderEntry(id, displayName, desc, icon, structure, true));
    }
}
