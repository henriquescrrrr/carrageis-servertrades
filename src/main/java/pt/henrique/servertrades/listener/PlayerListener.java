package pt.henrique.servertrades.listener;

import pt.henrique.servertrades.config.ConfigManager;
import pt.henrique.servertrades.config.LangManager;
import pt.henrique.servertrades.storage.PendingTradeStorage;
import pt.henrique.servertrades.trade.TradeManager;
import pt.henrique.servertrades.trade.TradeSession;
import pt.henrique.servertrades.trade.TradeState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.UUID;

public final class PlayerListener implements Listener {

    private final TradeManager tradeManager;
    private final ConfigManager configManager;
    private final LangManager langManager;

    public PlayerListener(TradeManager tradeManager, ConfigManager configManager, LangManager langManager) {
        this.tradeManager = tradeManager;
        this.configManager = configManager;
        this.langManager = langManager;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();

        // Cancel any outgoing request
        tradeManager.cancelOutgoingRequest(playerId);

        // Cancel active trade session. Pass the quitting player's UUID as forceOfflineId so
        // their offered items are persisted deterministically rather than added back to a
        // live inventory that may already be mid-save (isOnline() still reports true here).
        TradeSession session = tradeManager.getSession(playerId);
        if (session != null) {
            tradeManager.cancelSession(session, "trade-cancelled-disconnect", playerId);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PendingTradeStorage storage = tradeManager.getStorage();

        if (storage.hasPendingItems(player.getUniqueId())) {
            List<ItemStack> items = storage.loadAndClear(player.getUniqueId());
            if (!items.isEmpty()) {
                for (ItemStack item : items) {
                    var leftover = player.getInventory().addItem(item);
                    leftover.values().forEach(i ->
                            player.getWorld().dropItemNaturally(player.getLocation(), i));
                }
                player.sendMessage(langManager.getMessage(player, "items-returned"));
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!configManager.isCancelOnDamage()) return;
        if (!(event.getEntity() instanceof Player player)) return;

        TradeSession session = tradeManager.getSession(player.getUniqueId());
        if (session == null) return;
        if (session.getState() == TradeState.COMPLETED || session.getState() == TradeState.CANCELLED) return;

        tradeManager.cancelSession(session, "trade-cancelled-damage");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!configManager.isCancelOnMove()) return;

        // Only cancel if the player moved to a different block (not just head rotation)
        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) {
            return;
        }

        Player player = event.getPlayer();
        TradeSession session = tradeManager.getSession(player.getUniqueId());
        if (session == null) return;
        if (session.getState() == TradeState.COMPLETED || session.getState() == TradeState.CANCELLED) return;

        tradeManager.cancelSession(session, "trade-cancelled");
    }
}

