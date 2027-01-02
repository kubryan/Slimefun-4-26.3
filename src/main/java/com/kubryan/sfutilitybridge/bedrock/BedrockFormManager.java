package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.backpack.BackpackQuickService;
import com.kubryan.sfutilitybridge.gui.HomeMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.gui.WarpMenu;
import com.kubryan.sfutilitybridge.planner.MaterialPlannerManager;
import com.kubryan.sfutilitybridge.planner.PlannerModels;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialModels;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.Consumer;

/**
 * 基岩版原生表單薄門面（Facade）：
 * 完整保留所有既有 {@code public} 方法簽名，內部委派至同套件 {@link BedrockFormSupport} 與 8 個領域表單類別。
 */
public class BedrockFormManager {

    private final BedrockFormSupport support;
    private final BedrockMainForms mainForms;
    private final BedrockTeleportForms teleportForms;
    private final BedrockLandForms landForms;
    private final BedrockSlimefunSyncForms slimefunSyncForms;
    private final BedrockPlannerForms plannerForms;
    private final BedrockWaypointForms waypointForms;
    private final BedrockTutorialForms tutorialForms;
    private final BedrockToolDecorForms toolDecorForms;
    private final BedrockFishingForms fishingForms;
    private final BedrockPortalForms portalForms;
    private final BedrockSquadForms squadForms;
    private final BedrockGourmetCodexForms gourmetCodexForms;
    private final BedrockBiomeCompassForms biomeCompassForms;
    private final BedrockMusicForms musicForms;
    private final BedrockPonderForms ponderForms;
    private final BedrockFluxForms fluxForms;
    private final BedrockSignWaypointForms signWaypointForms;
    private final BedrockChunkDestroyerForms chunkDestroyerForms;
    private final BedrockCablewayForms cablewayForms;
    private final BedrockElevatorForms elevatorForms;
    private final BedrockKineticForms kineticForms;
    private final BedrockCrushingMillForms crushingMillForms;
    private final BedrockModularForms modularForms;
    private final BedrockVillagerTradeForms villagerTradeForms;
    private final BedrockFurnitureForms furnitureForms;
    private final BedrockBoardGameForms boardGameForms;
    private final BedrockConveyorForm conveyorForm;
    private final BedrockSlotLockForms slotLockForms;

    public BedrockFormManager(SFUtilityBridge plugin) {
        this.support = new BedrockFormSupport(plugin);
        this.mainForms = new BedrockMainForms(support, this);
        this.teleportForms = new BedrockTeleportForms(support, this);
        this.landForms = new BedrockLandForms(support, this);
        this.slimefunSyncForms = new BedrockSlimefunSyncForms(support, this);
        this.plannerForms = new BedrockPlannerForms(support, this);
        this.waypointForms = new BedrockWaypointForms(support, this);
        this.tutorialForms = new BedrockTutorialForms(support, this);
        this.toolDecorForms = new BedrockToolDecorForms(support, this);
        this.fishingForms = new BedrockFishingForms(support);
        this.portalForms = new BedrockPortalForms(support);
        this.squadForms = new BedrockSquadForms(support, this);
        this.gourmetCodexForms = new BedrockGourmetCodexForms(support);
        this.biomeCompassForms = new BedrockBiomeCompassForms(support);
        this.musicForms = new BedrockMusicForms(support);
        this.ponderForms = new BedrockPonderForms(support);
        this.fluxForms = new BedrockFluxForms(support, this);
        this.signWaypointForms = new BedrockSignWaypointForms(support);
        this.chunkDestroyerForms = new BedrockChunkDestroyerForms(support);
        this.cablewayForms = new BedrockCablewayForms(support);
        this.elevatorForms = new BedrockElevatorForms(support);
        this.kineticForms = new BedrockKineticForms(support);
        this.crushingMillForms = new BedrockCrushingMillForms(plugin, support);
        this.modularForms = new BedrockModularForms(plugin, support);
        this.villagerTradeForms = new BedrockVillagerTradeForms(support);
        this.furnitureForms = new BedrockFurnitureForms(support);
        this.boardGameForms = new BedrockBoardGameForms(support);
        this.conveyorForm = new BedrockConveyorForm(support);
        this.slotLockForms = new BedrockSlotLockForms(plugin, support, this);
    }

