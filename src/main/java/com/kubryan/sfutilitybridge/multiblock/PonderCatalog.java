package com.kubryan.sfutilitybridge.multiblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.planner.MaterialKey;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.multiblocks.MultiBlock;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.BlockFace;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Ponder 組裝教學目錄：
 * <ol>
 *     <li>自動整合所有 SFU 自訂多方塊。</li>
 *     <li>內建 Slimefun4 RC-37 全 13 座官方核心多方塊（附中文名稱、正確朝向與 Tag 比對）。</li>
 *     <li>執行期動態讀取 {@code Slimefun.getRegistry().getMultiBlocks()}，自動匯入所有已安裝 Slimefun 擴充插件的多方塊並去重快取。</li>
 * </ol>
 */
public final class PonderCatalog {

    private static final Set<String> BUILTIN_SLIMEFUN_CORE_IDS = Set.of(
            "ENHANCED_CRAFTING_TABLE",
            "GRIND_STONE",
            "ARMOR_FORGE",
            "ORE_CRUSHER",
            "COMPRESSOR",
            "SMELTERY",
            "MAKESHIFT_SMELTERY",
            "MAGIC_WORKBENCH",
            "ORE_WASHER",
            "PRESSURE_CHAMBER",
            "AUTOMATED_PANNING_MACHINE",
            "JUICER",
            "TABLE_SAW"
    );

    private static final List<PonderStep.PonderEntry> BUILTIN_SLIMEFUN = buildBuiltinSlimefunEntries();

    private static volatile int cachedRegistrySize = -1;
    private static volatile List<PonderStep.PonderEntry> cachedAddonEntries = List.of();

    private PonderCatalog() {
    }

    public static List<PonderStep.PonderEntry> builtinSlimefunEntries() {
        return BUILTIN_SLIMEFUN;
    }

    public static boolean isCoveredByBuiltinCore(@Nullable String slimefunItemId) {
        if (slimefunItemId == null || slimefunItemId.isBlank()) {
            return false;
        }
        return BUILTIN_SLIMEFUN_CORE_IDS.contains(slimefunItemId.trim().toUpperCase(Locale.ROOT));
    }

    public static List<PonderStep.PonderEntry> collectAll(SFUtilityBridge plugin) {
        List<PonderStep.PonderEntry> out = new ArrayList<>();
        Set<String> seenSfIds = new LinkedHashSet<>(BUILTIN_SLIMEFUN_CORE_IDS);

        MultiblockManager mgr = (plugin != null) ? plugin.getMultiblockManager() : null;
        if (mgr != null) {
            for (AbstractSFUMultiblock mb : mgr.getAllMultiblocks()) {
                out.add(fromSfuMultiblock(mb));
                if (mb.getId() != null) {
                    seenSfIds.add(mb.getId().trim().toUpperCase(Locale.ROOT));
                }
            }
        }

        out.addAll(BUILTIN_SLIMEFUN);

        for (PonderStep.PonderEntry addonEntry : collectDynamicSlimefunAddonEntries()) {
            String rawSfId = addonEntry.id().startsWith("sf_addon_")
                    ? addonEntry.id().substring("sf_addon_".length()).toUpperCase(Locale.ROOT)
                    : addonEntry.id().toUpperCase(Locale.ROOT);
            if (seenSfIds.add(rawSfId)) {
                out.add(addonEntry);
            }
        }

        return out;
    }

