package pt.henrique.servertrades.listener;

import pt.henrique.servertrades.trade.TradeManager;
import pt.henrique.servertrades.trade.TradeSession;
import pt.henrique.servertrades.trade.TradeState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;

import java.util.UUID;

/**
 * Protects players during active trades by blocking drops and item pickups.
 */
public final class TradeProtectionListener implements Listener {

    private final TradeManager tradeManager;

    public TradeProtectionListener(TradeManager tradeManager) {
        this.tradeManager = tradeManager;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        TradeSession session = tradeManager.getSession(playerId);
        if (session == null) return;
        if (session.getState() == TradeState.COMPLETED || session.getState() == TradeState.CANCELLED) return;

        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityPickupItem(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;

        UUID playerId = player.getUniqueId();
        TradeSession session = tradeManager.getSession(playerId);
        if (session == null) return;
        if (session.getState() == TradeState.COMPLETED || session.getState() == TradeState.CANCELLED) return;

        event.setCancelled(true);
    }
}

