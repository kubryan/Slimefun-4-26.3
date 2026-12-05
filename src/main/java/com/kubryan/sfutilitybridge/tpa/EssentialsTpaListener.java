package com.kubryan.sfutilitybridge.tpa;

import com.earth2me.essentials.CommandSource;
import net.ess3.api.IUser;
import net.ess3.api.events.TPARequestEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public class EssentialsTpaListener implements Listener {

    private final TpaRequestManager tpaRequestManager;

    public EssentialsTpaListener(TpaRequestManager tpaRequestManager) {
        this.tpaRequestManager = tpaRequestManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTpaRequest(TPARequestEvent event) {
        if (!tpaRequestManager.isFeatureEnabled()) {
            return;
        }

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

        tpaRequestManager.handleIncomingRequest(requester, target, event.isTeleportHere());
    }
}