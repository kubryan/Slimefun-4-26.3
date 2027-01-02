package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.DisplaySlotSpec;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.GridOffset;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.LocalVec3;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.RecipeIngredient;
import com.kubryan.sfutilitybridge.furniture.FurnitureModelPart.MaterialRole;
import com.kubryan.sfutilitybridge.furniture.FurnitureModelPart.PartKind;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 傢俱定義登錄表：載入內建 1 件木工工作台＋22 件精選套組，
 * 並支援從 {@code gameplay/furniture.yml} 疊加 {@code model-overrides} 與 {@code custom-furniture} 擴充定義。
 */
public final class FurnitureRegistry {

    private final Map<String, FurnitureDefinition> byId = new LinkedHashMap<>();
    private final Map<String, FurnitureDefinition> bySlimefunId = new LinkedHashMap<>();
    private FurnitureDefinition workbenchDefinition;

    public FurnitureRegistry() {
        reloadFromSection(null);
    }

    /**
     * 重新載入內建定義與可選 YAML 設定節點（{@code furniture} 區段）。
     */
    public synchronized void reloadFromSection(ConfigurationSection furnitureSection) {
        byId.clear();
        bySlimefunId.clear();

        FurnitureDefinition wb = FurnitureBuiltinDefinitions.workbenchDefinition();
        this.workbenchDefinition = applyModelOverrideIfConfigured(wb, furnitureSection);
        registerInternal(this.workbenchDefinition);

        for (FurnitureDefinition def : FurnitureBuiltinDefinitions.createAllCatalogDefinitions()) {
            registerInternal(applyModelOverrideIfConfigured(def, furnitureSection));
        }

        if (furnitureSection != null) {
            ConfigurationSection customRoot = furnitureSection.getConfigurationSection("custom-furniture");
            if (customRoot != null) {
                for (String key : customRoot.getKeys(false)) {
                    ConfigurationSection sec = customRoot.getConfigurationSection(key);
                    if (sec == null) {
                        continue;
                    }
                    FurnitureDefinition custom = parseCustomDefinition(key, sec);
                    if (custom != null) {
                        registerInternal(custom);
                    }
                }
            }
        }
    }

    private void registerInternal(FurnitureDefinition def) {
        if (def == null) {
            return;
        }
        byId.put(def.id().toLowerCase(Locale.ROOT), def);
        bySlimefunId.put(def.slimefunId().toUpperCase(Locale.ROOT), def);
    }

    private FurnitureDefinition applyModelOverrideIfConfigured(FurnitureDefinition def, ConfigurationSection root) {
        if (root == null) {
            return def;
        }
        ConfigurationSection overrides = root.getConfigurationSection("model-overrides");
        if (overrides == null) {
            return def;
        }
        ConfigurationSection ov = overrides.getConfigurationSection(def.id());
        if (ov == null) {
            ov = overrides.getConfigurationSection(def.slimefunId());
        }
        if (ov == null) {
            return def;
        }
        String itemModel = ov.getString("item-model", "");
        if (itemModel == null || itemModel.isBlank()) {
            return def;
        }
        float scale = (float) ov.getDouble("scale", 1.0);
        return def.withItemModelOverride(itemModel.trim(), scale);
    }

