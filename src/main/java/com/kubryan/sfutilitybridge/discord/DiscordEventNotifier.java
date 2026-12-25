package com.kubryan.sfutilitybridge.discord;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.events.ResearchUnlockEvent;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import io.papermc.paper.advancement.AdvancementDisplay;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.advancement.Advancement;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.awt.Color;
import java.util.Objects;

/**
 * 負責將開關服、玩家上下線、死亡、原版進度與 Slimefun 科技研究解鎖同步通知至 Discord。
 */
public final class DiscordEventNotifier implements Listener {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private static final Color COLOR_START = new Color(0x2ECC71);
    private static final Color COLOR_STOP = new Color(0xE74C3C);
    private static final Color COLOR_JOIN = new Color(0x57F287);
    private static final Color COLOR_QUIT = new Color(0x95A5A6);
    private static final Color COLOR_DEATH = new Color(0xED4245);
    private static final Color COLOR_ADVANCEMENT = new Color(0xF1C40F);
    private static final Color COLOR_RESEARCH = new Color(0x00D2FF);

    private final SFUtilityBridge plugin;
    private final DiscordBridgeManager manager;

    public DiscordEventNotifier(SFUtilityBridge plugin, DiscordBridgeManager manager) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.manager = Objects.requireNonNull(manager, "manager");
    }

    public void notifyServerStart() {
        DiscordConfig cfg = manager.getConfig();
        if (!manager.isConnected() || !cfg.eventServerStart() || !cfg.hasEventChannel()) {
            return;
        }
        manager.sendEventEmbed(
                "伺服器已啟動",
                "SFUtilityBridge 伺服器已上線，歡迎玩家登入遊玩！",
                COLOR_START,
                null
        );
    }

    public void notifyServerStopBlocking() {
        DiscordConfig cfg = manager.getConfig();
        if (!manager.isConnected() || !cfg.eventServerStop() || !cfg.hasEventChannel()) {
            return;
        }
        manager.sendEventEmbedBlocking(
                "伺服器已關閉",
                "SFUtilityBridge 伺服器正在關閉或重新啟動。",
                COLOR_STOP,
                2000L
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        manager.getLinkManager().syncPlayerNameOnJoin(player);
        manager.getHealthMonitor().recordPlayerJoin(player.getUniqueId(), org.bukkit.Bukkit.getOnlinePlayers().size());

        DiscordConfig cfg = manager.getConfig();
        if (!manager.isConnected() || !cfg.eventPlayerJoin() || !cfg.hasEventChannel()) {
            return;
        }
        manager.sendEventEmbed(
                player.getName() + " 加入了伺服器",
                null,
                COLOR_JOIN,
                avatarUrlFor(cfg, player)
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        DiscordConfig cfg = manager.getConfig();
        if (!manager.isConnected() || !cfg.eventPlayerQuit() || !cfg.hasEventChannel()) {
            return;
        }
        Player player = event.getPlayer();
        manager.sendEventEmbed(
                player.getName() + " 離開了伺服器",
                null,
                COLOR_QUIT,
                avatarUrlFor(cfg, player)
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        manager.getHealthMonitor().recordDeath();
        DiscordConfig cfg = manager.getConfig();
        if (!manager.isConnected() || !cfg.eventPlayerDeath() || !cfg.hasEventChannel()) {
            return;
        }
        Player player = event.getEntity();
        Component deathComp = event.deathMessage();
        String msg = (deathComp != null) ? PLAIN.serialize(deathComp) : (player.getName() + " 陣亡了");
        if (msg == null || msg.isBlank()) {
            msg = player.getName() + " 陣亡了";
        }
        manager.sendEventEmbed(
                msg,
                null,
                COLOR_DEATH,
                avatarUrlFor(cfg, player)
        );
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdvancementDone(PlayerAdvancementDoneEvent event) {
        DiscordConfig cfg = manager.getConfig();
        if (!manager.isConnected() || !cfg.eventPlayerAdvancement() || !cfg.hasEventChannel()) {
            return;
        }
        Advancement advancement = event.getAdvancement();
        AdvancementDisplay display = advancement.getDisplay();
        if (display == null || !display.doesAnnounceToChat()) {
            return;
        }
        String title = PLAIN.serialize(display.title());
        if (title == null || title.isBlank()) {
            return;
        }
        manager.getHealthMonitor().recordAdvancement();
        Player player = event.getPlayer();
        manager.sendEventEmbed(
                player.getName() + " 達成了進度【" + title + "】",
                null,
                COLOR_ADVANCEMENT,
                avatarUrlFor(cfg, player)
        );
    }

    /**
     * 獨立子監聽器，僅於 Slimefun 啟用時註冊，保持事件綁定清晰。
     */
    public final class SlimefunResearchListener implements Listener {
        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onResearchUnlock(ResearchUnlockEvent event) {
            manager.getHealthMonitor().recordResearchUnlock();
            DiscordConfig cfg = manager.getConfig();
            if (!manager.isConnected() || !cfg.eventSlimefunResearch() || !cfg.hasEventChannel()) {
                return;
            }
            Player player = event.getPlayer();
            Research research = event.getResearch();
            if (player == null || research == null) {
                return;
            }
            String researchName = research.getName(player);
            manager.sendEventEmbed(
                    player.getName() + " 解鎖了黏液科技研究【" + researchName + "】",
                    null,
                    COLOR_RESEARCH,
                    avatarUrlFor(cfg, player)
            );
        }
    }

    public SlimefunResearchListener createSlimefunListener() {
        return new SlimefunResearchListener();
    }

    private static String avatarUrlFor(DiscordConfig cfg, Player player) {
        String template = cfg.webhookAvatarUrl();
        if (template == null || template.isBlank()) {
            return null;
        }
        return template
                .replace("%uuid%", player.getUniqueId().toString())
                .replace("%player%", player.getName());
    }
}