    // ==================== 生命週期與可用性 ====================

    public void reload() {
        support.reload();
    }

    public boolean isAvailableFor(Player player) {
        return support.isAvailableFor(player);
    }

    /** 判斷玩家是否透過基岩版（Floodgate 或 Geyser）連線，不受 bedrock-forms 開關影響。 */
    public boolean isBedrockPlayer(Player player) {
        return support.isBedrockPlayer(player);
    }

    public boolean isTpaPopupEnabled() {
        return support.isTpaPopupEnabled();
    }

    // ==================== 主選單、分類、系統設定與 mcMMO ====================

    public boolean openMainForm(Player player) {
        return mainForms.openMainForm(player);
    }

    public boolean openHonorLeaderboardForm(
            Player player,
            com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.RankCategory category
    ) {
        return mainForms.openHonorLeaderboardForm(player, category);
    }

    public boolean openLivingAtlasForm(Player player) {
        return mainForms.openLivingAtlasForm(player);
    }

    public boolean openCategoryForm(Player player, MainMenu.Category category) {
        return mainForms.openCategoryForm(player, category);
    }

    public boolean openScoreboardSettingsForm(Player player) {
        return mainForms.openScoreboardSettingsForm(player);
    }

    public boolean openAutoSortForm(Player player) {
        return mainForms.openAutoSortForm(player);
    }

    public boolean openMcMmoForm(Player player) {
        return mainForms.openMcMmoForm(player);
    }

    public boolean openPreferencesHubForm(Player player) {
        return mainForms.openPreferencesHubForm(player);
    }

    public boolean openConvenienceGuideForm(Player player) {
        return mainForms.openConvenienceGuideForm(player);
    }

    public boolean openFishingWorkbenchForm(Player player) {
        return fishingForms.openWorkbenchForm(player);
    }

    public boolean openShortcutEditorForm(Player player) {
        return mainForms.openShortcutEditorForm(player);
    }

    public boolean openFishingCodexForm(Player player) {
        return fishingForms.openFishingCodexForm(player);
    }

    // ==================== 傳送、家園、地標、TPA 與傳送動畫 ====================

    public boolean openTeleportForm(Player player) {
        return teleportForms.openTeleportForm(player);
    }

    public boolean openHomeForm(Player player) {
        return teleportForms.openHomeForm(player);
    }

    public boolean openHomeForm(Player player, String searchQuery, HomeMenu.SortMode sortMode) {
        return teleportForms.openHomeForm(player, searchQuery, sortMode);
    }

    public boolean openWarpForm(Player player) {
        return teleportForms.openWarpForm(player);
    }

    public boolean openWarpForm(Player player, String searchQuery, WarpMenu.SortMode sortMode) {
        return teleportForms.openWarpForm(player, searchQuery, sortMode);
    }

    public boolean openTpaRequestForm(Player target, TpaRequestManager.PendingTpaRequest request) {
        return teleportForms.openTpaRequestForm(target, request);
    }

    public boolean openTeleportAnimationForm(Player player) {
        return teleportForms.openTeleportAnimationForm(player);
    }

    public boolean openRtpForm(Player player) {
        return teleportForms.openRtpForm(player);
    }

    // ==================== 通量無線電力網路 ====================

    public boolean openFluxControllerForm(Player player, String controllerBlockKey) {
        return fluxForms.openFluxControllerForm(player, controllerBlockKey);
    }

    public boolean openFluxNodeForm(Player player, String nodeBlockKey) {
        return fluxForms.openFluxNodeForm(player, nodeBlockKey);
    }

