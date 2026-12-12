package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.TeleportService;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager.PendingTpaRequest;
import net.kyori.adventure.text.Component;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import java.util.ArrayList;
import com.kubryan.sfutilitybridge.input.InputValidator;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public class TeleportMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.teleport-menu";
    private static final int PAGE_SIZE = 36;

    private final int page;
    private final boolean tpaHereMode;

    public TeleportMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, 0, false);
    }

    public TeleportMenu(SFUtilityBridge plugin, Player viewer, int page) {
        this(plugin, viewer, page, false);
    }

    public TeleportMenu(SFUtilityBridge plugin, Player viewer, int page, boolean tpaHereMode) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &b傳送系統", 54);
        this.page = Math.max(0, page);
        this.tpaHereMode = tpaHereMode;
    }

    @Override
    public void open() {
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openTeleportForm(viewer)) {
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        ConfigurationSection itemsSection = getItemsSection(MENU_PATH);
        TeleportService teleportService = plugin.getServiceManager().getTeleportService();
        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        boolean viewerIsBedrock = InputValidator.isBedrockPlayer(viewer);
        boolean activeTpaHereMode = viewerIsBedrock && tpaHereMode;

        List<PendingTpaRequest> pendingRequests = (tpaManager != null)
                ? tpaManager.getPendingRequests(viewer.getUniqueId())
                : List.of();

        List<Player> candidates = new ArrayList<Player>(Bukkit.getOnlinePlayers()).stream()
                .filter(p -> !p.getUniqueId().equals(viewer.getUniqueId()))
                .filter(viewer::canSee)
                .sorted(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        int totalPages = Math.max(1, (int) Math.ceil((double) candidates.size() / PAGE_SIZE));
        int safePage = Math.min(page, totalPages - 1);
        int startIndex = safePage * PAGE_SIZE;
        int endIndex = Math.min(startIndex + PAGE_SIZE, candidates.size());

        if (candidates.isEmpty()) {
            registerButton(
                    null,
                    "no-players",
                    13,
                    Material.BARRIER,
                    "&7&l目前沒有其他在線玩家",
                    List.of("&8當有其他玩家上線時會顯示於此處")
            );
        } else {
            for (int i = startIndex; i < endIndex; i++) {
                Player target = candidates.get(i);
                int slot = i - startIndex;
                registerPlayerHead(slot, target, teleportService.isBedrockPlayer(target), viewerIsBedrock, activeTpaHereMode);
            }
        }

        if (safePage > 0) {
            registerButton(
                    null,
                    "prev-page",
                    45,
                    Material.ARROW,
                    "&e&l上一頁",
                    List.of("&7目前第 &f" + (safePage + 1) + " &7/ &f" + totalPages + " &7頁")
            );
        }

        List<String> acceptLore = new ArrayList<>(List.of("&7接受其他玩家的傳送請求"));
        List<String> denyLore = new ArrayList<>(List.of("&7拒絕其他玩家的傳送請求"));
        if (!pendingRequests.isEmpty()) {
            PendingTpaRequest latest = pendingRequests.getFirst();
            acceptLore.add("&7對象：&f" + latest.requesterName());
            denyLore.add("&7對象：&f" + latest.requesterName());
        }
        acceptLore.add("&a▸ 點擊接受");
        denyLore.add("&c▸ 點擊拒絕");

        registerButton(
                itemsSection,
                "accept-tpa",
                46,
                Material.LIME_WOOL,
                "&a&l接受傳送請求",
                acceptLore
        );

        registerButton(
                itemsSection,
                "deny-tpa",
                47,
                Material.RED_WOOL,
                "&c&l拒絕傳送請求",
                denyLore
        );

        registerIncomingRequestButton(itemsSection, pendingRequests);

        registerButton(
                itemsSection,
                "back-main",
                49,
                Material.ARROW,
                "&7&l返回主選單",
                List.of("&7回到 SFUtilityBridge 主選單")
        );

        if (viewerIsBedrock) {
            registerButton(
                    itemsSection,
                    "toggle-tpa-mode",
                    50,
                    activeTpaHereMode ? Material.MAGENTA_DYE : Material.LIGHT_BLUE_DYE,
                    activeTpaHereMode ? "&d&l目前模式：邀請過來 (TPAHere)" : "&b&l目前模式：傳送過去 (TPA)",
                    activeTpaHereMode
                            ? List.of("&7點擊玩家頭顱將&d邀請對方傳送至你身邊", "&e▸ 點擊切換回「傳送過去 (TPA)」")
                            : List.of("&7點擊玩家頭顱將&b請求傳送至對方身邊", "&e▸ 點擊切換為「邀請過來 (TPAHere)」")
            );
        }

        registerButton(
                itemsSection,
                "refresh-players",
                51,
                Material.SUNFLOWER,
                "&e&l重新整理清單",
                List.of("&7重新載入目前在線玩家與傳送請求")
        );

        if (safePage + 1 < totalPages) {
            registerButton(
                    null,
                    "next-page",
                    53,
                    Material.ARROW,
                    "&e&l下一頁",
                    List.of("&7目前第 &f" + (safePage + 1) + " &7/ &f" + totalPages + " &7頁")
            );
        }

        fillBackground();
    }

    private void registerIncomingRequestButton(ConfigurationSection itemsSection, List<PendingTpaRequest> pending) {
        ConfigurationSection section = (itemsSection != null) ? itemsSection.getConfigurationSection("incoming-tpa") : null;
        int slot = (section != null) ? section.getInt("slot", 48) : 48;

        if (pending.isEmpty()) {
            registerButton(
                    null,
                    "incoming-tpa",
                    slot,
                    Material.GRAY_DYE,
                    "&7&l收到的傳送請求 &8(0)",
                    List.of(
                            "&7目前沒有待回應的傳送請求",
                            "&8當其他玩家對你發送 TPA 時會即時顯示於此"
                    )
            );
            return;
        }

        long now = System.currentTimeMillis();
        PendingTpaRequest latest = pending.getFirst();
        String typeText = latest.teleportHere()
                ? "&d邀請你傳送過去 (TPAHere)"
                : "&b請求傳送至你身邊 (TPA)";

        ItemStack icon = new ItemStack(Material.BELL, Math.min(64, pending.size()));
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText("&6&l收到的傳送請求 &e(&f" + pending.size() + "&e)"));

            List<Component> lore = new ArrayList<>();
            lore.add(colorizeItemText("&7最新發起者：&f&l" + latest.requesterName()));
            lore.add(colorizeItemText("&7請求類型：" + typeText));
            lore.add(colorizeItemText("&7剩餘時間：&e" + latest.getRemainingSeconds(now) + " 秒"));

            if (pending.size() > 1) {
                lore.add(Component.empty());
                lore.add(colorizeItemText("&7其他待回應請求："));
                int previewLimit = Math.min(4, pending.size());
                for (int i = 1; i < previewLimit; i++) {
                    PendingTpaRequest other = pending.get(i);
                    String tag = other.teleportHere() ? "TPAHere" : "TPA";
                    lore.add(colorizeItemText("&8▪ &f" + other.requesterName() + " &7(" + tag + ")"));
                }
                if (pending.size() > previewLimit) {
                    lore.add(colorizeItemText("&8  ...等共 " + pending.size() + " 筆請求"));
                }
            }

            lore.add(Component.empty());
            lore.add(colorizeItemText("&a▸ 左鍵點擊：立即接受此請求"));
            lore.add(colorizeItemText("&c▸ 右鍵點擊：立即拒絕此請求"));
            lore.add(colorizeItemText("&8（基岩版玩家亦可直接點擊左側綠／紅羊毛）"));

            meta.lore(lore);
            icon.setItemMeta(meta);
        }

        getInventory().setItem(slot, icon);
        slotActions.put(slot, "incoming-tpa");
    }

    private void registerPlayerHead(
            int slot,
            Player target,
            boolean targetIsBedrock,
            boolean viewerIsBedrock,
            boolean activeTpaHereMode
    ) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        if (meta != null) {
            meta.setPlayerProfile(target.getPlayerProfile());
            String platformTag = targetIsBedrock ? "&b[基岩版]" : "&a[Java版]";
            String worldDisplay = formatWorldDisplay(plugin, target.getWorld().getName(), true);
            meta.displayName(colorizeItemText("&f&l" + target.getName() + " " + platformTag));

            List<Component> lore = new ArrayList<>();
            lore.add(colorizeItemText("&7所在世界：&e" + worldDisplay));
            lore.add(Component.empty());

            if (viewerIsBedrock) {
                if (activeTpaHereMode) {
                    lore.add(colorizeItemText("&d▸ 點擊邀請對方傳送至你身邊 (TPAHere)"));
                } else {
                    lore.add(colorizeItemText("&b▸ 點擊請求傳送至對方身邊 (TPA)"));
                }
                lore.add(colorizeItemText("&8（可點擊下方第 50 格按鈕切換傳送模式）"));
            } else {
                lore.add(colorizeItemText("&b▸ 左鍵點擊：&7傳送至對方身邊 &f(TPA)"));
                lore.add(colorizeItemText("&d▸ 右鍵點擊：&7邀請對方過來 &f(TPAHere)"));
            }

            meta.lore(lore);
            head.setItemMeta(meta);
        }

        getInventory().setItem(slot, head);
        slotActions.put(slot, "tpa-player:" + target.getUniqueId());
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        TeleportService teleportService = plugin.getServiceManager().getTeleportService();
        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        boolean viewerIsBedrock = InputValidator.isBedrockPlayer(player);

        if (action.startsWith("tpa-player:")) {
            if (!teleportService.isEnabled()) {
                playErrorSound(player);
                sendResult(plugin, player, ServiceResult.notEnabled());
                return;
            }
            UUID targetUuid = UUID.fromString(action.substring("tpa-player:".length()));
            Player target = Bukkit.getPlayer(targetUuid);
            if (target == null || !target.isOnline()) {
                playErrorSound(player);
                sendConfigMessage(
                        plugin,
                        player,
                        "messages.tpa-target-offline",
                        "&c目標玩家已離線。"
                );
                new TeleportMenu(plugin, player, page, tpaHereMode).open();
                return;
            }

            boolean sendHere = viewerIsBedrock ? tpaHereMode : event.isRightClick();
            if (sendHere) {
                executeServiceAction(player, "tpa-send", () -> teleportService.sendTpaHere(player, target.getName()), true);
            } else {
                executeServiceAction(player, "tpa-send", () -> teleportService.sendTpa(player, target.getName()), true);
            }
            return;
        }

        switch (action) {
            case "prev-page" -> {
                playClickSound(player);
                new TeleportMenu(plugin, player, Math.max(0, page - 1), tpaHereMode).open();
            }
            case "next-page" -> {
                playClickSound(player);
                new TeleportMenu(plugin, player, page + 1, tpaHereMode).open();
            }
            case "toggle-tpa-mode" -> {
                if (viewerIsBedrock) {
                    boolean nextMode = !tpaHereMode;
                    playToggleSound(player, !nextMode);
                    new TeleportMenu(plugin, player, page, nextMode).open();
                }
            }
            case "incoming-tpa" -> {
                if (tpaManager == null || !tpaManager.hasPendingRequests(player.getUniqueId())) {
                    playErrorSound(player);
                    sendConfigMessage(
                            plugin,
                            player,
                            "messages.tpa-no-pending",
                            "&7目前沒有待回應的傳送請求。"
                    );
                    return;
                }
                CompletableFuture<ServiceResult> future = event.isRightClick()
                        ? teleportService.denyTpa(player)
                        : teleportService.acceptTpa(player);
                executeTpaResponse(player, future, tpaManager);
            }
            case "accept-tpa" -> executeTpaResponse(player, teleportService.acceptTpa(player), tpaManager);
            case "deny-tpa" -> executeTpaResponse(player, teleportService.denyTpa(player), tpaManager);
            case "refresh-players" -> {
                playClickSound(player);
                new TeleportMenu(plugin, player, page, tpaHereMode).open();
            }
            case "back-main" -> {
                playClickSound(player);
                new MainMenu(plugin, player).open();
            }
            default -> {
            }
        }
    }

    private void executeTpaResponse(
            Player player,
            CompletableFuture<ServiceResult> future,
            TpaRequestManager tpaManager
    ) {
        executeServiceAction(player, future, true);
        // 覆寫模式下 EssentialsTeleportService 內部已移除對應請求，僅於非覆寫模式補移避免雙重消耗下一筆請求
        if (tpaManager != null && !tpaManager.isOverrideEssentialsCommands()) {
            future.thenAccept(result -> {
                if (result != null && result.status() == ServiceResult.Status.SUCCESS) {
                    Bukkit.getScheduler().runTask(plugin, () -> tpaManager.consumeLatest(player.getUniqueId()));
                }
            });
        }
    }
}