    private FurnitureDefinition parseCustomDefinition(String rawId, ConfigurationSection sec) {
        String id = rawId.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
        if (id.isEmpty() || id.equals(FurnitureBuiltinDefinitions.WORKBENCH_ID)) {
            return null;
        }
        String sfId = sec.getString("slimefun-id", "SFU_FURN_CUSTOM_" + id.toUpperCase(Locale.ROOT))
                .trim().toUpperCase(Locale.ROOT);
        String name = sec.getString("name", id);
        FurnitureCategory category = FurnitureCategory.parseOrDefault(sec.getString("category"), FurnitureCategory.LIVING_ROOM);
        String icon = sec.getString("icon", "OAK_STAIRS").trim().toUpperCase(Locale.ROOT);
        String desc = sec.getString("description", "自訂擴充傢俱");
        FurniturePlacementType placement = FurniturePlacementType.parseOrDefault(
                sec.getString("placement"), FurniturePlacementType.SOLID_BARRIER);
        int lightLevel = Math.max(0, Math.min(15, sec.getInt("light-level", 0)));
        boolean defaultActive = sec.getBoolean("default-active", lightLevel > 0);
        boolean supportsWood = sec.getBoolean("supports-wood", true);
        boolean supportsDye = sec.getBoolean("supports-dye", false);
        FurnitureWoodType defaultWood = FurnitureWoodType.parseOrDefault(sec.getString("default-wood"), FurnitureWoodType.OAK);
        FurnitureDyeColor defaultDye = FurnitureDyeColor.parseOrDefault(sec.getString("default-dye"), FurnitureDyeColor.WHITE);
        String itemModel = sec.getString("item-model", null);
        float itemModelScale = (float) sec.getDouble("item-model-scale", 1.0);

        List<GridOffset> footprint = new ArrayList<>();
        List<Map<?, ?>> rawCells = sec.getMapList("footprint");
        if (rawCells.isEmpty()) {
            footprint.add(new GridOffset(0, 0, 0));
        } else {
            for (Map<?, ?> m : rawCells) {
                footprint.add(new GridOffset(readInt(m, "dx", 0), readInt(m, "dy", 0), readInt(m, "dz", 0)));
            }
        }

        GridOffset lightOffset = lightLevel > 0 ? new GridOffset(0, 0, 0) : null;
        if (sec.isConfigurationSection("light-offset")) {
            ConfigurationSection lo = sec.getConfigurationSection("light-offset");
            if (lo != null) {
                lightOffset = new GridOffset(lo.getInt("dx", 0), lo.getInt("dy", 0), lo.getInt("dz", 0));
            }
        }

        List<LocalVec3> seats = new ArrayList<>();
        for (Map<?, ?> m : sec.getMapList("seats")) {
            seats.add(new LocalVec3(readFloat(m, "x", 0f), readFloat(m, "y", 0.45f), readFloat(m, "z", 0f)));
        }

        List<DisplaySlotSpec> displaySlots = new ArrayList<>();
        int slotNo = 1;
        for (Map<?, ?> m : sec.getMapList("display-slots")) {
            String label = readStr(m, "label", "展示格 #" + slotNo);
            displaySlots.add(new DisplaySlotSpec(
                    label,
                    readFloat(m, "x", 0f),
                    readFloat(m, "y", 0.85f),
                    readFloat(m, "z", 0f),
                    readFloat(m, "scale", 0.42f),
                    readBool(m, "flat", false)
            ));
            slotNo++;
        }

        List<FurnitureModelPart> parts = new ArrayList<>();
        for (Map<?, ?> m : sec.getMapList("parts")) {
            PartKind kind = "ITEM".equalsIgnoreCase(readStr(m, "kind", "BLOCK"))
                    ? PartKind.ITEM : PartKind.BLOCK;
            MaterialRole role = MaterialRole.parseOrDefault(readStr(m, "role", "FIXED"), MaterialRole.FIXED);
            String mat = readStr(m, "material", "OAK_PLANKS").trim().toUpperCase(Locale.ROOT);
            String partModel = m.get("item-model") != null ? String.valueOf(m.get("item-model")).trim() : null;
            parts.add(new FurnitureModelPart(
                    kind, role, mat, partModel,
                    readFloat(m, "tx", 0f), readFloat(m, "ty", 0.5f), readFloat(m, "tz", 0f),
                    readFloat(m, "sx", 0.8f), readFloat(m, "sy", 0.8f), readFloat(m, "sz", 0.8f),
                    readFloat(m, "rx", 0f), readFloat(m, "ry", 0f), readFloat(m, "rz", 0f),
                    readBool(m, "bright-when-active", false),
                    readBool(m, "only-when-active", false)
            ));
        }
        if (parts.isEmpty() && (itemModel == null || itemModel.isBlank())) {
            parts.add(FurnitureModelPart.dynamic(MaterialRole.WOOD_PLANKS, 0f, 0.40f, 0f, 0.80f, 0.80f, 0.80f));
        }

        List<RecipeIngredient> recipe = new ArrayList<>();
        for (Map<?, ?> m : sec.getMapList("recipe")) {
            boolean sf = readBool(m, "slimefun", false);
            String fallbackId = readStr(m, "id", "OAK_PLANKS");
            String key = readStr(m, "material", fallbackId).trim().toUpperCase(Locale.ROOT);
            String label = readStr(m, "label", key);
            int amount = Math.max(1, readInt(m, "amount", 1));
            recipe.add(new RecipeIngredient(sf, key, label, amount));
        }
        if (recipe.isEmpty()) {
            recipe.add(RecipeIngredient.vanilla("OAK_PLANKS", "橡木木板", 4));
        }

        return new FurnitureDefinition(
                id, sfId, name, category, icon, desc, placement,
                List.copyOf(footprint), lightOffset, lightLevel, defaultActive,
                List.copyOf(seats), List.copyOf(displaySlots),
                false,
                sec.getBoolean("flower-pot", false),
                sec.getBoolean("fireplace", false),
                sec.getBoolean("clock", false),
                sec.getBoolean("music-player", false),
                sec.getBoolean("board-game-table", false),
                supportsWood, supportsDye, defaultWood, defaultDye,
                List.copyOf(parts),
                (itemModel == null || itemModel.isBlank()) ? null : itemModel.trim(),
                itemModelScale > 0f ? itemModelScale : 1.0f,
                List.copyOf(recipe)
        );
    }

