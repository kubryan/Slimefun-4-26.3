package com.kubryan.sfutilitybridge.slimefun;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import io.github.thebusybiscuit.slimefun4.api.events.MultiBlockInteractEvent;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.implementation.items.backpacks.SlimefunBackpack;
import io.github.thebusybiscuit.slimefun4.implementation.items.multiblocks.ArmorForge;
import io.github.thebusybiscuit.slimefun4.implementation.items.multiblocks.EnhancedCraftingTable;
import io.github.thebusybiscuit.slimefun4.implementation.items.multiblocks.MagicWorkbench;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import io.github.thebusybiscuit.slimefun4.utils.SlimefunUtils;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Dispenser;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 原版 ↔ Slimefun 等價材料跨配方兼容引擎（套用於全部多方塊機器配方，如增強型工作台、冶煉爐、盔甲鍛造台、魔法工作台等）：
 * <ul>
 *     <li>預設僅啟用前置成本與定位完全等價的「原版銅錠（{@code VANILLA:COPPER_INGOT}）↔ 黏液銅錠（{@code SF:COPPER_INGOT}）」。</li>
 *     <li>人造鑽石／人造綠寶石／人造界伏殼等具有獨立黏液科技前置產線與特定 Lore 用途的物品預設不列入等價，避免跳過科技線。</li>
 *     <li>支援所有 SFUtilityBridge 配方與全服 Slimefun4／附屬插件多方塊配方，並於 {@code system/integrations.yml} 可由服主自行擴充。</li>
 *     <li>採「單次合成暫時對齊 → {@code finally} 還原未消耗原物品」機制，零免費洗物品漏洞、100% 尊重 Slimefun 研究解鎖與批次合成。</li>
 * </ul>
 */
public final class RecipeEquivalenceManager implements Listener {

