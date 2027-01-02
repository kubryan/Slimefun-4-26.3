package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.PlayerLandProfile;
import com.kubryan.sfutilitybridge.land.SelectionManager;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 領地管理選單（比照 Residence 3 分頁設計：我的領地／好友共享領地／公開領地，並整合個人 GuiTheme 配色）。
 */
public class LandMenu extends BaseMenu {

    public enum ListTab {
        OWNED(0, Material.GRASS_BLOCK, "&a&l我的領地", "管理自己建立的領地，右鍵可直接傳送"),
        SHARED(1, Material.EMERALD, "&d&l好友共享領地", "受好友信任或小隊共居授權的領地，單擊直接傳送"),
        PUBLIC(2, Material.LANTERN, "&e&l公開領地", "全服公開展示與商店領地，單擊直接傳送");

        private final int slot;
        private final Material icon;
        private final String title;
        private final String desc;

        ListTab(int slot, Material icon, String title, String desc) {
            this.slot = slot;
            this.icon = icon;
            this.title = title;
            this.desc = desc;
        }

        public int slot() { return slot; }
        public Material icon() { return icon; }
        public String title() { return title; }
        public String desc() { return desc; }
        public String dimmedTitle() { return "&7" + title.replaceAll("&[0-9a-fA-Fk-oK-OrR]", ""); }
    }

