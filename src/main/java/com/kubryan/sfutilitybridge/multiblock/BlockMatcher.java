package com.kubryan.sfutilitybridge.multiblock;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 多方塊結構單格方塊判定規則：
 * <ul>
 *     <li>{@link #material(Material)}：指定原版材質（排除 Slimefun 自訂方塊冒充）</li>
 *     <li>{@link #tag(Tag, String)}：Bukkit 方塊標籤（例如任意木板、任意石磚）</li>
 *     <li>{@link #slimefun(String)}：透過 Slimefun BlockStorage 驗證精準 Slimefun ID</li>
 *     <li>{@link #air()}：該格必須為空氣</li>
 *     <li>{@link #anyOf(String, BlockMatcher...)}：多條件聯集</li>
 * </ul>
 */
public interface BlockMatcher {

    boolean matches(Block block);

    /** 供指南、材料統計與板手錯誤提示使用的繁體中文名稱 */
    String displayName();

    /** 供指南與藍圖 GUI 顯示的代表性物品（Slimefun 方塊會回傳真實 Slimefun 物品） */
    ItemStack representativeItem();

    /** 供 3D 實體投影（BlockDisplay）渲染使用的實際方塊材質（支援如 FIRE 等無物品形態的方塊） */
    default Material previewBlockMaterial() {
        ItemStack rep = representativeItem();
        return (rep != null) ? rep.getType() : Material.STONE;
    }

    /** 供 3D 實體投影（BlockDisplay）渲染使用的方塊朝向（例如發射器朝上／朝下；null 表示預設） */
    default @Nullable BlockFace previewBlockFacing() {
        return null;
    }

    /** 用於材料總表合併統計的唯一鍵值 */
    String summaryKey();

    /** 是否不計入實體材料總表（例如必須為空氣） */
    default boolean isAirRule() {
        return false;
    }

    // ==================== 內建工廠方法 ====================

    static BlockMatcher material(Material material) {
        return material(material, formatMaterialName(material));
    }

    static BlockMatcher material(Material material, String displayName) {
        return material(material, displayName, null);
    }

    static BlockMatcher material(Material material, String displayName, @Nullable BlockFace previewFacing) {
        Objects.requireNonNull(material, "material");
        String label = (displayName == null || displayName.isBlank()) ? formatMaterialName(material) : displayName;
        return new BlockMatcher() {
            @Override
            public boolean matches(Block block) {
                if (block == null || block.getType() != material) {
                    return false;
                }
                // 避免將 Slimefun 自訂機器方塊誤判為普通原版方塊
                try {
                    return BlockStorage.check(block) == null;
                } catch (Throwable ignored) {
                    return true;
                }
            }

            @Override
            public String displayName() {
                return label;
            }

            @Override
            public ItemStack representativeItem() {
                return new ItemStack(material.isItem() ? material : Material.STONE);
            }

            @Override
            public Material previewBlockMaterial() {
                return material;
            }

            @Override
            public @Nullable BlockFace previewBlockFacing() {
                return previewFacing;
            }

            @Override
            public String summaryKey() {
                return "mc:" + material.name();
            }
        };
    }

    /**
     * 延遲解析 Bukkit Tag 的方塊比對器：建構階段不觸發 Bukkit Registry（離線 JUnit 測試安全），
     * 執行期動態比對整個 Tag，並以明確指定的方塊與圖示呈現於 3D 投影與選單中。
     */
    static BlockMatcher lazyTag(
            String keyId,
            Supplier<Tag<Material>> tagSupplier,
            Material previewBlock,
            Material iconItem,
            String displayName
    ) {
        Objects.requireNonNull(tagSupplier, "tagSupplier");
        Objects.requireNonNull(previewBlock, "previewBlock");
        Objects.requireNonNull(iconItem, "iconItem");
        String label = (displayName == null || displayName.isBlank()) ? formatMaterialName(previewBlock) : displayName;
        return new BlockMatcher() {
            @Override
            public boolean matches(Block block) {
                if (block == null) {
                    return false;
                }
                Tag<Material> tag = tagSupplier.get();
                if (tag == null || !tag.isTagged(block.getType())) {
                    return false;
                }
                try {
                    return BlockStorage.check(block) == null;
                } catch (Throwable ignored) {
                    return true;
                }
            }

            @Override
            public String displayName() {
                return label;
            }

            @Override
            public ItemStack representativeItem() {
                return new ItemStack(iconItem);
            }

            @Override
            public Material previewBlockMaterial() {
                return previewBlock;
            }

            @Override
            public String summaryKey() {
                return "tag:" + keyId;
            }
        };
    }

    static BlockMatcher tag(Tag<Material> tag, String displayName) {
        Objects.requireNonNull(tag, "tag");
        String label = (displayName == null || displayName.isBlank()) ? "標籤:" + tag.getKey().getKey() : displayName;
        Material sample = tag.getValues().stream().filter(Material::isItem).findFirst().orElse(Material.OAK_PLANKS);
        return new BlockMatcher() {
            @Override
            public boolean matches(Block block) {
                if (block == null || !tag.isTagged(block.getType())) {
                    return false;
                }
                try {
                    return BlockStorage.check(block) == null;
                } catch (Throwable ignored) {
                    return true;
                }
            }

            @Override
            public String displayName() {
                return label;
            }

            @Override
            public ItemStack representativeItem() {
                return new ItemStack(sample);
            }

            @Override
            public String summaryKey() {
                return "tag:" + tag.getKey();
            }
        };
    }

    static BlockMatcher slimefun(String slimefunId) {
        return slimefun(slimefunId, null);
    }

    static BlockMatcher slimefun(String slimefunId, String fallbackDisplayName) {
        return slimefun(slimefunId, fallbackDisplayName, null);
    }

    static BlockMatcher slimefun(String slimefunId, String fallbackDisplayName, @Nullable Material previewBlockMaterial) {
        String id = Objects.requireNonNull(slimefunId, "slimefunId").trim().toUpperCase(Locale.ROOT);
        return new BlockMatcher() {
            @Override
            public boolean matches(Block block) {
                if (block == null) {
                    return false;
                }
                try {
                    SlimefunItem placed = BlockStorage.check(block);
                    return placed != null && id.equalsIgnoreCase(placed.getId());
                } catch (Throwable ignored) {
                    return false;
                }
            }

            @Override
            public String displayName() {
                try {
                    SlimefunItem sf = SlimefunItem.getById(id);
                    if (sf != null) {
                        return com.kubryan.sfutilitybridge.planner.MaterialKey.stripColors(sf.getItemName());
                    }
                } catch (Throwable ignored) {
                }
                return (fallbackDisplayName != null && !fallbackDisplayName.isBlank()) ? fallbackDisplayName : id;
            }

            @Override
            public ItemStack representativeItem() {
                try {
                    SlimefunItem sf = SlimefunItem.getById(id);
                    if (sf != null && sf.getItem() != null) {
                        return sf.getItem().clone();
                    }
                } catch (Throwable ignored) {
                }
                Material fallback = (previewBlockMaterial != null && previewBlockMaterial.isItem())
                        ? previewBlockMaterial
                        : Material.BARRIER;
                return new ItemStack(fallback);
            }

            @Override
            public Material previewBlockMaterial() {
                if (previewBlockMaterial != null) {
                    return previewBlockMaterial;
                }
                ItemStack rep = representativeItem();
                return (rep != null) ? rep.getType() : Material.STONE;
            }

            @Override
            public String summaryKey() {
                return "sf:" + id;
            }
        };
    }

    static BlockMatcher air() {
        return new BlockMatcher() {
            @Override
            public boolean matches(Block block) {
                return block != null && block.getType().isAir();
            }

            @Override
            public String displayName() {
                return "空氣（必須留空）";
            }

            @Override
            public ItemStack representativeItem() {
                return new ItemStack(Material.LIGHT_GRAY_STAINED_GLASS_PANE);
            }

            @Override
            public String summaryKey() {
                return "special:air";
            }

            @Override
            public boolean isAirRule() {
                return true;
            }
        };
    }

    static BlockMatcher anyOf(String displayName, BlockMatcher... matchers) {
        List<BlockMatcher> list = Arrays.asList(matchers);
        String label = (displayName == null || displayName.isBlank()) ? "多選方塊" : displayName;
        return new BlockMatcher() {
            @Override
            public boolean matches(Block block) {
                for (BlockMatcher m : list) {
                    if (m.matches(block)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public String displayName() {
                return label;
            }

            @Override
            public ItemStack representativeItem() {
                return list.isEmpty() ? new ItemStack(Material.STONE) : list.get(0).representativeItem();
            }

            @Override
            public String summaryKey() {
                return "any:" + label;
            }
        };
    }

    private static String formatMaterialName(Material mat) {
        if (mat == null) {
            return "未知方塊";
        }
        String[] parts = mat.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }
}