    private static final BlockFace[] DISPENSER_FACES = {
            BlockFace.DOWN, BlockFace.UP,
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private static final Map<String, List<String>> DEFAULT_GROUPS = Map.of(
            "copper_ingot", List.of("VANILLA:COPPER_INGOT", "SF:COPPER_INGOT")
    );

    /**
     * ExoticGarden ↔ Gastronomicon ↔ Slimefun 共通基礎食材預設等價群組（純同品類農作／基礎烘焙原料，零科技線跳級）。
     */
    private static final Map<String, List<String>> DEFAULT_CULINARY_GROUPS = Map.ofEntries(
            Map.entry("culinary_salt", List.of("SF:SALT", "SF:GN_SALT")),
            Map.entry("culinary_flour", List.of("SF:WHEAT_FLOUR", "SF:FLOUR", "SF:GN_FLOUR")),
            Map.entry("culinary_cheese", List.of("SF:CHEESE", "SF:GN_CHEESE")),
            Map.entry("culinary_butter", List.of("SF:BUTTER", "SF:GN_BUTTER")),
            Map.entry("culinary_heavy_cream", List.of("SF:HEAVY_CREAM", "SF:GN_HEAVY_CREAM")),
            Map.entry("culinary_tomato", List.of("SF:TOMATO", "SF:GN_TOMATO")),
            Map.entry("culinary_onion", List.of("SF:ONION", "SF:GN_ONION")),
            Map.entry("culinary_garlic", List.of("SF:GARLIC", "SF:GN_GARLIC")),
            Map.entry("culinary_rice", List.of("SF:RICE", "SF:GN_RICE")),
            Map.entry("culinary_corn", List.of("SF:CORN", "SF:GN_CORN")),
            Map.entry("culinary_lettuce", List.of("SF:LETTUCE", "SF:GN_LETTUCE")),
            Map.entry("culinary_cucumber", List.of("SF:CUCUMBER", "SF:GN_CUCUMBER")),
            Map.entry("culinary_bell_pepper", List.of("SF:BELL_PEPPER", "SF:GN_BELL_PEPPER")),
            Map.entry("culinary_chili_pepper", List.of("SF:CHILI_PEPPER", "SF:GN_CHILI_PEPPER")),
            Map.entry("culinary_strawberry", List.of("SF:STRAWBERRY", "SF:GN_STRAWBERRY")),
            Map.entry("culinary_grape", List.of("SF:GRAPE", "SF:GN_GRAPE"))
    );

    private final SFUtilityBridge plugin;
    private final Set<UUID> activePlayers = ConcurrentHashMap.newKeySet();

    private volatile boolean enabled = true;
    private volatile boolean includeCulinaryDefaults = true;
    /** 每個標準化 Token（例如 "VANILLA:COPPER_INGOT" 或 "SF:COPPER_INGOT"）對應其所屬等價群組 ID */
    private volatile Map<String, Set<String>> tokenToGroups = Map.of();

    public RecipeEquivalenceManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("recipe-equivalence");
        if (sec == null) {
            this.enabled = true;
            this.includeCulinaryDefaults = true;
            this.tokenToGroups = buildLookup(defaultGroups(true));
            return;
        }
        this.enabled = sec.getBoolean("enabled", true);
        this.includeCulinaryDefaults = sec.getBoolean("include-culinary-defaults", true);

        Map<String, List<String>> merged = new LinkedHashMap<>();
        if (includeCulinaryDefaults) {
            merged.putAll(DEFAULT_CULINARY_GROUPS);
        }
        ConfigurationSection groupsSec = sec.getConfigurationSection("groups");
        if (groupsSec == null || groupsSec.getKeys(false).isEmpty()) {
            merged.putAll(DEFAULT_GROUPS);
        } else {
            for (String groupName : groupsSec.getKeys(false)) {
                List<String> entries = groupsSec.getStringList(groupName);
                if (entries.size() >= 2) {
                    merged.put(groupName, entries);
                }
            }
            if (merged.isEmpty()) {
                merged.putAll(DEFAULT_GROUPS);
            }
        }
        this.tokenToGroups = buildLookup(merged);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public boolean isIncludeCulinaryDefaults() {
        return includeCulinaryDefaults;
    }

    /**
     * 查詢指定 Token（如 {@code SF:COPPER_INGOT} 或 {@code VANILLA:COPPER_INGOT}）同群組之全部等價 Token 集合。
     */
    public Set<String> getEquivalentTokens(@Nullable String rawToken) {
        if (!enabled || tokenToGroups == null || tokenToGroups.isEmpty()) {
            return Set.of();
        }
        String norm = normalizeToken(rawToken);
        if (norm == null) {
            return Set.of();
        }
        Set<String> groups = tokenToGroups.get(norm);
        if (groups == null || groups.isEmpty()) {
            return Set.of();
        }
        Set<String> result = new java.util.LinkedHashSet<>();
        for (Map.Entry<String, Set<String>> e : tokenToGroups.entrySet()) {
            for (String g : groups) {
                if (e.getValue().contains(g)) {
                    result.add(e.getKey());
                    break;
                }
            }
        }
        return result;
    }

    public static Map<String, List<String>> defaultGroups() {
        return defaultGroups(true);
    }

    public static Map<String, List<String>> defaultGroups(boolean includeCulinary) {
        if (!includeCulinary) {
            return DEFAULT_GROUPS;
        }
        Map<String, List<String>> all = new LinkedHashMap<>(DEFAULT_GROUPS);
        all.putAll(DEFAULT_CULINARY_GROUPS);
        return all;
    }

    /**
     * 純離線可測：將多組等價清單編譯為 Token → 群組集合查詢表。
     */
    public static Map<String, Set<String>> buildLookup(Map<String, List<String>> groups) {
        Map<String, Set<String>> map = new HashMap<>();
        if (groups == null) {
            return Map.of();
        }
        for (Map.Entry<String, List<String>> entry : groups.entrySet()) {
            String groupId = entry.getKey();
            List<String> tokens = entry.getValue();
            if (groupId == null || groupId.isBlank() || tokens == null || tokens.size() < 2) {
                continue;
            }
            for (String raw : tokens) {
                String norm = normalizeToken(raw);
                if (norm != null) {
                    map.computeIfAbsent(norm, k -> new HashSet<>()).add(groupId);
                }
            }
        }
        Map<String, Set<String>> frozen = new HashMap<>(map.size());
        for (Map.Entry<String, Set<String>> e : map.entrySet()) {
            frozen.put(e.getKey(), Set.copyOf(e.getValue()));
        }
        return Map.copyOf(frozen);
    }

    public static @Nullable String normalizeToken(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim().toUpperCase(Locale.ROOT);
        if (trimmed.startsWith("VANILLA:") || trimmed.startsWith("SF:")) {
            return trimmed;
        }
        return null;
    }

    /**
     * 純離線可測：判斷兩個物品 Token 是否落在同一等價群組。
     */
    public static boolean areTokensEquivalent(
            @Nullable String tokenA,
            @Nullable String tokenB,
            Map<String, Set<String>> lookup
    ) {
        if (tokenA == null || tokenB == null || lookup == null || lookup.isEmpty()) {
            return false;
        }
        if (tokenA.equals(tokenB)) {
            return true;
        }
        Set<String> groupsA = lookup.get(tokenA);
        Set<String> groupsB = lookup.get(tokenB);
        if (groupsA == null || groupsB == null) {
            return false;
        }
        for (String g : groupsA) {
            if (groupsB.contains(g)) {
                return true;
            }
        }
        return false;
    }

    public static @Nullable String toItemToken(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
            return null;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(stack);
            if (sf != null) {
                return "SF:" + sf.getId().toUpperCase(Locale.ROOT);
            }
        } catch (Throwable ignored) {
        }
        // 原版物品若帶有自訂名稱、Lore、附魔、自訂模型或第三方插件 PDC（如紀念品／特化物品），不參與等價替換以免誤消耗
        if (stack.hasItemMeta()) {
            ItemMeta meta = stack.getItemMeta();
            if (meta != null && (meta.hasDisplayName()
                    || meta.hasLore()
                    || meta.hasEnchants()
                    || meta.hasCustomModelDataComponent()
                    || meta.hasItemModel()
                    || !meta.getPersistentDataContainer().isEmpty())) {
                return null;
            }
        }
        return "VANILLA:" + stack.getType().name();
    }

