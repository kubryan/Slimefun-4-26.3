package com.kubryan.sfutilitybridge.decor;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Art;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Painting;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.bukkit.util.VoxelShape;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 畫作切換核心輔助工具（尺寸分組、牆面錨點與碰撞判定、原版畫作註冊表讀取與套用）。
 * 純邏輯方法不依賴 Bukkit Registry 初始化，確保離線單元測試安全。
 */
public final class PaintingSwitchSupport {

    private static final double WALL_OFFSET = 0.46875D;
    private static final double PAINTING_HALF_THICKNESS = 0.03125D;
    private static final double COLLISION_INSET = 0.001D;

    public record BlockPos3(int x, int y, int z) {
    }

    public record FootprintBounds(
            double minX,
            double minY,
            double minZ,
            double maxX,
            double maxY,
            double maxZ
    ) {
        public BoundingBox toBukkitBox() {
            return new BoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
        }
    }

    public enum FitFailure {
        NONE(""),
        UNSUPPORTED_FACING("畫作朝向異常"),
        OUT_OF_WORLD_HEIGHT("超出世界高度範圍"),
        WALL_BACKING_MISSING("牆面背板方塊不足"),
        FRONT_OBSTRUCTED("牆面前方有方塊阻擋"),
        HANGING_OVERLAP("與其他畫作或展示框重疊"),
        NO_CLAIM_PERMISSION("擴大後超出領地建築權限");

        private final String reason;

        FitFailure(String reason) {
            this.reason = reason;
        }

        public boolean isFit() {
            return this == NONE;
        }

        public String reason() {
            return reason;
        }
    }

    public enum SizeFilter {
        ALL("全部畫作", "瀏覽所有尺寸的畫作", 1),
        SIZE_1X1("1×1 小幅", "寬 1 × 高 1 畫作", 2),
        SIZE_RECT_SMALL("1×2 / 2×1 長條", "寬 1×2 與 2×1 畫作", 3),
        SIZE_2X2("2×2 中幅", "寬 2 × 高 2 畫作", 4),
        SIZE_3X("3×3 / 3×4 大幅", "寬度 3 格畫作", 5),
        SIZE_4X_WIDE("4×2 / 4×3 寬幅", "寬 4×2 與 4×3 畫作", 6),
        SIZE_4X4("4×4 巨幅", "寬 4 × 高 4 及更大畫作", 7);

        private final String displayName;
        private final String description;
        private final int tabSlot;

        SizeFilter(String displayName, String description, int tabSlot) {
            this.displayName = displayName;
            this.description = description;
            this.tabSlot = tabSlot;
        }

        public String displayName() {
            return displayName;
        }

        public String description() {
            return description;
        }

        public int tabSlot() {
            return tabSlot;
        }

        public boolean matches(int width, int height) {
            return switch (this) {
                case ALL -> true;
                case SIZE_1X1 -> width == 1 && height == 1;
                case SIZE_RECT_SMALL -> (width == 1 && height == 2) || (width == 2 && height == 1);
                case SIZE_2X2 -> width == 2 && height == 2;
                case SIZE_3X -> width == 3 || (width < 3 && height >= 3);
                case SIZE_4X_WIDE -> width >= 4 && height < 4;
                case SIZE_4X4 -> width >= 4 && height >= 4;
            };
        }

        public static SizeFilter fromTabSlot(int slot) {
            for (SizeFilter filter : values()) {
                if (filter.tabSlot == slot) {
                    return filter;
                }
            }
            return null;
        }
    }

