package com.kubryan.sfutilitybridge.hud;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Biome;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;

import java.text.DecimalFormat;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SidebarInfoManager implements Listener {

    private static final DecimalFormat TPS_FORMAT = new DecimalFormat("0.0");
    private static final String[] LINE_ENTRIES = {
            ChatColor.BLACK.toString() + ChatColor.RESET,
            ChatColor.DARK_BLUE.toString() + ChatColor.RESET,
            ChatColor.DARK_GREEN.toString() + ChatColor.RESET,
            ChatColor.DARK_AQUA.toString() + ChatColor.RESET,
            ChatColor.DARK_RED.toString() + ChatColor.RESET,
            ChatColor.DARK_PURPLE.toString() + ChatColor.RESET,
            ChatColor.GOLD.toString() + ChatColor.RESET,
            ChatColor.GRAY.toString() + ChatColor.RESET
    };

    private static final Map<String, String> BIOME_NAMES = createBiomeNameMap();

    private final SFUtilityBridge plugin;
    private final NamespacedKey toggleKey;
    private final Map<UUID, PlayerBoard> boards = new ConcurrentHashMap<>();

    private BukkitTask updateTask;
    private boolean featureEnabled;
    private boolean defaultEnabled;
    private long updateIntervalTicks;
    private String boardTitle;

    public SidebarInfoManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.toggleKey = new NamespacedKey(plugin, "sidebar_info_enabled");
        loadConfig();
    }

    private void loadConfig() {
        this.featureEnabled = plugin.getConfig().getBoolean("sidebar.enabled", true);
        this.defaultEnabled = plugin.getConfig().getBoolean("sidebar.default-enabled", true);
        this.updateIntervalTicks = Math.max(5L, plugin.getConfig().getLong("sidebar.update-ticks", 10L));
        this.boardTitle = ChatColor.translateAlternateColorCodes(
                '&',
                plugin.getConfig().getString("sidebar.title", "&b&l✦ 探索與狀態資訊 ✦")
        );
    }

    public void start() {
        stopTask();
        if (!featureEnabled) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (isSidebarEnabledFor(player)) {
                setupBoard(player);
            }
        }
        this.updateTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 5L, updateIntervalTicks);
    }

    public void reload() {
        loadConfig();
        if (!featureEnabled) {
            shutdown();
            return;
        }
        for (UUID uuid : boards.keySet()) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                removeBoard(player);
            }
        }
        boards.clear();
        start();
    }

    public void shutdown() {
        stopTask();
        for (Player player : Bukkit.getOnlinePlayers()) {
            removeBoard(player);
        }
        boards.clear();
    }

    private void stopTask() {
        if (this.updateTask != null) {
            this.updateTask.cancel();
            this.updateTask = null;
        }
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public boolean isSidebarEnabledFor(Player player) {
        if (!featureEnabled || player == null) {
            return false;
        }
        Byte stored = player.getPersistentDataContainer().get(toggleKey, PersistentDataType.BYTE);
        if (stored == null) {
            return defaultEnabled;
        }
        return stored == (byte) 1;
    }

    public boolean toggleSidebar(Player player) {
        boolean next = !isSidebarEnabledFor(player);
        player.getPersistentDataContainer().set(toggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        if (next) {
            setupBoard(player);
            updateBoard(player);
        } else {
            removeBoard(player);
        }
        return next;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!featureEnabled) {
            return;
        }
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && isSidebarEnabledFor(player)) {
                setupBoard(player);
                updateBoard(player);
            }
        }, 5L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        boards.remove(event.getPlayer().getUniqueId());
    }

    private void tickAll() {
        if (!featureEnabled) {
            return;
        }
        double rawTps = Bukkit.getTPS()[0];
        String formattedTps = formatTps(rawTps);

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (plugin.getQuestManager() != null) {
                plugin.getQuestManager().recordPlayerExploration(player, player.getLocation());
            }

            if (!isSidebarEnabledFor(player)) {
                if (boards.containsKey(player.getUniqueId())) {
                    removeBoard(player);
                }
                continue;
            }
            if (!boards.containsKey(player.getUniqueId())) {
                setupBoard(player);
            }
            updateBoardWithTps(player, formattedTps);
        }
    }

    private void setupBoard(Player player) {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) {
            return;
        }
        Scoreboard board = manager.getNewScoreboard();
        Objective obj = board.registerNewObjective("sfub_info", Criteria.DUMMY, boardTitle);
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);

        Team[] teams = new Team[LINE_ENTRIES.length];
        for (int i = 0; i < LINE_ENTRIES.length; i++) {
            Team team = board.registerNewTeam("sfub_l_" + i);
            String entry = LINE_ENTRIES[i];
            team.addEntry(entry);
            obj.getScore(entry).setScore(LINE_ENTRIES.length - i);
            teams[i] = team;
        }

        player.setScoreboard(board);
        boards.put(player.getUniqueId(), new PlayerBoard(board, teams));
    }

    private void removeBoard(Player player) {
        boards.remove(player.getUniqueId());
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager != null && player.isOnline()) {
            player.setScoreboard(manager.getMainScoreboard());
        }
    }

    private void updateBoard(Player player) {
        updateBoardWithTps(player, formatTps(Bukkit.getTPS()[0]));
    }

    private void updateBoardWithTps(Player player, String formattedTps) {
        PlayerBoard pb = boards.get(player.getUniqueId());
        if (pb == null) {
            return;
        }

        Location loc = player.getLocation();
        String worldKey = loc.getWorld() != null ? loc.getWorld().getName() : "unknown";
        String worldDisplay = plugin.getConfig().getString("worlds." + worldKey, worldKey);
        String facing = getCardinalDirection(loc.getYaw());

        Biome biome = loc.getBlock().getBiome();
        String biomeId = biome.getKey().getKey().toLowerCase(Locale.ROOT);
        String biomeDisplay = translateBiome(biomeId);
        String geoHint = resolveSlimefunGeoHint(biomeId);
        String pingDisplay = formatPing(Math.max(0, player.getPing()));

        setLine(pb.teams[0], "&8&m----------------------");
        setLine(pb.teams[1], "&7世界：&f" + worldDisplay);
        setLine(pb.teams[2], "&7座標：&a" + loc.getBlockX() + "&7, &a" + loc.getBlockY() + "&7, &a" + loc.getBlockZ() + " &8[" + facing + "]");
        setLine(pb.teams[3], "&7生態：&e" + biomeDisplay);
        setLine(pb.teams[4], "&7資源：&6" + geoHint);
        setLine(pb.teams[5], " ");
        setLine(pb.teams[6], "&7TPS：" + formattedTps + " &8| &7延遲：" + pingDisplay);
        setLine(pb.teams[7], "&8&m----------------------");
    }

    private static void setLine(Team team, String text) {
        String colored = ChatColor.translateAlternateColorCodes('&', text);
        if (!colored.equals(team.getPrefix())) {
            team.setPrefix(colored);
        }
    }

    private static String formatTps(double rawTps) {
        double capped = Math.min(20.0, Math.max(0.0, rawTps));
        String color;
        if (capped >= 19.5) {
            color = "&a";
        } else if (capped >= 17.0) {
            color = "&e";
        } else {
            color = "&c";
        }
        return color + TPS_FORMAT.format(capped);
    }

    private static String formatPing(int ping) {
        String color;
        if (ping < 80) {
            color = "&a";
        } else if (ping <= 180) {
            color = "&e";
        } else {
            color = "&c";
        }
        return color + ping + "ms";
    }

    private static String getCardinalDirection(float yaw) {
        float rot = (yaw % 360 + 360) % 360;
        if (rot >= 315 || rot < 45) {
            return "S 南";
        } else if (rot < 135) {
            return "W 西";
        } else if (rot < 225) {
            return "N 北";
        } else {
            return "E 東";
        }
    }

    private static String translateBiome(String biomeId) {
        String mapped = BIOME_NAMES.get(biomeId);
        if (mapped != null) {
            return mapped;
        }
        String[] parts = biomeId.split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (!part.isEmpty()) {
                sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(' ');
            }
        }
        return sb.toString().trim();
    }

    private static String resolveSlimefunGeoHint(String biomeId) {
        if (biomeId.contains("nether") || biomeId.contains("crimson") || biomeId.contains("warped")
                || biomeId.contains("soul_sand") || biomeId.contains("basalt")) {
            return "下界冰";
        }
        if (biomeId.contains("end") || biomeId.equals("the_void")) {
            return "無地理資源";
        }
        if (biomeId.contains("ocean") || biomeId.contains("beach")) {
            return "高量石油 / 海鹽";
        }
        if (biomeId.contains("desert") || biomeId.contains("badlands")) {
            return "高量石油";
        }
        if (biomeId.contains("swamp")) {
            return "石油 / 海鹽";
        }
        if (biomeId.contains("river")) {
            return "海鹽 / 少量石油";
        }
        if (biomeId.contains("snow") || biomeId.contains("frozen") || biomeId.contains("ice") || biomeId.contains("grove") || biomeId.contains("peaks")) {
            return "冰 / 少量石油";
        }
        return "微量石油";
    }

    private static Map<String, String> createBiomeNameMap() {
        Map<String, String> map = new HashMap<>();
        map.put("plains", "平原");
        map.put("sunflower_plains", "向日葵平原");
        map.put("snowy_plains", "積雪平原");
        map.put("ice_spikes", "冰刺之地");
        map.put("desert", "沙漠");
        map.put("swamp", "沼澤");
        map.put("mangrove_swamp", "紅樹林沼澤");
        map.put("forest", "森林");
        map.put("flower_forest", "繁花森林");
        map.put("birch_forest", "樺木森林");
        map.put("old_growth_birch_forest", "原始樺木森林");
        map.put("dark_forest", "黑森林");
        map.put("pale_garden", "蒼白花園");
        map.put("old_growth_pine_taiga", "原始松木針葉林");
        map.put("old_growth_spruce_taiga", "原始雲杉針葉林");
        map.put("taiga", "針葉林");
        map.put("snowy_taiga", "積雪針葉林");
        map.put("savanna", "莽原");
        map.put("savanna_plateau", "莽原高地");
        map.put("windswept_hills", "風蝕丘陵");
        map.put("windswept_gravelly_hills", "風蝕礫質丘陵");
        map.put("windswept_forest", "風蝕森林");
        map.put("windswept_savanna", "風蝕莽原");
        map.put("jungle", "叢林");
        map.put("sparse_jungle", "稀疏叢林");
        map.put("bamboo_jungle", "竹林");
        map.put("badlands", "惡地");
        map.put("eroded_badlands", "風蝕惡地");
        map.put("wooded_badlands", "疏林惡地");
        map.put("meadow", "草甸");
        map.put("cherry_grove", "櫻花樹林");
        map.put("grove", "雪林");
        map.put("snowy_slopes", "積雪山坡");
        map.put("frozen_peaks", "冰凍山峰");
        map.put("jagged_peaks", "尖峭山峰");
        map.put("stony_peaks", "裸岩山峰");
        map.put("river", "河流");
        map.put("frozen_river", "結冰河流");
        map.put("beach", "沙灘");
        map.put("snowy_beach", "積雪沙灘");
        map.put("stony_shore", "石岸");
        map.put("warm_ocean", "溫暖海洋");
        map.put("lukewarm_ocean", "溫和海洋");
        map.put("deep_lukewarm_ocean", "溫和深海");
        map.put("ocean", "海洋");
        map.put("deep_ocean", "深海");
        map.put("cold_ocean", "冷水海洋");
        map.put("deep_cold_ocean", "冷水深海");
        map.put("frozen_ocean", "寒凍海洋");
        map.put("deep_frozen_ocean", "寒凍深海");
        map.put("mushroom_fields", "蘑菇島");
        map.put("dripstone_caves", "鐘乳石洞穴");
        map.put("lush_caves", "繁茂洞穴");
        map.put("deep_dark", "深淵");
        map.put("nether_wastes", "地獄荒原");
        map.put("warped_forest", "扭曲森林");
        map.put("crimson_forest", "緋紅森林");
        map.put("soul_sand_valley", "靈魂砂谷");
        map.put("basalt_deltas", "玄武岩三角洲");
        map.put("the_end", "終界");
        return map;
    }

    public static String translateBiomePublic(String biomeId) {
        return translateBiome(biomeId);
    }



    private record PlayerBoard(Scoreboard scoreboard, Team[] teams) {}
}