    /**
     * 判斷實際放入的材料 {@code actual} 與配方需求 {@code expected} 是否相等或同屬原版↔黏液等價群組。
     */
    public boolean areItemsEquivalent(@Nullable ItemStack actual, @Nullable ItemStack expected) {
        boolean actualEmpty = (actual == null || actual.getType().isAir());
        boolean expectedEmpty = (expected == null || expected.getType().isAir());
        if (actualEmpty && expectedEmpty) {
            return true;
        }
        if (actualEmpty || expectedEmpty) {
            return false;
        }
        if (SlimefunUtils.isItemSimilar(actual, expected, true, true, false)) {
            return true;
        }
        if (!enabled || actual.getAmount() < expected.getAmount()) {
            return false;
        }
        return areTokensEquivalent(toItemToken(actual), toItemToken(expected), tokenToGroups);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMultiBlockInteract(MultiBlockInteractEvent event) {
        if (!enabled) {
            return;
        }
        Player player = event.getPlayer();
        if (activePlayers.contains(player.getUniqueId())) {
            return;
        }
        if (!(event.getMultiBlock().getSlimefunItem() instanceof MultiBlockMachine machine)) {
            return;
        }

        Block clicked = event.getClickedBlock();
        ClaimManager claimManager = plugin.getClaimManager();
        if (claimManager != null && claimManager.settings().isEnabled()) {
            Claim claim = claimManager.getClaimAt(clicked.getLocation());
            if (claim != null && !claimManager.flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_USE)) {
                return;
            }
        }
        if (!Slimefun.getProtectionManager().hasPermission(player, clicked, Interaction.INTERACT_BLOCK)) {
            return;
        }

        if (executeWithEquivalentIngredients(machine, player, clicked)) {
            event.setCancelled(true);
        }
    }

