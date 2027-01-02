package com.kubryan.sfutilitybridge.preferences;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * 個人功能總控面板支援的所有個人開關項目定義。
 */
public enum PreferenceKey {

    TREE_CHOP("tree_chop", "連鎖砍樹", "斧頭正常砍樹觸發（按住 Shift 改單格精修）", Material.DIAMOND_AXE),
    VEIN_MINER("vein_miner", "連鎖挖礦", "按住 Shift + 鎬子挖礦觸發整片礦脈連鎖", Material.DIAMOND_PICKAXE),
    AUTO_RESTOCK("auto_restock", "快捷欄自動補貨", "方塊用完或工具損壞時自動從背包補充", Material.CHEST_MINECART),
    AUTO_BEST_TOOL("auto_best_tool", "自動切換最佳工具", "挖掘方塊時自動切換快捷欄最快工具 (/bt)", Material.NETHERITE_PICKAXE),
    DURABILITY_GUARD("durability_guard", "工具耐久防爆", "工具與裝備剩餘 1 點耐久時自動攔截", Material.ANVIL),
    HEAD_EQUIP_GUARD("head_equip_guard", "防誤戴頭飾保護", "防止整理背包時頭顱飛到頭盔格", Material.PLAYER_HEAD),
    RIGHT_CLICK_HARVEST("right_click_harvest", "右鍵收割農作物", "右鍵成熟作物自動收割並原位補種", Material.GOLDEN_HOE),
    HARVEST_SKIP_SEEDS("harvest_skip_seeds", "右鍵收割不掉種子", "右鍵收割小麥／甜菜時不掉落多餘種子", Material.WHEAT_SEEDS),
    PHANTOM_SPAWN("phantom_spawn", "個人夜魅生成", "允許夜魅因未睡覺在自身附近生成 (/pt)", Material.PHANTOM_MEMBRANE),
    TRASH_FILTER("trash_filter", "隨身雜物過濾器", "自動銷毀已加入過濾清單的垃圾掉落物", Material.LAVA_BUCKET),
    AUTO_SORT_INV("auto_sort_inv", "背包自動整理", "開啟背包時自動依分類順序整理物品", Material.HOPPER),
    SIDEBAR_HUD("sidebar_hud", "側邊欄資訊板", "顯示右側即時座標、時間、TPS 與進度 HUD", Material.OAK_SIGN),
    JADE_HUD("jade_hud", "頂部方塊資訊 (Jade)", "準星指向方塊／機器時顯示頂部資訊條", Material.SPYGLASS),
    HOME_TP_ANIM("home_tp_anim", "歸航無縫傳送動畫", "傳送回家／地標／RTP 時播放高空降落動畫", Material.ENDER_PEARL),
    FISHING_ECOLOGY("fishing_ecology", "生態釣魚收集", "開啟生態魚種收集與圖鑑紀錄；關閉後回到純原版釣魚", Material.TROPICAL_FISH),
    FISHING_LEGENDARY_MUTE("fishing_legendary_mute", "傳說魚公告靜音", "開啟後釣起傳說魚僅通知自己，不發送全服與 Discord 公告", Material.BELL),
    DOUBLE_DOOR_SYNC("double_door_sync", "雙扇木門同步", "點擊任一扇雙開木門時自動同步開關另一扇（蹲下可繞過）", Material.OAK_DOOR),
    TOOL_TRANSFORM_GUARD("tool_transform_guard", "工具右鍵改方塊保護", "防止斧／鏟／鋤普通右鍵誤觸去皮、刮銅、鏟徑或耕地（蹲下右鍵放行）", Material.IRON_AXE),
    SHULKER_OPEN_IN_HAND("shulker_open_in_hand", "界伏盒免放置開啟", "主手手持界伏盒右鍵空氣（或 /shulker）直接開啟 27 格箱子", Material.SHULKER_BOX),
    MULTIBLOCK_BATCH("multiblock_batch", "多方塊批次合成", "對黏液科技多方塊機器蹲下右鍵一次批次合成（含發射器）", Material.DISPENSER),
    VISUAL_CONVEYOR("visual_conveyor", "視覺輸送帶動畫", "顯示或隱藏所有 3D 視覺輸送帶實體（/conveyor toggle）", Material.POLISHED_DEEPSLATE_SLAB),
    LIVING_ATLAS_CONTRIBUTE("living_atlas_contribute", "公開拓荒統計貢獻", "允許將你的匿名 64×64 格足跡與手動建築量彙入伺服器活體拓荒圖誌", Material.FILLED_MAP),
    PASS_THROUGH_LABELS("pass_through_labels", "穿透標籤開箱", "右鍵貼在箱子上的告示牌或展示框直接開啟後方容器（蹲下右鍵可照常編輯）", Material.OAK_SIGN),
    LADDER_FAST_CLIMB("ladder_fast_climb", "梯子速滑與速爬", "爬梯看下方快速滑落、看上方輕量加速，並支援手持梯子向下延伸鋪設", Material.LADDER),
    BULK_CONCRETE("bulk_concrete", "煉藥鍋混凝土硬化", "將混凝土粉末丟入裝滿水的煉藥鍋後自動整組硬化為混凝土", Material.LIGHT_BLUE_CONCRETE);

