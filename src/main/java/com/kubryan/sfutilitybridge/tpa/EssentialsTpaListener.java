package com.kubryan.sfutilitybridge.tpa;

import com.earth2me.essentials.CommandSource;
import com.kubryan.sfutilitybridge.afk.AfkProtectionManager;
import net.ess3.api.IUser;
import net.ess3.api.events.TPARequestEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.Nullable;

public class EssentialsTpaListener implements Listener {

    private final TpaRequestManager tpaRequestManager;
    private final @Nullable AfkProtectionManager afkProtectionManager;

    public EssentialsTpaListener(TpaRequestManager tpaRequestManager) {
        this(tpaRequestManager, null);
    }

    public EssentialsTpaListener(
            TpaRequestManager tpaRequestManager,
            @Nullable AfkProtectionManager afkProtectionManager
    ) {
        this.tpaRequestManager = tpaRequestManager;
        this.afkProtectionManager = afkProtectionManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTpaRequest(TPARequestEvent event) {
        CommandSource requesterSource = event.getRequester();
        if (requesterSource == null || !requesterSource.isPlayer()) {
            return;
        }

        Player requester = requesterSource.getPlayer();
        IUser targetUser = event.getTarget();
        Player target = (targetUser != null) ? targetUser.getBase() : null;
        if (requester == null || target == null || !target.isOnline()) {
            return;
        }

        if (afkProtectionManager != null) {
            afkProtectionManager.notifyTpaToAfk(requester, target);
        }

        if (!tpaRequestManager.isFeatureEnabled()) {
            return;
        }

        tpaRequestManager.handleIncomingRequest(requester, target, event.isTeleportHere());
    }
}