    /**
     * 動態讀取 Slimefun Registry 中所有已註冊的多方塊，自動轉換尚未涵蓋的擴充插件多方塊並快取結果。
     */
    private static List<PonderStep.PonderEntry> collectDynamicSlimefunAddonEntries() {
        try {
            if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                return List.of();
            }
            List<MultiBlock> registered = Slimefun.getRegistry().getMultiBlocks();
            if (registered == null || registered.isEmpty()) {
                cachedRegistrySize = 0;
                cachedAddonEntries = List.of();
                return List.of();
            }
            if (registered.size() == cachedRegistrySize) {
                return cachedAddonEntries;
            }

            List<PonderStep.PonderEntry> discovered = new ArrayList<>();
            Set<String> seenIds = new LinkedHashSet<>();

            for (MultiBlock mb : registered) {
                if (mb == null) {
                    continue;
                }
                SlimefunItem sfItem = mb.getSlimefunItem();
                if (sfItem == null || sfItem.isDisabled()) {
                    continue;
                }
                String sfId = sfItem.getId();
                if (sfId == null || sfId.isBlank() || isCoveredByBuiltinCore(sfId)) {
                    continue;
                }
                String normId = sfId.trim().toUpperCase(Locale.ROOT);
                if (!seenIds.add(normId)) {
                    continue;
                }

                MultiblockStructure structure = convertSlimefunMultiBlock(mb.getStructure(), mb.getTriggerBlock());
                if (structure == null) {
                    continue;
                }

                String displayName = MaterialKey.stripColors(sfItem.getItemName());
                if (displayName.isBlank()) {
                    displayName = normId;
                }
                String addonName = (sfItem.getAddon() != null && sfItem.getAddon().getName() != null)
                        ? sfItem.getAddon().getName().trim()
                        : "Slimefun 擴充";
                Material icon = (sfItem.getItem() != null && sfItem.getItem().getType().isItem()
                        && !sfItem.getItem().getType().isAir())
                        ? sfItem.getItem().getType()
                        : structure.getTriggerMatcher().representativeItem().getType();
                if (icon == null || !icon.isItem() || icon.isAir()) {
                    icon = Material.CRAFTING_TABLE;
                }

                String desc = "擴充多方塊（觸發：" + structure.getTriggerMatcher().displayName() + "）";
                discovered.add(new PonderStep.PonderEntry(
                        "sf_addon_" + normId.toLowerCase(Locale.ROOT),
                        displayName,
                        desc,
                        icon,
                        structure,
                        true,
                        PonderStep.SourceKind.SLIMEFUN_ADDON,
                        addonName
                ));
            }

            List<PonderStep.PonderEntry> immutable = List.copyOf(discovered);
            cachedAddonEntries = immutable;
            cachedRegistrySize = registered.size();
            return immutable;
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    /**
     * 將 Slimefun 原生 {@code Material[9]}（3×3 直立切面：0..2 頂層、3..5 中層、6..8 底層）與 {@code triggerFace}
     * 精準轉換為 {@link MultiblockStructure}（純邏輯方法，離線 JUnit 5 測試安全）。
     */
    public static @Nullable MultiblockStructure convertSlimefunMultiBlock(
            @Nullable Material[] blocks,
            @Nullable BlockFace triggerFace
    ) {
        if (blocks == null || blocks.length != 9) {
            return null;
        }

        // Slimefun 觸發索引規則：DOWN -> 玩家點頂中(1)；UP -> 玩家點底中(7)；SELF -> 玩家點正中(4)
        int triggerIndex = resolveSlimefunTriggerIndex(blocks, triggerFace);
        if (triggerIndex < 0) {
            return null;
        }

        // 找出實際有方塊的列（層）與欄範圍，避免多餘空層／空邊
        int minRow = 3;
        int maxRow = -1;
        int minCol = 3;
        int maxCol = -1;
        for (int idx = 0; idx < 9; idx++) {
            if (blocks[idx] == null) {
                continue;
            }
            int row = idx / 3; // 0=TOP(Y2), 1=MID(Y1), 2=BOT(Y0)
            int col = idx % 3;
            minRow = Math.min(minRow, row);
            maxRow = Math.max(maxRow, row);
            minCol = Math.min(minCol, col);
            maxCol = Math.max(maxCol, col);
        }
        if (maxRow < 0 || maxCol < 0) {
            return null;
        }

        MultiblockStructure.Builder builder = MultiblockStructure.builder();
        char nextChar = 'A';

        // MultiblockStructure.layer() 由底層往頂層加入（row = maxRow 遞減至 minRow）
        for (int row = maxRow; row >= minRow; row--) {
            StringBuilder line = new StringBuilder(maxCol - minCol + 1);
            for (int col = minCol; col <= maxCol; col++) {
                int idx = row * 3 + col;
                Material mat = blocks[idx];
                if (mat == null) {
                    line.append(' ');
                    continue;
                }
                char sym;
                if (idx == triggerIndex) {
                    sym = 'T';
                } else {
                    if (nextChar == 'T') {
                        nextChar++;
                    }
                    sym = nextChar++;
                }
                builder.key(sym, matcherForSlimefunMaterial(mat, idx));
                line.append(sym);
            }
            builder.layer(line.toString());
        }

        builder.trigger('T');
        return builder.build();
    }

    private static int resolveSlimefunTriggerIndex(Material[] blocks, @Nullable BlockFace triggerFace) {
        int preferred;
        if (triggerFace == BlockFace.DOWN) {
            preferred = 1;
        } else if (triggerFace == BlockFace.UP) {
            preferred = 7;
        } else {
            preferred = 4;
        }
        if (blocks[preferred] != null) {
            return preferred;
        }
        // 若極少數擴充將目標面設於空格，退回第一個非空方塊避免拋錯
        for (int idx = 0; idx < 9; idx++) {
            if (blocks[idx] != null) {
                return idx;
            }
        }
        return -1;
    }

    private static BlockMatcher matcherForSlimefunMaterial(Material mat, int slotIndex) {
        String name = mat.name();
        if (mat == Material.FIRE || mat == Material.SOUL_FIRE || mat == Material.FLINT_AND_STEEL) {
            return BlockMatcher.lazyTag("fire", () -> Tag.FIRE, Material.FIRE, Material.FLINT_AND_STEEL, "火焰（下方放地獄石點火）");
        }
        if (name.endsWith("_FENCE") && !name.contains("NETHER_BRICK")) {
            return BlockMatcher.lazyTag("wooden_fences", () -> Tag.WOODEN_FENCES, mat, mat, "任意木柵欄");
        }
        if (name.endsWith("_TRAPDOOR") && !name.contains("IRON") && !name.contains("COPPER")) {
            return BlockMatcher.lazyTag("wooden_trapdoors", () -> Tag.WOODEN_TRAPDOORS, mat, mat, "任意木質活板門");
        }
        if (name.endsWith("_LOG") || name.endsWith("_WOOD")) {
            return BlockMatcher.lazyTag("logs", () -> Tag.LOGS, mat, mat, "任意原木");
        }
        if (mat == Material.DISPENSER) {
            BlockFace face = (slotIndex == 1) ? BlockFace.DOWN : BlockFace.UP;
            String label = (face == BlockFace.DOWN) ? "發射器（朝下）" : "發射器（朝上）";
            return BlockMatcher.material(Material.DISPENSER, label, face);
        }
        return BlockMatcher.material(mat, friendlyMaterialNameZh(mat));
    }

    public static String friendlyMaterialNameZh(Material mat) {
        if (mat == null) {
            return "方塊";
        }
        return switch (mat.name()) {
            case "CRAFTING_TABLE" -> "工作台";
            case "DISPENSER" -> "發射器";
            case "DROPPER" -> "投擲器";
            case "HOPPER" -> "漏斗";
            case "FURNACE" -> "熔爐";
            case "BLAST_FURNACE" -> "高爐";
            case "SMOKER" -> "煙燻爐";
            case "CAULDRON" -> "鍋釜";
            case "ANVIL" -> "鐵砧";
            case "PISTON" -> "活塞";
            case "STICKY_PISTON" -> "黏性活塞";
            case "GLASS" -> "玻璃";
            case "IRON_BARS" -> "鐵欄杆";
            case "NETHER_BRICKS" -> "地獄磚";
            case "NETHER_BRICK_FENCE" -> "地獄磚柵欄";
            case "BRICKS" -> "紅磚塊";
            case "BOOKSHELF" -> "書櫃";
            case "IRON_BLOCK" -> "鐵磚";
            case "GOLD_BLOCK" -> "金磚";
            case "DIAMOND_BLOCK" -> "鑽石磚";
            case "EMERALD_BLOCK" -> "綠寶石磚";
            case "REDSTONE_BLOCK" -> "紅石磚";
            case "COPPER_BLOCK" -> "銅磚";
            case "OBSIDIAN" -> "黑曜石";
            case "CRYING_OBSIDIAN" -> "哭泣的黑曜石";
            case "STONE_BRICKS" -> "石磚";
            case "SMOOTH_STONE" -> "平滑石頭";
            case "SMOOTH_STONE_SLAB" -> "平滑石半磚";
            case "STONECUTTER" -> "切石機";
            case "GRINDSTONE" -> "砂輪";
            case "SMITHING_TABLE" -> "鍛造台";
            case "ENCHANTING_TABLE" -> "附魔台";
            case "BREWING_STAND" -> "釀造台";
            case "CAMPFIRE" -> "營火";
            case "SOUL_CAMPFIRE" -> "靈魂營火";
            case "MAGMA_BLOCK" -> "岩漿塊";
            case "BEACON" -> "烽火台";
            case "END_ROD" -> "終界燭";
            case "CHEST" -> "儲物箱";
            case "BARREL" -> "木桶";
            case "COMPOSTER" -> "堆肥桶";
            case "LECTERN" -> "講台";
            case "LOOM" -> "織布機";
            case "CARTOGRAPHY_TABLE" -> "製圖台";
            case "FLETCHING_TABLE" -> "製箭台";
            case "BELL" -> "鐘";
            case "JUKEBOX" -> "唱片機";
            case "NOTE_BLOCK" -> "音符盒";
            case "GLOWSTONE" -> "螢光石";
            case "SEA_LANTERN" -> "海燈籠";
            case "QUARTZ_BLOCK" -> "石英方塊";
            case "IRON_TRAPDOOR" -> "鐵活板門";
            case "LIGHTNING_ROD" -> "避雷針";
            default -> mat.name();
        };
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
                false,
                PonderStep.SourceKind.SFU_CUSTOM,
                null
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

        BlockMatcher dispenserUp = BlockMatcher.material(Material.DISPENSER, "發射器（朝上）", BlockFace.UP);
        BlockMatcher dispenserDown = BlockMatcher.material(Material.DISPENSER, "發射器（朝下）", BlockFace.DOWN);
        BlockMatcher dispenserAny = BlockMatcher.material(Material.DISPENSER, "發射器");
        BlockMatcher woodenFence = BlockMatcher.lazyTag(
                "wooden_fences", () -> Tag.WOODEN_FENCES, Material.OAK_FENCE, Material.OAK_FENCE, "任意木柵欄"
        );
        BlockMatcher woodenTrapdoor = BlockMatcher.lazyTag(
                "wooden_trapdoors", () -> Tag.WOODEN_TRAPDOORS, Material.OAK_TRAPDOOR, Material.OAK_TRAPDOOR, "任意木質活板門"
        );
        BlockMatcher fireBlock = BlockMatcher.lazyTag(
                "fire", () -> Tag.FIRE, Material.FIRE, Material.FLINT_AND_STEEL, "火焰（下方放地獄石點火）"
        );

        // 1. EnhancedCraftingTable
        add(map, "sf_enhanced_crafting_table", "強化工作台",
                "底層發射器 → 上層工作台（右鍵工作台合成）", Material.CRAFTING_TABLE,
                MultiblockStructure.builder()
                        .layer("D")
                        .layer("C")
                        .key('D', dispenserUp)
                        .key('C', BlockMatcher.material(Material.CRAFTING_TABLE, "工作台"))
                        .trigger('C')
                        .build());

        // 2. GrindStone
        add(map, "sf_grind_stone", "磨石機",
                "底層朝上發射器 → 上層任意木柵欄（右鍵柵欄研磨）", Material.OAK_FENCE,
                MultiblockStructure.builder()
                        .layer("D")
                        .layer("F")
                        .key('D', dispenserUp)
                        .key('F', woodenFence)
                        .trigger('F')
                        .build());

        // 3. ArmorForge
        add(map, "sf_armor_forge", "裝甲鍛造台",
                "底層朝上發射器 → 上層鐵砧（右鍵鐵砧鍛造防具）", Material.ANVIL,
                MultiblockStructure.builder()
                        .layer("D")
                        .layer("A")
                        .key('D', dispenserUp)
                        .key('A', BlockMatcher.material(Material.ANVIL, "鐵砧"))
                        .trigger('A')
                        .build());

        // 4. OreCrusher
        add(map, "sf_ore_crusher", "碎礦機",
                "底層 鐵欄杆-朝上發射器-鐵欄杆 → 上層地獄磚柵欄", Material.NETHER_BRICK_FENCE,
                MultiblockStructure.builder()
                        .layer("IDI")
                        .layer(" N ")
                        .key('I', BlockMatcher.material(Material.IRON_BARS, "鐵欄杆"))
                        .key('D', dispenserUp)
                        .key('N', BlockMatcher.material(Material.NETHER_BRICK_FENCE, "地獄磚柵欄"))
                        .trigger('N')
                        .build());

        // 5. Compressor
        add(map, "sf_compressor", "壓縮機",
                "底層 活塞-朝上發射器-活塞 → 上層地獄磚柵欄", Material.PISTON,
                MultiblockStructure.builder()
                        .layer("PDP")
                        .layer(" N ")
                        .key('P', BlockMatcher.material(Material.PISTON, "活塞"))
                        .key('D', dispenserUp)
                        .key('N', BlockMatcher.material(Material.NETHER_BRICK_FENCE, "地獄磚柵欄"))
                        .trigger('N')
                        .build());

        // 6. Smeltery
        add(map, "sf_smeltery", "冶煉廠",
                "底層點火（下墊地獄石）→ 中層地獄磚＋朝上發射器 → 頂層地獄磚柵欄", Material.NETHER_BRICKS,
                MultiblockStructure.builder()
                        .layer(" F ")
                        .layer("BDB")
                        .layer(" N ")
                        .key('F', fireBlock)
                        .key('B', BlockMatcher.material(Material.NETHER_BRICKS, "地獄磚"))
                        .key('D', dispenserUp)
                        .key('N', BlockMatcher.material(Material.NETHER_BRICK_FENCE, "地獄磚柵欄"))
                        .trigger('N')
                        .build());

        // 7. MakeshiftSmeltery
        add(map, "sf_makeshift_smeltery", "簡易冶煉廠",
                "底層點火（下墊地獄石）→ 中層紅磚塊＋朝上發射器 → 頂層木柵欄", Material.BRICKS,
                MultiblockStructure.builder()
                        .layer(" F ")
                        .layer("BDB")
                        .layer(" W ")
                        .key('F', fireBlock)
                        .key('B', BlockMatcher.material(Material.BRICKS, "紅磚塊"))
                        .key('D', dispenserUp)
                        .key('W', woodenFence)
                        .trigger('W')
                        .build());

        // 8. MagicWorkbench
        add(map, "sf_magic_workbench", "魔法工作台",
                "單層橫排：書櫃 - 工作台（右鍵觸發）- 發射器", Material.BOOKSHELF,
                MultiblockStructure.builder()
                        .layer("BCD")
                        .key('B', BlockMatcher.material(Material.BOOKSHELF, "書櫃"))
                        .key('C', BlockMatcher.material(Material.CRAFTING_TABLE, "工作台"))
                        .key('D', dispenserAny)
                        .trigger('C')
                        .build());

        // 9. OreWasher
        add(map, "sf_ore_washer", "洗礦機",
                "底層鍋釜 → 中層任意木柵欄（右鍵觸發）→ 頂層發射器", Material.CAULDRON,
                MultiblockStructure.builder()
                        .layer("C")
                        .layer("F")
                        .layer("D")
                        .key('C', BlockMatcher.material(Material.CAULDRON, "鍋釜"))
                        .key('F', woodenFence)
                        .key('D', dispenserUp)
                        .trigger('F')
                        .build());

        // 10. PressureChamber
        add(map, "sf_pressure_chamber", "高壓艙",
                "3×3 直立：底層 活塞-鍋釜-活塞 → 中層 活塞-玻璃-活塞 → 頂層 平滑石半磚-朝下發射器-平滑石半磚", Material.GLASS,
                MultiblockStructure.builder()
                        .layer("PCP")
                        .layer("PGP")
                        .layer("SDS")
                        .key('P', BlockMatcher.material(Material.PISTON, "活塞"))
                        .key('C', BlockMatcher.material(Material.CAULDRON, "鍋釜"))
                        .key('G', BlockMatcher.material(Material.GLASS, "玻璃"))
                        .key('S', BlockMatcher.material(Material.SMOOTH_STONE_SLAB, "平滑石半磚"))
                        .key('D', dispenserDown)
                        .trigger('C')
                        .build());

        // 11. AutomatedPanningMachine
        add(map, "sf_automated_panning_machine", "自動淘金機",
                "底層鍋釜 → 上層任意木質活板門（右鍵活板門淘洗沙礫）", Material.OAK_TRAPDOOR,
                MultiblockStructure.builder()
                        .layer("C")
                        .layer("T")
                        .key('C', BlockMatcher.material(Material.CAULDRON, "鍋釜"))
                        .key('T', woodenTrapdoor)
                        .trigger('T')
                        .build());

        // 12. Juicer
        add(map, "sf_juicer", "榨汁機",
                "底層朝上發射器 → 中層地獄磚柵欄（右鍵觸發）→ 頂層玻璃", Material.GLASS_BOTTLE,
                MultiblockStructure.builder()
                        .layer("D")
                        .layer("N")
                        .layer("G")
                        .key('D', dispenserUp)
                        .key('N', BlockMatcher.material(Material.NETHER_BRICK_FENCE, "地獄磚柵欄"))
                        .key('G', BlockMatcher.material(Material.GLASS, "玻璃"))
                        .trigger('N')
                        .build());

        // 13. TableSaw
        add(map, "sf_table_saw", "鋸木台",
                "底層鐵磚 → 上層 平滑石半磚-切石機（右鍵觸發）-平滑石半磚", Material.STONECUTTER,
                MultiblockStructure.builder()
                        .layer(" I ")
                        .layer("SCS")
                        .key('I', BlockMatcher.material(Material.IRON_BLOCK, "鐵磚"))
                        .key('S', BlockMatcher.material(Material.SMOOTH_STONE_SLAB, "平滑石半磚"))
                        .key('C', BlockMatcher.material(Material.STONECUTTER, "切石機"))
                        .trigger('C')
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
        map.put(id, new PonderStep.PonderEntry(id, displayName, desc, icon, structure, true, PonderStep.SourceKind.SLIMEFUN_CORE, null));
    }
}