    private final String id;
    private final String displayName;
    private final String description;
    private final Material icon;

    PreferenceKey(String id, String displayName, String description, Material icon) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
        this.icon = icon;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public String description() { return description; }
    public Material icon() { return icon; }

    public boolean isFeatureAvailable(SFUtilityBridge plugin) {
        return switch (this) {
            case TREE_CHOP -> plugin.getTreeChopManager() != null && plugin.getTreeChopManager().isFeatureEnabled();
            case VEIN_MINER -> plugin.getVeinMinerManager() != null && plugin.getVeinMinerManager().isFeatureEnabled();
            case AUTO_RESTOCK -> plugin.getAutoRestockManager() != null && plugin.getAutoRestockManager().isFeatureEnabled();
            case AUTO_BEST_TOOL -> plugin.getAutoBestToolManager() != null && plugin.getAutoBestToolManager().isFeatureEnabled();
            case DURABILITY_GUARD -> plugin.getDurabilityGuardManager() != null && plugin.getDurabilityGuardManager().isFeatureEnabled();
            case HEAD_EQUIP_GUARD -> plugin.getHeadEquipGuardManager() != null && plugin.getHeadEquipGuardManager().isFeatureEnabled();
            case RIGHT_CLICK_HARVEST, HARVEST_SKIP_SEEDS -> plugin.getRightClickHarvestManager() != null && plugin.getRightClickHarvestManager().isFeatureEnabled();
            case PHANTOM_SPAWN -> plugin.getPhantomControlManager() != null && plugin.getPhantomControlManager().isFeatureEnabled();
            case TRASH_FILTER -> plugin.getTrashFilterManager() != null && plugin.getTrashFilterManager().isFeatureEnabled();
            case AUTO_SORT_INV -> plugin.getAutoSortManager() != null && plugin.getAutoSortManager().isFeatureEnabled();
            case SIDEBAR_HUD -> plugin.getSidebarInfoManager() != null && plugin.getSidebarInfoManager().isFeatureEnabled();
            case JADE_HUD -> plugin.getJadeHudManager() != null && plugin.getJadeHudManager().isFeatureEnabled();
            case HOME_TP_ANIM -> plugin.getHomeTeleportAnimationManager() != null && plugin.getHomeTeleportAnimationManager().isFeatureEnabled();
            case FISHING_ECOLOGY, FISHING_LEGENDARY_MUTE -> plugin.getFishingManager() != null && plugin.getFishingManager().isFeatureEnabled();
            case DOUBLE_DOOR_SYNC -> plugin.getDoubleDoorSyncManager() != null && plugin.getDoubleDoorSyncManager().isFeatureEnabled();
            case TOOL_TRANSFORM_GUARD -> plugin.getToolTransformGuardManager() != null && plugin.getToolTransformGuardManager().isFeatureEnabled();
            case SHULKER_OPEN_IN_HAND -> plugin.getShulkerOpenInHandManager() != null && plugin.getShulkerOpenInHandManager().isFeatureEnabled();
            case MULTIBLOCK_BATCH -> plugin.getMultiblockBatchListener() != null && plugin.getMultiblockBatchListener().isFeatureEnabled();
            case VISUAL_CONVEYOR -> plugin.getConveyorManager() != null && plugin.getConveyorManager().isFeatureEnabled();
            case LIVING_ATLAS_CONTRIBUTE -> plugin.getLivingAtlasManager() != null && plugin.getLivingAtlasManager().isFeatureEnabled();
            case PASS_THROUGH_LABELS -> plugin.getPassThroughLabelManager() != null && plugin.getPassThroughLabelManager().isFeatureEnabled();
            case LADDER_FAST_CLIMB -> plugin.getLadderQolManager() != null && plugin.getLadderQolManager().isFeatureEnabled();
            case BULK_CONCRETE -> plugin.getBulkConcreteManager() != null && plugin.getBulkConcreteManager().isFeatureEnabled();
        };
    }

