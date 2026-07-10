package pt.henrique.servertrades.listener;

import pt.henrique.servertrades.config.ConfigManager;
import pt.henrique.servertrades.config.LangManager;
import pt.henrique.servertrades.trade.TradeManager;
import pt.henrique.servertrades.trade.TradeSession;
import pt.henrique.servertrades.trade.TradeState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import pt.henrique.combatlog.event.PlayerCombatTagEvent;

import java.util.UUID;

/**
 * Optional listener — only instantiated and registered when CombatLOG is present.
 * Safe to import CombatLOG classes directly because paper-plugin.yml declares
 * CombatLOG with join-classpath: true, so this class is only loaded when
 * CombatLOG is on the classpath.
 */
public final class CombatListener implements Listener {

    private final TradeManager tradeManager;
    private final ConfigManager configManager;
    private final LangManager langManager;

    public CombatListener(TradeManager tradeManager, ConfigManager configManager, LangManager langManager) {
        this.tradeManager = tradeManager;
        this.configManager = configManager;
        this.langManager = langManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCombatTag(PlayerCombatTagEvent event) {
        if (!configManager.isCancelOnCombat()) return;

        Player tagged = event.getPlayer();
        Player opponent = event.getOpponent();

        // Check if the tagged player is in a trade
        checkAndCancel(tagged.getUniqueId());

        // Check if the opponent is in a trade
        if (opponent != null) {
            checkAndCancel(opponent.getUniqueId());
        }
    }

    private void checkAndCancel(UUID playerId) {
        TradeSession session = tradeManager.getSession(playerId);
        if (session == null) return;
        if (session.getState() == TradeState.COMPLETED || session.getState() == TradeState.CANCELLED) return;

        tradeManager.cancelSession(session, "trade-cancelled-combat");
    }
}