    /**
     * 檢查多方塊機器發射器內的材料是否需透過原版↔黏液等價替換才符合配方：
     * <ul>
     *     <li>若已嚴格符合既有配方、或無任何等價配方符合，回傳 {@code false}（交回原生流程）。</li>
     *     <li>若命中等價配方，暫時將對應格位以同數量期望材料對齊並執行 {@code machine.onInteract}，
     *         {@code finally} 區塊立即將未消耗的剩餘數量還原為玩家原本的材料（零洗物品漏洞）。</li>
     * </ul>
     */
    public boolean executeWithEquivalentIngredients(MultiBlockMachine machine, Player player, Block clickedBlock) {
        if (!enabled || machine == null || player == null || clickedBlock == null) {
            return false;
        }
        Dispenser dispenser = findDispenser(clickedBlock);
        if (dispenser == null) {
            return false;
        }

        Inventory inv = dispenser.getInventory();
        ItemStack[] contents = inv.getContents();
        if (contents.length < 9) {
            return false;
        }

        List<ItemStack[]> recipes = machine.getRecipes();
        if (recipes == null || recipes.isEmpty()) {
            return false;
        }

        boolean shapedMachine = isShapedMachine(machine);

        // 1. 若原本就已嚴格符合任一配方（支援長度 1..9，涵蓋 Compressor / GrindStone / OreCrusher 等），直接放行原生流程
        for (int r = 0; r < recipes.size(); r += 2) {
            ItemStack[] recipe = recipes.get(r);
            if (recipe == null || recipe.length == 0) continue;
            boolean useShaped = shapedMachine && recipe.length == 9;
            if (matchesStrict(contents, recipe, useShaped)) {
                return false;
            }
        }

        // 2. 尋找第一個透過原版↔黏液等價替換可符合的配方
        Map<Integer, ItemStack> expectedSubstitutes = null;
        for (int r = 0; r < recipes.size(); r += 2) {
            ItemStack[] recipe = recipes.get(r);
            if (recipe == null || recipe.length == 0) continue;
            boolean useShaped = shapedMachine && recipe.length == 9;
            Map<Integer, ItemStack> sub = useShaped
                    ? matchShapedWithEquivalence(contents, recipe)
                    : matchShapelessWithEquivalence(contents, recipe);
            if (sub != null && !sub.isEmpty()) {
                expectedSubstitutes = sub;
                break;
            }
        }

        if (expectedSubstitutes == null) {
            return false;
        }

        // 3. 暫時對齊受替換格位 → 執行原生 onInteract → finally 嚴格還原未消耗的原物品（不截斷堆疊、不覆寫新產物）
        Map<Integer, ItemStack> originals = new HashMap<>(expectedSubstitutes.size());
        Map<Integer, ItemStack> placedTemps = new HashMap<>(expectedSubstitutes.size());
        Map<Integer, Integer> stashedExcess = new HashMap<>();
        UUID uid = player.getUniqueId();
        activePlayers.add(uid);
        try {
            for (Map.Entry<Integer, ItemStack> entry : expectedSubstitutes.entrySet()) {
                int slot = entry.getKey();
                ItemStack orig = inv.getItem(slot);
                if (orig == null || orig.getType().isAir()) continue;
                originals.put(slot, orig.clone());

                ItemStack temp = entry.getValue().clone();
                int safeAmount = Math.min(orig.getAmount(), Math.max(1, temp.getMaxStackSize()));
                int excess = orig.getAmount() - safeAmount;
                if (excess > 0) {
                    stashedExcess.put(slot, excess);
                }
                temp.setAmount(safeAmount);
                placedTemps.put(slot, temp.clone());
                inv.setItem(slot, temp);
            }

            machine.onInteract(player, clickedBlock);
            return true;
        } finally {
            for (Map.Entry<Integer, ItemStack> entry : originals.entrySet()) {
                int slot = entry.getKey();
                ItemStack after = inv.getItem(slot);
                ItemStack temp = placedTemps.get(slot);
                int excess = stashedExcess.getOrDefault(slot, 0);
                // 僅當該格仍殘留我們放入的暫代材料且數量 <= 放入數量時，才還原為原本材料（防覆寫放回發射器的產物）
                if (after != null && !after.getType().isAir()
                        && temp != null
                        && after.getAmount() <= temp.getAmount()
                        && SlimefunUtils.isItemSimilar(after, temp, true, false, false)) {
                    ItemStack restored = entry.getValue().clone();
                    restored.setAmount(Math.min(restored.getMaxStackSize(), after.getAmount() + excess));
                    inv.setItem(slot, restored);
                } else if (excess > 0) {
                    ItemStack excessStack = entry.getValue().clone();
                    excessStack.setAmount(excess);
                    if (after == null || after.getType().isAir()) {
                        inv.setItem(slot, excessStack);
                    } else {
                        Map<Integer, ItemStack> left = inv.addItem(excessStack);
                        for (ItemStack extra : left.values()) {
                            player.getInventory().addItem(extra).values()
                                    .forEach(d -> player.getWorld().dropItemNaturally(player.getLocation(), d));
                        }
                    }
                }
            }
            activePlayers.remove(uid);
        }
    }

    private static boolean isShapedMachine(MultiBlockMachine machine) {
        boolean isCoreShaped = machine instanceof EnhancedCraftingTable
                || machine instanceof ArmorForge
                || machine instanceof MagicWorkbench;
        return isShapedMachineDescriptor(
                machine != null ? machine.getId() : null,
                machine != null ? machine.getClass().getName() : null,
                isCoreShaped
        );
    }

    /**
     * 純離線可測：識別 Slimefun 核心與第三方擴充有形多方塊機器（含 ExoticGarden 廚房、Gastronomicon 料理工作台、
     * InfinityExpansion 工作台與各類鍛造／組裝台），避免有形機器被誤當無形配方破壞格位順序。
     */
    public static boolean isShapedMachineDescriptor(
            @Nullable String sfId,
            @Nullable String className,
            boolean isCoreShapedInstance
    ) {
        if (isCoreShapedInstance) {
            return true;
        }
        String id = sfId != null ? sfId.trim().toUpperCase(Locale.ROOT) : "";
        String cls = className != null ? className.toLowerCase(Locale.ROOT) : "";
        return id.contains("KITCHEN")
                || id.contains("WORKBENCH")
                || id.contains("CRAFTING_TABLE")
                || id.contains("ARMOR_FORGE")
                || id.contains("FORGE")
                || id.contains("ASSEMBLY")
                || id.contains("CULINARY")
                || cls.contains("kitchen")
                || cls.contains("workbench")
                || cls.contains("craftingtable")
                || cls.contains("armorforge")
                || cls.contains("culinary");
    }

