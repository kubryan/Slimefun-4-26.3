package com.kubryan.sfutilitybridge.nether;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.nether.PortalCalcLogic.CalcResult;
import com.kubryan.sfutilitybridge.nether.PortalCalcLogic.DimensionKind;
import com.kubryan.sfutilitybridge.nether.PortalCalcLogic.ParsedArgs;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code /portalcalc}（別名 {@code /pc}、{@code /ncalc}）指令處理器：
 * <ul>
 *     <li>自動辨識主世界 ↔ 地獄 8:1 換算，支援無參數（當前座標）、{@code <x> <z>}、{@code <x> <y> <z>} 與 {@code wp [x] [y] [z] [名稱]}。</li>
 *     <li>Java 版於聊天室顯示換算結果與可點擊「[建立路徑點]」按鈕；基岩版無參數時彈出精簡原生 {@code SimpleForm}。</li>
 *     <li>直接複用 {@link WaypointManager#createWaypointManual} 建立對應維度永久路徑點，零新資料表。</li>
 * </ul>
 */
public final class PortalCalcCommand implements CommandExecutor, TabCompleter {

    private final SFUtilityBridge plugin;

    public PortalCalcCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(BaseMenu.colorizeItemText("&c此指令僅限玩家使用。"));
            return true;
        }

        World currentWorld = player.getWorld();
        DimensionKind sourceDim = PortalCalcLogic.parseEnvironmentName(currentWorld.getEnvironment().name());
        Location loc = player.getLocation();

        ParsedArgs parsed = PortalCalcLogic.parseArgs(args, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        if (!parsed.valid()) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[地獄門換算] &f" + parsed.errorMessage()));
            return true;
        }

        CalcResult result = PortalCalcLogic.calculate(sourceDim, parsed.x(), parsed.y(), parsed.z());
        if (!result.supported()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[地獄門換算] &f" + result.errorMessage()));
            return true;
        }

        String targetWorldName = resolveTargetWorldName(currentWorld, result.targetDimension());

        if (parsed.createWaypoint()) {
            createWaypointForResult(player, result, targetWorldName, parsed.customName());
            return true;
        }

        // 基岩版無參數查詢時，優先彈出精簡 SimpleForm 展示座標與單擊建點按鈕
        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        if (!parsed.hasExplicitCoords() && bedrock != null && bedrock.openPortalCalcForm(player, result, targetWorldName)) {
            return true;
        }

        sendChatResult(player, result, targetWorldName, bedrock != null && bedrock.isBedrockPlayer(player));
        return true;
    }

    public static void createWaypointForResult(
            SFUtilityBridge plugin,
            Player player,
            CalcResult result,
            @Nullable String targetWorldName,
            @Nullable String customName
    ) {
        if (targetWorldName == null || targetWorldName.isBlank()) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[地獄門換算] &f伺服器尚未載入對應的" + result.targetDimension().displayName() + "世界，無法建立路徑點。"));
            return;
        }
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || !wm.isFeatureEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[地獄門換算] &f個人探索路徑點系統目前已停用。"));
            return;
        }
        String wpName = (customName != null && !customName.isBlank())
                ? customName
                : PortalCalcLogic.defaultWaypointName(result.targetDimension(), result.targetX(), result.targetZ());

        WaypointManager.CreateResult createRes = wm.createWaypointManual(
                player, targetWorldName, result.targetX(), result.targetY(), result.targetZ(), wpName);
        if (!createRes.success()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            String err = createRes.errorMessage() != null ? createRes.errorMessage() : "&c建立路徑點失敗。";
            player.sendMessage(BaseMenu.colorizeItemText(err));
            return;
        }

        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[地獄門換算] &f已建立" + result.targetDimension().displayName() + "路徑點「&e" + createRes.waypoint().name()
                        + "&f」：&bX=" + result.targetX() + " Y=" + result.targetY() + " Z=" + result.targetZ()
                        + " &8(" + targetWorldName + ")"));
    }

    private void createWaypointForResult(
            Player player,
            CalcResult result,
            @Nullable String targetWorldName,
            @Nullable String customName
    ) {
        createWaypointForResult(plugin, player, result, targetWorldName, customName);
    }

    private void sendChatResult(Player player, CalcResult r, @Nullable String targetWorldName, boolean isBedrock) {
        String directionLabel = r.sourceDimension() == DimensionKind.NORMAL
                ? "&a主世界 &7→ &c地獄"
                : "&c地獄 &7→ &a主世界";

        player.sendMessage(BaseMenu.colorizeItemText("&6&l⛩ 地獄門座標換算 &7(" + directionLabel + "&7)"));
        player.sendMessage(BaseMenu.colorizeItemText(
                "  &7來源（" + r.sourceDimension().displayName() + "）：&fX=" + r.sourceX()
                        + " &7, &fY=" + r.sourceY() + " &7, &fZ=" + r.sourceZ()));

        String worldSuffix = targetWorldName != null ? " &8[" + targetWorldName + "]" : " &8[目標世界未載入]";
        player.sendMessage(BaseMenu.colorizeItemText(
                "  &e建議建門（" + r.targetDimension().displayName() + "）：&b&lX=" + r.targetX()
                        + " &7, &b&lY=" + r.targetY() + " &7, &b&lZ=" + r.targetZ() + worldSuffix));

        if (r.yClamped()) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "  &8※ 原高度 Y=" + r.sourceY() + " 已安全鉗制至 Y=" + r.targetY()
                            + (r.targetDimension() == DimensionKind.NETHER ? "（避開地獄基岩層）" : "（主世界安全區間）")));
        }

        WaypointManager wm = plugin.getWaypointManager();
        if (targetWorldName != null && wm != null && wm.isFeatureEnabled()) {
            if (isBedrock) {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "  &7輸入 &e/pc wp " + r.sourceX() + " " + r.sourceY() + " " + r.sourceZ()
                                + " &7可直接建立對應維度路徑點。"));
            } else {
                String cmd = "/portalcalc wp " + r.sourceX() + " " + r.sourceY() + " " + r.sourceZ();
                Component button = BaseMenu.colorizeItemText("&a&l[建立路徑點]")
                        .clickEvent(ClickEvent.runCommand(cmd))
                        .hoverEvent(HoverEvent.showText(BaseMenu.colorizeItemText(
                                "&7點擊在 &f" + targetWorldName + " &7建立永久路徑點\n&b"
                                        + r.targetX() + ", " + r.targetY() + ", " + r.targetZ())));
                player.sendMessage(BaseMenu.colorizeItemText("  &7快捷操作：").append(button));
            }
        }
    }

    private static @Nullable String resolveTargetWorldName(World currentWorld, DimensionKind targetDim) {
        World.Environment targetEnv = targetDim == DimensionKind.NETHER
                ? World.Environment.NETHER
                : World.Environment.NORMAL;
        List<String> loadedMatches = new ArrayList<>();
        for (World w : Bukkit.getWorlds()) {
            if (w.getEnvironment() == targetEnv) {
                loadedMatches.add(w.getName());
            }
        }
        return PortalCalcLogic.resolveCounterpartWorldName(currentWorld.getName(), targetDim, loadedMatches);
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (!(sender instanceof Player player)) {
            return List.of();
        }
        Location loc = player.getLocation();
        String bx = String.valueOf(loc.getBlockX());
        String by = String.valueOf(loc.getBlockY());
        String bz = String.valueOf(loc.getBlockZ());

        if (args.length == 1) {
            return filterPrefix(List.of("wp", bx), args[0]);
        }
        boolean isWp = args[0].equalsIgnoreCase("wp") || args[0].equalsIgnoreCase("waypoint");
        if (isWp) {
            return switch (args.length) {
                case 2 -> filterPrefix(List.of(bx), args[1]);
                case 3 -> filterPrefix(List.of(by, bz), args[2]);
                case 4 -> filterPrefix(List.of(bz), args[3]);
                default -> List.of();
            };
        }
        return switch (args.length) {
            case 2 -> filterPrefix(List.of(by, bz), args[1]);
            case 3 -> filterPrefix(List.of(bz), args[2]);
            default -> List.of();
        };
    }

    private static List<String> filterPrefix(List<String> options, String raw) {
        String prefix = raw == null ? "" : raw.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String opt : options) {
            if (opt.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                out.add(opt);
            }
        }
        return out;
    }
}