    public boolean openFluxRemoteOverviewForm(Player player) {
        return fluxForms.openFluxRemoteOverviewForm(player);
    }

    // ==================== 快捷路牌（Sign Waypoint） ====================

    public boolean openSignWaypointWizardForm(
            Player player,
            Block block,
            org.bukkit.block.sign.Side side
    ) {
        return signWaypointForms.openSignWaypointWizardForm(player, block, side);
    }

    // ==================== 區塊破壞器（Chunk Destroyer） ====================

    public boolean openChunkDestroyerForm(Player player, String blockKey) {
        return chunkDestroyerForms.openChunkDestroyerForm(player, blockKey);
    }

    // ==================== 空中纜車（Aerial Cableway） ====================

    public boolean openCablewayForm(Player player, java.util.UUID lineId, int currentStationIdx) {
        return cablewayForms.openCablewayForm(player, lineId, currentStationIdx);
    }

    // ==================== 平滑實體電梯（Smooth Entity Elevator） ====================

    public boolean openElevatorOverviewForm(Player player) {
        return elevatorForms.openOverviewForm(player);
    }

    public boolean openElevatorFloorForm(Player player, java.util.UUID shaftId, @org.jetbrains.annotations.Nullable java.util.UUID playerFloorId) {
        return elevatorForms.openFloorForm(player, shaftId, playerFloorId);
    }

    public boolean openElevatorManageForm(Player player, java.util.UUID shaftId, @org.jetbrains.annotations.Nullable java.util.UUID focusFloorId) {
        return elevatorForms.openManageForm(player, shaftId, focusFloorId);
    }

    // ==================== 動能綠能工坊（Kinetic Green Power） ====================

    public boolean openKineticConsoleForm(Player player, String blockKey) {
        return kineticForms.openKineticConsoleForm(player, blockKey);
    }

    public boolean openKineticOverviewForm(Player player) {
        return kineticForms.openKineticOverviewForm(player);
    }

    // ==================== 巨型雙齒輪粉碎磨坊（Giant Crushing Mill） ====================

    public boolean openCrushingMillConsoleForm(Player player, String blockKey) {
        return crushingMillForms.openConsoleForm(player, blockKey);
    }

    public boolean openCrushingMillOverviewForm(Player player) {
        return crushingMillForms.openOverviewForm(player);
    }

    // ==================== 領地管理 ====================

    public boolean openLandForm(Player player) {
        return landForms.openLandForm(player);
    }

    public boolean openLandGuestbookForm(Player player, java.util.UUID claimId) {
        return landForms.openLandGuestbookForm(player, claimId, null);
    }

    // ==================== Slimefun 經驗銀行、聯動倉儲、研究同步與 Discord ====================

    void openXpBankForm(Player player) {
        slimefunSyncForms.openXpBankForm(player);
    }

    public boolean openXpBankForm(Player player, Runnable onReturn) {
        return slimefunSyncForms.openXpBankForm(player, onReturn);
    }

    public boolean openResearchSearchForm(
            Player player,
            String currentQuery,
            Consumer<String> onSearch,
            Runnable onCancel
    ) {
        return slimefunSyncForms.openResearchSearchForm(player, currentQuery, onSearch, onCancel);
    }

    public boolean openLinkedInventoryForm(Player player) {
        return slimefunSyncForms.openLinkedInventoryForm(player);
    }

    public boolean openDiscordLinkForm(Player player) {
        return slimefunSyncForms.openDiscordLinkForm(player);
    }

    public boolean openResearchSyncForm(Player player) {
        return slimefunSyncForms.openResearchSyncForm(player);
    }

    public boolean openResearchSyncCodeInputForm(
            Player player,
            Consumer<String> onSubmit,
            Runnable onCancel
    ) {
        return slimefunSyncForms.openResearchSyncCodeInputForm(player, onSubmit, onCancel);
    }

