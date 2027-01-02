package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.conveyor.ConveyorBudgetPolicy.BudgetTier;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BlockPos;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorBelt;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorTheme;
import com.kubryan.sfutilitybridge.conveyor.ConveyorPathMath.PathSample;
import com.kubryan.sfutilitybridge.conveyor.ConveyorPathMath.PathSegment;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Slab;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Create 風格 3D 槽型深板岩＋銅邊視覺輸送帶渲染引擎：
 * <ul>
 *     <li><b>基底與兩側銅條</b>：寬 {@code 0.84} × 高 {@code 0.44} 半高台階基底（預設 {@code POLISHED_DEEPSLATE_SLAB}）貼齊 {@code y=0.0}，
 *     左右各嵌一條寬 {@code 0.08} × 高 {@code 0.50} 的導軌銅條（預設 {@code WAXED_CUT_COPPER}），頂緣略高 {@code 0.06} 形成凹槽，總寬精準 {@code 1.00}。</li>
 *     <li><b>每 2 格分段拼接</b>：維持深板岩與銅條紋理比例不變形，45° 上下斜坡平滑傾斜並由端點／轉角機匣自然收口。</li>
 *     <li><b>無侵入頭顱包覆機匣</b>：絕不改動真實 Slimefun 節點方塊，以無碰撞 {@code 0.66×0.58×0.66} {@code BlockDisplay} 完整包覆節點頭顱，
 *     搭配旋轉滾輪軸心與頂部對應 Slimefun 頻道（0～15）羊毛色環；共用節點自動去重防 Z-fighting。</li>
 *     <li><b>安全與跨平台</b>：全部實體皆 {@code setPersistent(false)} 並寫入 PDC 標記便於開關服與重載全圖回收；
 *     物品移動採 {@code teleport + teleportDuration=2} 相容 Java／Geyser 基岩版；並支援玩家個人 {@code hideEntity} 隱藏。</li>
 * </ul>
 */
public final class ConveyorRenderer {

    public static final String ENTITY_TAG_KEY = "visual_conveyor_entity";

    private static final float BASE_WIDTH = 0.84f;
    /** Slab 原生高度為 0.5，縮放 0.88 即得 0.44 精準半高貼齊 y=0.0 */
    private static final float BASE_SLAB_SCALE_Y = 0.88f;
    private static final float BASE_FULL_BLOCK_SCALE_Y = 0.44f;
    private static final float RAIL_WIDTH = 0.08f;
    private static final float RAIL_HEIGHT = 0.50f;
    private static final float SLAT_WIDTH = 0.78f;
    private static final float SLAT_HEIGHT = 0.03f;
    private static final float SLAT_THICKNESS = 0.16f;
    private static final float SLAT_SURFACE_Y = 0.44f;
    private static final double ITEM_SURFACE_OFFSET_Y = 0.64;

    private static final float CASING_XZ = 0.66f;
    private static final float CASING_Y = 0.58f;
    private static final float RING_XZ = 0.56f;
    private static final float RING_Y = 0.04f;
    private static final float AXLE_LENGTH = 0.84f;
    private static final float AXLE_THICKNESS = 0.16f;

    private final SFUtilityBridge plugin;
    private final NamespacedKey entityTagKey;

    private final Map<String, BeltRenderBundle> renderedBelts = new HashMap<>();
    /** 已被某條活躍輸送帶渲染機匣的節點座標鍵（world:x,y,z -> beltId），避免共用中繼點疊加 Z-fighting。 */
    private final Map<String, String> claimedCasingOwner = new HashMap<>();
    /** 選擇隱藏視覺輸送帶動畫的玩家 UUID 集合（透過 Paper hideEntity/showEntity 控制）。 */
    private final Set<UUID> hiddenViewers = new HashSet<>();

    private float axleAngleRad = 0.0f;

    public ConveyorRenderer(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.entityTagKey = new NamespacedKey(plugin, ENTITY_TAG_KEY);
    }

    public NamespacedKey entityTagKey() {
        return entityTagKey;
    }

    private record SlatPart(
            BlockDisplay display,
            PathSegment segment,
            Quaternionf rotation,
            double offsetAlongSegment
    ) {
    }

    private record AxlePart(
            BlockDisplay display,
            float yawRad,
            float baseX,
            float baseY,
            float baseZ
    ) {
    }

    private static final class SlidingItem {
        final ItemDisplay display;
        double distance;