    private static String readStr(Map<?, ?> m, String key, String def) {
        Object v = m.get(key);
        return v != null ? String.valueOf(v) : def;
    }

    private static boolean readBool(Map<?, ?> m, String key, boolean def) {
        Object v = m.get(key);
        if (v instanceof Boolean b) {
            return b;
        }
        if (v != null) {
            return Boolean.parseBoolean(v.toString().trim());
        }
        return def;
    }

    private static int readInt(Map<?, ?> m, String key, int def) {
        Object v = m.get(key);
        if (v instanceof Number n) {
            return n.intValue();
        }
        if (v != null) {
            try {
                return Integer.parseInt(v.toString().trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return def;
    }

    private static float readFloat(Map<?, ?> m, String key, float def) {
        Object v = m.get(key);
        if (v instanceof Number n) {
            return n.floatValue();
        }
        if (v != null) {
            try {
                return Float.parseFloat(v.toString().trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return def;
    }

    public FurnitureDefinition workbenchDefinition() {
        return workbenchDefinition;
    }

    public FurnitureDefinition getById(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        return byId.get(id.trim().toLowerCase(Locale.ROOT));
    }

    public FurnitureDefinition getBySlimefunId(String slimefunId) {
        if (slimefunId == null || slimefunId.isBlank()) {
            return null;
        }
        return bySlimefunId.get(slimefunId.trim().toUpperCase(Locale.ROOT));
    }

    /** 回傳全部定義（含木工工作台與全部目錄傢俱）。 */
    public Collection<FurnitureDefinition> allDefinitions() {
        return Collections.unmodifiableCollection(byId.values());
    }

    /** 僅回傳木工台可製作的目錄傢俱（不含木工台本身）。 */
    public List<FurnitureDefinition> catalogDefinitions() {
        List<FurnitureDefinition> out = new ArrayList<>();
        for (FurnitureDefinition def : byId.values()) {
            if (!def.workbench()) {
                out.add(def);
            }
        }
        return out;
    }

    public List<FurnitureDefinition> catalogByCategory(FurnitureCategory category) {
        List<FurnitureDefinition> out = new ArrayList<>();
        for (FurnitureDefinition def : byId.values()) {
            if (!def.workbench() && def.category() == category) {
                out.add(def);
            }
        }
        return out;
    }

    public List<String> allResearchItemIds() {
        List<String> ids = new ArrayList<>();
        ids.add(FurnitureBuiltinDefinitions.WORKBENCH_SF_ID);
        ids.add(FurnitureBuiltinDefinitions.WRENCH_SF_ID);
        for (FurnitureDefinition def : FurnitureBuiltinDefinitions.createAllCatalogDefinitions()) {
            ids.add(def.slimefunId());
        }
        return ids;
    }
}