    private static final Map<String, String> ZH_TW_NAMES = Map.ofEntries(
            Map.entry("alban", "阿爾巴尼亞人"),
            Map.entry("aztec", "阿茲特克"),
            Map.entry("aztec2", "阿茲特克二號"),
            Map.entry("backyard", "後院"),
            Map.entry("baroque", "巴洛克"),
            Map.entry("bomb", "拆彈成功"),
            Map.entry("bouquet", "花束"),
            Map.entry("burning_skull", "燃燒的頭顱"),
            Map.entry("bust", "半身像"),
            Map.entry("cavebird", "洞穴之鳥"),
            Map.entry("changing", "變遷"),
            Map.entry("cotan", "科坦靜物"),
            Map.entry("courbet", "庫爾貝"),
            Map.entry("creebet", "苦力怕海景"),
            Map.entry("dennis", "丹尼斯"),
            Map.entry("donkey_kong", "森喜剛"),
            Map.entry("earth", "大地"),
            Map.entry("endboss", "終界魔王"),
            Map.entry("fern", "蕨類"),
            Map.entry("fighters", "格鬥家"),
            Map.entry("finding", "探尋"),
            Map.entry("fire", "烈焰"),
            Map.entry("graham", "葛拉漢"),
            Map.entry("humble", "謙遜小屋"),
            Map.entry("kebab", "烤肉串"),
            Map.entry("lowmist", "低霧"),
            Map.entry("match", "火柴"),
            Map.entry("meditative", "冥想"),
            Map.entry("orb", "寶珠"),
            Map.entry("owlemons", "貓頭鷹與檸檬"),
            Map.entry("passage", "通道"),
            Map.entry("pigscene", "畫中豬"),
            Map.entry("plant", "盆栽"),
            Map.entry("pointer", "指引"),
            Map.entry("pond", "池塘"),
            Map.entry("pool", "泳池"),
            Map.entry("prairie_ride", "草原騎行"),
            Map.entry("sea", "海濱"),
            Map.entry("skeleton", "骷髏死亡"),
            Map.entry("skull_and_roses", "骷髏與玫瑰"),
            Map.entry("stage", "舞台"),
            Map.entry("sunflowers", "向日葵"),
            Map.entry("sunset", "日落"),
            Map.entry("tides", "潮汐"),
            Map.entry("unpacked", "開箱"),
            Map.entry("void", "虛空"),
            Map.entry("wanderer", "漫遊者"),
            Map.entry("wasteland", "荒原"),
            Map.entry("water", "流水"),
            Map.entry("wind", "疾風"),
            Map.entry("wither", "凋零")
    );

    private PaintingSwitchSupport() {
    }