    public boolean readLiveValue(SFUtilityBridge plugin, Player player) {
        return switch (this) {
            case TREE_CHOP -> plugin.getTreeChopManager() != null && plugin.getTreeChopManager().isChopEnabledFor(player);
            case VEIN_MINER -> plugin.getVeinMinerManager() != null && plugin.getVeinMinerManager().isVeinMinerEnabledFor(player);
            case AUTO_RESTOCK -> plugin.getAutoRestockManager() != null && plugin.getAutoRestockManager().isRestockEnabledFor(player);
            case AUTO_BEST_TOOL -> plugin.getAutoBestToolManager() != null && plugin.getAutoBestToolManager().isEnabledFor(player);
            case DURABILITY_GUARD -> plugin.getDurabilityGuardManager() != null && plugin.getDurabilityGuardManager().isGuardEnabledFor(player);
            case HEAD_EQUIP_GUARD -> plugin.getHeadEquipGuardManager() != null && plugin.getHeadEquipGuardManager().isGuardEnabledFor(player);
            case RIGHT_CLICK_HARVEST -> plugin.getRightClickHarvestManager() != null && plugin.getRightClickHarvestManager().isHarvestEnabledFor(player);
            case HARVEST_SKIP_SEEDS -> plugin.getRightClickHarvestManager() != null && plugin.getRightClickHarvestManager().isSkipSeedsEnabledFor(player);
            case PHANTOM_SPAWN -> plugin.getPhantomControlManager() == null || plugin.getPhantomControlManager().isPhantomSpawnEnabledFor(player);
            case TRASH_FILTER -> plugin.getTrashFilterManager() != null && plugin.getTrashFilterManager().isFilterEnabledFor(player);
            case AUTO_SORT_INV -> plugin.getAutoSortManager() != null && plugin.getAutoSortManager().isInventoryAutoSortEnabled(player);
            case SIDEBAR_HUD -> plugin.getSidebarInfoManager() != null && plugin.getSidebarInfoManager().isSidebarEnabledFor(player);
            case JADE_HUD -> plugin.getJadeHudManager() != null && plugin.getJadeHudManager().isHudEnabledFor(player);
            case HOME_TP_ANIM -> plugin.getHomeTeleportAnimationManager() != null && plugin.getHomeTeleportAnimationManager().isAnimationEnabledFor(player);
            case FISHING_ECOLOGY -> plugin.getFishingManager() == null || plugin.getFishingManager().getCatchListener().isEcologyEnabledFor(player);
            case FISHING_LEGENDARY_MUTE -> plugin.getFishingManager() != null && plugin.getFishingManager().getCatchListener().isLegendaryMutedFor(player);
            case DOUBLE_DOOR_SYNC -> plugin.getDoubleDoorSyncManager() != null && plugin.getDoubleDoorSyncManager().isEnabledFor(player);
            case TOOL_TRANSFORM_GUARD -> plugin.getToolTransformGuardManager() != null && plugin.getToolTransformGuardManager().isEnabledFor(player);
            case SHULKER_OPEN_IN_HAND -> plugin.getShulkerOpenInHandManager() != null && plugin.getShulkerOpenInHandManager().isEnabledFor(player);
            case MULTIBLOCK_BATCH -> plugin.getMultiblockBatchListener() != null && plugin.getMultiblockBatchListener().isBatchEnabledFor(player);
            case VISUAL_CONVEYOR -> plugin.getConveyorManager() == null || plugin.getConveyorManager().isVisibleFor(player);
            case LIVING_ATLAS_CONTRIBUTE -> plugin.getLivingAtlasManager() == null || plugin.getLivingAtlasManager().isContributeEnabledFor(player);
            case PASS_THROUGH_LABELS -> plugin.getPassThroughLabelManager() != null && plugin.getPassThroughLabelManager().isEnabledFor(player);
            case LADDER_FAST_CLIMB -> plugin.getLadderQolManager() != null && plugin.getLadderQolManager().isEnabledFor(player);
            case BULK_CONCRETE -> plugin.getBulkConcreteManager() != null && plugin.getBulkConcreteManager().isEnabledFor(player);
        };
    }

