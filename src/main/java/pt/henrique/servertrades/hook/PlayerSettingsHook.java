package pt.henrique.servertrades.hook;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Optional hook into the PlayerSettings plugin via reflection.
 * Returns null/safe defaults if PlayerSettings is not installed.
 */
public final class PlayerSettingsHook {

    private Object settingsProvider;
    private Method getLanguageMethod;
    private boolean available;

    public void init(Logger logger) {
        try {
            if (Bukkit.getPluginManager().getPlugin("PlayerSettings") == null) {
                available = false;
                return;
            }
            Class<?> apiClass = Class.forName("pt.henrique.playersettings.api.PlayerSettingsApi");
            var reg = Bukkit.getServicesManager().getRegistration(apiClass);
            if (reg != null && reg.getProvider() != null) {
                settingsProvider = reg.getProvider();
                getLanguageMethod = settingsProvider.getClass().getMethod("getLanguage", UUID.class);
                available = true;
                logger.info("PlayerSettings hook enabled — per-player language active.");
            }
        } catch (Exception e) {
            available = false;
        }
    }

    /**
     * @return the player's language code (e.g. "en_US"), or null if unavailable
     */
    public String getLanguage(Player player) {
        if (!available) return null;
        try {
            return (String) getLanguageMethod.invoke(settingsProvider, player.getUniqueId());
        } catch (Exception e) {
            return null;
        }
    }

    public boolean isAvailable() {
        return available;
    }
}