    public boolean openStorageSearchInputForm(
            Player player,
            String currentQuery,
            Consumer<String> onSubmit,
            Runnable onCancel
    ) {
        return slimefunSyncForms.openStorageSearchInputForm(player, currentQuery, onSubmit, onCancel);
    }

    // ==================== 路徑點 ====================

    public boolean openWaypointForm(Player player) {
        return waypointForms.openWaypointForm(player);
    }

    public boolean openWaypointDetailForm(Player player, WaypointManager.Waypoint wp) {
        return waypointForms.openWaypointDetailForm(player, wp);
    }

    public boolean openWaypointShareTargetForm(Player player, WaypointManager.Waypoint wp) {
        return waypointForms.openWaypointShareTargetForm(player, wp);
    }

    public boolean openWaypointShareInviteModal(Player receiver, WaypointManager.ShareInvite invite) {
        return waypointForms.openWaypointShareInviteModal(receiver, invite);
    }

    public boolean openManualWaypointForm(
            Player player,
            String defaultWorldName,
            String defaultX,
            String defaultY,
            String defaultZ,
            String defaultName
    ) {
        return waypointForms.openManualWaypointForm(player, defaultWorldName, defaultX, defaultY, defaultZ, defaultName);
    }

    // ==================== 新手教學 ====================

    public boolean openTutorialHomeForm(Player player) {
        return tutorialForms.openTutorialHomeForm(player);
    }

    public boolean openTutorialCategoryForm(Player player, TutorialModels.TutorialCategory category) {
        return tutorialForms.openTutorialCategoryForm(player, category);
    }

    public boolean openTutorialPageForm(Player player, TutorialModels.TutorialChapter chapter, int pageIndex) {
        return tutorialForms.openTutorialPageForm(player, chapter, pageIndex);
    }

    // ==================== 材料規劃器 ====================

    public boolean openPlannerHomeForm(Player player) {
        return plannerForms.openPlannerHomeForm(player);
    }

    public boolean openPlannerSearchForm(Player player) {
        return plannerForms.openPlannerSearchForm(player);
    }

    public boolean openPlannerHistoryForm(Player player) {
        return plannerForms.openPlannerHistoryForm(player);
    }

    public boolean openPlannerCategoriesForm(Player player, int page) {
        return plannerForms.openPlannerCategoriesForm(player, page);
    }

    public boolean openPlannerItemListForm(
            Player player,
            String title,
            List<MaterialPlannerManager.IndexedItem> items,
            int page,
            Runnable onBack
    ) {
        return plannerForms.openPlannerItemListForm(player, title, items, page, onBack);
    }

    public boolean openPlannerSavedPlansForm(Player player) {
        return plannerForms.openPlannerSavedPlansForm(player);
    }

    public boolean openPlannerResultForm(
            Player player,
            SlimefunItem target,
            int amount,
            PlannerModels.PlanMode mode,
            Runnable onBack
    ) {
        return plannerForms.openPlannerResultForm(player, target, amount, mode, onBack);
    }

    public boolean openPlannerWebCartForm(Player player) {
        return plannerForms.openPlannerWebCartForm(player);
    }

    // ==================== 工具與裝飾編輯器 ====================

    public boolean openDebugStickForm(Player player, Block block) {
        return toolDecorForms.openDebugStickForm(player, block);
    }

    public boolean openBackpackQuickForm(Player player, List<BackpackQuickService.FoundBackpack> backpacks) {
        return toolDecorForms.openBackpackQuickForm(player, backpacks);
    }

    public boolean openArmorStandEditorForm(Player player, ArmorStand stand) {
        return toolDecorForms.openArmorStandEditorForm(player, stand);
    }

    public boolean openItemFrameEditorForm(Player player, ItemFrame frame) {
        return toolDecorForms.openItemFrameEditorForm(player, frame);
    }

    public boolean openPaintingSwitchForm(Player player, org.bukkit.entity.Painting painting) {
        return toolDecorForms.openPaintingSwitchForm(player, painting);
    }