    /**
     * 透過 Paper 26.3 Registry 取得畫作鍵值（避免觸發已棄用的 Art#key()）。
     */
    public static String resolveKeyValue(Art art) {
        if (art == null) {
            return "";
        }
        Registry<Art> registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.PAINTING_VARIANT);
        NamespacedKey key = registry.getKey(art);
        if (key != null) {
            return key.getKey();
        }
        return art.assetId().value();
    }

    public static String resolveKeyString(Art art) {
        if (art == null) {
            return "";
        }
        Registry<Art> registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.PAINTING_VARIANT);
        NamespacedKey key = registry.getKey(art);
        if (key != null) {
            return key.asString();
        }
        return art.assetId().asString();
    }

    /**
     * 動態讀取所有已註冊畫作（包含版本新增與資料包畫作），依尺寸與鍵名排序。
     */
    public static List<Art> loadAllArtsSorted() {
        Registry<Art> registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.PAINTING_VARIANT);
        List<Art> arts = new ArrayList<>();
        for (Art art : registry) {
            arts.add(art);
        }
        arts.sort((a, b) -> compareArtSpec(
                a.getBlockWidth(), a.getBlockHeight(), resolveKeyValue(a),
                b.getBlockWidth(), b.getBlockHeight(), resolveKeyValue(b)
        ));
        return arts;
    }

    public static int compareArtSpec(int w1, int h1, String key1, int w2, int h2, String key2) {
        int areaCmp = Integer.compare(w1 * h1, w2 * h2);
        if (areaCmp != 0) {
            return areaCmp;
        }
        int widthCmp = Integer.compare(w1, w2);
        if (widthCmp != 0) {
            return widthCmp;
        }
        int heightCmp = Integer.compare(h1, h2);
        if (heightCmp != 0) {
            return heightCmp;
        }
        String k1 = key1 == null ? "" : key1;
        String k2 = key2 == null ? "" : key2;
        return k1.compareToIgnoreCase(k2);
    }

    public static String formatDisplayName(String artKeyValue) {
        if (artKeyValue == null || artKeyValue.isBlank()) {
            return "未知畫作";
        }
        String normalized = artKeyValue.trim().toLowerCase(Locale.ROOT);
        int colon = normalized.indexOf(':');
        if (colon >= 0 && colon + 1 < normalized.length()) {
            normalized = normalized.substring(colon + 1);
        }
        String zh = ZH_TW_NAMES.get(normalized);
        if (zh != null) {
            return zh;
        }
        String[] parts = normalized.split("[_\\-]+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1));
            }
        }
        return sb.isEmpty() ? normalized : sb.toString();
    }

    public static String formatSizeLabel(int width, int height) {
        return width + "×" + height;
    }

    /**
     * 計算指定列內水平置中的格子索引（適用於 1..maxCols 顆按鈕）。
     */
    public static int[] computeCenteredRowSlots(int rowStartSlot, int count, int maxCols) {
        if (count <= 0 || maxCols <= 0) {
            return new int[0];
        }
        int clamped = Math.min(count, maxCols);
        int leftPad = (maxCols - clamped) / 2;
        int[] slots = new int[clamped];
        for (int i = 0; i < clamped; i++) {
            slots[i] = rowStartSlot + leftPad + i;
        }
        return slots;
    }

    public static int[] facingOffset(String facingName) {
        if (facingName == null) {
            return null;
        }
        return switch (facingName.toUpperCase(Locale.ROOT)) {
            case "NORTH" -> new int[]{0, -1};
            case "SOUTH" -> new int[]{0, 1};
            case "EAST" -> new int[]{1, 0};
            case "WEST" -> new int[]{-1, 0};
            default -> null;
        };
    }

    /**
     * 對應 Minecraft Direction.getCounterClockWise() 的水平切線方向。
     */
    public static int[] ccwOffset(String facingName) {
        if (facingName == null) {
            return null;
        }
        return switch (facingName.toUpperCase(Locale.ROOT)) {
            case "NORTH" -> new int[]{-1, 0}; // WEST
            case "WEST" -> new int[]{0, 1};   // SOUTH
            case "SOUTH" -> new int[]{1, 0};  // EAST
            case "EAST" -> new int[]{0, -1};  // NORTH
            default -> null;
        };
    }

    /**
     * 反推 NMS Painting 的基準錨點方塊（pos）。
     * 依據 Minecraft 1.21+ Painting.calculateBoundingBox 公式：
     * center = (pos + 0.5) - facing * 0.46875 + ccw * (w%2==0 ? 0.5 : 0) + UP * (h%2==0 ? 0.5 : 0)
     */
    public static BlockPos3 recoverAnchorBlock(
            double centerX,
            double centerY,
            double centerZ,
            String facingName,
            int currentWidth,
            int currentHeight
    ) {
        int[] f = facingOffset(facingName);
        int[] ccw = ccwOffset(facingName);
        if (f == null || ccw == null) {
            return null;
        }
        double widthShift = (currentWidth % 2 == 0) ? 0.5D : 0.0D;
        double heightShift = (currentHeight % 2 == 0) ? 0.5D : 0.0D;

        double unshiftedX = centerX + f[0] * WALL_OFFSET - ccw[0] * widthShift;
        double unshiftedY = centerY - heightShift;
        double unshiftedZ = centerZ + f[1] * WALL_OFFSET - ccw[1] * widthShift;

        return new BlockPos3(
                (int) Math.floor(unshiftedX),
                (int) Math.floor(unshiftedY),
                (int) Math.floor(unshiftedZ)
        );
    }

    public static List<BlockPos3> computeFrontBlocks(
            BlockPos3 anchor,
            String facingName,
            int targetWidth,
            int targetHeight
    ) {
        int[] ccw = ccwOffset(facingName);
        if (anchor == null || ccw == null || targetWidth <= 0 || targetHeight <= 0) {
            return List.of();
        }
        int uStart = -((targetWidth - 1) / 2);
        int uEnd = uStart + targetWidth - 1;
        int vStart = -((targetHeight - 1) / 2);
        int vEnd = vStart + targetHeight - 1;

        List<BlockPos3> blocks = new ArrayList<>(targetWidth * targetHeight);
        for (int u = uStart; u <= uEnd; u++) {
            for (int v = vStart; v <= vEnd; v++) {
                blocks.add(new BlockPos3(
                        anchor.x() + u * ccw[0],
                        anchor.y() + v,
                        anchor.z() + u * ccw[1]
                ));
            }
        }
        return blocks;
    }

    public static List<BlockPos3> computeBackingBlocks(
            BlockPos3 anchor,
            String facingName,
            int targetWidth,
            int targetHeight
    ) {
        int[] f = facingOffset(facingName);
        if (f == null) {
            return List.of();
        }
        List<BlockPos3> front = computeFrontBlocks(anchor, facingName, targetWidth, targetHeight);
        List<BlockPos3> backing = new ArrayList<>(front.size());
        for (BlockPos3 pos : front) {
            backing.add(new BlockPos3(pos.x() - f[0], pos.y(), pos.z() - f[1]));
        }
        return backing;
    }

    public static FootprintBounds computeCandidateBounds(
            BlockPos3 anchor,
            String facingName,
            int targetWidth,
            int targetHeight,
            double inset
    ) {
        int[] f = facingOffset(facingName);
        int[] ccw = ccwOffset(facingName);
        if (anchor == null || f == null || ccw == null || targetWidth <= 0 || targetHeight <= 0) {
            return null;
        }
        double widthShift = (targetWidth % 2 == 0) ? 0.5D : 0.0D;
        double heightShift = (targetHeight % 2 == 0) ? 0.5D : 0.0D;

        double cx = anchor.x() + 0.5D - f[0] * WALL_OFFSET + ccw[0] * widthShift;
        double cy = anchor.y() + 0.5D + heightShift;
        double cz = anchor.z() + 0.5D - f[1] * WALL_OFFSET + ccw[1] * widthShift;

        double halfX = (f[0] != 0 ? PAINTING_HALF_THICKNESS : (targetWidth / 2.0D)) - inset;
        double halfY = (targetHeight / 2.0D) - inset;
        double halfZ = (f[1] != 0 ? PAINTING_HALF_THICKNESS : (targetWidth / 2.0D)) - inset;

        halfX = Math.max(0.001D, halfX);
        halfY = Math.max(0.001D, halfY);
        halfZ = Math.max(0.001D, halfZ);

        return new FootprintBounds(
                cx - halfX, cy - halfY, cz - halfZ,
                cx + halfX, cy + halfY, cz + halfZ
        );
    }

    public static String formatFacingZh(BlockFace face) {
        if (face == null) {
            return "未知";
        }
        return switch (face) {
            case NORTH -> "朝北";
            case SOUTH -> "朝南";
            case EAST -> "朝東";
            case WEST -> "朝西";
            default -> face.name();
        };
    }

    /**
     * 完整檢查候選畫作是否可安全放入目前畫作所在牆面空位。
     */
    public static FitFailure evaluateFit(SFUtilityBridge plugin, Player player, Painting painting, Art candidateArt) {
        if (painting == null || !painting.isValid() || painting.isDead() || candidateArt == null) {
            return FitFailure.UNSUPPORTED_FACING;
        }
        Art currentArt = painting.getArt();
        if (currentArt.equals(candidateArt)) {
            return FitFailure.NONE;
        }

        BlockFace facing = painting.getFacing();
        String facingName = facing.name();
        if (facingOffset(facingName) == null) {
            return FitFailure.UNSUPPORTED_FACING;
        }

        Vector center = painting.getBoundingBox().getCenter();
        BlockPos3 anchor = recoverAnchorBlock(
                center.getX(), center.getY(), center.getZ(),
                facingName,
                currentArt.getBlockWidth(),
                currentArt.getBlockHeight()
        );
        if (anchor == null) {
            return FitFailure.UNSUPPORTED_FACING;
        }

        int targetW = candidateArt.getBlockWidth();
        int targetH = candidateArt.getBlockHeight();
        FootprintBounds bounds = computeCandidateBounds(anchor, facingName, targetW, targetH, COLLISION_INSET);
        if (bounds == null) {
            return FitFailure.UNSUPPORTED_FACING;
        }
        BoundingBox candidateBox = bounds.toBukkitBox();

        World world = painting.getWorld();
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight();
        List<BlockPos3> frontBlocks = computeFrontBlocks(anchor, facingName, targetW, targetH);
        int[] f = facingOffset(facingName);

        ClaimManager claimManager = plugin.getClaimManager();
        boolean checkClaims = claimManager != null && claimManager.settings().isEnabled() && player != null;

        for (BlockPos3 fp : frontBlocks) {
            if (fp.y() < minY || fp.y() >= maxY) {
                return FitFailure.OUT_OF_WORLD_HEIGHT;
            }

            Block backing = world.getBlockAt(fp.x() - f[0], fp.y(), fp.z() - f[1]);
            Material backingType = backing.getType();
            if (!backingType.isSolid() && backingType != Material.REPEATER && backingType != Material.COMPARATOR) {
                return FitFailure.WALL_BACKING_MISSING;
            }

            Block front = world.getBlockAt(fp.x(), fp.y(), fp.z());
            VoxelShape shape = front.getCollisionShape();
            for (BoundingBox part : shape.getBoundingBoxes()) {
                BoundingBox shifted = part.clone().shift(fp.x(), fp.y(), fp.z());
                if (shifted.overlaps(candidateBox)) {
                    return FitFailure.FRONT_OBSTRUCTED;
                }
            }

            if (checkClaims) {
                Claim frontClaim = claimManager.getClaimAt(new Location(world, fp.x(), fp.y(), fp.z()));
                if (frontClaim != null && !claimManager.flagResolver().isAllowed(player, frontClaim, LandFlag.BUILD)) {
                    return FitFailure.NO_CLAIM_PERMISSION;
                }
                Claim backClaim = claimManager.getClaimAt(new Location(world, fp.x() - f[0], fp.y(), fp.z() - f[1]));
                if (backClaim != null && !claimManager.flagResolver().isAllowed(player, backClaim, LandFlag.BUILD)) {
                    return FitFailure.NO_CLAIM_PERMISSION;
                }
            }
        }

        Collection<Entity> nearby = world.getNearbyEntities(
                candidateBox,
                e -> e instanceof Hanging && !e.getUniqueId().equals(painting.getUniqueId())
        );
        if (!nearby.isEmpty()) {
            return FitFailure.HANGING_OVERLAP;
        }

        return FitFailure.NONE;
    }

    /**
     * 安全套用新畫作（使用 Painting.setArt(art, false)，失敗時絕不掉落原畫）。
     */
    public static boolean applyArt(SFUtilityBridge plugin, Player player, Painting painting, Art targetArt) {
        if (player == null || !player.isOnline()) {
            return false;
        }
        if (painting == null || !painting.isValid() || painting.isDead()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            BaseMenu.sendConfigMessage(plugin, player, "messages.painting-gone",
                    "&c目標畫作已消失或被拆除，無法切換畫作。");
            return false;
        }
        DecorEditorManager decor = plugin.getDecorEditorManager();
        if (decor == null || !decor.isPaintingSwitchEnabled() || !decor.canEditEntity(player, painting)) {
            return false;
        }
        if (painting.getArt().equals(targetArt)) {
            return true;
        }

        FitFailure fit = evaluateFit(plugin, player, painting, targetArt);
        if (!fit.isFit()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            player.sendActionBar(BaseMenu.colorizeItemText("&c✘ 無法放入此牆面：" + fit.reason()));
            return false;
        }

        boolean applied = painting.setArt(targetArt, false);
        String artName = formatDisplayName(resolveKeyValue(targetArt));
        String sizeLabel = formatSizeLabel(targetArt.getBlockWidth(), targetArt.getBlockHeight());
        if (!applied) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            BaseMenu.sendConfigMessage(plugin, player, "messages.painting-switch-failed",
                    "&c無法切換為「&f" + artName + "&c」(" + sizeLabel + ")：牆面空間不足，已保留原畫作。");
            return false;
        }

        player.playSound(painting.getLocation(), Sound.ENTITY_PAINTING_PLACE, 0.8f, 1.05f);
        player.sendActionBar(BaseMenu.colorizeItemText("&a✔ 已切換畫作為「&f" + artName + "&a」&7(" + sizeLabel + ")"));
        return true;
    }
}
