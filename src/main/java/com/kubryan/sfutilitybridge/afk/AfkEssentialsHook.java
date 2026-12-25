package com.kubryan.sfutilitybridge.afk;

import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.User;
import com.earth2me.essentials.messaging.IMessageRecipient;
import net.ess3.api.IUser;
import net.ess3.api.events.AfkStatusChangeEvent;
import net.ess3.api.events.PrivateMessagePreSendEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

/**
 * EssentialsX AFK 軟依賴橋接器（僅於 EssentialsX 啟用時載入與註冊）。
 * 監聽 {@link AfkStatusChangeEvent} 與 {@link PrivateMessagePreSendEvent}，
 * 並提供即時 {@code isAfk()} 狀態查詢。
 */
public final class AfkEssentialsHook implements Listener {

    private final AfkProtectionManager manager;
    private final @Nullable Essentials essentials;

    public AfkEssentialsHook(AfkProtectionManager manager) {
        this.manager = manager;
        Plugin raw = Bukkit.getPluginManager().getPlugin("Essentials");
        this.essentials = (raw instanceof Essentials ess && raw.isEnabled()) ? ess : null;
    }

    public boolean isAvailable() {
        return essentials != null && essentials.isEnabled();
    }

    public @Nullable Boolean queryIsAfk(Player player) {
        if (!isAvailable() || player == null) {
            return null;
        }
        try {
            User user = essentials.getUser(player);
            return user != null ? user.isAfk() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public void syncPlayer(Player player) {
        if (!isAvailable() || player == null || !player.isOnline()) {
            return;
        }
        try {
            User user = essentials.getUser(player);
            if (user == null) {
                return;
            }
            if (user.isAfk()) {
                manager.setAfkState(player, true, user.getAfkSince(), false);
            } else {
                manager.setAfkState(player, false, 0L, false);
            }
        } catch (Throwable ignored) {
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAfkStatusChange(AfkStatusChangeEvent event) {
        if (!manager.isEnabled() || !manager.config().useEssentialsIfPresent()) {
            return;
        }
        IUser affected = event.getAffected();
        if (affected == null) {
            return;
        }
        Player player = affected.getBase();
        if (player == null || !player.isOnline()) {
            return;
        }
        boolean enteringAfk = event.getValue();
        long sinceMs = enteringAfk ? System.currentTimeMillis() : 0L;
        manager.setAfkState(player, enteringAfk, sinceMs, enteringAfk);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPrivateMessage(PrivateMessagePreSendEvent event) {
        if (!manager.isEnabled() || !manager.config().autoReplyWhisper()) {
            return;
        }
        Player sender = unwrapPlayer(event.getSender());
        Player recipient = unwrapPlayer(event.getRecipient());
        if (sender == null || recipient == null) {
            return;
        }
        manager.notifyWhisperToAfk(sender, recipient);
    }

    private static @Nullable Player unwrapPlayer(@Nullable IMessageRecipient recipient) {
        if (recipient instanceof IUser user) {
            Player base = user.getBase();
            if (base != null && base.isOnline()) {
                return base;
            }
        }
        return null;
    }
}
