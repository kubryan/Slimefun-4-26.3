package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.chop.TreeChopManager;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkRepository;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.harvest.RightClickHarvestManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.HomeMenu;
import com.kubryan.sfutilitybridge.gui.LandDetailMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.gui.QuestMenu;
import com.kubryan.sfutilitybridge.durability.HeadEquipGuardManager;
import com.kubryan.sfutilitybridge.land.*;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuide;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuideMode;
import com.kubryan.sfutilitybridge.gui.ResearchMenu;
import com.kubryan.sfutilitybridge.gui.ScoreboardSettingsMenu;
import com.kubryan.sfutilitybridge.hud.ScoreboardModule;
import com.kubryan.sfutilitybridge.gui.AutoSortMenu;
import com.kubryan.sfutilitybridge.sort.AutoSortManager;
import com.kubryan.sfutilitybridge.sort.SortCategory;
import com.kubryan.sfutilitybridge.gui.TeleportMenu;
import com.kubryan.sfutilitybridge.gui.TrashFilterMenu;
import com.kubryan.sfutilitybridge.gui.WarpMenu;
import com.kubryan.sfutilitybridge.gui.WaypointMenu;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.mining.VeinMinerManager;
import com.kubryan.sfutilitybridge.quest.QuestManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import com.kubryan.sfutilitybridge.restock.AutoRestockManager;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.TeleportService;
import com.kubryan.sfutilitybridge.service.WarpService;
import com.kubryan.sfutilitybridge.slimefun.MultiblockBatchListener;
import com.kubryan.sfutilitybridge.system.AutoRestartManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialModels;
import com.kubryan.sfutilitybridge.tutorial.TutorialProgressManager;
import com.kubryan.sfutilitybridge.planner.MaterialKey;
import com.kubryan.sfutilitybridge.planner.MaterialPlannerManager;
import com.kubryan.sfutilitybridge.planner.PlannerModels;
import com.kubryan.sfutilitybridge.planner.RecipeCalculator;
import com.kubryan.sfutilitybridge.debugstick.DebugStickManager;
import com.kubryan.sfutilitybridge.debugstick.DebugStickProperty;
import com.kubryan.sfutilitybridge.backpack.BackpackQuickService;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import com.kubryan.sfutilitybridge.xp.XpBankManager;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * 領地管理原生表單（總覽、詳情、擴充縮減、成員選擇、旗標設定）。
 */
