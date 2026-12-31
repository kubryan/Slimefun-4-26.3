package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.DisplaySlotSpec;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.LocalVec3;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance.BlockKey;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance.DisplaySlotEntry;
import com.kubryan.sfutilitybridge.furniture.FurnitureModelPart.PartKind;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Light;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 傢俱視覺與世界佔位方塊渲染引擎：
 * <ul>
 *     <li>複合 {@code BlockDisplay}/{@code ItemDisplay} 拼裝模型＋預留資源包 {@code item_model} 3D 覆蓋接口。</li>
 *     <li>全部實體皆 {@code setPersistent(false)} 並附 PDC 標記，啟動與關服自動清除孤兒實體。</li>
 *     <li>支援 {@code SOLID_BARRIER}、{@code SOLID_WITH_LIGHT}、{@code LIGHT_ANCHOR}、{@code NON_SOLID_ANCHOR} 分級佔位與真實光源切換。</li>
 *     <li>輕型燈具與無碰撞飾品自動生成隱形小型互動錨點 {@code ArmorStand}，確保 Java／基岩單擊與右鍵 100% 可用。</li>
 * </ul>
 */
public final class FurnitureRenderer {

    private final SFUtilityBridge plugin;
    private final NamespacedKey entityTagKey;
    private final NamespacedKey instanceIdKey;
    private final NamespacedKey anchorFlagKey;

    private final Map<UUID, List<Entity>> spawnedByInstance = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> entityUuidToInstanceId = new ConcurrentHashMap<>();
    private final Map<BlockKey, Boolean> waterloggedCells = new ConcurrentHashMap<>();

    public FurnitureRenderer(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.entityTagKey = new NamespacedKey(plugin, "furniture_entity");
        this.instanceIdKey = new NamespacedKey(plugin, "furniture_instance_id");
        this.anchorFlagKey = new NamespacedKey(plugin, "furniture_interact_anchor");
    }

    public boolean isSpawned(UUID instanceId) {
        List<Entity> list = spawnedByInstance.get(instanceId);
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (Entity e : list) {
            if (e == null || !e.isValid() || e.isDead()) {
                return false;
            }
        }
        return true;
    }

    public int spawnedInstanceCount() {
        return spawnedByInstance.size();
    }

