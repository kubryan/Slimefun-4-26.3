package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.FlagState;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession;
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
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class LandDetailMenu extends BaseMenu {

    public enum ViewMode {
        OVERVIEW,
        EXPAND,
        CLAIM_FLAGS,
        PLAYER_SELECT,
        PLAYER_FLAGS
    }

    private static final int FLAGS_PAGE_SIZE = 27;

    private final UUID claimId;
    private final ViewMode mode;
    private final @Nullable UUID targetPlayerUuid;
    private final @Nullable LandFlag.Category flagCategory;
    private final int flagPage;
    private boolean confirmDelete = false;

    public LandDetailMenu(SFUtilityBridge plugin, Player viewer, UUID claimId) {
        this(plugin, viewer, claimId, ViewMode.OVERVIEW, null, null, 0);
    }

    public LandDetailMenu(
            SFUtilityBridge plugin,
            Player viewer,
            UUID claimId,
            ViewMode mode,
            @Nullable UUID targetPlayerUuid
    ) {
        this(plugin, viewer, claimId, mode, targetPlayerUuid, null, 0);
    }

    public LandDetailMenu(
            SFUtilityBridge plugin,
            Player viewer,
            UUID claimId,
            ViewMode mode,
            @Nullable UUID targetPlayerUuid,
            @Nullable LandFlag.Category flagCategory
    ) {
        this(plugin, viewer, claimId, mode, targetPlayerUuid, flagCategory, 0);
    }

    public LandDetailMenu(
            SFUtilityBridge plugin,
            Player viewer,
            UUID claimId,
            ViewMode mode,
            @Nullable UUID targetPlayerUuid,
            @Nullable LandFlag.Category flagCategory,
            int flagPage
    ) {
        super(plugin, viewer, "gui.land-detail", "&8&lSFUtilityBridge &7| &a領地詳細管理", 54);
        this.claimId = claimId;
        this.mode = (mode != null) ? mode : ViewMode.OVERVIEW;
        this.targetPlayerUuid = targetPlayerUuid;
        this.flagCategory = flagCategory;
        this.flagPage = Math.max(0, flagPage);
    }

    @Override
    protected void setupItems() {
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (cm == null || claim == null) {
            placeIcon(22, "back-land", Material.BARRIER, "&c找不到此領地", List.of("&7點擊返回領地清單"), false);
            fillBackground();
            return;
        }

        switch (mode) {
            case OVERVIEW -> setupOverview(claim);
            case EXPAND -> setupExpandView(cm, claim);
            case CLAIM_FLAGS -> setupFlagsView(cm, claim, null);
            case PLAYER_SELECT -> setupPlayerSelectView(claim);
            case PLAYER_FLAGS -> setupFlagsView(cm, claim, targetPlayerUuid);
        }

        fillBackground();
    }

    private void setupOverview(Claim claim) {
        placeSeparatorRow(-1);

        String worldDisplay = formatWorldDisplay(plugin, claim.worldName(), Bukkit.getWorld(claim.worldName()) != null);
        int centerX = (claim.minX() + claim.maxX()) / 2;
        int centerZ = (claim.minZ() + claim.maxZ()) / 2;
        int friendCount = claim.getPlayerFlagsView().size();
        int claimFlagOverrides = claim.getClaimFlagsView().size();

        long totalContributed = claim.totalContributedArea();
        List<String> overviewLore = new ArrayList<>();
        overviewLore.add("&7擁有者：&f" + resolvePlayerName(claim.owner()));
        overviewLore.add("&7世界：&f" + worldDisplay);
        overviewLore.add("&7範圍：&fX(" + claim.minX() + "~" + claim.maxX() + ") Z(" + claim.minZ() + "~" + claim.maxZ() + ")");
        overviewLore.add("&7中心座標：&e(" + centerX + ", " + centerZ + ")");
        overviewLore.add("&7面積：&e" + claim.area() + " &7格 (" + claim.width() + "×" + claim.depth() + ")");
        if (totalContributed > 0L) {
            overviewLore.add("&7好友贊助擴充：&d+" + totalContributed + " &7格");
        }
        overviewLore.add("&7自訂權限：&b" + friendCount + " &7位好友 &8| &e" + claimFlagOverrides + " &7項領地 Flag");
        placeIcon(
                4,
                "info",
                Material.BEACON,
                "&a&l" + claim.name(),
                overviewLore,
                true
        );

        placeIcon(
                19,
                "show-boundary",
                Material.END_ROD,
                "&b&l顯示粒子邊界",
                List.of("&7在腳邊與四角顯示領地範圍粒子", "&e▸ 點擊顯示邊界"),
                false
        );

        placeIcon(
                21,
                "teleport",
                Material.ENDER_PEARL,
                "&d&l傳送至領地",
                List.of("&7傳送至此領地的中心安全高度", "&e▸ 點擊立即傳送"),
                false
        );

        ClaimManager.ExpandDirection facing = ClaimManager.ExpandDirection.fromPlayerFacing(viewer);
        placeIcon(
                23,
                "open-expand",
                Material.PISTON,
                "&a&l擴充／縮減領地",
                List.of(
                        "&7仿 Residence 方式依面朝方向快速擴充",
                        "&7目前面向：&e" + facing.displayName(),
                        "&7亦可使用指令：&f/land expand <格數>",
                        "&e▸ 點擊開啟領地擴充面板"
                ),
                false
        );

        placeIcon(
                25,
                "rename-claim",
                Material.NAME_TAG,
                "&6&l重新命名領地",
                List.of("&7目前名稱：&f" + claim.name(), "&7支援中英文、數字、底線與連字號", "&e▸ 點擊輸入新名稱"),
                false
        );

        placeIcon(
                29,
                "open-claim-flags",
                Material.COMPARATOR,
                "&e&l整個領地權限 (Flags)",
                List.of(
                        "&7設定套用於所有訪客的領地權限",
                        "&7已自訂項目：&e" + claimFlagOverrides + " &7項",
                        "&e▸ 點擊依分類管理領地 Flags"
                ),
                claimFlagOverrides > 0
        );

        placeSkullIcon(
                31,
                "open-player-select",
                viewer.getUniqueId(),
                "&a&l好友與指定玩家權限",
                List.of(
                        "&7為好友「一鍵信任」或細調個別權限",
                        "&7目前已設定玩家：&b" + friendCount + " &7人",
                        "&e▸ 點擊管理好友與玩家權限"
                ),
                friendCount > 0
        );

        placeIcon(
                33,
                "delete-claim",
                confirmDelete ? Material.REDSTONE_BLOCK : Material.TNT,
                confirmDelete ? "&c&l[再次點擊] 確認永久刪除" : "&c&l刪除此領地",
                confirmDelete
                        ? List.of("&c確定要刪除領地 &f" + claim.name() + " &c嗎？", "&7刪除後面積將歸還至額度", "&c▸ 再次點擊確認刪除")
                        : List.of("&7刪除領地並將面積歸還至可用額度", "&e▸ 點擊進入刪除確認"),
                confirmDelete
        );

        // ===== 領地 2.0 快捷管理列（37 / 39 / 41 / 43） =====
        placeIcon(
                37,
                "set-spawn",
                Material.RECOVERY_COMPASS,
                "&b&l設定領地傳送點",
                List.of(
                        claim.hasSpawn() ? "&7目前已設定自訂傳送點" : "&7目前預設傳送至領地中心",
                        "&e▸ 點擊將腳下位置設為傳送點（須在領地內）"
                ),
                claim.hasSpawn()
        );

        placeIcon(
                39,
                "preset-next",
                Material.WRITABLE_BOOK,
                "&6&l套用權限範本",
                List.of(
                        "&7快速套用預設領地 Flags（保留好友名單）：",
                        "&7  home（純保護）／shop（商店）／coop（合住）／afk（掛機）",
                        "&e▸ 左鍵：純保護家園 ｜ 右鍵：公開商店",
                        "&b▸ Shift+左：好友合住 ｜ Shift+右：安全掛機"
                ),
                false
        );

        placeIcon(
                41,
                "msg-config",
                Material.OAK_SIGN,
                "&a&l進出歡迎／離開訊息",
                List.of(
                        "&7顯示頻道：&e" + claim.messageChannel().label(),
                        "&7進入：" + (claim.enterMessage() != null ? "&f" + claim.enterMessage() : "&8（未設定）"),
                        "&7離開：" + (claim.leaveMessage() != null ? "&f" + claim.leaveMessage() : "&8（未設定）"),
                        "&e▸ 左鍵：切換顯示頻道",
                        "&b▸ 右鍵：輸入進入歡迎訊息",
                        "&7▸ Shift+右鍵：輸入離開訊息（/land setmsg）"
                ),
                claim.enterMessage() != null || claim.leaveMessage() != null
        );

        placeIcon(
                43,
                "toggle-public",
                claim.isPublic() ? Material.EMERALD_BLOCK : Material.IRON_BARS,
                claim.isPublic() ? "&a&l公開展示：開啟" : "&7公開展示：關閉",
                List.of(
                        "&7黑名單人數：&c" + claim.getBannedUuidsView().size() + " &7人",
                        "&7（指令：/land kick、/land ban、/land banlist）",
                        "&e▸ 點擊切換公開展示狀態"
                ),
                claim.isPublic()
        );

        var sqModule = plugin.getSquadModule();
        if (sqModule != null && sqModule.getManager().isModuleIntegrationEnabled(
                com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND)
                && claim.owner().equals(viewer.getUniqueId())) {
            String current = sqModule.getManager()
                    .getOwnLinkGrantLevel(com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND,
                            claim.id().toString(), viewer.getUniqueId())
                    .orElse(null);
            boolean linked = current != null;
            placeIcon(
                    40,
                    "toggle-squad-access",
                    linked ? Material.CYAN_BANNER : Material.WHITE_BANNER,
                    "&b&l小隊存取權限：" + (linked ? "&a" + current : "&7關閉"),
                    List.of(
                            "&7讓小隊成員不需逐一加入個人信任名單",
                            "&8• TRUST：出入／傳送／門／拉桿／床／鐵砧／交易",
                            "&8• COOP：另加建造／破壞／容器／Slimefun 機器",
                            "&7（不覆蓋個人顯式設定）",
                            "",
                            "&e▸ 單擊輪替：關閉 → TRUST → COOP"
                    ),
                    linked
            );
        }

        Material currentClaimIcon = Material.GRASS_BLOCK;
        if (claim.iconMaterial() != null && !claim.iconMaterial().isBlank()) {
            Material custom = Material.matchMaterial(claim.iconMaterial());
            if (custom != null && custom.isItem() && !custom.isAir()) {
                currentClaimIcon = custom;
            }
        }
        placeIcon(
                46,
                "open-guestbook",
                Material.WRITABLE_BOOK,
                "&b&l訪客留言板 &7(" + claim.getGuestbookView().size() + ")",
                List.of(
                        "&7狀態：" + (claim.isGuestbookEnabled() ? "&a開放留言中" : "&c已關閉"),
                        "&7訪客可透過 &f/land guestbook &7或選單簽名祝福",
                        "",
                        "&e▸ 單擊開啟檢視與管理留言"
                ),
                !claim.getGuestbookView().isEmpty()
        );

        placeIcon(
                47,
                "change-icon",
                currentClaimIcon,
                "&b&l更換領地圖示",
                List.of("&7選擇 21 種主題圖示或手中物品", "&e▸ 點擊開啟圖示選擇器"),
                claim.iconMaterial() != null
        );

        var musicMod = plugin.getMusicModule();
        if (musicMod != null && musicMod.isEnabled()) {
            String curTrackId = claim.musicTrackId();
            var curTrack = (curTrackId != null) ? musicMod.getLibrary().get(curTrackId) : null;
            String curLabel = (curTrack != null) ? curTrack.title() : (curTrackId != null ? "&f" + curTrackId : "&7關閉");
            placeIcon(
                    51,
                    "cycle-claim-music",
                    curTrackId != null ? Material.JUKEBOX : Material.NOTE_BLOCK,
                    "&d&l領地背景音樂：" + curLabel,
                    List.of(
                            "&7進入此領地時自動切換為指定 BGM",
                            "&7（個人手動點歌優先於領地 BGM）",
                            "",
                            "&e▸ 左鍵：切換下一首曲目",
                            "&7▸ 右鍵：關閉領地背景音樂"
                    ),
                    curTrackId != null
            );
        }

        placeIcon(49, "back-land", Material.ARROW, "&7&l返回領地清單", List.of(), false);
    }

    private void setupExpandView(ClaimManager cm, Claim claim) {
        placeSeparatorRow(-1);
        ClaimManager.ExpandDirection facing = ClaimManager.ExpandDirection.fromPlayerFacing(viewer);
        long myRemaining = cm.getRemainingArea(viewer.getUniqueId());
        boolean isFriend = !viewer.getUniqueId().equals(claim.owner());
        long myContrib = claim.getContribution(viewer.getUniqueId());

        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7目前尺寸：&e" + claim.width() + "×" + claim.depth() + " &7(" + claim.area() + " 格)");
        infoLore.add("&7你的剩餘額度：&b" + myRemaining + " &7格" + (isFriend ? " &d（擴充時扣除你的額度）" : ""));
        if (isFriend) {
            infoLore.add("&7你已贊助此領地：&d" + myContrib + " &7格");
        }
        infoLore.add("&7目前面朝方向：&e" + facing.displayName());
        infoLore.add("&8（轉身面向想擴充的方向即可快速擴充）");

        placeIcon(
                4,
                "info",
                Material.COMPASS,
                "&a&l擴充領地 &7| &f" + claim.name(),
                infoLore,
                true
        );

        placeIcon(20, "expand:facing:1", Material.LIME_STAINED_GLASS_PANE, "&a&l面向方向 +1 格",
                List.of("&7往 &e" + facing.displayName() + " &7擴充 1 格", "&e▸ 點擊立即擴充"), false);
        placeIcon(21, "expand:facing:5", Material.LIME_CONCRETE, "&a&l面向方向 +5 格",
                List.of("&7往 &e" + facing.displayName() + " &7擴充 5 格", "&e▸ 點擊立即擴充"), false);
        placeIcon(22, "expand:facing:10", Material.EMERALD_BLOCK, "&2&l面向方向 +10 格",
                List.of("&7往 &e" + facing.displayName() + " &7擴充 10 格", "&e▸ 點擊立即擴充"), false);
        placeIcon(23, "expand:facing:20", Material.DIAMOND_BLOCK, "&b&l面向方向 +20 格",
                List.of("&7往 &e" + facing.displayName() + " &7擴充 20 格", "&e▸ 點擊立即擴充"), false);
        placeIcon(24, "expand:all:5", Material.GOLD_BLOCK, "&6&l四面各擴充 +5 格",
                List.of("&7向東、西、南、北四個方向各擴充 5 格", "&e▸ 點擊立即擴充"), false);

        placeIcon(30, "expand-custom", Material.WRITABLE_BOOK, "&e&l自訂格數擴充（面向方向）",
                List.of("&7在聊天室輸入要往 &e" + facing.displayName() + " &7擴充的格數", "&7也可直接使用 &f/land expand <格數>"), false);
        placeIcon(32, "contract:facing:5", Material.RED_CONCRETE, "&c&l面向方向縮減 -5 格",
                List.of("&7從 &e" + facing.displayName() + " &7縮減 5 格並歸還額度", "&e▸ 點擊縮減"), false);

        placeIcon(49, "back-overview", Material.ARROW, "&7&l返回領地總覽", List.of(), false);
    }

    private void setupFlagsView(ClaimManager cm, Claim claim, @Nullable UUID targetUuid) {
        // 頂部分類頁籤（Slot 2: 全部 / Slot 3: 玩家行為 / Slot 4: 領地環境 / Slot 5: 黏液科技）
        int activeTabSlot = (flagCategory == null) ? 2 : switch (flagCategory) {
            case PLAYER -> 3;
            case ENVIRONMENT -> 4;
            case SLIMEFUN -> 5;
        };
        placeSeparatorRow(activeTabSlot + 9);

        placeIcon(
                2,
                "cat:ALL",
                Material.NETHER_STAR,
                (flagCategory == null ? "&a&l★ " : "&f&l") + "全部權限 (" + LandFlag.values().length + ")",
                List.of("&7一次瀏覽所有領地保護與行為權限", flagCategory == null ? "&a✔ 目前分類" : "&e▸ 點擊切換"),
                flagCategory == null
        );
        placeCategoryTab(3, LandFlag.Category.PLAYER);
        placeCategoryTab(4, LandFlag.Category.ENVIRONMENT);
        placeCategoryTab(5, LandFlag.Category.SLIMEFUN);

        if (targetUuid != null) {
            String targetName = resolvePlayerName(targetUuid);
            boolean trusted = isTrustedFriend(claim, targetUuid);
            placeIcon(
                    7,
                    "toggle-trust",
                    trusted ? Material.REDSTONE : Material.EMERALD,
                    trusted ? "&c&l解除「" + targetName + "」好友信任" : "&a&l一鍵信任好友「" + targetName + "」",
                    trusted
                            ? List.of(
                            "&7目前狀態：&a已信任好友（含建築、容器、互動、黏液科技機器）",
                            "&7點擊將所有常用好友權限重設回繼承預設",
                            "&c▸ 點擊解除信任"
                    )
                            : List.of(
                            "&7一鍵開啟 &f" + LandFlag.TRUSTED_FRIEND_FLAGS.size() + " &7項常用好友權限：",
                            "&8建築、破壞、放置、箱子、機關、床、黏液科技機器等",
                            "&8（不含領地管理員 ADMIN 權限，安全無虞）",
                            "&a▸ 點擊一鍵信任"
                    ),
                    !trusted
            );
        } else {
            placeIcon(
                    7,
                    "info",
                    Material.COMPARATOR,
                    "&e&l整個領地權限：" + claim.name(),
                    List.of(
                            "&7點擊任一權限循環切換狀態：",
                            "&aALLOW（允許） &7→ &cDENY（拒絕） &7→ &7INHERIT（繼承預設）"
                    ),
                    false
            );
        }

        List<LandFlag> flags = LandFlag.byCategory(flagCategory);
        int totalPages = Math.max(1, (flags.size() + FLAGS_PAGE_SIZE - 1) / FLAGS_PAGE_SIZE);
        int safePage = Math.clamp(flagPage, 0, totalPages - 1);
        int startIndex = safePage * FLAGS_PAGE_SIZE;
        int endIndex = Math.min(flags.size(), startIndex + FLAGS_PAGE_SIZE);

        int slot = 18;
        for (int i = startIndex; i < endIndex; i++) {
            LandFlag flag = flags.get(i);
            FlagState state = (targetUuid == null)
                    ? claim.getClaimFlag(flag)
                    : claim.getPlayerFlag(targetUuid, flag);
            boolean defaultVal = cm.settings().getDefaultFlag(flag);

            String statePrefix = switch (state) {
                case ALLOW -> "&a✔ ";
                case DENY -> "&c✖ ";
                case INHERIT -> "&7○ ";
            };
            String stateText = switch (state) {
                case ALLOW -> "&aALLOW（明確允許）";
                case DENY -> "&cDENY（明確拒絕）";
                case INHERIT -> "&7INHERIT（繼承預設：" + (defaultVal ? "&a允許" : "&c拒絕") + "&7）";
            };

            placeIcon(
                    slot++,
                    "flag:" + flag.name(),
                    flag.icon(),
                    statePrefix + "&f&l" + flag.displayName(),
                    List.of(
                            "&7" + flag.description(),
                            "",
                            "&7分類：&b" + flag.category().displayName() + " &8(" + flag.key() + ")",
                            "&7目前狀態：" + stateText,
                            "&e▸ 點擊切換狀態（允許 → 拒絕 → 繼承）"
                    ),
                    state != FlagState.INHERIT
            );
        }

        if (safePage > 0) {
            placeIcon(
                    45,
                    "flag-page:" + (safePage - 1),
                    Material.ARROW,
                    "&e◀ 上一頁",
                    List.of("&7第 " + safePage + " / " + totalPages + " 頁"),
                    false
            );
        }

        placeIcon(
                47,
                "reset-flags",
                Material.MILK_BUCKET,
                "&6&l重設為繼承預設",
                List.of(
                        targetUuid == null
                                ? "&7清除此領地的所有自訂 Flag 覆寫"
                                : "&7清除此玩家在此領地的所有自訂 Flag",
                        "&e▸ 點擊全部重設"
                ),
                false
        );

        placeIcon(
                49,
                targetUuid == null ? "back-overview" : "open-player-select",
                Material.ARROW,
                "&7&l返回上一頁",
                List.of("&8目前第 " + (safePage + 1) + " / " + totalPages + " 頁（共 " + flags.size() + " 項）"),
                false
        );

        if (safePage + 1 < totalPages) {
            placeIcon(
                    53,
                    "flag-page:" + (safePage + 1),
                    Material.ARROW,
                    "&e下一頁 ▶",
                    List.of("&7第 " + (safePage + 2) + " / " + totalPages + " 頁（還有 " + (flags.size() - endIndex) + " 項）"),
                    false
            );
        }
    }

    private void placeCategoryTab(int slot, LandFlag.Category cat) {
        boolean active = (flagCategory == cat);
        int count = LandFlag.byCategory(cat).size();
        placeIcon(
                slot,
                "cat:" + cat.name(),
                cat.icon(),
                (active ? "&a&l★ " : "&b&l") + cat.displayName() + " (" + count + ")",
                List.of("&7" + cat.description(), active ? "&a✔ 目前分類" : "&e▸ 點擊切換分類"),
                active
        );
    }

    private void setupPlayerSelectView(Claim claim) {
        placeSeparatorRow(-1);

        placeIcon(
                4,
                "info",
                Material.BOOK,
                "&a&l好友與指定玩家權限管理",
                List.of(
                        "&7列出已設定權限的好友與目前在線玩家",
                        "&a▸ 左鍵頭顱：&7詳細編輯個別 Flags",
                        "&e▸ 右鍵頭顱：&7一鍵信任／解除信任好友"
                ),
                false
        );

        List<UUID> candidates = new ArrayList<>();
        for (UUID configured : claim.getPlayerFlagsView().keySet()) {
            if (!configured.equals(claim.owner()) && !candidates.contains(configured)) {
                candidates.add(configured);
            }
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            UUID uid = online.getUniqueId();
            if (!uid.equals(claim.owner()) && !candidates.contains(uid)) {
                candidates.add(uid);
            }
        }

        if (candidates.isEmpty()) {
            placeIcon(
                    31,
                    "empty-players",
                    Material.OAK_SIGN,
                    "&7目前沒有其他在線或已設定的玩家",
                    List.of("&7點擊下方「手動輸入玩家名稱」即可新增離線好友"),
                    false
            );
        } else {
            int slot = 18;
            for (UUID uid : candidates) {
                if (slot >= 45) {
                    break;
                }
                String name = resolvePlayerName(uid);
                boolean online = Bukkit.getPlayer(uid) != null;
                boolean trusted = isTrustedFriend(claim, uid);
                int overrideCount = claim.getPlayerFlagsView().getOrDefault(uid, Map.of()).size();

                List<String> lore = new ArrayList<>();
                lore.add("&7在線狀態：" + (online ? "&a● 在線" : "&7● 離線"));
                lore.add("&7信任狀態：" + (trusted ? "&a★ 已信任好友" : "&7一般訪客（自訂 " + overrideCount + " 項）"));
                lore.add("");
                lore.add("&a▸ 左鍵點擊：&7編輯此玩家的詳細 Flags");
                lore.add(trusted ? "&c▸ 右鍵點擊：&7一鍵解除好友信任" : "&e▸ 右鍵點擊：&7一鍵信任此好友");

                placeSkullIcon(
                        slot++,
                        "target:" + uid,
                        uid,
                        (trusted ? "&a&l★ " : "&f&l") + name + (online ? " &a[在線]" : " &7[離線]"),
                        lore,
                        trusted || overrideCount > 0
                );
            }
        }

        placeIcon(
                47,
                "add-player-by-name",
                Material.ANVIL,
                "&b&l手動輸入玩家名稱",
                List.of("&7透過聊天室輸入好友 ID（支援離線玩家）", "&e▸ 點擊輸入名稱"),
                false
        );

        placeIcon(49, "back-overview", Material.ARROW, "&7&l返回領地總覽", List.of(), false);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }
        Player player = (Player) event.getWhoClicked();
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;

        if ("back-land".equals(action)) {
            playClickSound(player);
            new LandMenu(plugin, player).open();
            return;
        }
        if (cm == null || claim == null) {
            new LandMenu(plugin, player).open();
            return;
        }

        if (action.startsWith("cat:")) {
            String raw = action.substring("cat:".length());
            LandFlag.Category nextCat = "ALL".equals(raw) ? null : LandFlag.Category.valueOf(raw);
            playClickSound(player);
            new LandDetailMenu(plugin, player, claimId, mode, targetPlayerUuid, nextCat).open();
            return;
        }

        if (action.startsWith("flag-page:")) {
            try {
                int nextPage = Integer.parseInt(action.substring("flag-page:".length()));
                playClickSound(player);
                new LandDetailMenu(plugin, player, claimId, mode, targetPlayerUuid, flagCategory, nextPage).open();
            } catch (NumberFormatException ignored) {
            }
            return;
        }

        if (action.startsWith("flag:")) {
            if (!cm.flagResolver().canManageClaim(player, claim)) {
                playErrorSound(player);
                sendResult(plugin, player, ServiceResult.noPermission());
                return;
            }
            try {
                LandFlag flag = LandFlag.valueOf(action.substring("flag:".length()));
                FlagState current = (targetPlayerUuid == null)
                        ? claim.getClaimFlag(flag)
                        : claim.getPlayerFlag(targetPlayerUuid, flag);
                FlagState next = nextState(current);
                if (targetPlayerUuid == null) {
                    claim.setClaimFlag(flag, next);
                } else {
                    claim.setPlayerFlag(targetPlayerUuid, flag, next);
                }
                cm.markDirty();
                cm.saveAsync();
                playClickSound(player);
                new LandDetailMenu(plugin, player, claimId, mode, targetPlayerUuid, flagCategory, flagPage).open();
            } catch (IllegalArgumentException ignored) {
            }
            return;
        }

        if (action.startsWith("target:")) {
            try {
                UUID targetUid = UUID.fromString(action.substring("target:".length()));
                if (event.isRightClick()) {
                    if (!cm.flagResolver().canManageClaim(player, claim)) {
                        playErrorSound(player);
                        sendResult(plugin, player, ServiceResult.noPermission());
                        return;
                    }
                    boolean nowTrusted = toggleTrustedFriend(cm, claim, targetUid);
                    playToggleSound(player, nowTrusted);
                    String targetName = resolvePlayerName(targetUid);
                    sendConfigMessage(
                            plugin,
                            player,
                            nowTrusted ? "messages.land-friend-trusted" : "messages.land-friend-untrusted",
                            nowTrusted
                                    ? "&a已一鍵信任好友 &f" + targetName + " &a（開放建築、箱子、互動與黏液科技機器權限）。"
                                    : "&e已解除好友 &f" + targetName + " &e的快捷信任權限。"
                    );
                    new LandDetailMenu(plugin, player, claimId, ViewMode.PLAYER_SELECT, null, null).open();
                } else {
                    playClickSound(player);
                    new LandDetailMenu(plugin, player, claimId, ViewMode.PLAYER_FLAGS, targetUid, null).open();
                }
            } catch (IllegalArgumentException ignored) {
            }
            return;
        }

        switch (action) {
            case "set-spawn" -> {
                playClickSound(player);
                String oldCoords = claim.hasSpawn()
                        ? formatWorldDisplay(plugin, claim.spawnWorld(), true) + " (" + (int) claim.spawnX() + ", " + (int) claim.spawnY() + ", " + (int) claim.spawnZ() + ")"
                        : "預設領地中心";
                new GenericRelocateConfirmMenu(
                        plugin,
                        player,
                        "領地傳送點：" + claim.name(),
                        oldCoords,
                        () -> {
                            Claim latest = cm.getClaimById(claimId);
                            if (latest != null) {
                                ServiceResult res = cm.setClaimSpawn(player, latest, player.getLocation());
                                sendResult(plugin, player, res);
                            }
                            new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open();
                        },
                        () -> new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open()
                ).open();
            }
            case "open-guestbook" -> {
                playClickSound(player);
                new LandGuestbookMenu(plugin, player, claimId,
                        () -> new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open()).open();
            }
            case "change-icon" -> {
                playClickSound(player);
                new GenericIconPickerMenu(
                        plugin,
                        player,
                        claim.name(),
                        "恢復預設領地圖示",
                        mat -> {
                            Claim latest = cm.getClaimById(claimId);
                            if (latest != null) {
                                sendResult(plugin, player, cm.setClaimIcon(player, latest, mat));
                            }
                            new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open();
                        },
                        () -> new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open()
                ).open();
            }
            case "cycle-claim-music" -> {
                if (!cm.flagResolver().canManageClaim(player, claim)) {
                    playErrorSound(player);
                    sendResult(plugin, player, ServiceResult.noPermission());
                    return;
                }
                var musicMod = plugin.getMusicModule();
                if (musicMod == null || !musicMod.isEnabled()) {
                    playErrorSound(player);
                    return;
                }
                if (event.isRightClick()) {
                    claim.setMusicTrackId(null);
                    player.sendMessage(colorizeItemText("&7[領地音樂] 已關閉領地「&f" + claim.name() + "&7」的背景音樂。"));
                } else {
                    var list = new ArrayList<>(musicMod.getLibrary().all());
                    if (list.isEmpty()) {
                        claim.setMusicTrackId(null);
                    } else {
                        String curId = claim.musicTrackId();
                        String nextId = list.get(0).id();
                        if (curId != null) {
                            for (int i = 0; i < list.size(); i++) {
                                if (list.get(i).id().equalsIgnoreCase(curId)) {
                                    nextId = (i + 1 < list.size()) ? list.get(i + 1).id() : null;
                                    break;
                                }
                            }
                        }
                        claim.setMusicTrackId(nextId);
                        if (nextId != null) {
                            var picked = musicMod.getLibrary().get(nextId);
                            player.sendMessage(colorizeItemText("&d[領地音樂] &a已設定領地「&f" + claim.name()
                                    + "&a」BGM：" + (picked != null ? picked.title() : nextId)));
                        } else {
                            player.sendMessage(colorizeItemText("&7[領地音樂] 已關閉領地「&f" + claim.name() + "&7」的背景音樂。"));
                        }
                    }
                }
                cm.markDirty();
                cm.saveAsync();
                musicMod.getCoordinator().refreshPlayer(player, true);
                playClickSound(player);
                new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open();
            }
            case "preset-next" -> {
                com.kubryan.sfutilitybridge.land.LandFlagPreset preset;
                if (event.isShiftClick()) {
                    preset = event.isRightClick()
                            ? com.kubryan.sfutilitybridge.land.LandFlagPreset.AFK_SAFE_ZONE
                            : com.kubryan.sfutilitybridge.land.LandFlagPreset.COOP_BASE;
                } else {
                    preset = event.isRightClick()
                            ? com.kubryan.sfutilitybridge.land.LandFlagPreset.PUBLIC_SHOP
                            : com.kubryan.sfutilitybridge.land.LandFlagPreset.PRIVATE_HOME;
                }
                ServiceResult res = cm.applyPreset(player, claim, preset);
                sendResult(plugin, player, res);
                if (res.status() == ServiceResult.Status.SUCCESS) playSuccessSound(player); else playErrorSound(player);
                new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open();
            }
            case "msg-config" -> {
                if (event.isRightClick()) {
                    playClickSound(player);
                    boolean isEnter = !event.isShiftClick();
                    String promptKey = isEnter ? "messages.land-input-enter-msg" : "messages.land-input-leave-msg";
                    String promptText = isEnter
                            ? "&a[領地] &f請輸入進入歡迎訊息（支援色碼與 %player%/%claim%/%owner%，輸入 clear 清除）："
                            : "&a[領地] &f請輸入離開提示訊息（支援色碼與 %player%/%claim%/%owner%，輸入 clear 清除）：";
                    plugin.getChatInputManager().requestInput(
                            player,
                            promptKey,
                            promptText,
                            input -> {
                                Claim latest = cm.getClaimById(claimId);
                                if (latest != null) {
                                    sendResult(plugin, player, cm.setClaimMessage(player, latest, isEnter, input));
                                    playSuccessSound(player);
                                }
                                new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open();
                            },
                            () -> new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open()
                    );
                } else {
                    Claim.MessageChannel next = claim.messageChannel().next();
                    ServiceResult res = cm.setClaimMessageChannel(player, claim, next);
                    sendResult(plugin, player, res);
                    playClickSound(player);
                    new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open();
                }
            }
            case "toggle-public" -> {
                ServiceResult res = cm.setClaimPublic(player, claim, !claim.isPublic(), null);
                sendResult(plugin, player, res);
                playToggleSound(player, claim.isPublic());
                new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open();
            }
            case "toggle-squad-access" -> {
                var sqModule = plugin.getSquadModule();
                if (sqModule == null || !sqModule.getManager().isModuleIntegrationEnabled(
                        com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND)) {
                    playErrorSound(player);
                    player.sendMessage(colorizeItemText("&e統一小隊領地整合目前尚未啟用。"));
                    return;
                }
                var sqMgr = sqModule.getManager();
                String resId = claimId.toString();
                String current = sqMgr.getOwnLinkGrantLevel(
                        com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND, resId, player.getUniqueId()).orElse(null);
                ServiceResult res;
                if (current == null) {
                    res = sqMgr.bindResource(player.getUniqueId(),
                            com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND, resId,
                            com.kubryan.sfutilitybridge.squad.SquadModels.GRANT_TRUST);
                } else if (com.kubryan.sfutilitybridge.squad.SquadModels.GRANT_TRUST.equalsIgnoreCase(current)) {
                    res = sqMgr.bindResource(player.getUniqueId(),
                            com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND, resId,
                            com.kubryan.sfutilitybridge.squad.SquadModels.GRANT_COOP);
                } else {
                    res = sqMgr.unlinkResource(player.getUniqueId(),
                            com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND, resId);
                }
                playResultSound(player, res.status());
                com.kubryan.sfutilitybridge.squad.SquadCommand.sendResult(player, res);
                new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open();
            }
            case "toggle-trust" -> {
                if (targetPlayerUuid == null) {
                    return;
                }
                if (!cm.flagResolver().canManageClaim(player, claim)) {
                    playErrorSound(player);
                    sendResult(plugin, player, ServiceResult.noPermission());
                    return;
                }
                boolean nowTrusted = toggleTrustedFriend(cm, claim, targetPlayerUuid);
                playToggleSound(player, nowTrusted);
                String targetName = resolvePlayerName(targetPlayerUuid);
                sendConfigMessage(
                        plugin,
                        player,
                        nowTrusted ? "messages.land-friend-trusted" : "messages.land-friend-untrusted",
                        nowTrusted
                                ? "&a已一鍵信任好友 &f" + targetName + " &a（開放建築、箱子、互動與黏液科技機器權限）。"
                                : "&e已解除好友 &f" + targetName + " &e的快捷信任權限。"
                );
                new LandDetailMenu(plugin, player, claimId, ViewMode.PLAYER_FLAGS, targetPlayerUuid, flagCategory, flagPage).open();
            }
            case "reset-flags" -> {
                if (!cm.flagResolver().canManageClaim(player, claim)) {
                    playErrorSound(player);
                    sendResult(plugin, player, ServiceResult.noPermission());
                    return;
                }
                for (LandFlag flag : LandFlag.values()) {
                    if (targetPlayerUuid == null) {
                        claim.setClaimFlag(flag, FlagState.INHERIT);
                    } else {
                        claim.setPlayerFlag(targetPlayerUuid, flag, FlagState.INHERIT);
                    }
                }
                cm.markDirty();
                cm.saveAsync();
                playSuccessSound(player);
                new LandDetailMenu(plugin, player, claimId, mode, targetPlayerUuid, flagCategory, flagPage).open();
            }
            case "add-player-by-name" -> {
                if (!cm.flagResolver().canManageClaim(player, claim)) {
                    playErrorSound(player);
                    sendResult(plugin, player, ServiceResult.noPermission());
                    return;
                }
                playClickSound(player);
                handleAddPlayerByName(player, claim);
            }
            case "show-boundary" -> {
                if (plugin.getBoundaryDisplayManager() != null) {
                    plugin.getBoundaryDisplayManager().showClaim(player, claim);
                }
                playSuccessSound(player);
                sendConfigMessage(plugin, player, "messages.land-boundary-shown",
                        "&a已顯示領地 &f" + claim.name() + " &a的粒子邊界。");
                player.closeInventory();
            }
            case "teleport" -> {
                Location target = cm.resolveTeleportLocation(claim);
                if (target == null) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.land-world-unloaded", "&c該領地所在世界目前未載入。");
                    return;
                }
                HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
                if (animManager != null && animManager.isAnimationEnabledFor(player)) {
                    executeServiceAction(
                            player,
                            null,
                            () -> animManager.startTeleport(
                                    player,
                                    HomeTeleportAnimationSession.TeleportKind.LAND,
                                    claim.name(),
                                    target,
                                    null
                            ),
                            true
                    );
                    return;
                }
                playSuccessSound(player);
                player.closeInventory();
                player.teleportAsync(target);
            }
            case "open-expand" -> {
                playClickSound(player);
                new LandDetailMenu(plugin, player, claimId, ViewMode.EXPAND, null, null).open();
            }
            case "expand-custom" -> {
                if (!cm.flagResolver().canExpandClaim(player, claim)) {
                    playErrorSound(player);
                    sendResult(plugin, player, ServiceResult.noPermission());
                    return;
                }
                playClickSound(player);
                ClaimManager.ExpandDirection facing = ClaimManager.ExpandDirection.fromPlayerFacing(player);
                plugin.getChatInputManager().requestInput(
                        player,
                        "messages.land-expand-prompt",
                        "&e請在聊天室輸入要往 &f" + facing.displayName() + " &e擴充的格數（1～500，輸入 &fcancel &e取消）：",
                        input -> {
                            int amount;
                            try {
                                amount = Integer.parseInt(input.trim());
                            } catch (NumberFormatException ex) {
                                playErrorSound(player);
                                sendConfigMessage(plugin, player, "messages.land-expand-invalid-amount", "&c請輸入有效的正整數格數（1～500）。");
                                return;
                            }
                            ServiceResult res = cm.expandClaim(player, claimId, facing, amount);
                            if (res.status() == ServiceResult.Status.SUCCESS) {
                                playSuccessSound(player);
                            } else {
                                playErrorSound(player);
                            }
                            sendResult(plugin, player, res);
                            new LandDetailMenu(plugin, player, claimId, ViewMode.EXPAND, null, null).open();
                        },
                        () -> new LandDetailMenu(plugin, player, claimId, ViewMode.EXPAND, null, null).open()
                );
            }
            case "rename-claim" -> {
                if (!cm.flagResolver().canManageClaim(player, claim)) {
                    playErrorSound(player);
                    sendResult(plugin, player, ServiceResult.noPermission());
                    return;
                }
                playClickSound(player);
                handleRenameClaim(player, cm, claim);
            }
            case "open-claim-flags" -> {
                playClickSound(player);
                new LandDetailMenu(plugin, player, claimId, ViewMode.CLAIM_FLAGS, null, null).open();
            }
            case "open-player-select" -> {
                playClickSound(player);
                new LandDetailMenu(plugin, player, claimId, ViewMode.PLAYER_SELECT, null, null).open();
            }
            case "back-overview" -> {
                playClickSound(player);
                new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open();
            }
            case "delete-claim" -> {
                if (!confirmDelete) {
                    confirmDelete = true;
                    playClickSound(player);
                    open();
                    return;
                }
                ServiceResult res = cm.deleteClaim(player, claimId);
                playResultSound(player, res.status());
                sendResult(plugin, player, res);
                new LandMenu(plugin, player).open();
            }
            default -> {
                if (action.startsWith("expand:") || action.startsWith("contract:")) {
                    boolean expand = action.startsWith("expand:");
                    String[] parts = action.split(":");
                    if (parts.length == 3) {
                        ClaimManager.ExpandDirection dir = "all".equalsIgnoreCase(parts[1])
                                ? ClaimManager.ExpandDirection.ALL
                                : ClaimManager.ExpandDirection.fromPlayerFacing(player);
                        int amount = Integer.parseInt(parts[2]);
                        ServiceResult res = expand
                                ? cm.expandClaim(player, claimId, dir, amount)
                                : cm.contractClaim(player, claimId, dir, amount);
                        if (res.status() == ServiceResult.Status.SUCCESS) {
                            playSuccessSound(player);
                        } else {
                            playErrorSound(player);
                        }
                        sendResult(plugin, player, res);
                        new LandDetailMenu(plugin, player, claimId, ViewMode.EXPAND, null, null).open();
                    }
                }
            }
        }
    }

    private void handleAddPlayerByName(Player player, Claim claim) {
        plugin.getChatInputManager().requestInput(
                player,
                "messages.land-input-player",
                "&e請輸入要設定權限的玩家名稱（輸入 &fcancel &e或 &f取消 &e以中止）：",
                input -> {
                    String trimmed = (input == null) ? "" : input.trim();
                    Player online = Bukkit.getPlayerExact(trimmed);
                    OfflinePlayer target = (online != null) ? online : Bukkit.getOfflinePlayer(trimmed);
                    if (target == null || (!target.isOnline() && !target.hasPlayedBefore())) {
                        playErrorSound(player);
                        sendConfigMessage(plugin, player, "messages.land-player-not-found", "&c找不到該玩家紀錄。");
                        if (player.isOnline()) {
                            new LandDetailMenu(plugin, player, claimId, ViewMode.PLAYER_SELECT, null, null).open();
                        }
                        return;
                    }
                    if (target.getUniqueId().equals(claim.owner())) {
                        playErrorSound(player);
                        sendConfigMessage(plugin, player, "messages.land-cannot-target-owner", "&e領地擁有者已擁有全部權限，無需另外設定。");
                        if (player.isOnline()) {
                            new LandDetailMenu(plugin, player, claimId, ViewMode.PLAYER_SELECT, null, null).open();
                        }
                        return;
                    }
                    if (player.isOnline()) {
                        new LandDetailMenu(plugin, player, claimId, ViewMode.PLAYER_FLAGS, target.getUniqueId(), null).open();
                    }
                },
                () -> {
                    if (player.isOnline()) {
                        new LandDetailMenu(plugin, player, claimId, ViewMode.PLAYER_SELECT, null, null).open();
                    }
                }
        );
    }

    private void handleRenameClaim(Player player, ClaimManager cm, Claim claim) {
        plugin.getChatInputManager().requestInput(
                player,
                "messages.land-input-rename",
                "&e請輸入領地 &f" + claim.name() + " &e的新名稱（限 1~16 字元，輸入 &fcancel &e或 &f取消 &e以中止）：",
                input -> {
                    ServiceResult result = cm.renameClaim(player, claimId, input);
                    playResultSound(player, result.status());
                    sendResult(plugin, player, result);
                    if (player.isOnline()) {
                        new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open();
                    }
                },
                () -> {
                    if (player.isOnline()) {
                        new LandDetailMenu(plugin, player, claimId, ViewMode.OVERVIEW, null, null).open();
                    }
                }
        );
    }

    public static boolean isTrustedFriend(Claim claim, UUID playerUuid) {
        for (LandFlag flag : LandFlag.TRUSTED_FRIEND_FLAGS) {
            if (claim.getPlayerFlag(playerUuid, flag) != FlagState.ALLOW) {
                return false;
            }
        }
        return true;
    }

    public static boolean toggleTrustedFriend(ClaimManager cm, Claim claim, UUID playerUuid) {
        boolean currentlyTrusted = isTrustedFriend(claim, playerUuid);
        FlagState nextState = currentlyTrusted ? FlagState.INHERIT : FlagState.ALLOW;
        for (LandFlag flag : LandFlag.TRUSTED_FRIEND_FLAGS) {
            claim.setPlayerFlag(playerUuid, flag, nextState);
        }
        cm.markDirty();
        cm.saveAsync();
        return !currentlyTrusted;
    }

    private static FlagState nextState(FlagState current) {
        return switch (current) {
            case INHERIT -> FlagState.ALLOW;
            case ALLOW -> FlagState.DENY;
            case DENY -> FlagState.INHERIT;
        };
    }

    private static String resolvePlayerName(UUID uuid) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
        String name = op.getName();
        return (name != null && !name.isBlank()) ? name : uuid.toString().substring(0, 8);
    }

    private void placeSeparatorRow(int activeIndicatorSlot) {
        ItemStack darkPane = createPlainPane(Material.BLACK_STAINED_GLASS_PANE, " ");
        ItemStack activePane = createPlainPane(Material.LIME_STAINED_GLASS_PANE, "&a▲ 目前分類");
        for (int s = 9; s <= 17; s++) {
            getInventory().setItem(s, (s == activeIndicatorSlot) ? activePane : darkPane);
        }
    }

    private static ItemStack createPlainPane(Material material, String name) {
        ItemStack pane = new ItemStack(material);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private void placeSkullIcon(
            int slot,
            String actionKey,
            UUID targetUuid,
            String name,
            List<String> loreLines,
            boolean glint
    ) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            Player online = Bukkit.getPlayer(targetUuid);
            if (online != null) {
                meta.setPlayerProfile(online.getPlayerProfile());
            } else {
                meta.setOwningPlayer(Bukkit.getOfflinePlayer(targetUuid));
            }
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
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
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        getInventory().setItem(slot, item);
        slotActions.put(slot, actionKey);
    }
}