    private static final int[] CLAIM_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };
    private static final int PAGE_SIZE = CLAIM_SLOTS.length;

    private final ListTab activeTab;
    private final int page;

    public LandMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, ListTab.OWNED, 0);
    }

    public LandMenu(SFUtilityBridge plugin, Player viewer, ListTab tab, int page) {
        super(plugin, viewer, "gui.land-menu",
                GuiTitleFormatter.format("&a&l領地管理 &7· " + (tab != null ? tab : ListTab.OWNED).title()), 54);
        this.activeTab = (tab != null) ? tab : ListTab.OWNED;
        this.page = Math.max(0, page);
    }

    @Override
    public void open() {
        if (InputValidator.isBedrockPlayer(viewer)
                && plugin.getBedrockFormManager() != null
                && plugin.getBedrockFormManager().openLandForm(viewer)) {
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        ClaimManager cm = plugin.getClaimManager();
        SelectionManager sm = plugin.getSelectionManager();
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);

        // 先繪製個人主題邊框與畫布
        drawThemeFrame(theme);

        if (cm == null || sm == null || !cm.settings().isEnabled()) {
            placeIcon(22, "back-main", Material.BARRIER, "&c領地系統目前未啟用", List.of("&7點擊返回主選單"), false);
            return;
        }

        UUID uuid = viewer.getUniqueId();
        PlayerLandProfile profile = cm.getOrCreateProfile(uuid);
        long maxArea = cm.getMaxAllowedArea(uuid);
        long usedArea = cm.getUsedArea(uuid);
        long remainArea = cm.getRemainingArea(uuid);
        List<Claim> ownedClaims = cm.getPlayerClaims(uuid);
        List<Claim> sharedClaims = cm.getSharedClaimsFor(viewer);
        List<Claim> publicClaims = cm.getPublicClaimsFor(viewer);
        SelectionManager.SelectionPoint firstPoint = sm.getFirstPoint(uuid);
        Claim standingClaim = cm.getClaimAt(viewer.getLocation());

        // 頂排分頁按鈕（Slots 0, 1, 2）與發光 ▲ 指示條（Slots 9, 10, 11）
        renderListTab(ListTab.OWNED, ownedClaims.size(), theme);
        renderListTab(ListTab.SHARED, sharedClaims.size(), theme);
        renderListTab(ListTab.PUBLIC, publicClaims.size(), theme);

        // Slot 4: 玩家真實頭顱 + 額度進度條與總覽
        renderQuotaHead(cm, profile, maxArea, usedArea, remainArea, ownedClaims.size(), sharedClaims.size());

        // Slot 6: 腳下領地速查
        renderStandingClaimInfo(cm, standingClaim);

        // Slot 8: 快速教學與指令指南
        placeIcon(
                8,
                "guide",
                Material.BOOK,
                "&e&l領地系統快速指南",
                List.of(
                        "&7▪ &f兩點圈地&7：點下方「設置領地」或領取工具",
                        "&7▪ &f好友／公開傳送&7：切左上頁籤直接點擊傳送",
                        "&7▪ &f快捷指令&7：&f/land tp <領地名> &7（支援 Tab 補全）",
                        "&7▪ &f列表查詢&7：&f/land list &7查看全部可傳送領地",
                        "&8（全高度保護、免費成長、不扣金錢）"
                ),
                false
        );

        // 依目前分頁渲染領地清單（Rows 2–3）
        List<Claim> activeList = switch (activeTab) {
            case OWNED -> ownedClaims;
            case SHARED -> sharedClaims;
            case PUBLIC -> publicClaims;
        };

        int totalPages = Math.max(1, (int) Math.ceil(activeList.size() / (double) PAGE_SIZE));
        int safePage = Math.min(page, totalPages - 1);
        int start = safePage * PAGE_SIZE;
        int end = Math.min(activeList.size(), start + PAGE_SIZE);

        if (activeList.isEmpty()) {
            renderEmptyHint(cm);
        } else {
            for (int i = start; i < end; i++) {
                Claim claim = activeList.get(i);
                renderClaimCard(cm, claim, CLAIM_SLOTS[i - start], standingClaim);
            }
        }

        // 底部操作列（Row 4: 36 翻頁 / 38 圈地 / 40 刷新或取消 / 42 工具 / 44 翻頁）
        if (safePage > 0) {
            placeIcon(36, "page:" + (safePage - 1), Material.ARROW,
                    "&e« 上一頁", List.of("&7第 " + safePage + " / " + totalPages + " 頁"), false);
        }
        if (safePage + 1 < totalPages) {
            placeIcon(44, "page:" + (safePage + 1), Material.ARROW,
                    "&e下一頁 »", List.of("&7第 " + (safePage + 2) + " / " + totalPages + " 頁"), false);
        }

        renderBottomActions(cm, firstPoint, remainArea);

        // Row 5 導覽列
        placeIcon(49, "back-main", Material.ARROW, "&e◀ 返回生存與領地", List.of("&7回到 SFUtilityBridge 主選單"), false);
        placeIcon(53, "close", Material.BARRIER, "&c&l關閉選單", List.of(), false);
    }

    private void drawThemeFrame(GuiTheme theme) {
        ItemStack bezel = theme.createBezelPane();
        ItemStack topDiv = theme.createTopDividerPane(Material.LIME_STAINED_GLASS_PANE);
        ItemStack canvas = theme.createCanvasItem();

        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, bezel);
        }
        for (int i = 9; i <= 17; i++) {
            inventory.setItem(i, topDiv);
        }
        for (int slot : CLAIM_SLOTS) {
            inventory.setItem(slot, canvas);
        }
        for (int i = 37; i <= 43; i++) {
            inventory.setItem(i, canvas);
        }
    }

    private void renderListTab(ListTab tab, int count, GuiTheme theme) {
        boolean selected = (tab == activeTab);
        String name = (selected ? tab.title() + " &f●" : tab.dimmedTitle()) + " &7(" + count + ")";
        List<String> lore = List.of(
                "&7" + tab.desc(),
                "&7目前數量：&e" + count + " 塊",
                "",
                selected ? "&a✔ 目前檢視中" : "&e▸ 點擊切換清單"
        );
        placeIcon(tab.slot(), "tab:" + tab.name(), tab.icon(), name, lore, selected);
        if (selected) {
            inventory.setItem(tab.slot() + 9, theme.createIndicatorPane("&f▲ " + tab.title()));
        }
    }

    private void renderQuotaHead(
            ClaimManager cm,
            PlayerLandProfile profile,
            long maxArea,
            long usedArea,
            long remainArea,
            int ownedCount,
            int sharedCount
    ) {
        long totalMinutes = profile.activePlaytimeSeconds() / 60L;
        long hours = totalMinutes / 60L;
        long minutes = totalMinutes % 60L;
        int usagePct = (maxArea > 0L) ? (int) Math.min(100L, Math.round((usedArea * 100.0) / maxArea)) : 0;
        String progressBar = buildProgressBar(usagePct);
        long contributedToOthers = cm.getContributedAreaToOthers(viewer.getUniqueId());
        List<String> quotaLore = new ArrayList<>();
        quotaLore.add("&7面積使用率：" + progressBar + " &e" + usagePct + "%");
        quotaLore.add("&7可領總面積：&e" + maxArea + " &7格 &8(上限 " + cm.settings().maxArea() + ")");
        quotaLore.add("&7已使用面積：&6" + usedArea + " &7格 &8| &7剩餘：&a" + remainArea + " &7格");
        if (contributedToOthers > 0L) {
            quotaLore.add("&7其中贊助好友領地：&d" + contributedToOthers + " &7格");
        }
        quotaLore.add("&7我的領地：&b" + ownedCount + " &7/ &e" + cm.settings().maxClaimsPerPlayer()
                + " 塊 &8| &7好友共享：&d" + sharedCount + " 塊");
        quotaLore.add("");
        quotaLore.add("&7有效遊玩時間：&f" + hours + " 小時 " + minutes + " 分鐘");
        quotaLore.add("&8（每小時有效遊玩自動增加 +" + cm.settings().areaPerHour() + " 格）");
        placePlayerHead(4, "info", viewer, "&a&l" + viewer.getName() + " 的領地額度", quotaLore);
    }

    private void renderStandingClaimInfo(ClaimManager cm, Claim standingClaim) {
        if (standingClaim != null) {
            boolean canManage = cm.flagResolver().canManageClaim(viewer, standingClaim);
            boolean canExpand = cm.flagResolver().canExpandClaim(viewer, standingClaim);
            String ownerName = resolvePlayerName(standingClaim.owner());
            List<String> standLore = new ArrayList<>();
            standLore.add("&7領地名稱：&a&l" + standingClaim.name());
            standLore.add("&7擁有者：&f" + ownerName);
            standLore.add("&7範圍：&fX(" + standingClaim.minX() + "~" + standingClaim.maxX() + ") Z(" + standingClaim.minZ() + "~" + standingClaim.maxZ() + ")");
            standLore.add("&7尺寸：&e" + standingClaim.width() + "×" + standingClaim.depth() + " &8(" + standingClaim.area() + " 格)");
            standLore.add("");
            if (canManage) {
                standLore.add("&e▸ 左鍵點擊：&7直接進入此領地管理");
                standLore.add("&b▸ 右鍵點擊：&7顯示此領地粒子邊界");
            } else if (canExpand) {
                standLore.add("&a▸ 左鍵點擊：&7使用個人額度協助擴充此領地");
                standLore.add("&b▸ 右鍵點擊：&7顯示此領地粒子邊界");
            } else {
                standLore.add("&b▸ 點擊：&7顯示此領地粒子邊界");
            }
            placeIcon(6, "standing-claim:" + standingClaim.id(), Material.COMPASS, "&b&l腳下位置：領地內", standLore, true);
        } else {
            Location loc = viewer.getLocation();
            String worldName = (loc.getWorld() != null) ? loc.getWorld().getName() : "unknown";
            boolean allowed = cm.settings().isWorldAllowed(worldName);
            placeIcon(
                    6,
                    "standing-wild",
                    Material.COMPASS,
                    "&7&l腳下位置：&a荒野（無主地）",
                    List.of(
                            "&7所在世界：&f" + formatWorldDisplay(plugin, worldName, loc.getWorld() != null),
                            "&7目前座標：&e(" + loc.getBlockX() + ", " + loc.getBlockZ() + ")",
                            "&7是否可圈地：" + (allowed ? "&a可建立領地" : "&c此世界未開放圈地")
                    ),
                    false
            );
        }
    }

    private void renderEmptyHint(ClaimManager cm) {
        switch (activeTab) {
            case OWNED -> placeIcon(22, "empty", Material.OAK_SIGN, "&7尚未建立任何領地", List.of(
                    "&7點擊下方「設置領地」或領取專用圈地工具即可開始圈地",
                    "&8（最小尺寸 " + cm.settings().minWidth() + "×" + cm.settings().minDepth() + " 格）"
            ), false);
            case SHARED -> placeIcon(22, "empty", Material.OAK_SIGN, "&7目前沒有好友共享領地", List.of(
                    "&7當好友把你加入領地信任清單，或與你同在統一小隊共居時",
                    "&7該領地就會自動出現在這裡，讓你隨時一鍵傳送！"
            ), false);
            case PUBLIC -> placeIcon(22, "empty", Material.OAK_SIGN, "&7目前沒有公開展示領地", List.of(
                    "&7領地擁有者可在領地內輸入 &f/land public on [簡介]",
                    "&7將領地設為公開商店或參觀景點"
            ), false);
        }
    }

    private void renderClaimCard(ClaimManager cm, Claim claim, int slot, Claim standingClaim) {
        boolean worldLoaded = Bukkit.getWorld(claim.worldName()) != null;
        String worldDisplay = formatWorldDisplay(plugin, claim.worldName(), worldLoaded);
        boolean isHere = standingClaim != null && standingClaim.id().equals(claim.id());
        String ownerName = resolvePlayerName(claim.owner());
        boolean canTp = cm.canTeleportToClaim(viewer, claim);
        boolean canManage = cm.flagResolver().canManageClaim(viewer, claim);
        boolean canExpand = cm.flagResolver().canExpandClaim(viewer, claim);

        Material claimIcon = isHere ? Material.BEACON : switch (activeTab) {
            case OWNED -> Material.GRASS_BLOCK;
            case SHARED -> Material.EMERALD_BLOCK;
            case PUBLIC -> Material.LANTERN;
        };
        if (claim.iconMaterial() != null && !claim.iconMaterial().isBlank()) {
            Material custom = Material.matchMaterial(claim.iconMaterial());
            if (custom != null && custom.isItem() && !custom.isAir()) {
                claimIcon = custom;
            }
        }

        List<String> lore = new ArrayList<>();
        if (activeTab != ListTab.OWNED) {
            lore.add("&7擁有者：&f" + ownerName);
        }
        lore.add("&7世界：&f" + worldDisplay);
        lore.add("&7範圍：&fX(" + claim.minX() + "~" + claim.maxX() + ") Z(" + claim.minZ() + "~" + claim.maxZ() + ")");
        lore.add("&7尺寸：&e" + claim.width() + "×" + claim.depth() + " &8(" + claim.area() + " 格)");

        if (activeTab == ListTab.OWNED) {
            int friendCount = claim.getPlayerFlagsView().size();
            int customFlagCount = claim.getClaimFlagsView().size();
            lore.add("&7權限：&b" + friendCount + " &7位好友 &8| &e" + customFlagCount + " &7項 Flag"
                    + (claim.isPublic() ? " &8| &a公開" : ""));
            lore.add("");
            lore.add("&a▸ 左鍵點擊：&7進入領地詳細管理");
            lore.add("&d▸ 右鍵點擊：&7立即傳送至此領地");
            placeIcon(slot, "owned-claim:" + claim.id(), claimIcon,
                    (isHere ? "&a&l★ " : "&a&l") + claim.name() + (isHere ? " &7[目前所在]" : ""), lore, isHere);
        } else if (activeTab == ListTab.SHARED) {
            String relation = cm.flagResolver().hasSquadGrant(claim, viewer.getUniqueId())
                    ? "&b小隊共居"
                    : (canManage ? "&6領地管理員" : (canExpand ? "&a好友（可擴充）" : "&d受信任好友"));
            lore.add("&7身份：" + relation + " &8| &7傳送：" + (canTp ? "&a允許" : "&c禁止"));
            lore.add("");
            lore.add(canTp ? "&d▸ 左鍵點擊：&7立即傳送至此領地" : "&c✘ 此領地未開放傳送權限");
            if (canManage) {
                lore.add("&e▸ 右鍵點擊：&7進入領地詳細管理");
            } else if (canExpand) {
                lore.add("&a▸ 右鍵點擊：&7使用個人額度協助擴充");
            } else {
                lore.add("&b▸ 右鍵點擊：&7開啟訪客留言板 (" + claim.getGuestbookView().size() + ")");
            }
            placeIcon(slot, "visit-claim:" + claim.id(), claimIcon,
                    (isHere ? "&d&l★ " : "&d&l") + claim.name() + " &7(" + ownerName + ")", lore, isHere);
        } else {
            if (claim.description() != null && !claim.description().isBlank()) {
                lore.add("&7簡介：&f" + claim.description());
            }
            lore.add("&7訪客留言：&b" + claim.getGuestbookView().size() + " &7則");
            lore.add("");
            lore.add("&e▸ 左鍵點擊：&7立即傳送至此公開領地");
            if (canManage) {
                lore.add("&a▸ 右鍵點擊：&7進入領地詳細管理");
            } else {
                lore.add("&b▸ 右鍵點擊：&7開啟訪客留言板");
            }
            placeIcon(slot, "visit-claim:" + claim.id(), claimIcon,
                    (isHere ? "&e&l★ " : "&e&l") + claim.name() + " &7(" + ownerName + ")", lore, isHere);
        }
    }

    private void renderBottomActions(ClaimManager cm, SelectionManager.SelectionPoint firstPoint, long remainArea) {
        if (firstPoint == null) {
            placeIcon(38, "select-feet", Material.LIME_DYE, "&a&l設置領地（設定第一點）", List.of(
                    "&7以你目前腳下座標作為領地第一個角落",
                    "&7走到對角後再點一次即可建立領地",
                    "&e▸ 點擊設定第一點"
            ), false);
            placeIcon(40, "refresh", Material.SUNFLOWER, "&e&l重新整理領地清單", List.of(
                    "&7刷新額度、腳下位置與領地狀態"
            ), false);
        } else {
            List<String> secondLore = new ArrayList<>();
            secondLore.add("&a已設定第一點：&f(" + firstPoint.x() + ", " + firstPoint.z() + ")");
            Location cur = viewer.getLocation();
            if (cur.getWorld() != null && cur.getWorld().getName().equalsIgnoreCase(firstPoint.worldName())) {
                long estW = Math.abs(cur.getBlockX() - firstPoint.x()) + 1L;
                long estD = Math.abs(cur.getBlockZ() - firstPoint.z()) + 1L;
                long estArea = estW * estD;
                boolean enough = estArea <= remainArea;
                secondLore.add("&7預估尺寸：&e" + estW + "×" + estD + " &7(" + (enough ? "&a" : "&c") + estArea + " 格&7 / 剩餘 " + remainArea + ")");
            } else {
                secondLore.add("&c⚠ 目前與第一點不在同一個世界");
            }
            secondLore.add("&7以目前腳下座標作為第二點並建立領地");
            secondLore.add("&e▸ 點擊完成建立");

            placeIcon(38, "select-feet", Material.EMERALD, "&a&l設置領地（設定第二點並建立）", secondLore, true);
            placeIcon(40, "cancel-select", Material.RED_DYE, "&c&l取消目前選區", List.of(
                    "&7清除已設定的第一點與邊界粒子", "&e▸ 點擊取消選區"
            ), false);
        }

        placeIcon(42, "give-tool", cm.settings().selectionToolMaterial(), "&6&l領取專用圈地工具", List.of(
                "&7右鍵點擊方塊設定領地兩點",
                "&7與選單共用同一份選區狀態",
                "&e▸ 點擊領取工具"
        ), false);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }
        Player player = (Player) event.getWhoClicked();
        ClaimManager cm = plugin.getClaimManager();
        SelectionManager sm = plugin.getSelectionManager();

        if (action.startsWith("tab:")) {
            try {
                ListTab next = ListTab.valueOf(action.substring(4));
                if (next != activeTab) {
                    playClickSound(player);
                    new LandMenu(plugin, player, next, 0).open();
                }
            } catch (IllegalArgumentException ignored) {
            }
            return;
        }

        if (action.startsWith("page:")) {
            try {
                int nextPage = Integer.parseInt(action.substring(5));
                playClickSound(player);
                new LandMenu(plugin, player, activeTab, nextPage).open();
            } catch (NumberFormatException ignored) {
            }
            return;
        }

        if (action.startsWith("standing-claim:")) {
            handleStandingClaimClick(player, cm, action.substring("standing-claim:".length()), event.isRightClick());
            return;
        }

        if (action.startsWith("owned-claim:")) {
            handleOwnedClaimClick(player, cm, action.substring("owned-claim:".length()), event.isRightClick());
            return;
        }

        if (action.startsWith("visit-claim:")) {
            handleVisitClaimClick(player, cm, action.substring("visit-claim:".length()), event.isRightClick());
            return;
        }

        switch (action) {
            case "select-feet" -> {
                if (sm == null) return;
                ServiceResult res = sm.selectAtPlayerFeet(player);
                playResultSound(player, res.status());
                sendResult(plugin, player, res);
                player.closeInventory();
            }
            case "cancel-select" -> {
                if (sm == null) return;
                ServiceResult res = sm.cancelSelection(player);
                playResultSound(player, res.status());
                sendResult(plugin, player, res);
                new LandMenu(plugin, player, activeTab, page).open();
            }
            case "refresh" -> {
                playClickSound(player);
                new LandMenu(plugin, player, activeTab, page).open();
            }
            case "give-tool" -> {
                if (sm == null) return;
                ServiceResult res = sm.giveSelectionTool(player);
                playResultSound(player, res.status());
                sendResult(plugin, player, res);
                player.closeInventory();
            }
            case "back-main" -> {
                playClickSound(player);
                new MainMenu(plugin, player, MainMenu.Category.SURVIVAL).open();
            }
            case "close" -> {
                playClickSound(player);
                player.closeInventory();
            }
            default -> {
            }
        }
    }

    private void handleStandingClaimClick(Player player, ClaimManager cm, String rawId, boolean rightClick) {
        try {
            UUID claimId = UUID.fromString(rawId);
            Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
            if (claim == null) {
                new LandMenu(plugin, player, activeTab, page).open();
                return;
            }
            boolean canManage = cm.flagResolver().canManageClaim(player, claim);
            boolean canExpand = cm.flagResolver().canExpandClaim(player, claim);
            if ((!canManage && !canExpand) || rightClick) {
                if (plugin.getBoundaryDisplayManager() != null) {
                    plugin.getBoundaryDisplayManager().showClaim(player, claim);
                }
                playSuccessSound(player);
                sendConfigMessage(plugin, player, "messages.land-boundary-shown",
                        "&a已顯示領地 &f" + claim.name() + " &a的粒子邊界。");
                player.closeInventory();
            } else if (canManage) {
                playClickSound(player);
                new LandDetailMenu(plugin, player, claimId).open();
            } else {
                playClickSound(player);
                new LandDetailMenu(plugin, player, claimId, LandDetailMenu.ViewMode.EXPAND, null, null).open();
            }
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void handleOwnedClaimClick(Player player, ClaimManager cm, String rawId, boolean rightClick) {
        try {
            UUID claimId = UUID.fromString(rawId);
            Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
            if (claim == null) {
                new LandMenu(plugin, player, activeTab, page).open();
                return;
            }
            if (rightClick) {
                player.closeInventory();
                ServiceResult res = cm.teleportPlayerToClaim(player, claim);
                playResultSound(player, res.status());
                sendResult(plugin, player, res);
            } else {
                playClickSound(player);
                new LandDetailMenu(plugin, player, claimId).open();
            }
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void handleVisitClaimClick(Player player, ClaimManager cm, String rawId, boolean rightClick) {
        try {
            UUID claimId = UUID.fromString(rawId);
            Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
            if (claim == null) {
                new LandMenu(plugin, player, activeTab, page).open();
                return;
            }
            if (rightClick) {
                if (cm.flagResolver().canManageClaim(player, claim)) {
                    playClickSound(player);
                    new LandDetailMenu(plugin, player, claimId).open();
                    return;
                }
                if (cm.flagResolver().canExpandClaim(player, claim)) {
                    playClickSound(player);
                    new LandDetailMenu(plugin, player, claimId, LandDetailMenu.ViewMode.EXPAND, null, null).open();
                    return;
                }
                playClickSound(player);
                new LandGuestbookMenu(plugin, player, claimId,
                        () -> new LandMenu(plugin, player, activeTab, page).open()).open();
                return;
            }
            player.closeInventory();
            ServiceResult res = cm.teleportPlayerToClaim(player, claim);
            playResultSound(player, res.status());
            sendResult(plugin, player, res);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private static String buildProgressBar(int percent) {
        int filled = Math.clamp((int) Math.round(percent / 10.0), 0, 10);
        String color = (percent >= 90) ? "&c" : (percent >= 70 ? "&e" : "&a");
        return color + "█".repeat(filled) + "&8" + "░".repeat(10 - filled);
    }

    private static String resolvePlayerName(UUID uuid) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
        String name = op.getName();
        return (name != null && !name.isBlank()) ? name : uuid.toString().substring(0, 8);
    }

    private void placePlayerHead(int slot, String actionKey, Player target, String name, List<String> loreLines) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            meta.setPlayerProfile(target.getPlayerProfile());
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            head.setItemMeta(meta);
        }
        getInventory().setItem(slot, head);
        slotActions.put(slot, actionKey);
    }

    private void placeIcon(int slot, String actionKey, Material material, String name, List<String> loreLines, boolean glint) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        getInventory().setItem(slot, item);
        slotActions.put(slot, actionKey);
    }
}
