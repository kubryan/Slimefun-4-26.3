package com.kubryan.sfutilitybridge.multiblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.SlimefunAddon;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import io.github.thebusybiscuit.slimefun4.core.multiblocks.MultiBlockMachine;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * SFUtilityBridge 通用多方塊結構基底類別（基於 Slimefun {@link MultiBlockMachine} 擴充）。
 * <p>
 * 未來新增任何互動型多方塊時，只需繼承此類並實作：
 * <ol>
 *     <li>建構時傳入 {@link MultiblockStructure} 分層圖案定義</li>
 *     <li>覆寫 {@link #onMultiblockInteract(Player, Block, MultiblockValidator.MultiblockMatch)}</li>
 *     <li>（選填）呼叫 {@link #attachResearch(NamespacedKey, int, String, int)} 綁定專屬研究</li>
 * </ol>
 * 基底會自動處理：任意尺寸四方向驗證、研究解鎖檢查、領地權限檢查、板手粒子診斷、Slimefun 指南逐層平面圖與材料總表。
 */
public abstract class AbstractSFUMultiblock extends MultiBlockMachine {

    protected final SFUtilityBridge plugin;
    private final MultiblockStructure structure;

    protected AbstractSFUMultiblock(
            SFUtilityBridge plugin,
            ItemGroup itemGroup,
            SlimefunItemStack item,
            MultiblockStructure structure
    ) {
        super(itemGroup, item, buildRepresentativeGuideRecipe(structure), BlockFace.SELF);
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.structure = Objects.requireNonNull(structure, "structure");
    }

    public MultiblockStructure getStructure() {
        return structure;
    }

    /**
     * 方便子類別為各自多方塊綁定獨立 Slimefun 研究（不強制共用，也不預設免研究）。
     */
    public AbstractSFUMultiblock attachResearch(NamespacedKey key, int researchId, String researchName, int levelCost) {
        Research research = new Research(key, researchId, researchName, levelCost);
        research.addItems(this);
        research.register();
        return this;
    }

    @Override
    public void register(SlimefunAddon addon) {
        super.register(addon);
        if (plugin.getMultiblockManager() != null) {
            plugin.getMultiblockManager().registerMultiblock(this);
        }
    }

    /**
     * Slimefun 原生固定 3×3 互動回呼（由 {@link MultiblockManager} 接管任意尺寸四方向驗證，故此處轉交驗證器）。
     */
    @Override
    public final void onInteract(Player p, Block b) {
        if (plugin.getMultiblockManager() != null) {
            plugin.getMultiblockManager().tryTriggerSpecific(p, b, this);
        }
    }

    /**
     * 當玩家右鍵觸發方塊、且通過「研究解鎖 + 領地權限 + 完整結構驗證」後呼叫。
     * 子類別在此實作任意互動行為（不限配方加工）。
     */
    public abstract void onMultiblockInteract(
            Player player,
            Block triggerBlock,
            MultiblockValidator.MultiblockMatch match
    );

    /**
     * 自動產生 Slimefun 指南逐層結構顯示與材料總表（實作 {@link io.github.thebusybiscuit.slimefun4.core.attributes.RecipeDisplayItem}）。
     */
    @Override
    public List<ItemStack> getDisplayRecipes() {
        List<ItemStack> pairs = new ArrayList<>();

        // 1. 總覽與材料總表
        List<String> overviewLore = new ArrayList<>();
        overviewLore.add("&7結構尺寸：&f" + structure.getWidth() + " (寬) × "
                + structure.getHeight() + " (高) × " + structure.getDepth() + " (深)");
        overviewLore.add("&7旋轉支援：&a東 / 南 / 西 / 北四方向皆可");
        overviewLore.add("&7觸發方塊：&e" + structure.getTriggerMatcher().displayName() + " &8(圖中標記 ★)");
        overviewLore.add("&7結構診斷：&b使用 SFU 診斷板手或 Fluffy Wrench 右鍵觸發方塊");
        pairs.add(makeGuideCard(Material.BOOK, "&6&l結構總覽與方向說明", overviewLore));

        List<String> matLore = new ArrayList<>();
        for (MultiblockStructure.MaterialSummary summary : structure.computeMaterialSummary()) {
            matLore.add("&f▪ " + summary.matcher().displayName() + " &e×" + summary.count());
        }
        matLore.add("");
        matLore.add("&8提示：手持 SFU 診斷板手右鍵空氣可開互動藍圖檢視器");
        pairs.add(makeGuideCard(Material.CHEST, "&a&l建造材料總表", matLore));

        // 2. 逐層平面圖與該層圖例
        List<String[]> layers = structure.getLayers();
        for (int y = 0; y < layers.size(); y++) {
            String[] rows = layers.get(y);
            List<String> mapLore = new ArrayList<>();
            mapLore.add("&8[上=北 / 下=南 / 左=西 / 右=東]");
            mapLore.add("");

            Map<Character, BlockMatcher> usedInLayer = new LinkedHashMap<>();
            for (int z = 0; z < rows.length; z++) {
                String row = rows[z];
                StringBuilder line = new StringBuilder("&7");
                for (int x = 0; x < row.length(); x++) {
                    char ch = row.charAt(x);
                    if (ch == MultiblockStructure.CHAR_IGNORE) {
                        line.append("&8· ");
                    } else if (ch == MultiblockStructure.CHAR_MUST_AIR) {
                        line.append("&7□ ");
                        usedInLayer.putIfAbsent(ch, BlockMatcher.air());
                    } else if (ch == structure.getTriggerChar() && y == structure.getTriggerY()) {
                        line.append("&e&l★ ");
                        usedInLayer.putIfAbsent(ch, structure.getTriggerMatcher());
                    } else {
                        line.append("&b").append(ch).append(" ");
                        usedInLayer.putIfAbsent(ch, structure.getKeyMap().get(ch));
                    }
                }
                mapLore.add(line.toString());
            }

            pairs.add(makeGuideCard(
                    Material.FILLED_MAP,
                    "&b&l第 " + (y + 1) + " 層（Y+" + y + "）平面圖",
                    mapLore
            ));

            List<String> legendLore = new ArrayList<>();
            legendLore.add("&8· = 不限（可留空）");
            for (Map.Entry<Character, BlockMatcher> e : usedInLayer.entrySet()) {
                char ch = e.getKey();
                BlockMatcher m = e.getValue();
                if (ch == MultiblockStructure.CHAR_MUST_AIR) {
                    legendLore.add("&7□ &8= &f" + m.displayName());
                } else if (ch == structure.getTriggerChar() && y == structure.getTriggerY()) {
                    legendLore.add("&e&l★ &8= &e" + m.displayName() + " &6(觸發方塊)");
                } else {
                    legendLore.add("&b" + ch + " &8= &f" + m.displayName());
                }
            }
            pairs.add(makeGuideCard(
                    Material.PAPER,
                    "&e&l第 " + (y + 1) + " 層圖例說明",
                    legendLore
            ));
        }

        // 附加子類別自訂的額外展示項目（例如配方子類別的合成配方列表）
        List<ItemStack> extra = getExtraDisplayRecipes();
        if (extra != null && !extra.isEmpty()) {
            pairs.addAll(extra);
        }
        return pairs;
    }

    /**
     * 子類別可覆寫以在指南逐層結構下方附加額外說明或配方展示。
     */
    protected List<ItemStack> getExtraDisplayRecipes() {
        return List.of();
    }

    private static ItemStack[] buildRepresentativeGuideRecipe(MultiblockStructure structure) {
        ItemStack[] preview = new ItemStack[9];
        List<MultiblockStructure.MaterialSummary> summaries = structure.computeMaterialSummary();
        // 中央（slot 4）放觸發方塊代表物，其餘填入主要材料代表物供 Slimefun 原生 3×3 縮圖顯示
        preview[4] = structure.getTriggerMatcher().representativeItem();
        int idx = 0;
        for (MultiblockStructure.MaterialSummary s : summaries) {
            if (idx == 4) idx++;
            if (idx >= 9) break;
            if (s.matcher().summaryKey().equals(structure.getTriggerMatcher().summaryKey())) {
                continue;
            }
            ItemStack rep = s.matcher().representativeItem();
            rep.setAmount(Math.min(64, Math.max(1, s.count())));
            preview[idx++] = rep;
        }
        return preview;
    }

    protected static ItemStack makeGuideCard(Material material, String title, List<String> loreLines) {
        ItemStack card = new ItemStack(material);
        ItemMeta meta = card.getItemMeta();
        if (meta != null) {
            meta.displayName(BaseMenu.colorizeItemText(title));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(BaseMenu.colorizeItemText(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            card.setItemMeta(meta);
        }
        return card;
    }
}