final class BedrockLandForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;
    private final BedrockFormManager manager;

    BedrockLandForms(BedrockFormSupport support, BedrockFormManager manager) {
        this.plugin = support.getPlugin();
        this.support = support;
        this.manager = manager;
    }

    boolean openLandForm(Player player) {
        ClaimManager cm = plugin.getClaimManager();
        SelectionManager sm = plugin.getSelectionManager();
        if (cm == null || sm == null || !cm.settings().isEnabled() || !support.isAvailableFor(player)) {
            return false;
        }

        UUID uuid = player.getUniqueId();
        PlayerLandProfile profile = cm.getOrCreateProfile(uuid);
        long maxArea = cm.getMaxAllowedArea(uuid);
        long usedArea = cm.getUsedArea(uuid);
        long remainArea = cm.getRemainingArea(uuid);
        long totalMin = profile.activePlaytimeSeconds() / 60L;
        List<Claim> claims = cm.getPlayerClaims(uuid);
        List<Claim> sharedClaims = cm.getSharedClaimsFor(player);
        List<Claim> publicClaims = cm.getPublicClaimsFor(player);
        SelectionManager.SelectionPoint first = sm.getFirstPoint(uuid);
        Claim standingClaim = cm.getClaimAt(player.getLocation());

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        // 腳下領地速查
        if (standingClaim != null) {
            boolean canManage = cm.flagResolver().canManageClaim(player, standingClaim);
            boolean canExpand = cm.flagResolver().canExpandClaim(player, standingClaim);
            String ownerName = Optional.ofNullable(Bukkit.getOfflinePlayer(standingClaim.owner()).getName()).orElse("玩家");
            String actionHint = canManage
                    ? "點擊直接進入此領地管理"
                    : (canExpand ? "點擊使用個人額度協助擴充此領地" : "點擊顯示此領地粒子邊界");
            buttons.add("§b§l[腳下] " + BedrockFormSupport.toBedrockSafeText(standingClaim.name()) + " §7(" + BedrockFormSupport.toBedrockSafeText(ownerName) + ")§r\n§8" + actionHint);
            actions.add(() -> {
                if (canManage) {
                    support.playClickSound(player);
                    openLandDetailForm(player, standingClaim.id());
                } else if (canExpand) {
                    support.playClickSound(player);
                    openLandExpandForm(player, standingClaim.id());
                } else {
                    if (plugin.getBoundaryDisplayManager() != null) {
                        plugin.getBoundaryDisplayManager().showClaim(player, standingClaim);
                    }
                    support.playSuccessSound(player);
                    BaseMenu.sendConfigMessage(plugin, player, "messages.land-boundary-shown",
                            "&a已顯示領地 &f" + standingClaim.name() + " &a的粒子邊界。");
                }
            });
        }

        if (first == null) {
            buttons.add("§a§l[圈地] 設置領地（設定第一點）§r\n§8以腳下座標設定第一個角落");
        } else {
            Location cur = player.getLocation();
            String preview = "第一點：(" + first.x() + ", " + first.z() + ")";
            if (cur.getWorld() != null && cur.getWorld().getName().equalsIgnoreCase(first.worldName())) {
                long estW = Math.abs(cur.getBlockX() - first.x()) + 1L;
                long estD = Math.abs(cur.getBlockZ() - first.z()) + 1L;
                long estArea = estW * estD;
                preview = "預估 " + estW + "×" + estD + " (" + estArea + " 格 / 剩餘 " + remainArea + ")";
            }
            buttons.add("§2§l[圈地] 設置領地（設定第二點並建立）§r\n§8" + preview);
        }
        actions.add(() -> {
            ServiceResult res = sm.selectAtPlayerFeet(player);
            if (res.status() == ServiceResult.Status.SUCCESS) {
                support.playSuccessSound(player);
            } else {
                support.playErrorSound(player);
            }
            BaseMenu.sendResult(plugin, player, res);
        });

        if (first != null) {
            buttons.add("§c§l[取消] 取消目前選區§r\n§8清除已設定的第一點");
            actions.add(() -> {
                ServiceResult res = sm.cancelSelection(player);
                support.playClickSound(player);
                BaseMenu.sendResult(plugin, player, res);
                openLandForm(player);
            });
        }

        buttons.add("§6§l[工具] 領取專用圈地工具§r\n§8右鍵方塊設定領地兩點");
        actions.add(() -> {
            ServiceResult res = sm.giveSelectionTool(player);
            if (res.status() == ServiceResult.Status.SUCCESS) {
                support.playSuccessSound(player);
            } else {
                support.playErrorSound(player);
            }
            BaseMenu.sendResult(plugin, player, res);
        });

        buttons.add("§d§l[好友領地] 好友／小隊共享領地 §7(" + sharedClaims.size() + " 塊)§r\n§8查看受信任與小隊共居領地並一鍵傳送");
        actions.add(() -> {
            support.playClickSound(player);
            openSharedLandsForm(player);
        });

        buttons.add("§e§l[公開領地] 全服公開領地 §7(" + publicClaims.size() + " 塊)§r\n§8瀏覽公開展示與商店領地並一鍵傳送");
        actions.add(() -> {
            support.playClickSound(player);
            openPublicLandsForm(player);
        });

        for (Claim claim : claims) {
            String worldDisplay = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, claim.worldName(), Bukkit.getWorld(claim.worldName()) != null));
            boolean isHere = standingClaim != null && standingClaim.id().equals(claim.id());
            int friendCount = claim.getPlayerFlagsView().size();
            buttons.add((isHere ? "§a§l[所在] " : "§b§l[領地] ") + BedrockFormSupport.toBedrockSafeText(claim.name())
                    + "§r\n§8" + worldDisplay + " · " + claim.width() + "×" + claim.depth()
                    + " (" + claim.area() + " 格) · 好友 " + friendCount + " 人");
            actions.add(() -> {
                support.playClickSound(player);
                openLandDetailForm(player, claim.id());
            });
        }

        buttons.add("§7返回生存與領地分類");
        actions.add(() -> {
            support.playClickSound(player);
            manager.openCategoryForm(player, MainMenu.Category.SURVIVAL);
        });

        String standingLine = (standingClaim != null)
                ? "§7腳下位置：§a" + BedrockFormSupport.toBedrockSafeText(standingClaim.name())
                : "§7腳下位置：§f荒野（無主地）";
        String content = "§7可領總面積：§e" + maxArea + " §7格 §8| §7已用：§6" + usedArea + " §7格 §8| §7剩餘：§a" + remainArea + " §7格"
                + "\n§7我的領地：§b" + claims.size() + " §7/ §e" + cm.settings().maxClaimsPerPlayer()
                + " §8| §7好友共享：§d" + sharedClaims.size() + " 塊 §8| §7公開：§e" + publicClaims.size() + " 塊"
                + "\n§7有效遊玩：§f" + (totalMin / 60L) + "h " + (totalMin % 60L) + "m §8| " + standingLine;

        return support.sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §a領地管理",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> manager.openCategoryForm(player, MainMenu.Category.SURVIVAL)
        );
    }

    private void openLandDetailForm(Player player, UUID claimId) {
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (cm == null || claim == null || !cm.flagResolver().canManageClaim(player, claim)) {
            if (cm != null && claim != null) {
                support.playErrorSound(player);
                BaseMenu.sendResult(plugin, player, ServiceResult.noPermission());
            }
            openLandForm(player);
            return;
        }

        String worldDisplay = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, claim.worldName(), Bukkit.getWorld(claim.worldName()) != null));
        int friendCount = claim.getPlayerFlagsView().size();
        int customFlagCount = claim.getClaimFlagsView().size();
        ClaimManager.ExpandDirection facing = ClaimManager.ExpandDirection.fromPlayerFacing(player);
        var sqModule = plugin.getSquadModule();
        boolean canToggleSquad = sqModule != null
                && sqModule.getManager().isModuleIntegrationEnabled(com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND)
                && claim.owner().equals(player.getUniqueId());
        String squadStatus = canToggleSquad
                ? sqModule.getManager().getOwnLinkGrantLevel(com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND, claim.id().toString(), player.getUniqueId()).orElse("關閉")
                : "未啟用";
        List<String> buttons = new java.util.ArrayList<>(List.of(
                "§b§l[邊界] 顯示粒子邊界§r\n§8在腳邊與四角顯示領地範圍粒子",
                "§d§l[傳送] 傳送至此領地§r\n§8傳送至自訂傳送點或中心安全高度",
                "§a§l[擴充] 擴充／縮減領地§r\n§8依面朝方向（" + facing.displayName() + "）快速擴充",
                "§e§l[改名] 重新命名領地§r\n§8目前名稱：" + BedrockFormSupport.toBedrockSafeText(claim.name()),
                "§6§l[權限] 整個領地權限 (Flags)§r\n§8已自訂 " + customFlagCount + " 項 · 支援分類瀏覽",
                "§a§l[好友] 好友與指定玩家權限§r\n§8已設定 " + friendCount + " 人 · 支援一鍵信任好友",
                "§3§l[傳送點] 設目前位置為傳送點§r\n§8須站在領地範圍內",
                "§b§l[圖示] 更換領地圖示§r\n§821 種主題圖示或手中物品",
                "§6§l[範本] 一鍵套用權限範本§r\n§8家園／商店／合住／安全掛機房",
                "§a§l[訊息] 進出歡迎／離開訊息§r\n§8頻道：" + claim.messageChannel().label(),
                "§c§l[黑名單] 黑名單與驅離管理§r\n§8目前黑名單：" + claim.getBannedUuidsView().size() + " 人",
                "§c§l[刪除] 刪除此領地§r\n§8刪除後面積將歸還至可用額度"
        ));
        if (canToggleSquad) {
            buttons.add("§b§l[小隊] 小隊存取權限：" + squadStatus + "§r\n§8單擊輪替：關閉 → TRUST → COOP");
        }
        var musicModForLand = plugin.getMusicModule();
        boolean canSetMusic = musicModForLand != null && musicModForLand.isEnabled();
        int musicBtnIdx = canSetMusic ? buttons.size() : -1;
        if (canSetMusic) {
            String curTrackId = claim.musicTrackId();
            var curTrack = (curTrackId != null) ? musicModForLand.getLibrary().get(curTrackId) : null;
            String musicLabel = (curTrack != null) ? BedrockFormSupport.toBedrockSafeText(curTrack.title()) : "關閉";
            buttons.add("§d§l[音樂] 領地背景音樂：" + musicLabel + "§r\n§8進出此領地時自動切換 BGM");
        }
        int guestbookBtnIdx = buttons.size();
        buttons.add("§b§l[留言板] 訪客留言板 §7(" + claim.getGuestbookView().size() + " 則)§r\n§8"
                + (claim.isGuestbookEnabled() ? "開放留言中 · 點擊檢視與管理" : "目前已關閉 · 點擊檢視或重開"));
        buttons.add("§7返回領地清單");

        support.sendSimpleForm(
                player,
                "§8§l領地管理 §7| §a" + BedrockFormSupport.toBedrockSafeText(claim.name()),
                "§7世界：§f" + worldDisplay
                        + "\n§7範圍：§fX(" + claim.minX() + "~" + claim.maxX() + ") Z(" + claim.minZ() + "~" + claim.maxZ() + ")"
                        + "\n§7面積：§e" + claim.area() + " §7格 (" + claim.width() + "×" + claim.depth() + ")",
                buttons,
                idx -> {
                    Claim latest = cm.getClaimById(claimId);
                    if (latest == null || !cm.flagResolver().canManageClaim(player, latest)) {
                        support.playErrorSound(player);
                        openLandForm(player);
                        return;
                    }
                    switch (idx) {
                        case 0 -> {
                            if (plugin.getBoundaryDisplayManager() != null) {
                                plugin.getBoundaryDisplayManager().showClaim(player, latest);
                            }
                            support.playSuccessSound(player);
                            BaseMenu.sendConfigMessage(plugin, player, "messages.land-boundary-shown",
                                    "&a已顯示領地 &f" + latest.name() + " &a的粒子邊界。");
                        }
                        case 1 -> {
                            Location loc = cm.resolveTeleportLocation(latest);
                            if (loc == null) {
                                support.playErrorSound(player);
                                BaseMenu.sendConfigMessage(plugin, player, "messages.land-world-unloaded", "&c該領地所在世界目前未載入。");
                                return;
                            }
                            HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
                            if (animManager != null && animManager.isAnimationEnabledFor(player)) {
                                support.executeServiceAction(
                                        player,
                                        null,
                                        () -> animManager.startTeleport(
                                                player,
                                                HomeTeleportAnimationSession.TeleportKind.LAND,
                                                claim.name(),
                                                loc,
                                                null
                                        )
                                );
                                return;
                            }
                            support.playSuccessSound(player);
                            player.teleportAsync(loc);
                        }
                        case 2 -> {
                            support.playClickSound(player);
                            openLandExpandForm(player, claimId);
                        }
                        case 3 -> {
                            support.playClickSound(player);
                            support.sendCustomInputForm(
                                    player,
                                    "§8§l重新命名領地",
                                    "§f請輸入新的領地名稱 §7（限 1~16 字元，支援中英文）",
                                    "例如：主基地、倉庫",
                                    claim.name(),
                                    input -> {
                                        ServiceResult res = cm.renameClaim(player, claimId, input);
                                        if (res.status() == ServiceResult.Status.SUCCESS) {
                                            support.playSuccessSound(player);
                                        } else {
                                            support.playErrorSound(player);
                                        }
                                        BaseMenu.sendResult(plugin, player, res);
                                        openLandDetailForm(player, claimId);
                                    },
                                    () -> openLandDetailForm(player, claimId)
                            );
                        }
                        case 4 -> {
                            support.playClickSound(player);
                            openLandFlagsForm(player, claimId, null, null);
                        }
                        case 5 -> {
                            support.playClickSound(player);
                            openLandPlayerSelectForm(player, claimId);
                        }
                        case 6 -> {
                            ServiceResult res = cm.setClaimSpawn(player, latest, player.getLocation());
                            BaseMenu.sendResult(plugin, player, res);
                            if (res.status() == ServiceResult.Status.SUCCESS) support.playSuccessSound(player); else support.playErrorSound(player);
                            openLandDetailForm(player, claimId);
                        }
                        case 7 -> support.openIconPickerForm(
                                player,
                                BedrockFormSupport.toBedrockSafeText(latest.name()),
                                mat -> {
                                    Claim cur = cm.getClaimById(claimId);
                                    if (cur != null) {
                                        BaseMenu.sendResult(plugin, player, cm.setClaimIcon(player, cur, mat));
                                    }
                                    openLandDetailForm(player, claimId);
                                },
                                () -> openLandDetailForm(player, claimId)
                        );
                        case 8 -> openLandPresetForm(player, claimId);
                        case 9 -> openLandMessageForm(player, claimId);
                        case 10 -> openLandBanForm(player, claimId);
                        case 11 -> {
                            support.playClickSound(player);
                            support.openConfirmDeleteModal(
                                    player,
                                    "領地",
                                    claim.name(),
                                    () -> {
                                        ServiceResult res = cm.deleteClaim(player, claimId);
                                        if (res.status() == ServiceResult.Status.SUCCESS) {
                                            support.playSuccessSound(player);
                                        } else {
                                            support.playErrorSound(player);
                                        }
                                        BaseMenu.sendResult(plugin, player, res);
                                        openLandForm(player);
                                    },
                                    () -> openLandDetailForm(player, claimId)
                            );
                        }
                        case 12 -> {
                            if (canToggleSquad) {
                                var sqMgr = sqModule.getManager();
                                String resId = claimId.toString();
                                String cur = sqMgr.getOwnLinkGrantLevel(com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND, resId, player.getUniqueId()).orElse(null);
                                ServiceResult res;
                                if (cur == null) {
                                    res = sqMgr.bindResource(player.getUniqueId(), com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND, resId, com.kubryan.sfutilitybridge.squad.SquadModels.GRANT_TRUST);
                                } else if (com.kubryan.sfutilitybridge.squad.SquadModels.GRANT_TRUST.equalsIgnoreCase(cur)) {
                                    res = sqMgr.bindResource(player.getUniqueId(), com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND, resId, com.kubryan.sfutilitybridge.squad.SquadModels.GRANT_COOP);
                                } else {
                                    res = sqMgr.unlinkResource(player.getUniqueId(), com.kubryan.sfutilitybridge.squad.SquadLinkModule.LAND, resId);
                                }
                                if (res.status() == ServiceResult.Status.SUCCESS) support.playSuccessSound(player); else support.playErrorSound(player);
                                com.kubryan.sfutilitybridge.squad.SquadCommand.sendResult(player, res);
                                openLandDetailForm(player, claimId);
                            } else {
                                support.playClickSound(player);
                                openLandForm(player);
                            }
                        }
                        default -> {
                            if (canSetMusic && idx == musicBtnIdx) {
                                support.playClickSound(player);
                                openLandMusicForm(player, claimId);
                            } else if (idx == guestbookBtnIdx) {
                                support.playClickSound(player);
                                openLandGuestbookForm(player, claimId, () -> openLandDetailForm(player, claimId));
                            } else {
                                support.playClickSound(player);
                                openLandForm(player);
                            }
                        }
                    }
                },
                () -> openLandForm(player)
        );
    }

    private void openLandMusicForm(Player player, UUID claimId) {
        ClaimManager cm = plugin.getClaimManager();
        var musicMod = plugin.getMusicModule();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (cm == null || claim == null || musicMod == null || !musicMod.isEnabled()) {
            openLandDetailForm(player, claimId);
            return;
        }
        List<com.kubryan.sfutilitybridge.music.MusicModels.MusicTrack> tracks = new ArrayList<>(musicMod.getLibrary().all());
        List<String> buttons = new ArrayList<>();
        buttons.add("§c關閉領地背景音樂");
        for (var tr : tracks) {
            boolean cur = tr.id().equalsIgnoreCase(claim.musicTrackId());
            buttons.add((cur ? "§a✔ " : "§f") + BedrockFormSupport.toBedrockSafeText(tr.title()));
        }
        buttons.add("§7返回領地管理");
        support.sendSimpleForm(
                player,
                "§d§l領地背景音樂 | " + BedrockFormSupport.toBedrockSafeText(claim.name()),
                "§7選擇進入此領地時自動播放的 BGM（個人手動點歌優先）：",
                buttons,
                idx -> {
                    Claim latest = cm.getClaimById(claimId);
                    if (latest != null && cm.flagResolver().canManageClaim(player, latest)) {
                        if (idx == 0) {
                            latest.setMusicTrackId(null);
                            cm.markDirty();
                            cm.saveAsync();
                            musicMod.getCoordinator().refreshPlayer(player, true);
                            support.playClickSound(player);
                        } else if (idx > 0 && idx <= tracks.size()) {
                            latest.setMusicTrackId(tracks.get(idx - 1).id());
                            cm.markDirty();
                            cm.saveAsync();
                            musicMod.getCoordinator().refreshPlayer(player, true);
                            support.playSuccessSound(player);
                        }
                    }
                    openLandDetailForm(player, claimId);
                },
                () -> openLandDetailForm(player, claimId)
        );
    }

    private void openLandPresetForm(Player player, UUID claimId) {
        ClaimManager cm = plugin.getClaimManager();
        var presets = com.kubryan.sfutilitybridge.land.LandFlagPreset.values();
        List<String> buttons = new ArrayList<>();
        for (var p : presets) {
            buttons.add("§e§l" + p.displayName() + "§r\n§8" + p.description());
        }
        buttons.add("§7返回領地詳情");
        support.sendSimpleForm(
                player,
                "§8§l套用領地權限範本",
                "選擇要套用的預設範本（保留個別好友信任名單）：",
                buttons,
                idx -> {
                    Claim latest = (cm != null) ? cm.getClaimById(claimId) : null;
                    if (latest != null && idx >= 0 && idx < presets.length) {
                        ServiceResult res = cm.applyPreset(player, latest, presets[idx]);
                        BaseMenu.sendResult(plugin, player, res);
                        if (res.status() == ServiceResult.Status.SUCCESS) support.playSuccessSound(player); else support.playErrorSound(player);
                    }
                    openLandDetailForm(player, claimId);
                },
                () -> openLandDetailForm(player, claimId)
        );
    }

    private void openLandMessageForm(Player player, UUID claimId) {
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (claim == null) {
            openLandForm(player);
            return;
        }
        if (!support.hasCustomDropdownSupport()) {
            support.sendCustomInputForm(
                    player,
                    "設定進入歡迎訊息",
                    "支援 %player% / %claim% / %owner%（輸入 clear 清除）",
                    "例如：&a歡迎來到 %claim%！",
                    claim.enterMessage() != null ? claim.enterMessage() : "",
                    raw -> {
                        Claim latest = cm.getClaimById(claimId);
                        if (latest != null) {
                            BaseMenu.sendResult(plugin, player, cm.setClaimMessage(player, latest, true, raw));
                        }
                        openLandDetailForm(player, claimId);
                    },
                    () -> openLandDetailForm(player, claimId)
            );
            return;
        }
        try {
            Object builder = support.newCustomFormBuilder("領地進出訊息設定");
            support.addCustomInput(builder, "進入歡迎訊息（clear 清除）", "&a歡迎來到 %claim%！", claim.enterMessage() != null ? claim.enterMessage() : "");
            support.addCustomInput(builder, "離開訊息（clear 清除）", "&7已離開 %claim%", claim.leaveMessage() != null ? claim.leaveMessage() : "");
            Claim.MessageChannel[] channels = Claim.MessageChannel.values();
            List<String> labels = new ArrayList<>();
            for (Claim.MessageChannel ch : channels) {
                labels.add(ch.label());
            }
            support.addCustomDropdown(builder, "顯示位置", labels, claim.messageChannel().ordinal());
            support.sendCustomForm(
                    player,
                    builder,
                    resp -> {
                        try {
                            String enter = support.readCustomInput(resp, 0);
                            String leave = support.readCustomInput(resp, 1);
                            int chIdx = support.readCustomDropdown(resp, 2);
                            Claim.MessageChannel ch = (chIdx >= 0 && chIdx < channels.length) ? channels[chIdx] : Claim.MessageChannel.ACTIONBAR;
                            Bukkit.getScheduler().runTask(plugin, () -> {
                                Claim latest = cm.getClaimById(claimId);
                                if (latest != null && player.isOnline()) {
                                    cm.setClaimMessage(player, latest, true, enter);
                                    cm.setClaimMessage(player, latest, false, leave);
                                    BaseMenu.sendResult(plugin, player, cm.setClaimMessageChannel(player, latest, ch));
                                }
                                openLandDetailForm(player, claimId);
                            });
                        } catch (Throwable ignored) {
                        }
                    },
                    () -> Bukkit.getScheduler().runTask(plugin, () -> openLandDetailForm(player, claimId))
            );
        } catch (Throwable ignored) {
            openLandDetailForm(player, claimId);
        }
    }

    private void openLandBanForm(Player player, UUID claimId) {
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (claim == null) {
            openLandForm(player);
            return;
        }
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        buttons.add("§c§l+ 新增黑名單玩家");
        actions.add(() -> support.sendCustomInputForm(
                player,
                "新增領地黑名單",
                "玩家 ID",
                "輸入要封鎖的玩家名稱",
                "",
                raw -> {
                    Claim latest = cm.getClaimById(claimId);
                    if (latest != null && raw != null && !raw.isBlank()) {
                        OfflinePlayer target = com.kubryan.sfutilitybridge.input.InputValidator.resolveCachedOfflinePlayer(raw);
                        if (target == null) {
                            BaseMenu.sendConfigMessage(plugin, player, "messages.land-player-not-found", "&c找不到曾上線過的玩家紀錄。");
                        } else {
                            BaseMenu.sendResult(plugin, player, cm.banPlayerFromClaim(player, latest, target));
                        }
                    }
                    openLandBanForm(player, claimId);
                },
                () -> openLandBanForm(player, claimId)
        ));
        for (UUID u : claim.getBannedUuidsView()) {
            org.bukkit.OfflinePlayer off = Bukkit.getOfflinePlayer(u);
            String name = off.getName() != null ? off.getName() : u.toString().substring(0, 8);
            buttons.add("§e移除：" + name);
            actions.add(() -> {
                Claim latest = cm.getClaimById(claimId);
                if (latest != null) {
                    BaseMenu.sendResult(plugin, player, cm.unbanPlayerFromClaim(player, latest, u, name));
                }
                openLandBanForm(player, claimId);
            });
        }
        buttons.add("§7返回領地詳情");
        actions.add(() -> openLandDetailForm(player, claimId));
        support.sendSimpleForm(
                player,
                "§c領地黑名單管理",
                "領地「" + BedrockFormSupport.toBedrockSafeText(claim.name()) + "」目前的封鎖名單：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openLandDetailForm(player, claimId)
        );
    }
    private void openLandExpandForm(Player player, UUID claimId) {
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (cm == null || claim == null) {
            openLandForm(player);
            return;
        }
        ClaimManager.ExpandDirection facing = ClaimManager.ExpandDirection.fromPlayerFacing(player);
        long myRemaining = cm.getRemainingArea(player.getUniqueId());
        boolean isFriend = !player.getUniqueId().equals(claim.owner());
        long myContrib = claim.getContribution(player.getUniqueId());
        boolean canManage = cm.flagResolver().canManageClaim(player, claim);
        List<String> buttons = List.of(
                "§a§l[+5 格] 往面向方向擴充 5 格§r\n§8方向：" + facing.displayName(),
                "§2§l[+10 格] 往面向方向擴充 10 格§r\n§8方向：" + facing.displayName(),
                "§b§l[+20 格] 往面向方向擴充 20 格§r\n§8方向：" + facing.displayName(),
                "§6§l[四面 +5] 東西南北各擴充 5 格§r\n§8同時向外擴張四個邊界",
                "§e§l[自訂] 手動輸入擴充格數§r\n§8往 " + facing.displayName() + " 擴充自訂格數",
                "§c§l[-5 格] 從面向方向縮減 5 格§r\n§8縮減範圍並歸還領地額度",
                canManage ? "§7返回領地詳細管理" : "§7返回領地清單"
        );
        support.sendSimpleForm(
                player,
                "§8§l領地擴充 §7| §a" + BedrockFormSupport.toBedrockSafeText(claim.name()),
                "§7目前尺寸：§e" + claim.width() + "×" + claim.depth() + " §7(" + claim.area() + " 格)"
                        + "\n§7你的剩餘額度：§b" + myRemaining + " §7格" + (isFriend ? " §d(扣除你的額度)" : "")
                        + (isFriend ? "\n§7你已贊助此領地：§d" + myContrib + " §7格" : "")
                        + "\n§7目前面向：§e" + facing.displayName(),
                buttons,
                idx -> {
                    switch (idx) {
                        case 0 -> applyBedrockLandResize(player, cm, claimId, facing, 5, true);
                        case 1 -> applyBedrockLandResize(player, cm, claimId, facing, 10, true);
                        case 2 -> applyBedrockLandResize(player, cm, claimId, facing, 20, true);
                        case 3 -> applyBedrockLandResize(player, cm, claimId, ClaimManager.ExpandDirection.ALL, 5, true);
                        case 4 -> support.sendCustomInputForm(
                                player,
                                "§8§l自訂領地擴充",
                                "§f請輸入要往 §e" + facing.displayName() + " §f擴充的格數（1～500）",
                                "例如：15",
                                "10",
                                input -> {
                                    int amt;
                                    try {
                                        amt = Integer.parseInt(input.trim());
                                    } catch (NumberFormatException ex) {
                                        support.playErrorSound(player);
                                        BaseMenu.sendConfigMessage(plugin, player, "messages.land-expand-invalid-amount", "&c請輸入有效的正整數格數（1～500）。");
                                        openLandExpandForm(player, claimId);
                                        return;
                                    }
                                    applyBedrockLandResize(player, cm, claimId, facing, amt, true);
                                },
                                () -> openLandExpandForm(player, claimId)
                        );
                        case 5 -> applyBedrockLandResize(player, cm, claimId, facing, 5, false);
                        default -> {
                            support.playClickSound(player);
                            Claim latest = cm.getClaimById(claimId);
                            if (latest != null && cm.flagResolver().canManageClaim(player, latest)) {
                                openLandDetailForm(player, claimId);
                            } else {
                                openLandForm(player);
                            }
                        }
                    }
                },
                () -> {
                    Claim latest = cm.getClaimById(claimId);
                    if (latest != null && cm.flagResolver().canManageClaim(player, latest)) {
                        openLandDetailForm(player, claimId);
                    } else {
                        openLandForm(player);
                    }
                }
        );
    }

    private void applyBedrockLandResize(
            Player player,
            ClaimManager cm,
            UUID claimId,
            ClaimManager.ExpandDirection dir,
            int amount,
            boolean expand
    ) {
        ServiceResult res = expand
                ? cm.expandClaim(player, claimId, dir, amount)
                : cm.contractClaim(player, claimId, dir, amount);
        if (res.status() == ServiceResult.Status.SUCCESS) {
            support.playSuccessSound(player);
        } else {
            support.playErrorSound(player);
        }
        BaseMenu.sendResult(plugin, player, res);
        openLandExpandForm(player, claimId);
    }

    private void openLandPlayerSelectForm(Player player, UUID claimId) {
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (cm == null || claim == null) {
            openLandForm(player);
            return;
        }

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

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§b§l[輸入] 手動輸入玩家名稱§r\n§8可新增離線好友的領地權限");
        actions.add(() -> {
            support.playClickSound(player);
            support.sendCustomInputForm(
                    player,
                    "§8§l指定玩家領地權限",
                    "§f請輸入目標玩家名稱：",
                    "例如：Steve 或 .BedrockName",
                    "",
                    input -> {
                        String name = (input == null) ? "" : input.trim();
                        OfflinePlayer target = com.kubryan.sfutilitybridge.input.InputValidator.resolveCachedOfflinePlayer(name);
                        if (target == null || (!target.isOnline() && !target.hasPlayedBefore())) {
                            support.playErrorSound(player);
                            BaseMenu.sendConfigMessage(plugin, player, "messages.land-player-not-found", "&c找不到該玩家紀錄。");
                            openLandPlayerSelectForm(player, claimId);
                            return;
                        }
                        if (target.getUniqueId().equals(claim.owner())) {
                            support.playErrorSound(player);
                            BaseMenu.sendConfigMessage(plugin, player, "messages.land-cannot-target-owner", "&e領地擁有者已擁有全部權限，無需另外設定。");
                            openLandPlayerSelectForm(player, claimId);
                            return;
                        }
                        openLandFlagsForm(player, claimId, target.getUniqueId(), null);
                    },
                    () -> openLandPlayerSelectForm(player, claimId)
            );
        });

        for (UUID uid : candidates) {
            String name = BedrockFormSupport.toBedrockSafeText(Optional.ofNullable(Bukkit.getOfflinePlayer(uid).getName()).orElse(uid.toString().substring(0, 8)));
            boolean online = Bukkit.getPlayer(uid) != null;
            boolean trusted = LandDetailMenu.isTrustedFriend(claim, uid);
            int overrides = claim.getPlayerFlagsView().getOrDefault(uid, java.util.Map.of()).size();
            String badge = trusted ? "§a[已信任]" : (online ? "§f[在線]" : "§7[離線]");
            buttons.add(badge + " §f§l" + name + "§r\n§8自訂權限 " + overrides + " 項 · 點擊一鍵信任或編輯");
            actions.add(() -> {
                support.playClickSound(player);
                openLandFlagsForm(player, claimId, uid, null);
            });
        }

        buttons.add("§7返回領地詳細");
        actions.add(() -> {
            support.playClickSound(player);
            openLandDetailForm(player, claimId);
        });

        support.sendSimpleForm(
                player,
                "§8§l好友與玩家權限 §7| §a" + BedrockFormSupport.toBedrockSafeText(claim.name()),
                "§7請選擇要設定權限的玩家（支援一鍵信任好友或細項調整）：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openLandDetailForm(player, claimId)
        );
    }

    private void openLandFlagsForm(Player player, UUID claimId, UUID targetUuid, LandFlag.Category category) {
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (cm == null || claim == null || !cm.flagResolver().canManageClaim(player, claim)) {
            openLandForm(player);
            return;
        }

        LandFlag.Category nextCategory = switch (category) {
            case null -> LandFlag.Category.PLAYER;
            case PLAYER -> LandFlag.Category.ENVIRONMENT;
            case ENVIRONMENT -> LandFlag.Category.SLIMEFUN;
            case SLIMEFUN -> null;
        };
        String catLabel = (category == null) ? "全部權限" : category.displayName();
        String nextCatLabel = (nextCategory == null) ? "全部權限" : nextCategory.displayName();

        List<LandFlag> flags = LandFlag.byCategory(category);
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        // 1. 分類切換按鈕
        buttons.add("§b§l[分類] 目前顯示：" + catLabel + "§r\n§8點擊切換為「" + nextCatLabel + "」");
        actions.add(() -> {
            support.playClickSound(player);
            openLandFlagsForm(player, claimId, targetUuid, nextCategory);
        });

        // 2. 指定玩家模式：一鍵信任好友開關
        if (targetUuid != null) {
            boolean trusted = LandDetailMenu.isTrustedFriend(claim, targetUuid);
            String targetName = BedrockFormSupport.toBedrockSafeText(Optional.ofNullable(Bukkit.getOfflinePlayer(targetUuid).getName()).orElse("玩家"));
            buttons.add(trusted
                    ? "§c§l[解除] 解除好友信任§r\n§8將常用好友權限重設回繼承預設"
                    : "§a§l[一鍵] 信任好友 " + targetName + "§r\n§8一次開放建築、容器、機關與黏液科技機器");
            actions.add(() -> {
                Claim latest = cm.getClaimById(claimId);
                if (latest == null || !cm.flagResolver().canManageClaim(player, latest)) {
                    support.playErrorSound(player);
                    BaseMenu.sendResult(plugin, player, ServiceResult.noPermission());
                    openLandForm(player);
                    return;
                }
                boolean nowTrusted = LandDetailMenu.toggleTrustedFriend(cm, latest, targetUuid);
                support.playToggleSound(player, nowTrusted);
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        nowTrusted ? "messages.land-friend-trusted" : "messages.land-friend-untrusted",
                        nowTrusted
                                ? "&a已一鍵信任好友 &f" + targetName + " &a（開放建築、箱子、互動與黏液科技機器權限）。"
                                : "&e已解除好友 &f" + targetName + " &e的快捷信任權限。"
                );
                openLandFlagsForm(player, claimId, targetUuid, category);
            });
        }

        // 3. 逐項 Flag（繁體中文名稱 + 說明 + 狀態）
        for (LandFlag flag : flags) {
            FlagState state = (targetUuid == null)
                    ? claim.getClaimFlag(flag)
                    : claim.getPlayerFlag(targetUuid, flag);
            boolean defaultVal = cm.settings().getDefaultFlag(flag);
            String badge = switch (state) {
                case ALLOW -> "§a[允許]";
                case DENY -> "§c[拒絕]";
                case INHERIT -> "§7[繼承·" + (defaultVal ? "§a允" : "§c拒") + "§7]";
            };
            buttons.add(badge + " §f§l" + flag.displayName() + "§r\n§8" + flag.description());
            actions.add(() -> {
                Claim latest = cm.getClaimById(claimId);
                if (latest == null || !cm.flagResolver().canManageClaim(player, latest)) {
                    support.playErrorSound(player);
                    BaseMenu.sendResult(plugin, player, ServiceResult.noPermission());
                    openLandForm(player);
                    return;
                }
                FlagState cur = (targetUuid == null) ? latest.getClaimFlag(flag) : latest.getPlayerFlag(targetUuid, flag);
                FlagState next = switch (cur) {
                    case INHERIT -> FlagState.ALLOW;
                    case ALLOW -> FlagState.DENY;
                    case DENY -> FlagState.INHERIT;
                };
                if (targetUuid == null) {
                    latest.setClaimFlag(flag, next);
                } else {
                    latest.setPlayerFlag(targetUuid, flag, next);
                }
                cm.markDirty();
                cm.saveAsync();
                support.playClickSound(player);
                openLandFlagsForm(player, claimId, targetUuid, category);
            });
        }

        // 4. 全部重設與返回
        buttons.add("§6§l[重設] 全部恢復為繼承預設§r\n§8清除所有手動覆寫的權限項目");
        actions.add(() -> {
            Claim latest = cm.getClaimById(claimId);
            if (latest == null || !cm.flagResolver().canManageClaim(player, latest)) {
                support.playErrorSound(player);
                BaseMenu.sendResult(plugin, player, ServiceResult.noPermission());
                openLandForm(player);
                return;
            }
            for (LandFlag flag : LandFlag.values()) {
                if (targetUuid == null) {
                    latest.setClaimFlag(flag, FlagState.INHERIT);
                } else {
                    latest.setPlayerFlag(targetUuid, flag, FlagState.INHERIT);
                }
            }
            cm.markDirty();
            cm.saveAsync();
            support.playSuccessSound(player);
            openLandFlagsForm(player, claimId, targetUuid, category);
        });

        buttons.add(targetUuid == null ? "§7返回領地詳細" : "§7返回好友名單");
        actions.add(() -> {
            support.playClickSound(player);
            if (targetUuid == null) {
                openLandDetailForm(player, claimId);
            } else {
                openLandPlayerSelectForm(player, claimId);
            }
        });

        String title = (targetUuid == null)
                ? "§8§l領地權限 §7| §e" + BedrockFormSupport.toBedrockSafeText(claim.name())
                : "§8§l玩家權限 §7| §a" + BedrockFormSupport.toBedrockSafeText(Optional.ofNullable(Bukkit.getOfflinePlayer(targetUuid).getName()).orElse("玩家"));

        support.sendSimpleForm(
                player,
                title,
                "§7目前分類：§b" + catLabel + " §8(" + flags.size() + " 項)\n§7點擊任一項目循環切換：允許 → 拒絕 → 繼承預設",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> {
                    if (targetUuid == null) {
                        openLandDetailForm(player, claimId);
                    } else {
                        openLandPlayerSelectForm(player, claimId);
                    }
                }
        );
    }

    private void openSharedLandsForm(Player player) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null) {
            return;
        }
        List<Claim> shared = cm.getSharedClaimsFor(player);
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (Claim claim : shared) {
            String ownerName = Optional.ofNullable(Bukkit.getOfflinePlayer(claim.owner()).getName()).orElse("玩家");
            String worldDisplay = BedrockFormSupport.toBedrockSafeText(
                    BaseMenu.formatWorldDisplay(plugin, claim.worldName(), Bukkit.getWorld(claim.worldName()) != null));
            boolean canTp = cm.canTeleportToClaim(player, claim);
            boolean canManage = cm.flagResolver().canManageClaim(player, claim);
            String role = cm.flagResolver().hasSquadGrant(claim, player.getUniqueId())
                    ? "小隊共居"
                    : (canManage ? "領地管理員" : "受信任好友");
            String tpLabel = canTp ? "點擊直接傳送" : "未開放傳送";

            buttons.add("§d§l" + BedrockFormSupport.toBedrockSafeText(claim.name())
                    + " §7(" + BedrockFormSupport.toBedrockSafeText(ownerName) + ")§r\n§8"
                    + worldDisplay + " · " + role + " · " + tpLabel);
            actions.add(() -> {
                if (canManage) {
                    openSharedClaimActionForm(player, claim);
                    return;
                }
                ServiceResult res = cm.teleportPlayerToClaim(player, claim);
                if (res.status() == ServiceResult.Status.SUCCESS) {
                    support.playSuccessSound(player);
                } else {
                    support.playErrorSound(player);
                }
                BaseMenu.sendResult(plugin, player, res);
            });
        }

        buttons.add("§e◀ 返回領地總覽");
        actions.add(() -> {
            support.playClickSound(player);
            openLandForm(player);
        });

        String header = shared.isEmpty()
                ? "§7目前沒有好友或小隊共享領地。\n§8當好友把你加入信任清單或同在統一小隊共居時就會顯示於此！"
                : "§7共 §d" + shared.size() + " §7塊受信任／小隊共享領地，點擊即可直接傳送：";

        support.sendSimpleForm(
                player,
                "§8§l領地管理 §7| §d好友共享領地",
                header,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openLandForm(player)
        );
    }

    private void openSharedClaimActionForm(Player player, Claim claim) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null) {
            return;
        }
        String ownerName = Optional.ofNullable(Bukkit.getOfflinePlayer(claim.owner()).getName()).orElse("玩家");
        support.sendSimpleForm(
                player,
                "§8§l好友領地 §7| §d" + BedrockFormSupport.toBedrockSafeText(claim.name()),
                "§7擁有者：§f" + BedrockFormSupport.toBedrockSafeText(ownerName) + "\n§7你擁有此領地的管理權限，請選擇操作：",
                List.of(
                        "§d§l[傳送] 立即傳送至此領地",
                        "§b§l[留言板] 檢視／簽寫訪客留言 (" + claim.getGuestbookView().size() + ")",
                        "§a§l[管理] 進入領地詳細管理",
                        "§e◀ 返回好友領地清單"
                ),
                idx -> {
                    if (idx == 0) {
                        ServiceResult res = cm.teleportPlayerToClaim(player, claim);
                        if (res.status() == ServiceResult.Status.SUCCESS) support.playSuccessSound(player);
                        else support.playErrorSound(player);
                        BaseMenu.sendResult(plugin, player, res);
                    } else if (idx == 1) {
                        support.playClickSound(player);
                        openLandGuestbookForm(player, claim.id(), () -> openSharedClaimActionForm(player, claim));
                    } else if (idx == 2) {
                        support.playClickSound(player);
                        openLandDetailForm(player, claim.id());
                    } else {
                        support.playClickSound(player);
                        openSharedLandsForm(player);
                    }
                },
                () -> openSharedLandsForm(player)
        );
    }

    boolean openLandGuestbookForm(Player player, UUID claimId, @org.jetbrains.annotations.Nullable Runnable onBack) {
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (cm == null || claim == null || !support.isAvailableFor(player)) {
            return false;
        }
        boolean isManager = cm.flagResolver().canManageClaim(player, claim);
        List<Claim.GuestbookEntry> entries = claim.getGuestbookView();
        String ownerName = Optional.ofNullable(Bukkit.getOfflinePlayer(claim.owner()).getName()).orElse("領地主人");

        StringBuilder content = new StringBuilder();
        content.append("§7擁有者：§f").append(BedrockFormSupport.toBedrockSafeText(ownerName))
                .append(" §8| §7留言：§e").append(entries.size()).append("/").append(Claim.MAX_GUESTBOOK_ENTRIES);
        if (claim.enterMessage() != null && !claim.enterMessage().isBlank()) {
            content.append("\n§7歡迎語：§f").append(BedrockFormSupport.toBedrockSafeText(claim.enterMessage()));
        }
        if (entries.isEmpty()) {
            content.append("\n\n§8目前尚無訪客留言，歡迎成為第一位簽名的訪客！");
        } else {
            content.append("\n\n§b── 最新留言 ──");
            int preview = Math.min(entries.size(), 8);
            for (int i = 0; i < preview; i++) {
                Claim.GuestbookEntry e = entries.get(i);
                content.append("\n§e").append(BedrockFormSupport.toBedrockSafeText(e.authorName()))
                        .append("§7：§f").append(BedrockFormSupport.toBedrockSafeText(e.message()));
            }
            if (entries.size() > preview) {
                content.append("\n§8…還有 ").append(entries.size() - preview).append(" 則較早留言");
            }
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (claim.isGuestbookEnabled() || isManager) {
            buttons.add("§a§l✍ 寫下訪客留言");
            actions.add(() -> support.sendCustomInputForm(
                    player,
                    "§b寫下訪客留言",
                    "§f請輸入要留在「" + BedrockFormSupport.toBedrockSafeText(claim.name()) + "」的留言（最多 60 字）",
                    "例如：蓋得超漂亮！",
                    "",
                    input -> {
                        Claim latest = cm.getClaimById(claimId);
                        if (latest != null && input != null && !input.isBlank()) {
                            ServiceResult res = cm.addGuestbookMessage(player, latest, input);
                            if (res.status() == ServiceResult.Status.SUCCESS) support.playSuccessSound(player);
                            else support.playErrorSound(player);
                            BaseMenu.sendResult(plugin, player, res);
                        }
                        openLandGuestbookForm(player, claimId, onBack);
                    },
                    () -> openLandGuestbookForm(player, claimId, onBack)
            ));
        }

        if (isManager) {
            buttons.add(claim.isGuestbookEnabled() ? "§e關閉訪客留言板" : "§a開放訪客留言板");
            actions.add(() -> {
                Claim latest = cm.getClaimById(claimId);
                if (latest != null) {
                    ServiceResult res = cm.toggleGuestbook(player, latest);
                    support.playToggleSound(player, latest.isGuestbookEnabled());
                    BaseMenu.sendResult(plugin, player, res);
                }
                openLandGuestbookForm(player, claimId, onBack);
            });
        }

        // 列出自己或可管理的留言供單擊刪除
        for (Claim.GuestbookEntry e : entries) {
            if (isManager || e.authorUuid().equals(player.getUniqueId())) {
                String snippet = e.message().length() > 16 ? e.message().substring(0, 16) + "…" : e.message();
                buttons.add("§c[刪除] §f" + BedrockFormSupport.toBedrockSafeText(e.authorName())
                        + "§7：" + BedrockFormSupport.toBedrockSafeText(snippet));
                actions.add(() -> {
                    Claim latest = cm.getClaimById(claimId);
                    if (latest != null) {
                        ServiceResult res = cm.deleteGuestbookMessage(player, latest, e.id());
                        support.playClickSound(player);
                        BaseMenu.sendResult(plugin, player, res);
                    }
                    openLandGuestbookForm(player, claimId, onBack);
                });
            }
        }

        buttons.add("§e◀ 返回");
        actions.add(() -> {
            support.playClickSound(player);
            if (onBack != null) onBack.run();
            else openLandForm(player);
        });

        return support.sendSimpleForm(
                player,
                "§b§l訪客留言板 §7| §a" + BedrockFormSupport.toBedrockSafeText(claim.name()),
                content.toString(),
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                onBack
        );
    }

    private void openPublicLandsForm(Player player) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null) {
            return;
        }
        List<Claim> pub = cm.getPublicClaimsFor(player);
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (Claim claim : pub) {
            String ownerName = Optional.ofNullable(Bukkit.getOfflinePlayer(claim.owner()).getName()).orElse("玩家");
            String worldDisplay = BedrockFormSupport.toBedrockSafeText(
                    BaseMenu.formatWorldDisplay(plugin, claim.worldName(), Bukkit.getWorld(claim.worldName()) != null));
            String desc = (claim.description() != null && !claim.description().isBlank())
                    ? " · " + BedrockFormSupport.toBedrockSafeText(claim.description())
                    : "";
            buttons.add("§e§l" + BedrockFormSupport.toBedrockSafeText(claim.name())
                    + " §7(" + BedrockFormSupport.toBedrockSafeText(ownerName) + ")§r\n§8"
                    + worldDisplay + desc);
            actions.add(() -> {
                ServiceResult res = cm.teleportPlayerToClaim(player, claim);
                if (res.status() == ServiceResult.Status.SUCCESS) {
                    support.playSuccessSound(player);
                } else {
                    support.playErrorSound(player);
                }
                BaseMenu.sendResult(plugin, player, res);
            });
        }

        buttons.add("§e◀ 返回領地總覽");
        actions.add(() -> {
            support.playClickSound(player);
            openLandForm(player);
        });

        String header = pub.isEmpty()
                ? "§7目前全服尚未有公開展示領地。\n§8領地擁有者可輸入 /land public on [簡介] 開放大家參觀傳送。"
                : "§7共 §e" + pub.size() + " §7塊公開領地，點擊即可直接傳送前往：";

        support.sendSimpleForm(
                player,
                "§8§l領地管理 §7| §e全服公開領地",
                header,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openLandForm(player)
        );
    }
}