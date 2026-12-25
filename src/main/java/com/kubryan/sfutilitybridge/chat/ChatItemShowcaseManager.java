package com.kubryan.sfutilitybridge.chat;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.storage.StorageNetworkManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 聊天室物品與背包展示系統（[item] / [inv] + Discord 摘要同步）：
 * <ul>
 *     <li>輸入 {@code [item]}（或 {@code [i]}）：於聊天室顯示可懸停檢視的裝備卡片（含 Slimefun 與特殊附魔 Lore），並轉發摘要至 Discord。</li>
 *     <li>輸入 {@code [inv]}（或 {@code [bag]}）：產生 2 分鐘有效的唯讀背包快照連結，其他玩家點擊即可安全檢視。</li>
 * </ul>
 */
public final class ChatItemShowcaseManager implements Listener {

    private static final Pattern ITEM_TAG = Pattern.compile("(?i)\\[(item|i)]");
    private static final Pattern INV_TAG = Pattern.compile("(?i)\\[(inv|bag)]");
    private static final Color DISCORD_SHOWCASE_COLOR = new Color(0x58B9FF);

    private final SFUtilityBridge plugin;
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
    private final Map<String, InventorySnapshot> snapshots = new ConcurrentHashMap<>();

    private boolean enabled;
    private boolean forwardToDiscord;
    private long cooldownMs;
    private long snapshotTtlMs;

    public record InventorySnapshot(
            String token,
            String ownerName,
            ItemStack[] storage,
            ItemStack[] armor,
            ItemStack offhand,
            long expiresAtMs
    ) {
        public boolean isExpired() {
            return System.currentTimeMillis() > expiresAtMs;
        }
    }

    public ChatItemShowcaseManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("chat-showcase.enabled", true);
        this.forwardToDiscord = plugin.getConfig().getBoolean("chat-showcase.forward-to-discord", true);
        this.cooldownMs = Math.max(1000L, plugin.getConfig().getLong("chat-showcase.cooldown-seconds", 10L) * 1000L);
        this.snapshotTtlMs = Math.max(30_000L, plugin.getConfig().getLong("chat-showcase.snapshot-ttl-seconds", 120L) * 1000L);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public void shutdown() {
        snapshots.clear();
        cooldowns.clear();
    }

    public void openSnapshot(Player viewer, String token) {
        purgeExpiredSnapshots();
        InventorySnapshot snap = snapshots.get(token);
        if (snap == null || snap.isExpired()) {
            viewer.sendMessage(BaseMenu.colorizeItemText("&e此背包展示快照已過期或不存在。"));
            return;
        }
        new InventorySnapshotMenu(plugin, viewer, snap).open();
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        if (!enabled) {
            return;
        }
        Component original = event.message();
        String plain = PlainTextComponentSerializer.plainText().serialize(original);
        boolean hasItemTag = ITEM_TAG.matcher(plain).find();
        boolean hasInvTag = INV_TAG.matcher(plain).find();
        if (!hasItemTag && !hasInvTag) {
            return;
        }

        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        Long last = cooldowns.get(player.getUniqueId());
        if (last != null && now - last < cooldownMs) {
            long remainSec = Math.max(1L, (cooldownMs - (now - last) + 999L) / 1000L);
            player.sendActionBar(BaseMenu.colorizeItemText("&e物品展示冷卻中，請等待 " + remainSec + " 秒。"));
            return;
        }
        cooldowns.put(player.getUniqueId(), now);

        Component updated = original;

        // AsyncChatEvent 執行於非同步執行緒，所有對玩家背包／NMS ItemStack 的讀取一律切回主執行緒安全快照
        record SyncShowcaseData(ItemStack handCopy, InventorySnapshot snapshot) {}
        SyncShowcaseData syncData;
        try {
            if (Bukkit.isPrimaryThread()) {
                ItemStack h = hasItemTag ? player.getInventory().getItemInMainHand().clone() : null;
                InventorySnapshot s = hasInvTag ? createSnapshot(player) : null;
                syncData = new SyncShowcaseData(h, s);
            } else {
                syncData = Bukkit.getScheduler().callSyncMethod(plugin, () -> {
                    if (!player.isOnline()) return null;
                    ItemStack h = hasItemTag ? player.getInventory().getItemInMainHand().clone() : null;
                    InventorySnapshot s = hasInvTag ? createSnapshot(player) : null;
                    return new SyncShowcaseData(h, s);
                }).get(500L, java.util.concurrent.TimeUnit.MILLISECONDS);
            }
        } catch (Throwable ex) {
            return;
        }
        if (syncData == null) {
            return;
        }

        if (hasItemTag && syncData.handCopy() != null) {
            ItemStack hand = syncData.handCopy();
            if (!hand.getType().isAir() && hand.getAmount() > 0) {
                Component badge = buildItemComponent(hand);
                updated = updated.replaceText(TextReplacementConfig.builder()
                        .match(ITEM_TAG)
                        .replacement(badge)
                        .once()
                        .build());

                if (forwardToDiscord) {
                    String summary = buildDiscordItemSummary(hand);
                    Bukkit.getScheduler().runTask(plugin, () -> forwardDiscord("📦 物品展示 — " + player.getName(), summary));
                }
            }
        }

        if (hasInvTag && syncData.snapshot() != null) {
            purgeExpiredSnapshots();
            InventorySnapshot snap = syncData.snapshot();
            snapshots.put(snap.token(), snap);

            Component invBadge = Component.text("[🎒 " + player.getName() + " 的背包]", NamedTextColor.GOLD)
                    .decorate(TextDecoration.BOLD)
                    .hoverEvent(HoverEvent.showText(BaseMenu.colorizeItemText(
                            "&e點擊檢視 &f" + player.getName() + " &e的唯讀背包快照\n&8（2 分鐘內有效）")))
                    .clickEvent(ClickEvent.runCommand("/sfbridge invview " + snap.token()));

            updated = updated.replaceText(TextReplacementConfig.builder()
                    .match(INV_TAG)
                    .replacement(invBadge)
                    .once()
                    .build());

            if (forwardToDiscord) {
                String summary = buildDiscordInvSummary(snap);
                Bukkit.getScheduler().runTask(plugin, () -> forwardDiscord("🎒 背包展示 — " + player.getName(), summary));
            }
        }

        event.message(updated);
    }

