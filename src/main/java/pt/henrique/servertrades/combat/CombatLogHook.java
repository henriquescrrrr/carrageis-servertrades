package pt.henrique.servertrades.combat;

import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Optional hook into the CombatLOG plugin via reflection.
 * All methods return safe defaults if CombatLOG is not installed.
 */
public final class CombatLogHook {

    private static final Logger LOGGER = Logger.getLogger("ServerTrades");

    private Object apiInstance;
    private Method isInCombatMethod;
    private Method getRemainingSecondsMethod;
    private boolean available;

    public CombatLogHook() {
        try {
            Class<?> apiClass = Class.forName("pt.henrique.combatlog.api.CombatLogApi");
            apiInstance = Bukkit.getServicesManager().load(apiClass);
            if (apiInstance != null) {
                isInCombatMethod = apiClass.getMethod("isInCombat", UUID.class);
                getRemainingSecondsMethod = apiClass.getMethod("getRemainingSeconds", UUID.class);
                available = true;
            }
        } catch (ClassNotFoundException ignored) {
            // CombatLOG not on classpath — expected when plugin is absent
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to hook into CombatLOG API", e);
        }
    }

    /**
     * @return true if CombatLOG is installed and the API was loaded successfully
     */
    public boolean isAvailable() {
        return available;
    }

    /**
     * @return true if the player is currently in combat, false if not or if CombatLOG is absent
     */
    public boolean isInCombat(UUID playerId) {
        if (!available) return false;
        try {
            return (boolean) isInCombatMethod.invoke(apiInstance, playerId);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error checking combat status", e);
            return false;
        }
    }

    /**
     * @return remaining combat seconds, or 0 if not in combat or CombatLOG is absent
     */
    public int getRemainingSeconds(UUID playerId) {
        if (!available) return 0;
        try {
            return (int) getRemainingSecondsMethod.invoke(apiInstance, playerId);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error checking remaining combat seconds", e);
            return 0;
        }
    }
}