        SlidingItem(ItemDisplay display, double distance) {
            this.display = display;
            this.distance = distance;
        }
    }

    private static final class BeltRenderBundle {
        final String beltId;
        final String worldName;
        final ConveyorTheme theme;
        final int cargoFrequency;
        final BudgetTier tier;
        final boolean renderRails;
        final boolean renderSlats;
        final List<PathSegment> segments;
        final double totalLength;
        final List<BlockDisplay> staticParts = new ArrayList<>();
        final List<SlatPart> slats = new ArrayList<>();
        final List<AxlePart> axles = new ArrayList<>();
        final List<SlidingItem> items = new ArrayList<>();
        final List<String> ownedCasingKeys = new ArrayList<>();
        double slatPhaseOffset = 0.0;

        BeltRenderBundle(
                String beltId,
                String worldName,
                ConveyorTheme theme,
                int cargoFrequency,
                BudgetTier tier,
                boolean renderRails,
                boolean renderSlats,
                List<PathSegment> segments
        ) {
            this.beltId = beltId;
            this.worldName = worldName;
            this.theme = theme;
            this.cargoFrequency = cargoFrequency;
            this.tier = tier;
            this.renderRails = renderRails;
            this.renderSlats = renderSlats;
            this.segments = segments;
            this.totalLength = ConveyorPathMath.totalLength(segments);
        }

        boolean matchesSpec(
                ConveyorBelt belt,
                BudgetTier desiredTier,
                boolean desiredRails,
                boolean desiredSlats
        ) {
            return this.theme == belt.theme()
                    && this.cargoFrequency == belt.cargoFrequency()
                    && this.tier == desiredTier
                    && this.renderRails == desiredRails
                    && this.renderSlats == desiredSlats
                    && areStaticEntitiesAlive();
        }

        boolean areStaticEntitiesAlive() {
            if (staticParts.isEmpty()) {
                return false;
            }
            for (BlockDisplay d : staticParts) {
                if (d == null || !d.isValid() || d.isDead()) {
                    return false;
                }
            }
            for (AxlePart a : axles) {
                if (a.display == null || !a.display.isValid() || a.display.isDead()) {
                    return false;
                }
            }
            for (SlatPart s : slats) {
                if (s.display == null || !s.display.isValid() || s.display.isDead()) {
                    return false;
                }
            }
            return true;
        }

        int entityCount() {
            return staticParts.size() + slats.size() + axles.size() + items.size();
        }

        void removeAll(Map<String, String> claimedCasingOwner) {
            for (BlockDisplay d : staticParts) {
                removeSafe(d);
            }
            staticParts.clear();
            for (SlatPart s : slats) {
                removeSafe(s.display);
            }
            slats.clear();
            for (AxlePart a : axles) {
                removeSafe(a.display);
            }
            axles.clear();
            for (SlidingItem item : items) {
                removeSafe(item.display);
            }
            items.clear();
            for (String key : ownedCasingKeys) {
                claimedCasingOwner.remove(key, beltId);
            }
            ownedCasingKeys.clear();
        }
    }

    // =========================================================================
    // 個人隱藏 / 顯示控制（Paper Player#hideEntity / showEntity）
    // =========================================================================