    public boolean isFurnitureEntity(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }
        return entityUuidToInstanceId.containsKey(entity.getUniqueId())
                || entity.getPersistentDataContainer().has(entityTagKey, PersistentDataType.BYTE);
    }

    public boolean isInteractionAnchor(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }
        return entity.getPersistentDataContainer().has(anchorFlagKey, PersistentDataType.BYTE);
    }

    @Nullable
    public UUID getInstanceId(@Nullable Entity entity) {
        if (entity == null) {
            return null;
        }
        UUID cached = entityUuidToInstanceId.get(entity.getUniqueId());
        if (cached != null) {
            return cached;
        }
        String raw = entity.getPersistentDataContainer().get(instanceIdKey, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    // ==================== 世界佔位方塊與真實光源維護 ====================

    /** 放置傢俱時在世界設置對應分級佔位方塊（BARRIER / LIGHT）。 */
    public void applyWorldBlocks(FurnitureInstance inst, FurnitureDefinition def) {
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        FurniturePlacementType pType = def.placementType();
        BlockKey lightCell = inst.lightCell();

        if (pType.usesBarrier()) {
            for (BlockKey cell : inst.occupiedCells()) {
                if (!world.isChunkLoaded(cell.x() >> 4, cell.z() >> 4)) {
                    continue;
                }
                if (pType == FurniturePlacementType.SOLID_WITH_LIGHT && cell.equals(lightCell)) {
                    placeLightCell(world, cell, inst.active() ? def.lightLevel() : 0);
                } else {
                    Block block = world.getBlockAt(cell.x(), cell.y(), cell.z());
                    boolean wasWater = block.getType() == Material.WATER;
                    waterloggedCells.put(cell, wasWater);
                    BlockData barrierData = Material.BARRIER.createBlockData();
                    if (wasWater && barrierData instanceof Waterlogged wl) {
                        wl.setWaterlogged(true);
                    }
                    block.setBlockData(barrierData, false);
                }
            }
        } else if (pType == FurniturePlacementType.LIGHT_ANCHOR && lightCell != null) {
            if (world.isChunkLoaded(lightCell.x() >> 4, lightCell.z() >> 4)) {
                placeLightCell(world, lightCell, inst.active() ? def.lightLevel() : 0);
            }
        }
    }

    /** 即時切換真實 LIGHT 方塊的發光等級（開燈／點火 ↔ 關燈／熄滅）。 */
    public void updateLightBlockState(FurnitureInstance inst, FurnitureDefinition def) {
        if (!def.placementType().usesLightBlock() || inst.lightCell() == null) {
            return;
        }
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        BlockKey lc = inst.lightCell();
        if (!world.isChunkLoaded(lc.x() >> 4, lc.z() >> 4)) {
            return;
        }
        placeLightCell(world, lc, inst.active() ? def.lightLevel() : 0);
    }

    private void placeLightCell(World world, BlockKey cell, int level) {
        Block block = world.getBlockAt(cell.x(), cell.y(), cell.z());
        boolean wasWater = block.getType() == Material.WATER
                || (block.getBlockData() instanceof Waterlogged wl && wl.isWaterlogged());
        waterloggedCells.putIfAbsent(cell, wasWater);
        BlockData data = Material.LIGHT.createBlockData();
        if (data instanceof Light light) {
            light.setLevel(Math.max(0, Math.min(15, level)));
            light.setWaterlogged(wasWater);
        }
        block.setBlockData(data, true);
    }

    /** 收回或刪除傢俱時，安全還原所佔用的 BARRIER / LIGHT 方塊為 AIR 或 WATER。 */
    public void clearWorldBlocks(FurnitureInstance inst, FurnitureDefinition def) {
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        for (BlockKey cell : inst.occupiedCells()) {
            restoreSingleCell(world, cell);
        }
        if (inst.lightCell() != null) {
            restoreSingleCell(world, inst.lightCell());
        }
    }

    private void restoreSingleCell(World world, BlockKey cell) {
        if (!world.isChunkLoaded(cell.x() >> 4, cell.z() >> 4)) {
            return;
        }
        Block block = world.getBlockAt(cell.x(), cell.y(), cell.z());
        Material type = block.getType();
        if (type == Material.BARRIER || type == Material.LIGHT) {
            boolean wasWater = Boolean.TRUE.equals(waterloggedCells.remove(cell))
                    || (block.getBlockData() instanceof Waterlogged wl && wl.isWaterlogged());
            block.setType(wasWater ? Material.WATER : Material.AIR, true);
        } else {
            waterloggedCells.remove(cell);
        }
    }

    // ==================== Display Entity 與互動錨點生成 ====================

    public void spawnOrRefresh(FurnitureInstance inst, FurnitureDefinition def) {
        despawn(inst.instanceId());
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        if (!world.isChunkLoaded(inst.anchor().x() >> 4, inst.anchor().z() >> 4)) {
            return;
        }

        Location origin = new Location(
                world,
                inst.anchor().x() + 0.5,
                inst.anchor().y(),
                inst.anchor().z() + 0.5
        );
        List<Entity> spawned = new ArrayList<>();
        Quaternionf qYaw = new Quaternionf().rotateY((float) -Math.toRadians(inst.yawDegrees()));

        // 1. 優先檢查資源包自訂 3D item_model 覆蓋，否則使用內建複合 Display Entity 拼裝模型
        if (def.hasCustomItemModel()) {
            Entity custom = spawnCustomItemModelDisplay(world, origin, inst, def, qYaw);
            if (custom != null) {
                spawned.add(custom);
            }
        } else {
            for (FurnitureModelPart part : def.parts()) {
                if (part.onlyWhenActive() && !inst.active()) {
                    continue;
                }
                Entity e = spawnModelPart(world, origin, inst, part, qYaw);
                if (e != null) {
                    spawned.add(e);
                }
            }
        }

        // 2. 展示格與花盆內容物渲染
        if (def.hasDisplaySlots() && !inst.displayItemsView().isEmpty()) {
            List<DisplaySlotSpec> specs = def.displaySlots();
            for (int i = 0; i < specs.size(); i++) {
                DisplaySlotEntry entry = inst.getDisplayItem(i);
                if (entry == null || entry.itemBase64() == null || entry.itemBase64().isBlank()) {
                    continue;
                }
                ItemStack stack = deserializeItem(entry.itemBase64());
                if (stack == null || stack.getType().isAir()) {
                    continue;
                }
                Entity disp = spawnDisplaySlotEntity(world, origin, inst, def, specs.get(i), stack, entry.flatPose(), qYaw);
                if (disp != null) {
                    spawned.add(disp);
                }
            }
        }

        // 3. 輕型燈具／無碰撞飾品：生成隱形小型非 Marker 互動錨點 ArmorStand，承接 Java／基岩單擊與右鍵
        if (def.placementType().usesEntityAnchor()) {
            ArmorStand anchor = spawnInteractionAnchor(world, inst, def);
            if (anchor != null) {
                spawned.add(anchor);
            }
        }

        if (!spawned.isEmpty()) {
            spawnedByInstance.put(inst.instanceId(), spawned);
            for (Entity e : spawned) {
                entityUuidToInstanceId.put(e.getUniqueId(), inst.instanceId());
            }
        }
    }

    @Nullable
    private Entity spawnCustomItemModelDisplay(
            World world,
            Location origin,
            FurnitureInstance inst,
            FurnitureDefinition def,
            Quaternionf qYaw
    ) {
        NamespacedKey modelKey = NamespacedKey.fromString(def.itemModelOverride());
        if (modelKey == null) {
            return null;
        }
        Material baseMat = resolveMaterialOrFallback(def.iconMaterial(), Material.PAPER);
        ItemStack stack = new ItemStack(baseMat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(modelKey);
            stack.setItemMeta(meta);
        }
        float s = def.itemModelScale() > 0f ? def.itemModelScale() : 1.0f;
        Vector3f center = new Vector3f(0f, 0.5f * s, 0f);
        qYaw.transform(center);
        center.add(inst.offsetX(), inst.offsetY(), inst.offsetZ());

        return world.spawn(origin, ItemDisplay.class, d -> {
            tagEntity(d, inst.instanceId(), false);
            d.setItemStack(stack);
            d.setTransformation(new Transformation(
                    center,
                    new Quaternionf(qYaw),
                    new Vector3f(s, s, s),
                    new Quaternionf()
            ));
            if (inst.active() && def.lightLevel() > 0) {
                d.setBrightness(new Display.Brightness(15, 15));
            }
            d.setViewRange(0.75f);
        });
    }

    @Nullable
    private Entity spawnModelPart(
            World world,
            Location origin,
            FurnitureInstance inst,
            FurnitureModelPart part,
            Quaternionf qYaw
    ) {
        String matName = part.resolveMaterialName(inst.woodType(), inst.dyeColor(), inst.active());
        Material mat = resolveMaterialOrFallback(matName, Material.OAK_PLANKS);

        Quaternionf qLocal = new Quaternionf().rotationYXZ(
                (float) Math.toRadians(part.ryDeg()),
                (float) Math.toRadians(part.rxDeg()),
                (float) Math.toRadians(part.rzDeg())
        );
        Quaternionf qCombined = new Quaternionf(qYaw).mul(qLocal);

        Vector3f center = new Vector3f(part.tx(), part.ty(), part.tz());
        qYaw.transform(center);
        center.add(inst.offsetX(), inst.offsetY(), inst.offsetZ());

        if (part.kind() == PartKind.ITEM) {
            ItemStack stack = new ItemStack(mat);
            if (part.itemModelKey() != null && !part.itemModelKey().isBlank()) {
                NamespacedKey mk = NamespacedKey.fromString(part.itemModelKey());
                ItemMeta meta = stack.getItemMeta();
                if (mk != null && meta != null) {
                    meta.setItemModel(mk);
                    stack.setItemMeta(meta);
                }
            }
            return world.spawn(origin, ItemDisplay.class, d -> {
                tagEntity(d, inst.instanceId(), false);
                d.setItemStack(stack);
                d.setTransformation(new Transformation(
                        center,
                        qCombined,
                        new Vector3f(part.sx(), part.sy(), part.sz()),
                        new Quaternionf()
                ));
                if (part.brightWhenActive() && inst.active()) {
                    d.setBrightness(new Display.Brightness(15, 15));
                }
                d.setViewRange(0.75f);
            });
        }

        // BlockDisplay：單位方塊位於 [0,1]^3，須扣除旋轉後的半尺寸使中心對齊 center
        if (!mat.isBlock()) {
            mat = Material.OAK_PLANKS;
        }
        final Material finalBlockMat = mat;
        Vector3f halfBox = new Vector3f(0.5f * part.sx(), 0.5f * part.sy(), 0.5f * part.sz());
        qCombined.transform(halfBox);
        Vector3f translation = new Vector3f(center).sub(halfBox);

        return world.spawn(origin, BlockDisplay.class, d -> {
            tagEntity(d, inst.instanceId(), false);
            d.setBlock(finalBlockMat.createBlockData());
            d.setTransformation(new Transformation(
                    translation,
                    qCombined,
                    new Vector3f(part.sx(), part.sy(), part.sz()),
                    new Quaternionf()
            ));
            if (part.brightWhenActive() && inst.active()) {
                d.setBrightness(new Display.Brightness(15, 15));
            }
            d.setViewRange(0.75f);
        });
    }

    @Nullable
    private Entity spawnDisplaySlotEntity(
            World world,
            Location origin,
            FurnitureInstance inst,
            FurnitureDefinition def,
            DisplaySlotSpec spec,
            ItemStack item,
            boolean flatPose,
            Quaternionf qYaw
    ) {
        // 花盆直接以 BlockDisplay 渲染植物，外型更立體自然
        if (def.flowerPot() && item.getType().isBlock()) {
            float s = spec.scale() > 0f ? spec.scale() : 0.75f;
            Vector3f baseCenter = new Vector3f(spec.x(), spec.y() + 0.5f * s, spec.z());
            qYaw.transform(baseCenter);
            baseCenter.add(inst.offsetX(), inst.offsetY(), inst.offsetZ());

            Vector3f half = new Vector3f(0.5f * s, 0.5f * s, 0.5f * s);
            qYaw.transform(half);
            Vector3f translation = new Vector3f(baseCenter).sub(half);

            return world.spawn(origin, BlockDisplay.class, d -> {
                tagEntity(d, inst.instanceId(), false);
                d.setBlock(item.getType().createBlockData());
                d.setTransformation(new Transformation(
                        translation,
                        new Quaternionf(qYaw),
                        new Vector3f(s, s, s),
                        new Quaternionf()
                ));
                d.setViewRange(0.75f);
            });
        }

        // 一般展示架／桌面物品（支援直立或平放姿勢）
        float s = spec.scale() > 0f ? spec.scale() : 0.42f;
        float yLift = flatPose ? 0.04f : (0.5f * s);
        Vector3f center = new Vector3f(spec.x(), spec.y() + yLift, spec.z());
        qYaw.transform(center);
        center.add(inst.offsetX(), inst.offsetY(), inst.offsetZ());

        Quaternionf qPose = new Quaternionf(qYaw);
        if (flatPose) {
            qPose.rotateX((float) Math.toRadians(90.0));
        }

        ItemStack visualItem = item.clone();
        visualItem.setAmount(1);
        return world.spawn(origin, ItemDisplay.class, d -> {
            tagEntity(d, inst.instanceId(), false);
            d.setItemStack(visualItem);
            d.setTransformation(new Transformation(
                    center,
                    qPose,
                    new Vector3f(s, s, s),
                    new Quaternionf()
            ));
            d.setViewRange(0.75f);
        });
    }

    @Nullable
    private ArmorStand spawnInteractionAnchor(World world, FurnitureInstance inst, FurnitureDefinition def) {
        LocalVec3 local = FurniturePolicy.transformLocalPoint(
                0f, 0f, 0f,
                inst.yawDegrees(),
                inst.offsetX(), inst.offsetY(), inst.offsetZ()
        );
        // 針對地毯偏低、吊燈偏高微調錨點高度
        double yOffset = 0.0;
        if ("chandelier".equals(def.id())) {
            yOffset = 0.15;
        } else if ("wall_shelf".equals(def.id()) || "wall_sconce".equals(def.id())) {
            yOffset = 0.10;
        }
        Location loc = new Location(
                world,
                inst.anchor().x() + 0.5 + local.x(),
                inst.anchor().y() + local.y() + yOffset,
                inst.anchor().z() + 0.5 + local.z()
        );
        return world.spawn(loc, ArmorStand.class, stand -> {
            tagEntity(stand, inst.instanceId(), true);
            stand.setInvisible(true);
            stand.setGravity(false);
            stand.setSilent(true);
            stand.setInvulnerable(true);
            stand.setBasePlate(false);
            stand.setArms(false);
            stand.setSmall(true);
            stand.setMarker(false); // 保留點擊碰撞盒但不阻擋玩家行走
            stand.setCanPickupItems(false);
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                stand.addDisabledSlots(slot);
            }
        });
    }

    private void tagEntity(Entity entity, UUID instanceId, boolean interactionAnchor) {
        entity.setPersistent(false);
        entity.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        entity.getPersistentDataContainer().set(instanceIdKey, PersistentDataType.STRING, instanceId.toString());
        if (interactionAnchor) {
            entity.getPersistentDataContainer().set(anchorFlagKey, PersistentDataType.BYTE, (byte) 1);
        }
    }

    public void despawn(UUID instanceId) {
        List<Entity> list = spawnedByInstance.remove(instanceId);
        if (list == null) {
            return;
        }
        for (Entity e : list) {
            if (e != null) {
                entityUuidToInstanceId.remove(e.getUniqueId());
                if (e.isValid()) {
                    e.remove();
                }
            }
        }
    }

    public void despawnAll() {
        for (UUID id : new ArrayList<>(spawnedByInstance.keySet())) {
            despawn(id);
        }
        spawnedByInstance.clear();
        entityUuidToInstanceId.clear();
    }

    /** 啟動或關服時掃描所有已載入世界，清理任何意外殘留的傢俱標記實體。 */
    public int sweepOrphanedEntitiesInAllWorlds() {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity.getPersistentDataContainer().has(entityTagKey, PersistentDataType.BYTE)) {
                    entityUuidToInstanceId.remove(entity.getUniqueId());
                    entity.remove();
                    removed++;
                }
            }
        }
        return removed;
    }

    /** 區塊載入時清理該區塊內不屬於追蹤清單的殘留實體。 */
    public void sweepOrphanedInChunk(Chunk chunk) {
        if (chunk == null) {
            return;
        }
        for (Entity entity : chunk.getEntities()) {
            if (entity.getPersistentDataContainer().has(entityTagKey, PersistentDataType.BYTE)
                    && !entityUuidToInstanceId.containsKey(entity.getUniqueId())) {
                entity.remove();
            }
        }
    }

    // ==================== 物品 Base64 序列化工具 ====================

    @Nullable
    public String serializeItem(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        try {
            ItemStack single = item.clone();
            single.setAmount(1);
            byte[] bytes = ItemStack.serializeItemsAsBytes(new ItemStack[]{single});
            return Base64.getEncoder().encodeToString(bytes);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "[Furniture] 序列化展示物品失敗", ex);
            return null;
        }
    }

    @Nullable
    public ItemStack deserializeItem(@Nullable String base64) {
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(base64);
            ItemStack[] items = ItemStack.deserializeItemsFromBytes(bytes);
            if (items != null && items.length > 0 && items[0] != null && !items[0].getType().isAir()) {
                return items[0];
            }
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "[Furniture] 反序列化展示物品失敗", ex);
        }
        return null;
    }

    public static Material resolveMaterialOrFallback(String name, Material fallback) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        Material mat = Material.matchMaterial(name.trim());
        return mat != null ? mat : fallback;
    }
}
