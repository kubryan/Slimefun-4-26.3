package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkRepository;
import com.kubryan.sfutilitybridge.furniture.FurnitureManager;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameManager;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.PlayerGameStats;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameType;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.quest.QuestManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import com.kubryan.sfutilitybridge.xp.XpBankManager;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import net.kyori.adventure.text.Component;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.cacheddata.CachedMetaData;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.platform.PlayerAdapter;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * 玩家個人資訊儀表板選單：整合權限稱號、生存與經驗統計、位置與延遲、
 * Slimefun 研究／任務進度、領地額度與跨平台綁定狀態。
 */
public class PlayerInfoMenu extends BaseMenu {

    public record IdentityInfo(String group, String prefix, String suffix) {
    }

    public PlayerInfoMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "gui.player-info", "&8&lSFU 終端 &7| &3&l個人資訊儀表板", 54);
    }

    @Override
    protected void setupItems() {
        // 分隔線（第 2 排）
        ItemStack pane = createDividerPane(Material.BLACK_STAINED_GLASS_PANE);
        for (int s = 9; s <= 17; s++) {
            getInventory().setItem(s, pane);
        }

        UUID uuid = viewer.getUniqueId();
        boolean bedrock = InputValidator.isBedrockPlayer(viewer);
        IdentityInfo idInfo = resolveIdentity(viewer);

        long playTicks = safeStatistic(viewer, Statistic.PLAY_ONE_MINUTE);
        long playMinutes = playTicks / (20L * 60L);
        String playTimeStr = (playMinutes / 60L) + " 小時 " + (playMinutes % 60L) + " 分鐘";
        String firstPlayedStr = formatDate(viewer.getFirstPlayed());

        // Slot 4: 玩家真實頭顱 + 身份與權限檔案
        List<String> profileLore = new ArrayList<>();
        profileLore.add("&7平台：&b" + (bedrock ? "基岩版 (Bedrock)" : "Java 版"));
        profileLore.add("&7權限組：&e" + idInfo.group());
        profileLore.add("&7前綴稱號：&r" + idInfo.prefix());
        profileLore.add("&7後綴稱號：&r" + idInfo.suffix());
        profileLore.add("");
        profileLore.add("&7累計遊玩時長：&f" + playTimeStr);
        profileLore.add("&7首次入服日期：&7" + firstPlayedStr);
        placePlayerHead(4, "profile", "&3&l" + viewer.getName() + " 的個人檔案", profileLore);

        // Slot 19: 生存與經驗統計
        AttributeInstance maxHpAttr = viewer.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = (maxHpAttr != null && maxHpAttr.getValue() > 0) ? maxHpAttr.getValue() : 20.0;
        double hp = Math.max(0.0, Math.min(maxHp, viewer.getHealth()));
        XpBankManager xpBank = plugin.getXpBankManager();
        int storedXp = (xpBank != null && xpBank.isFeatureEnabled()) ? xpBank.getBalance(uuid) : -1;
        long mobKills = safeStatistic(viewer, Statistic.MOB_KILLS);
        long deaths = safeStatistic(viewer, Statistic.DEATHS);
        long walkKm = safeStatistic(viewer, Statistic.WALK_ONE_CM) / 100_000L;

        List<String> survivalLore = new ArrayList<>();
        survivalLore.add("&7生命值：&c❤ " + String.format(Locale.ROOT, "%.1f", hp) + " &7/ &c" + String.format(Locale.ROOT, "%.1f", maxHp));
        if (viewer.isHealthScaled()) {
            survivalLore.add("&8  （愛心條已縮放顯示為 " + String.format(Locale.ROOT, "%.0f", viewer.getHealthScale() / 2.0) + " 顆心，實際上限以數值為準）");
        }
        survivalLore.add("&7飽食度：&6" + viewer.getFoodLevel() + " &7/ 20 &8(飽和度 " + String.format(Locale.ROOT, "%.1f", viewer.getSaturation()) + ")");
        survivalLore.add("&7目前等級：&aLv." + viewer.getLevel() + " &8(" + Math.round(viewer.getExp() * 100f) + "%)");
        if (storedXp >= 0) {
            survivalLore.add("&7經驗銀行存款：&e" + String.format(Locale.ROOT, "%,d", storedXp) + " &7點");
        }
        survivalLore.add("");
        survivalLore.add("&7擊殺怪物：&f" + String.format(Locale.ROOT, "%,d", mobKills) + " &8| &7死亡：&c" + deaths);
        survivalLore.add("&7步行里程：&b" + walkKm + " km");
        placeCard(19, "refresh", Material.GOLDEN_APPLE, "&a&l生存與經驗統計", survivalLore);

        // Slot 21: 位置、世界與連線狀態
        Location loc = viewer.getLocation();
        String worldDisplay = formatWorldDisplay(plugin, viewer.getWorld().getName(), true);
        int ping = com.kubryan.sfutilitybridge.bedrock.PlayerPingResolver.getPing(viewer);
        String pingColor = ping < 60 ? "&a" : (ping < 150 ? "&e" : "&c");
        Claim standing = (plugin.getClaimManager() != null) ? plugin.getClaimManager().getClaimAt(loc) : null;
        String claimText = (standing != null)
                ? ("&a" + standing.name() + " &7(" + resolveOfflineName(standing.owner()) + ")")
                : "&7荒野（無主地）";

        List<String> locLore = new ArrayList<>();
        locLore.add("&7所在世界：&b" + worldDisplay);
        locLore.add("&7目前座標：&f" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ());
        locLore.add("&7連線延遲：" + pingColor + ping + "ms");
        locLore.add("&7遊戲模式：&e" + viewer.getGameMode().name());
        locLore.add("&7腳下區域：" + claimText);
        placeCard(21, "location", Material.COMPASS, "&b&l位置與連線狀態", locLore);

        // Slot 23: 黏液科技、任務與探索進度
        int totalResearches = Bukkit.getPluginManager().isPluginEnabled("Slimefun")
                ? Slimefun.getRegistry().getResearches().size()
                : 0;
        Optional<PlayerProfile> sfProfile = Bukkit.getPluginManager().isPluginEnabled("Slimefun")
                ? PlayerProfile.find(viewer)
                : Optional.empty();
        String researchStr = sfProfile
                .map(p -> "&d" + p.getResearches().size() + " &7/ &f" + totalResearches)
                .orElse("&7讀取中／尚未載入");

        QuestManager qm = plugin.getQuestManager();
        String questStr = (qm != null && qm.isFeatureEnabled())
                ? ("&e" + qm.getClaimedCount(uuid) + " &7/ &f" + qm.getTotalQuestCount() + " &7項已完成")
                : "&8未啟用";

        WaypointManager wm = plugin.getWaypointManager();
        String wpStr = (wm != null && wm.isFeatureEnabled())
                ? ("&b" + wm.getWaypoints(uuid).size() + " &7/ &f" + wm.getMaxWaypointsPerPlayer())
                : "&8未啟用";

        RtpService rtp = plugin.getServiceManager().getRtpService();
        String rtpStr;
        if (rtp != null && rtp.isEnabled()) {
            int freeLeft = rtp.getRemainingFreeUses(viewer);
            int maxFree = rtp.getMaxFreeUses();
            int stored = rtp.getStoredUses(viewer);
            rtpStr = stored > 0
                    ? ("&6免費 " + freeLeft + "&7/&f" + maxFree + " &8｜ &b預存 " + stored + " 次")
                    : ("&6" + freeLeft + " &7/ &f" + maxFree + " 次");
        } else {
            rtpStr = "&8未啟用";
        }

        List<String> sfLore = new ArrayList<>();
        sfLore.add("&7黏液科技研究：" + researchStr);
        sfLore.add("&7開荒任務進度：" + questStr);
        sfLore.add("&7個人路徑點：" + wpStr);
        sfLore.add("&7RTP 可用次數：" + rtpStr);
        sfLore.add("");
        sfLore.add("&e▸ 點擊前往開荒任務書");
        placeCard(23, "open-quests", Material.SLIME_BALL, "&d&l黏液科技與探索進度", sfLore);

        // Slot 25: 領地額度與帳號綁定
        ClaimManager cm = plugin.getClaimManager();
        List<String> socialLore = new ArrayList<>();
        if (cm != null && cm.settings().isEnabled()) {
            long used = cm.getUsedArea(uuid);
            long max = cm.getMaxAllowedArea(uuid);
            long contrib = cm.getContributedAreaToOthers(uuid);
            int claimCount = cm.getPlayerClaims(uuid).size();
            socialLore.add("&7領地數量：&a" + claimCount + " &7/ &f" + cm.settings().maxClaimsPerPlayer() + " 塊");
            socialLore.add("&7領地額度：&e" + used + " &7/ &f" + max + " 格");
            if (contrib > 0L) {
                socialLore.add("&7贊助好友領地：&d" + contrib + " 格");
            }
        } else {
            socialLore.add("&7領地系統：&8未啟用");
        }

        ResearchSyncManager syncMgr = plugin.getResearchSyncManager();
        if (syncMgr != null && syncMgr.isFeatureEnabled()) {
            String partner = syncMgr.getLinkedAccount(uuid)
                    .map(acc -> "&a已綁定 " + acc.partnerName())
                    .orElse("&7未綁定");
            socialLore.add("&7跨平台同步：" + partner);
        }

        DiscordBridgeManager dcMgr = plugin.getDiscordBridgeManager();
        if (dcMgr != null && dcMgr.isFeatureEnabled() && dcMgr.getLinkManager() != null) {
            String dcStatus = dcMgr.getLinkManager().getCachedByMcUuid(uuid)
                    .map(rec -> "&b" + rec.discordName())
                    .orElse("&7未綁定");
            socialLore.add("&7Discord 帳號：" + dcStatus);
        }
        socialLore.add("");
        socialLore.add("&e▸ 點擊前往領地系統");
        placeCard(25, "open-land", Material.GRASS_BLOCK, "&6&l領地與帳號綁定", socialLore);

        // 底部功能按鈕
        placeCard(30, "print-chat", Material.PAPER, "&e&l印出資訊至聊天欄",
                List.of("&7將你的權限組、稱號與狀態輸出至聊天欄", "&e▸ 點擊輸出"));
        placeCard(31, "refresh", Material.SUNFLOWER, "&a&l重新整理即時數據",
                List.of("&7立即更新延遲、座標、血量與額度", "&e▸ 點擊重新整理"));
        placeCard(32, "open-research", Material.EXPERIENCE_BOTTLE, "&b&l前往經驗銀行與研究助手",
                List.of("&7存取經驗值或查看可解鎖的黏液研究", "&e▸ 點擊前往"));

        // Slot 40: 客廳桌遊趣味統計卡片（純輕鬆紀錄，不進全服競爭榜）
        FurnitureManager fm = plugin.getFurnitureManager();
        BoardGameManager bgm = (fm != null) ? fm.getBoardGameManager() : null;
        if (bgm != null && bgm.isEnabled()) {
            var bgStats = bgm.getAllStatsForPlayer(uuid, viewer.getName());
            List<String> bgLore = new ArrayList<>();
            bgLore.add("&7胡桃木棋盤桌零壓力客廳趣味紀錄：");
            bgLore.add("");
            for (BoardGameType type : BoardGameType.values()) {
                PlayerGameStats st = bgStats.get(type);
                String line = "&e▪ " + type.displayName() + "&7：&a" + st.wins() + "勝 &c" + st.losses()
                        + "敗 &7" + st.draws() + "和 &8| &6最高 " + st.bestStreak() + " 連勝";
                bgLore.add(line);
                if (type == BoardGameType.MEMORY_MATCH && st.soloBestMoves() > 0) {
                    bgLore.add("  &b單人計步最佳紀錄：&f" + st.soloBestMoves() + " 步");
                }
            }
            bgLore.add("");
            bgLore.add("&7目前落子手感：&f" + bgm.getConfirmMode(viewer).displayName());
            bgLore.add("&e▸ 點擊切換單／雙擊落子確認模式");
            placeCard(40, "toggle-boardgame-confirm", Material.DARK_OAK_SIGN, "&6&l客廳桌遊趣味統計", bgLore);
        }

        placeCard(49, "back-main", Material.ARROW, "&7&l返回主選單", List.of("&7回到 SFUtilityBridge 主選單"));

        fillBackground();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }
        Player player = (Player) event.getWhoClicked();
        switch (action) {
            case "refresh" -> {
                playClickSound(player);
                new PlayerInfoMenu(plugin, player).open();
            }
            case "print-chat" -> {
                playClickSound(player);
                player.closeInventory();
                executeServiceAction(player, plugin.getServiceManager().getPlayerInfoService().showPlayerInfo(player), false);
            }
            case "open-quests" -> {
                if (plugin.getQuestManager() != null && plugin.getQuestManager().isFeatureEnabled()) {
                    playClickSound(player);
                    new QuestMenu(plugin, player).open();
                }
            }
            case "open-land" -> {
                if (plugin.getClaimManager() != null && plugin.getClaimManager().settings().isEnabled()) {
                    playClickSound(player);
                    new LandMenu(plugin, player).open();
                }
            }
            case "open-research" -> {
                if (plugin.getConfig().getBoolean("research.enabled", true)) {
                    playClickSound(player);
                    new ResearchMenu(plugin, player).open();
                }
            }
            case "toggle-boardgame-confirm" -> {
                FurnitureManager fm = plugin.getFurnitureManager();
                if (fm != null && fm.getBoardGameManager() != null && fm.getBoardGameManager().isEnabled()) {
                    fm.getBoardGameManager().toggleConfirmMode(player);
                    new PlayerInfoMenu(plugin, player).open();
                }
            }
            case "back-main" -> {
                playClickSound(player);
                new MainMenu(plugin, player).open();
            }
            default -> {
            }
        }
    }

    private ItemStack createDividerPane(Material material) {
        ItemStack pane = new ItemStack(material);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private void placePlayerHead(int slot, String action, String title, List<String> loreLines) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            meta.setPlayerProfile(viewer.getPlayerProfile());
            meta.displayName(colorizeItemText(title));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            head.setItemMeta(meta);
        }
        getInventory().setItem(slot, head);
        slotActions.put(slot, action);
    }

    private void placeCard(int slot, String action, Material material, String title, List<String> loreLines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(title));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        getInventory().setItem(slot, item);
        slotActions.put(slot, action);
    }

    public static IdentityInfo resolveIdentity(Player player) {
        if (Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
            try {
                RegisteredServiceProvider<LuckPerms> rsp = Bukkit.getServicesManager().getRegistration(LuckPerms.class);
                if (rsp != null && rsp.getProvider() != null) {
                    LuckPerms lp = rsp.getProvider();
                    PlayerAdapter<Player> adapter = lp.getPlayerAdapter(Player.class);
                    User user = adapter.getUser(player);
                    CachedMetaData meta = adapter.getMetaData(player);
                    String primaryGroup = user.getPrimaryGroup();
                    Group group = lp.getGroupManager().getGroup(primaryGroup);
                    String groupDisplay = (group != null && group.getDisplayName() != null && !group.getDisplayName().isBlank())
                            ? group.getDisplayName()
                            : primaryGroup;
                    String prefix = (meta.getPrefix() != null && !meta.getPrefix().isBlank()) ? meta.getPrefix() : "&7無";
                    String suffix = (meta.getSuffix() != null && !meta.getSuffix().isBlank()) ? meta.getSuffix() : "&7無";
                    return new IdentityInfo(groupDisplay, prefix, suffix);
                }
            } catch (Throwable ignored) {
            }
        }
        return new IdentityInfo(player.isOp() ? "管理員" : "一般玩家", "&7無", "&7無");
    }

    public static long safeStatistic(Player player, Statistic stat) {
        try {
            return Math.max(0L, player.getStatistic(stat));
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static String formatDate(long epochMillis) {
        if (epochMillis <= 0L) {
            return "未知";
        }
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(epochMillis));
    }

    private static String resolveOfflineName(UUID uuid) {
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return (name != null && !name.isBlank()) ? name : "未知玩家";
    }
}
