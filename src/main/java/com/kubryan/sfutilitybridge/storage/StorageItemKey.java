package com.kubryan.sfutilitybridge.storage;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 對標 AE2 模組 {@code AEItemKey} 的不可變輕量物品鍵值：
 * <ul>
 *     <li>原版無 {@code ItemMeta} 物品共用靜態 {@link Material} 單例，掃描箱子時<b>零配置、零 {@code clone()}</b>。</li>
 *     <li>含 {@code ItemMeta}／Slimefun 物品建構時預先快取 {@code hashCode}、Slimefun ID 與四分類位元遮罩，
 *         並延遲快取顯示名與搜尋字串，避免每次刷新重複深拷貝 {@code ItemMeta}。</li>
 *     <li>僅於實際渲染當前頁槽位或交付物品至玩家背包時才透過 {@link #toStack(int)} 實體化 {@link ItemStack}。</li>
 * </ul>
 */
public final class StorageItemKey {

    public static final int BIT_VANILLA_BLOCK = 1;
    public static final int BIT_SLIMEFUN = 1 << 1;
    public static final int BIT_EQUIPMENT = 1 << 2;
    public static final int BIT_FOOD = 1 << 3;

    private static final Map<Material, StorageItemKey> PLAIN_SINGLETONS = new EnumMap<>(Material.class);

    private final Material material;
    private final boolean hasMeta;
    private final @Nullable ItemStack metaTemplate;
    private final int cachedHash;
    private final int categoryMask;
    private final @Nullable String slimefunId;
    private final @Nullable String slimefunName;

    private volatile @Nullable String cachedDisplayName;
    private volatile @Nullable String cachedSearchText;
    private volatile @Nullable ItemStack cachedPlainTemplate;

    private StorageItemKey(
            Material material,
            boolean hasMeta,
            @Nullable ItemStack metaTemplate,
            int cachedHash,
            int categoryMask,
            @Nullable String slimefunId,
            @Nullable String slimefunName
    ) {
        this.material = material;
        this.hasMeta = hasMeta;
        this.metaTemplate = metaTemplate;
        this.cachedHash = cachedHash;
        this.categoryMask = categoryMask;
        this.slimefunId = slimefunId;
        this.slimefunName = slimefunName;
    }

    /**
     * 將 Bukkit {@link ItemStack} 轉為不可變 {@link StorageItemKey}：
     * 原版無 Meta 物品直接回傳靜態單例（零配置）；含 Meta 物品建立單份 amount=1 範本並預計算雜湊與分類遮罩。
     */
    public static @Nullable StorageItemKey of(@Nullable ItemStack stack) {
        if (stack == null) {
            return null;
        }
        Material mat = stack.getType();
        if (mat.isAir()) {
            return null;
        }
        if (!stack.hasItemMeta()) {
            return ofPlain(mat);
        }
        ItemStack tpl = stack.asOne();
        SlimefunItem sf = null;
        try {
            sf = SlimefunItem.getByItem(tpl);
        } catch (Throwable ignored) {
        }
        boolean isSlimefun = sf != null;
        boolean isCustomFood = isSlimefun && StorageNetworkManager.isSlimefunFoodItem(sf);
        int mask = computeCategoryMask(mat, mat.isBlock(), mat.isEdible(), isSlimefun, isCustomFood);
        int hash = 31 * mat.ordinal() + tpl.hashCode();
        String sfId = isSlimefun ? sf.getId() : null;
        String sfName = isSlimefun ? sf.getItemName() : null;
        return new StorageItemKey(mat, true, tpl, hash, mask, sfId, sfName);
    }

    /**
     * 取得原版無 Meta 材質對應的靜態單例鍵值。
     */
    public static StorageItemKey ofPlain(Material material) {
        StorageItemKey existing = PLAIN_SINGLETONS.get(material);
        if (existing != null) {
            return existing;
        }
        int mask = computeCategoryMask(material, material.isBlock(), material.isEdible(), false, false);
        StorageItemKey created = new StorageItemKey(
                material,
                false,
                null,
                material.ordinal(),
                mask,
                null,
                null
        );
        PLAIN_SINGLETONS.put(material, created);
        return created;
    }

    public static int computeCategoryMask(
            Material material,
            boolean isBlock,
            boolean isEdible,
            boolean isSlimefun,
            boolean isCustomFood
    ) {
        int mask = 0;
        if (StorageNetworkManager.matchesCategory(material, isBlock, isEdible, isSlimefun, isCustomFood,
                StorageNetworkManager.CategoryFilter.VANILLA_BLOCKS)) {
            mask |= BIT_VANILLA_BLOCK;
        }
        if (StorageNetworkManager.matchesCategory(material, isBlock, isEdible, isSlimefun, isCustomFood,
                StorageNetworkManager.CategoryFilter.SLIMEFUN)) {
            mask |= BIT_SLIMEFUN;
        }
        if (StorageNetworkManager.matchesCategory(material, isBlock, isEdible, isSlimefun, isCustomFood,
                StorageNetworkManager.CategoryFilter.EQUIPMENT)) {
            mask |= BIT_EQUIPMENT;
        }
        if (StorageNetworkManager.matchesCategory(material, isBlock, isEdible, isSlimefun, isCustomFood,
                StorageNetworkManager.CategoryFilter.FOOD)) {
            mask |= BIT_FOOD;
        }
        return mask;
    }

    public Material material() {
        return material;
    }

    public boolean hasMeta() {
        return hasMeta;
    }

    public int categoryMask() {
        return categoryMask;
    }

    public boolean matchesCategory(StorageNetworkManager.CategoryFilter filter) {
        if (filter == null || filter == StorageNetworkManager.CategoryFilter.ALL) {
            return true;
        }
        return switch (filter) {
            case ALL -> true;
            case VANILLA_BLOCKS -> (categoryMask & BIT_VANILLA_BLOCK) != 0;
            case SLIMEFUN -> (categoryMask & BIT_SLIMEFUN) != 0;
            case EQUIPMENT -> (categoryMask & BIT_EQUIPMENT) != 0;
            case FOOD -> (categoryMask & BIT_FOOD) != 0;
        };
    }

    /**
     * 取得只讀範本 {@link ItemStack}（amount=1），供內部比對與展示基底使用；呼叫端不可直接修改其內容。
     */
    public ItemStack readOnlyTemplate() {
        if (hasMeta && metaTemplate != null) {
            return metaTemplate;
        }
        ItemStack plain = cachedPlainTemplate;
        if (plain == null) {
            plain = new ItemStack(material, 1);
            cachedPlainTemplate = plain;
        }
        return plain;
    }

    /**
     * 實體化一份可安全修改／發放給玩家的 {@link ItemStack}（對標 {@code AEItemKey#toStack(int)}）。
     */
    public ItemStack toStack(int amount) {
        int clamped = Math.max(1, amount);
        if (!hasMeta || metaTemplate == null) {
            return new ItemStack(material, clamped);
        }
        ItemStack copy = metaTemplate.clone();
        copy.setAmount(clamped);
        return copy;
    }

    /**
     * 快速判斷實體槽位內的 {@link ItemStack} 是否與此鍵值相符（無 Meta 物品免深比 ItemMeta）。
     */
    public boolean matches(@Nullable ItemStack candidate) {
        if (candidate == null || candidate.getType() != material) {
            return false;
        }
        if (!hasMeta) {
            return !candidate.hasItemMeta();
        }
        return candidate.hasItemMeta() && metaTemplate != null && metaTemplate.isSimilar(candidate);
    }

    public String displayName() {
        String name = cachedDisplayName;
        if (name != null) {
            return name;
        }
        if (!hasMeta || metaTemplate == null) {
            name = material.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        } else {
            name = StorageNetworkManager.resolvePlainDisplayName(metaTemplate);
        }
        cachedDisplayName = name;
        return name;
    }

    public String searchText() {
        String text = cachedSearchText;
        if (text != null) {
            return text;
        }
        String lowerMat = material.name().toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(64);
        sb.append(displayName().toLowerCase(Locale.ROOT)).append(' ');
        sb.append(lowerMat).append(' ');
        sb.append(lowerMat.replace('_', ' '));
        if (slimefunId != null) {
            sb.append(' ').append(slimefunId.toLowerCase(Locale.ROOT));
        }
        if (slimefunName != null) {
            sb.append(' ').append(slimefunName.toLowerCase(Locale.ROOT));
        }
        text = sb.toString();
        cachedSearchText = text;
        return text;
    }

    @Override
    public int hashCode() {
        return cachedHash;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof StorageItemKey other)) return false;
        if (this.cachedHash != other.cachedHash || this.material != other.material || this.hasMeta != other.hasMeta) {
            return false;
        }
        if (!this.hasMeta) {
            return true;
        }
        return Objects.equals(this.metaTemplate, other.metaTemplate);
    }
}