    private static @Nullable Dispenser findDispenser(Block clickedBlock) {
        for (BlockFace face : DISPENSER_FACES) {
            Block rel = clickedBlock.getRelative(face);
            if (rel.getState(false) instanceof Dispenser dispenser) {
                return dispenser;
            }
        }
        return null;
    }

    private static boolean isSlotStrictMatch(@Nullable ItemStack actual, @Nullable ItemStack expected) {
        boolean actualEmpty = (actual == null || actual.getType().isAir());
        boolean expectedEmpty = (expected == null || expected.getType().isAir());
        if (actualEmpty && expectedEmpty) {
            return true;
        }
        if (actualEmpty || expectedEmpty) {
            return false;
        }
        if (SlimefunUtils.isItemSimilar(actual, expected, true, true, false)) {
            return true;
        }
        return SlimefunItem.getByItem(expected) instanceof SlimefunBackpack
                && SlimefunUtils.isItemSimilar(actual, expected, false, true, false);
    }

    private static boolean matchesStrict(ItemStack[] contents, ItemStack[] recipe, boolean shaped) {
        int recipeLen = Math.min(9, recipe.length);
        if (shaped) {
            for (int i = 0; i < 9; i++) {
                ItemStack exp = (i < recipeLen) ? recipe[i] : null;
                if (!isSlotStrictMatch(contents[i], exp)) {
                    return false;
                }
            }
            return true;
        }
        boolean[] used = new boolean[9];
        for (int i = 0; i < recipeLen; i++) {
            ItemStack exp = recipe[i];
            if (exp == null || exp.getType().isAir()) continue;
            boolean found = false;
            for (int j = 0; j < 9; j++) {
                if (!used[j] && isSlotStrictMatch(contents[j], exp)) {
                    used[j] = true;
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    private @Nullable Map<Integer, ItemStack> matchShapedWithEquivalence(ItemStack[] contents, ItemStack[] recipe) {
        int recipeLen = Math.min(9, recipe.length);
        Map<Integer, ItemStack> subs = null;
        for (int i = 0; i < 9; i++) {
            ItemStack actual = contents[i];
            ItemStack expected = (i < recipeLen) ? recipe[i] : null;
            if (isSlotStrictMatch(actual, expected)) {
                continue;
            }
            if (actual != null && expected != null
                    && !actual.getType().isAir() && !expected.getType().isAir()
                    && actual.getAmount() >= expected.getAmount()
                    && areTokensEquivalent(toItemToken(actual), toItemToken(expected), tokenToGroups)) {
                if (subs == null) subs = new HashMap<>();
                subs.put(i, expected);
                continue;
            }
            return null;
        }
        return subs;
    }

    private @Nullable Map<Integer, ItemStack> matchShapelessWithEquivalence(ItemStack[] contents, ItemStack[] recipe) {
        int recipeLen = Math.min(9, recipe.length);
        boolean[] used = new boolean[9];
        Map<Integer, ItemStack> subs = null;

        // 先配對嚴格相等的格位，避免搶走等價格位
        boolean[] recipeMatched = new boolean[recipeLen];
        for (int i = 0; i < recipeLen; i++) {
            ItemStack exp = recipe[i];
            if (exp == null || exp.getType().isAir()) {
                recipeMatched[i] = true;
                continue;
            }
            for (int j = 0; j < 9; j++) {
                if (!used[j] && isSlotStrictMatch(contents[j], exp)) {
                    used[j] = true;
                    recipeMatched[i] = true;
                    break;
                }
            }
        }

        // 再配對等價替換的格位
        for (int i = 0; i < recipeLen; i++) {
            if (recipeMatched[i]) continue;
            ItemStack exp = recipe[i];
            boolean found = false;
            for (int j = 0; j < 9; j++) {
                ItemStack act = contents[j];
                if (!used[j] && act != null && !act.getType().isAir()
                        && act.getAmount() >= exp.getAmount()
                        && areTokensEquivalent(toItemToken(act), toItemToken(exp), tokenToGroups)) {
                    used[j] = true;
                    if (subs == null) subs = new HashMap<>();
                    subs.put(j, exp);
                    found = true;
                    break;
                }
            }
            if (!found) {
                return null;
            }
        }
        return subs;
    }
}