    public boolean openLightBlockHeldForm(Player player, int currentLevel) {
        return toolDecorForms.openLightBlockHeldForm(player, currentLevel);
    }

    public boolean openLightBlockPlacedForm(Player player, Block block) {
        return toolDecorForms.openLightBlockPlacedForm(player, block);
    }

    public boolean openPortalForm(Player player, com.kubryan.sfutilitybridge.portal.PortalModels.PortalNode node) {
        return portalForms.openPortalForm(player, node);
    }

    public boolean openSquadHome(Player player) {
        return squadForms.openHome(player);
    }

    public boolean openSquadConfirm(
            Player player,
            com.kubryan.sfutilitybridge.squad.SquadMenu.ConfirmAction action,
            @org.jetbrains.annotations.Nullable java.util.UUID targetUuid,
            @org.jetbrains.annotations.Nullable String targetName
    ) {
        return squadForms.openConfirm(player, action, targetUuid, targetName);
    }

    public boolean openGourmetCodexForm(Player player) {
        return gourmetCodexForms.openGourmetCodexForm(player);
    }

    public boolean openBiomeCompassForm(Player player) {
        return biomeCompassForms.openBiomeCompassForm(player);
    }

    public boolean openMusicForm(Player player) {
        return musicForms.openMusicForm(player);
    }

    public boolean openPonderForm(Player player) {
        return ponderForms.openPonderForm(player);
    }

    public boolean openModularControllerForm(Player player, String blockKey) {
        return modularForms.openControllerForm(player, blockKey);
    }

    public boolean openModularOverviewForm(Player player) {
        return modularForms.openOverviewForm(player);
    }

    public boolean openVillagerTradeForm(Player player) {
        return villagerTradeForms.openVillagerTradeForm(player);
    }

    public boolean openFurnitureCatalogForm(
            Player player,
            com.kubryan.sfutilitybridge.furniture.FurnitureCategory category,
            boolean craftMode
    ) {
        return furnitureForms.openCatalogOrWorkbenchForm(player, category, craftMode);
    }

    public boolean openFurnitureEditForm(Player player, java.util.UUID instanceId) {
        return furnitureForms.openEditForm(player, instanceId);
    }

    public boolean openFurnitureDisplayForm(Player player, java.util.UUID instanceId) {
        return furnitureForms.openDisplaySlotForm(player, instanceId);
    }

    public boolean openFurnitureMusicForm(Player player, java.util.UUID instanceId) {
        return furnitureForms.openMusicForm(player, instanceId);
    }

    public boolean openBoardGameStatsForm(Player player) {
        return boardGameForms.openStatsForm(player);
    }

    public boolean openBoardGameFallbackForm(Player player, java.util.UUID instanceId) {
        return boardGameForms.openFallbackControlForm(player, instanceId);
    }

    // ==================== 視覺輸送帶（CargoNet 純視覺覆蓋層） ====================

    public boolean openConveyorNodeInteractForm(Player player, Block clicked) {
        return conveyorForm.openNodeInteractForm(player, clicked);
    }

    public boolean openConveyorSessionControlForm(Player player) {
        return conveyorForm.openSessionControlForm(player);
    }

    public boolean openConveyorListForm(Player player) {
        return conveyorForm.openListForm(player);
    }

    public boolean openConveyorDetailForm(Player player, String beltId) {
        return conveyorForm.openDetailForm(player, beltId);
    }

    // ==================== 快捷欄／副手防誤丟鎖定 ====================

    public boolean openSlotLockForm(Player player) {
        return slotLockForms.openSlotLockForm(player);
    }

    // ==================== 地獄門座標換算（/portalcalc） ====================

    public boolean openPortalCalcForm(
            Player player,
            com.kubryan.sfutilitybridge.nether.PortalCalcLogic.CalcResult result,
            @org.jetbrains.annotations.Nullable String targetWorldName
    ) {
        return waypointForms.openPortalCalcForm(player, result, targetWorldName);
    }
}