    public void setViewerHidden(Player player, boolean hidden) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        if (hidden) {
            hiddenViewers.add(uuid);
        } else {
            hiddenViewers.remove(uuid);
        }
        if (!player.isOnline()) {
            return;
        }
        for (BeltRenderBundle bundle : renderedBelts.values()) {
            applyVisibilityToBundle(player, bundle, hidden);
        }
    }

    public boolean isViewerHidden(UUID uuid) {
        return uuid != null && hiddenViewers.contains(uuid);
    }

    public void clearViewer(UUID uuid) {
        if (uuid != null) {
            hiddenViewers.remove(uuid);
        }
    }

    private void applyVisibilityToEntity(Entity entity) {
        if (entity == null || hiddenViewers.isEmpty()) {
            return;
        }
        for (UUID uuid : hiddenViewers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                p.hideEntity(plugin, entity);
            }
        }
    }

    private void applyVisibilityToBundle(Player player, BeltRenderBundle bundle, boolean hidden) {
        for (BlockDisplay d : bundle.staticParts) {
            applyOne(player, d, hidden);
        }
        for (SlatPart s : bundle.slats) {
            applyOne(player, s.display, hidden);
        }
        for (AxlePart a : bundle.axles) {
            applyOne(player, a.display, hidden);
        }
        for (SlidingItem i : bundle.items) {
            applyOne(player, i.display, hidden);
        }
    }

    private void applyOne(Player player, @Nullable Entity entity, boolean hidden) {
        if (entity == null || !entity.isValid()) {
            return;
        }
        if (hidden) {
            player.hideEntity(plugin, entity);
        } else {
            player.showEntity(plugin, entity);
        }
    }

    // =========================================================================
    // 同步輸送帶視覺狀態（休眠 / 降級 / 完整渲染）
    // =========================================================================

    public void syncBelt(
            ConveyorBelt belt,
            List<PathSegment> segments,
            BudgetTier tier,
            boolean renderRails,
            boolean renderSlats
    ) {
        if (belt == null || segments == null || segments.isEmpty()) {
            return;
        }
        World world = Bukkit.getWorld(belt.worldName());
        if (world == null || !areAllEndpointsLoaded(world, belt)) {
            despawnBelt(belt.id());
            return;
        }

        boolean effectiveRails = (tier == BudgetTier.FULL) && renderRails;
        boolean effectiveSlats = (tier == BudgetTier.FULL) && renderSlats;

        BeltRenderBundle existing = renderedBelts.get(belt.id());
        if (existing != null && existing.matchesSpec(belt, tier, effectiveRails, effectiveSlats)) {
            return;
        }

        if (existing != null) {
            existing.removeAll(claimedCasingOwner);
            renderedBelts.remove(belt.id());
        }

        BeltRenderBundle bundle = new BeltRenderBundle(
                belt.id(), belt.worldName(), belt.theme(), belt.cargoFrequency(),
                tier, effectiveRails, effectiveSlats, segments
        );

        Material baseMat = resolveMaterial(belt.theme().baseSlabMaterial(), Material.POLISHED_DEEPSLATE_SLAB);
        Material railMat = resolveMaterial(belt.theme().railMaterial(), Material.WAXED_CUT_COPPER);
        Material slatMat = resolveMaterial(belt.theme().slatMaterial(), Material.BLACK_CONCRETE);
        Material casingMat = resolveMaterial(belt.theme().casingMaterial(), Material.DEEPSLATE_TILES);
        Material axleMat = resolveMaterial(belt.theme().axleMaterial(), Material.IRON_BLOCK);
        Material ringMat = resolveMaterial(ConveyorModels.channelWoolMaterialName(belt.cargoFrequency()), Material.WHITE_WOOL);

        BlockData baseBlockData = createBaseBlockData(baseMat);
        boolean isBaseSlab = baseBlockData instanceof Slab;
        float baseScaleY = isBaseSlab ? BASE_SLAB_SCALE_Y : BASE_FULL_BLOCK_SCALE_Y;
        BlockData railBlockData = railMat.createBlockData();
        BlockData slatBlockData = slatMat.createBlockData();
        BlockData casingBlockData = casingMat.createBlockData();
        BlockData axleBlockData = axleMat.createBlockData();
        BlockData ringBlockData = ringMat.createBlockData();

        // 1. 依每 2 格分段生成磨製深板岩台階基底＋兩側小銅條
        for (PathSegment seg : segments) {
            double dx = seg.endX() - seg.startX();
            double dy = seg.endY() - seg.startY();
            double dz = seg.endZ() - seg.startZ();
            double horiz = Math.hypot(dx, dz);
            float yawRad = (float) Math.atan2(dx, dz);
            float pitchRad = (float) -Math.atan2(dy, horiz);
            Quaternionf segRot = new Quaternionf().rotateY(yawRad).rotateX(pitchRad);

            int tiles = ConveyorPathMath.tileCountForSegment(seg.length(), ConveyorPathMath.DEFAULT_TILE_LENGTH_BLOCKS);
            double tileLen = seg.length() / tiles;
            double ux = dx / seg.length();
            double uy = dy / seg.length();
            double uz = dz / seg.length();

            for (int t = 0; t < tiles; t++) {
                double distStart = t * tileLen;
                Location tileOrigin = new Location(
                        world,
                        seg.startX() + ux * distStart,
                        seg.startY() + uy * distStart,
                        seg.startZ() + uz * distStart,
                        0.0f, 0.0f
                );

                // 基底台階（寬 0.84 × 高 0.44 貼齊 y=0.0）
                BlockDisplay baseDisp = spawnBlockDisplay(
                        world, tileOrigin, baseBlockData,
                        localRotatedTransform(segRot, -BASE_WIDTH / 2f, 0.0f, 0.0f,
                                BASE_WIDTH, baseScaleY, (float) tileLen)
                );
                if (baseDisp != null) {
                    bundle.staticParts.add(baseDisp);
                }

                // 左右兩側切製銅細導軌條（寬 0.08 × 高 0.50，總寬 1.00，高出基底 0.06 形成導軌凹槽）
                if (effectiveRails) {
                    BlockDisplay leftRail = spawnBlockDisplay(
                            world, tileOrigin, railBlockData,
                            localRotatedTransform(segRot, -(BASE_WIDTH / 2f + RAIL_WIDTH), 0.0f, 0.0f,
                                    RAIL_WIDTH, RAIL_HEIGHT, (float) tileLen)
                    );
                    if (leftRail != null) {
                        bundle.staticParts.add(leftRail);
                    }
                    BlockDisplay rightRail = spawnBlockDisplay(
                            world, tileOrigin, railBlockData,
                            localRotatedTransform(segRot, BASE_WIDTH / 2f, 0.0f, 0.0f,
                                    RAIL_WIDTH, RAIL_HEIGHT, (float) tileLen)
                    );
                    if (rightRail != null) {
                        bundle.staticParts.add(rightRail);
                    }
                }
            }

            // 2. 薄型滾動橫紋（每 2 格約 1 條，夾在兩側銅條之間）
            if (effectiveSlats) {
                int slatCount = Math.max(1, (int) Math.floor(seg.length() / 2.0));
                double spacing = seg.length() / slatCount;
                for (int i = 0; i < slatCount; i++) {
                    double offset = i * spacing;
                    Location slatLoc = new Location(
                            world,
                            seg.startX() + ux * offset,
                            seg.startY() + uy * offset,
                            seg.startZ() + uz * offset,
                            0.0f, 0.0f
                    );
                    BlockDisplay slatDisp = spawnBlockDisplay(
                            world, slatLoc, slatBlockData,
                            localRotatedTransform(segRot, -SLAT_WIDTH / 2f, SLAT_SURFACE_Y, -SLAT_THICKNESS / 2f,
                                    SLAT_WIDTH, SLAT_HEIGHT, SLAT_THICKNESS)
                    );
                    if (slatDisp != null) {
                        slatDisp.setTeleportDuration(2);
                        bundle.slats.add(new SlatPart(slatDisp, seg, new Quaternionf(segRot), offset));
                    }
                }
            }
        }

        // 3. 端點與中繼轉角的無侵入滾輪機匣（包覆真實 Slimefun 節點頭顱＋旋轉軸心＋頂部頻道色環）
        if (tier == BudgetTier.FULL) {
            List<BlockPos> waypoints = belt.allWaypoints();
            for (int i = 0; i < waypoints.size(); i++) {
                BlockPos wp = waypoints.get(i);
                String nodeKey = belt.worldName() + ":" + wp.posKey();
                String existingOwner = claimedCasingOwner.putIfAbsent(nodeKey, belt.id());
                if (existingOwner != null && !existingOwner.equals(belt.id())) {
                    // 共用中繼點或端點已由另一條活躍輸送帶渲染機匣，避免重疊閃爍
                    continue;
                }
                bundle.ownedCasingKeys.add(nodeKey);

                PathSegment refSeg = (i < segments.size()) ? segments.get(i) : segments.get(segments.size() - 1);
                float segYawRad = (float) Math.atan2(refSeg.endX() - refSeg.startX(), refSeg.endZ() - refSeg.startZ());
                spawnNodeCasing(world, wp, segYawRad, casingBlockData, ringBlockData, axleBlockData, bundle);
            }
        }

        renderedBelts.put(belt.id(), bundle);
    }

    /**
     * 在真實 Slimefun 節點頭顱位置生成無碰撞 Create 滾輪機匣（{@code 0.66×0.58×0.66}），
     * 自動依 {@code PLAYER_WALL_HEAD} 貼牆偏移或 {@code PLAYER_HEAD} 落地中心緊貼包覆頭顱，
     * 同時附上旋轉軸心與頂部頻道色環。
     */
    private void spawnNodeCasing(
            World world,
            BlockPos wp,
            float segYawRad,
            BlockData casingData,
            BlockData ringData,
            BlockData axleData,
            BeltRenderBundle bundle
    ) {
        Block block = world.getBlockAt(wp.x(), wp.y(), wp.z());
        double centerX = wp.x() + 0.5;
        double centerY = wp.y() + CASING_Y / 2.0; // 落地/空中頭顱：y ∈ [0.00, 0.58]，完整包住 [0.00, 0.50]
        double centerZ = wp.z() + 0.5;

        if (block.getType() == Material.PLAYER_WALL_HEAD && block.getBlockData() instanceof Directional dir) {
            BlockFace attached = dir.getFacing().getOppositeFace();
            // 貼牆頭顱位於貼牆面 0.00..0.50、y=0.25..0.75；將 0.66 機匣貼齊牆面（偏移 0.17）並置中於 y=0.50
            centerX = wp.x() + 0.5 + attached.getModX() * (0.5 - CASING_XZ / 2.0);
            centerY = wp.y() + 0.50;
            centerZ = wp.z() + 0.5 + attached.getModZ() * (0.5 - CASING_XZ / 2.0);
        }

        Location casingOrigin = new Location(world, centerX, centerY, centerZ, 0.0f, 0.0f);
        Quaternionf identity = new Quaternionf();

        // 主滾輪機匣外殼（0.66 × 0.58 × 0.66）
        BlockDisplay casing = spawnBlockDisplay(
                world, casingOrigin, casingData,
                localRotatedTransform(identity, -CASING_XZ / 2f, -CASING_Y / 2f, -CASING_XZ / 2f,
                        CASING_XZ, CASING_Y, CASING_XZ)
        );
        if (casing != null) {
            bundle.staticParts.add(casing);
        }

        // 頂部 Slimefun 頻道色環薄片（0.56 × 0.04 × 0.56）
        BlockDisplay ring = spawnBlockDisplay(
                world, casingOrigin, ringData,
                localRotatedTransform(identity, -RING_XZ / 2f, CASING_Y / 2f, -RING_XZ / 2f,
                        RING_XZ, RING_Y, RING_XZ)
        );
        if (ring != null) {
            bundle.staticParts.add(ring);
        }

        // 突出兩側之旋轉滾輪軸心（寬 0.84 × 0.16 × 0.16）
        BlockDisplay axle = spawnBlockDisplay(
                world, casingOrigin, axleData,
                axleTransform(segYawRad, axleAngleRad)
        );
        if (axle != null) {
            axle.setInterpolationDuration(2);
            bundle.axles.add(new AxlePart(axle, segYawRad, (float) centerX, (float) centerY, (float) centerZ));
        }
    }

    public void despawnBelt(String beltId) {
        BeltRenderBundle bundle = renderedBelts.remove(beltId);
        if (bundle != null) {
            bundle.removeAll(claimedCasingOwner);
        }
    }

    public void despawnAll() {
        for (BeltRenderBundle bundle : renderedBelts.values()) {
            bundle.removeAll(claimedCasingOwner);
        }
        renderedBelts.clear();
        claimedCasingOwner.clear();
    }

    /** 清理指定區塊內所有帶有視覺輸送帶標記的實體（防區塊卸載殘留）。 */
    public void cleanupChunk(Chunk chunk) {
        if (chunk == null) {
            return;
        }
        for (Entity entity : chunk.getEntities()) {
            if (isConveyorEntity(entity)) {
                entity.remove();
            }
        }
    }

    /** 全圖掃描並清除殘留的視覺輸送帶展示實體，回傳清除數量。 */
    public int cleanupAllWorlds() {
        despawnAll();
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (isConveyorEntity(entity)) {
                    entity.remove();
                    removed++;
                }
            }
        }
        return removed;
    }

    public boolean isConveyorEntity(@Nullable Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(entityTagKey, PersistentDataType.BYTE);
    }

    public int getActiveItemCount(String beltId) {
        BeltRenderBundle bundle = renderedBelts.get(beltId);
        return bundle != null ? bundle.items.size() : 0;
    }

    public int getTotalSpawnedEntities() {
        int total = 0;
        for (BeltRenderBundle bundle : renderedBelts.values()) {
            total += bundle.entityCount();
        }
        return total;
    }

    public boolean isRendered(String beltId) {
        return renderedBelts.containsKey(beltId);
    }

    // =========================================================================
    // 物品滑動動畫生成與 2-tick 推進
    // =========================================================================

    public void spawnVisualItem(String beltId, ItemStack displayItem, double initialDistanceOffset) {
        BeltRenderBundle bundle = renderedBelts.get(beltId);
        if (bundle == null || bundle.tier != BudgetTier.FULL || bundle.segments.isEmpty() || displayItem == null) {
            return;
        }
        World world = Bukkit.getWorld(bundle.worldName);
        if (world == null) {
            return;
        }
        double startDist = Math.max(0.0, Math.min(bundle.totalLength * 0.5, initialDistanceOffset));
        PathSample sample = ConveyorPathMath.sample(bundle.segments, startDist);
        int cx = ((int) Math.floor(sample.x())) >> 4;
        int cz = ((int) Math.floor(sample.z())) >> 4;
        if (!world.isChunkLoaded(cx, cz)) {
            return;
        }

        Location loc = new Location(world, sample.x(), sample.y() + ITEM_SURFACE_OFFSET_Y, sample.z(), sample.yaw(), 0.0f);
        ItemStack single = displayItem.clone();
        single.setAmount(1);

        ItemDisplay display = world.spawn(loc, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(single);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
            d.setBillboard(Display.Billboard.FIXED);
            d.setTeleportDuration(2);
            d.setViewRange(0.8f);
            d.setShadowRadius(0.0f);
            d.setShadowStrength(0.0f);
            d.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new Quaternionf(),
                    new Vector3f(0.55f, 0.55f, 0.55f),
                    new Quaternionf()
            ));
            d.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });
        applyVisibilityToEntity(display);
        bundle.items.add(new SlidingItem(display, startDist));
    }

    /** 每 2 ticks 驅動一次：旋轉滾輪軸心、推進橫紋與沿皮帶頂面平滑移動物品。 */
    public void tickAnimations(Map<String, ConveyorBelt> activeBeltsById) {
        if (renderedBelts.isEmpty()) {
            return;
        }
        axleAngleRad = (float) ((axleAngleRad + 0.35) % (Math.PI * 2.0));

        for (BeltRenderBundle bundle : renderedBelts.values()) {
            if (bundle.tier != BudgetTier.FULL) {
                continue;
            }
            ConveyorBelt belt = activeBeltsById.get(bundle.beltId);
            if (belt == null || !belt.enabled()) {
                continue;
            }
            World world = Bukkit.getWorld(bundle.worldName);
            if (world == null) {
                continue;
            }
            double stepDist = belt.speedBlocksPerSec() * 0.1; // 2 ticks = 0.1 秒

            // 1. 旋轉滾輪軸心
            for (AxlePart axle : bundle.axles) {
                if (axle.display != null && axle.display.isValid()) {
                    axle.display.setInterpolationDelay(0);
                    axle.display.setInterpolationDuration(2);
                    axle.display.setTransformation(axleTransform(axle.yawRad, axleAngleRad));
                }
            }

            // 2. 推進滾動橫紋（採 teleport + teleportDuration=2，環回起點時歸零補間防回彈閃現）
            if (!bundle.slats.isEmpty()) {
                bundle.slatPhaseOffset += stepDist;
                for (SlatPart slat : bundle.slats) {
                    if (slat.display == null || !slat.display.isValid()) {
                        continue;
                    }
                    PathSegment seg = slat.segment;
                    double prevPos = (slat.offsetAlongSegment + (bundle.slatPhaseOffset - stepDist)) % seg.length();
                    double nextPos = (slat.offsetAlongSegment + bundle.slatPhaseOffset) % seg.length();
                    boolean wrapped = nextPos < prevPos;
                    double frac = seg.length() <= 1e-6 ? 0.0 : (nextPos / seg.length());
                    Location loc = new Location(
                            world,
                            seg.startX() + (seg.endX() - seg.startX()) * frac,
                            seg.startY() + (seg.endY() - seg.startY()) * frac,
                            seg.startZ() + (seg.endZ() - seg.startZ()) * frac,
                            0.0f, 0.0f
                    );
                    slat.display.setTeleportDuration(wrapped ? 0 : 2);
                    slat.display.teleport(loc);
                }
            }

            // 3. 沿折線推進 3D 傳輸物品
            if (!bundle.items.isEmpty()) {
                Iterator<SlidingItem> it = bundle.items.iterator();
                while (it.hasNext()) {
                    SlidingItem si = it.next();
                    if (si.display == null || !si.display.isValid() || si.display.isDead()) {
                        it.remove();
                        continue;
                    }
                    si.distance += stepDist;
                    if (si.distance >= bundle.totalLength) {
                        si.display.remove();
                        it.remove();
                        continue;
                    }
                    PathSample sample = ConveyorPathMath.sample(bundle.segments, si.distance);
                    Location nextLoc = new Location(
                            world,
                            sample.x(),
                            sample.y() + ITEM_SURFACE_OFFSET_Y,
                            sample.z(),
                            sample.yaw(),
                            0.0f
                    );
                    si.display.setTeleportDuration(2);
                    si.display.teleport(nextLoc);
                }
            }
        }
    }

    /** 5 秒高亮標示指定輸送帶的起點、中繼點與終點（粒子提示，僅對觸發玩家可見）。 */
    public void highlightBelt(Player player, ConveyorBelt belt) {
        if (player == null || !player.isOnline() || belt == null) {
            return;
        }
        World world = Bukkit.getWorld(belt.worldName());
        if (world == null || !world.equals(player.getWorld())) {
            return;
        }
        List<BlockPos> waypoints = belt.allWaypoints();
        for (int pulse = 0; pulse < 10; pulse++) {
            long delay = pulse * 10L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline() || !world.equals(player.getWorld())) {
                    return;
                }
                for (int i = 0; i < waypoints.size(); i++) {
                    BlockPos p = waypoints.get(i);
                    Particle particle = (i == 0)
                            ? Particle.HAPPY_VILLAGER
                            : (i == waypoints.size() - 1 ? Particle.END_ROD : Particle.ELECTRIC_SPARK);
                    player.spawnParticle(particle, p.x() + 0.5, p.y() + 0.9, p.z() + 0.5, 8, 0.22, 0.22, 0.22, 0.01);
                }
            }, delay);
        }
    }

    // =========================================================================
    // 幾何與實體輔助方法
    // =========================================================================

    private @Nullable BlockDisplay spawnBlockDisplay(
            World world,
            Location location,
            BlockData blockData,
            Transformation transformation
    ) {
        int cx = location.getBlockX() >> 4;
        int cz = location.getBlockZ() >> 4;
        if (!world.isChunkLoaded(cx, cz)) {
            return null;
        }
        BlockDisplay display = world.spawn(location, BlockDisplay.class, d -> {
            d.setPersistent(false);
            d.setBlock(blockData);
            d.setTransformation(transformation);
            d.setViewRange(0.9f);
            d.setShadowRadius(0.0f);
            d.setShadowStrength(0.0f);
            d.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });
        applyVisibilityToEntity(display);
        return display;
    }

    private static Transformation localRotatedTransform(
            Quaternionf rotation,
            float ox, float oy, float oz,
            float sx, float sy, float sz
    ) {
        Vector3f translation = new Vector3f(ox, oy, oz).rotate(rotation);
        return new Transformation(
                translation,
                new Quaternionf(rotation),
                new Vector3f(sx, sy, sz),
                new Quaternionf()
        );
    }

    private static Transformation axleTransform(float segYawRad, float spinAngleRad) {
        Quaternionf rot = new Quaternionf().rotateY(segYawRad).rotateX(spinAngleRad);
        return localRotatedTransform(
                rot,
                -AXLE_LENGTH / 2f, -AXLE_THICKNESS / 2f, -AXLE_THICKNESS / 2f,
                AXLE_LENGTH, AXLE_THICKNESS, AXLE_THICKNESS
        );
    }

    private static BlockData createBaseBlockData(Material mat) {
        BlockData data = mat.createBlockData();
        if (data instanceof Slab slab) {
            slab.setType(Slab.Type.BOTTOM);
        }
        return data;
    }

    private static Material resolveMaterial(String name, Material fallback) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        Material m = Material.matchMaterial(name);
        return m != null ? m : fallback;
    }

    private static boolean areAllEndpointsLoaded(World world, ConveyorBelt belt) {
        for (BlockPos wp : belt.allWaypoints()) {
            if (!world.isChunkLoaded(wp.x() >> 4, wp.z() >> 4)) {
                return false;
            }
        }
        return true;
    }

    private static void removeSafe(@Nullable Entity entity) {
        if (entity != null && entity.isValid()) {
            entity.remove();
        }
    }
}