    @EventHandler
    public void onPlayerQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        cooldowns.remove(event.getPlayer().getUniqueId());
    }

    private Component buildItemComponent(ItemStack item) {
        String name = StorageNetworkManager.resolvePlainDisplayName(item);
        String amountSuffix = item.getAmount() > 1 ? " ×" + item.getAmount() : "";
        return Component.text("[" + name + amountSuffix + "]", NamedTextColor.AQUA)
                .hoverEvent(item.asHoverEvent());
    }

    private InventorySnapshot createSnapshot(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack[] rawStorage = inv.getStorageContents();
        ItemStack[] storageCopy = new ItemStack[rawStorage.length];
        for (int i = 0; i < rawStorage.length; i++) {
            storageCopy[i] = rawStorage[i] != null ? rawStorage[i].clone() : null;
        }
        ItemStack[] rawArmor = inv.getArmorContents();
        ItemStack[] armorCopy = new ItemStack[rawArmor.length];
        for (int i = 0; i < rawArmor.length; i++) {
            armorCopy[i] = rawArmor[i] != null ? rawArmor[i].clone() : null;
        }
        ItemStack offhand = inv.getItemInOffHand().clone();
        String token = UUID.randomUUID().toString().substring(0, 8).toLowerCase(Locale.ROOT);
        return new InventorySnapshot(token, player.getName(), storageCopy, armorCopy, offhand, System.currentTimeMillis() + snapshotTtlMs);
    }

    private String buildDiscordItemSummary(ItemStack item) {
        StringBuilder sb = new StringBuilder();
        String name = StorageNetworkManager.resolvePlainDisplayName(item);
        sb.append("**").append(name).append("**");
        if (item.getAmount() > 1) {
            sb.append(" ×").append(item.getAmount());
        }
        sb.append(" (`").append(item.getType().name()).append("`)");

        List<String> enchList = new ArrayList<>();
        for (Map.Entry<Enchantment, Integer> e : item.getEnchantments().entrySet()) {
            enchList.add(e.getKey().getKey().getKey() + " " + toRoman(e.getValue()));
        }
        if (!enchList.isEmpty()) {
            sb.append("\n附魔：").append(String.join("、", enchList));
        }
        return sb.toString();
    }

    private static String toRoman(int level) {
        return switch (level) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(level);
        };
    }

    private String buildDiscordInvSummary(InventorySnapshot snap) {
        List<String> parts = new ArrayList<>();
        String[] armorLabels = {"靴子", "護腿", "胸甲", "頭盔"};
        for (int i = snap.armor().length - 1; i >= 0; i--) {
            ItemStack a = snap.armor()[i];
            if (a != null && !a.getType().isAir()) {
                parts.add(armorLabels[i] + "：" + StorageNetworkManager.resolvePlainDisplayName(a));
            }
        }
        int nonEmpty = 0;
        for (ItemStack s : snap.storage()) {
            if (s != null && !s.getType().isAir()) nonEmpty++;
        }
        parts.add("背包已使用：" + nonEmpty + " / 36 格（遊戲內點擊聊天連結可看完整內容）");
        return String.join("\n", parts);
    }

    private void forwardDiscord(String title, String description) {
        DiscordBridgeManager discord = plugin.getDiscordBridgeManager();
        if (discord != null && discord.isConnected()) {
            discord.sendSystemNotice(title, description, DISCORD_SHOWCASE_COLOR);
        }
    }

    private void purgeExpiredSnapshots() {
        snapshots.entrySet().removeIf(e -> e.getValue().isExpired());
    }
}