    public void applyValue(SFUtilityBridge plugin, Player player, boolean desired) {
        if (!isFeatureAvailable(plugin)) {
            return;
        }
        boolean current = readLiveValue(plugin, player);
        if (current == desired) {
            return;
        }
        switch (this) {
            case TREE_CHOP -> plugin.getTreeChopManager().toggleChop(player);
            case VEIN_MINER -> plugin.getVeinMinerManager().toggleVeinMiner(player);
            case AUTO_RESTOCK -> plugin.getAutoRestockManager().toggleRestock(player);
            case AUTO_BEST_TOOL -> plugin.getAutoBestToolManager().toggle(player);
            case DURABILITY_GUARD -> plugin.getDurabilityGuardManager().toggleGuard(player);
            case HEAD_EQUIP_GUARD -> plugin.getHeadEquipGuardManager().toggleGuard(player);
            case RIGHT_CLICK_HARVEST -> plugin.getRightClickHarvestManager().toggleHarvest(player);
            case HARVEST_SKIP_SEEDS -> plugin.getRightClickHarvestManager().toggleSkipSeeds(player);
            case PHANTOM_SPAWN -> plugin.getPhantomControlManager().togglePhantomSpawn(player);
            case TRASH_FILTER -> plugin.getTrashFilterManager().toggleFilter(player);
            case AUTO_SORT_INV -> plugin.getAutoSortManager().toggleInventoryAutoSort(player);
            case SIDEBAR_HUD -> plugin.getSidebarInfoManager().toggleSidebar(player);
            case JADE_HUD -> plugin.getJadeHudManager().toggleHud(player);
            case HOME_TP_ANIM -> plugin.getHomeTeleportAnimationManager().toggleAnimationFor(player);
            case FISHING_ECOLOGY -> plugin.getFishingManager().getCatchListener().toggleEcology(player);
            case FISHING_LEGENDARY_MUTE -> plugin.getFishingManager().getCatchListener().toggleLegendaryMute(player);
            case DOUBLE_DOOR_SYNC -> plugin.getDoubleDoorSyncManager().toggle(player);
            case TOOL_TRANSFORM_GUARD -> plugin.getToolTransformGuardManager().toggle(player);
            case SHULKER_OPEN_IN_HAND -> plugin.getShulkerOpenInHandManager().toggle(player);
            case MULTIBLOCK_BATCH -> plugin.getMultiblockBatchListener().toggleBatch(player);
            case VISUAL_CONVEYOR -> plugin.getConveyorManager().setVisibleFor(player, desired);
            case LIVING_ATLAS_CONTRIBUTE -> plugin.getLivingAtlasManager().toggleContribute(player);
            case PASS_THROUGH_LABELS -> plugin.getPassThroughLabelManager().toggle(player);
            case LADDER_FAST_CLIMB -> plugin.getLadderQolManager().toggle(player);
            case BULK_CONCRETE -> plugin.getBulkConcreteManager().toggle(player);
        }
    }

    public static PreferenceKey fromId(String id) {
        if (id == null || id.isBlank()) return null;
        for (PreferenceKey key : values()) {
            if (key.id.equalsIgnoreCase(id) || key.name().equalsIgnoreCase(id)) {
                return key;
            }
        }
        return null;
    }
}
