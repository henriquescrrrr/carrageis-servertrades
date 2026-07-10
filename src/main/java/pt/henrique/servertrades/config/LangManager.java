package pt.henrique.servertrades.config;

import pt.henrique.servertrades.hook.PlayerSettingsHook;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

public final class LangManager {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final PlayerSettingsHook playerSettingsHook;

    // All loaded language configs keyed by locale code (e.g. "en_US")
    private final Map<String, YamlConfiguration> languageConfigs = new HashMap<>();
    private final Map<String, String> prefixes = new HashMap<>();
    private String defaultLanguage;

    public LangManager(JavaPlugin plugin, ConfigManager configManager, PlayerSettingsHook playerSettingsHook) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.playerSettingsHook = playerSettingsHook;
        load();
    }

    public void load() {
        defaultLanguage = configManager.getLanguage();
        languageConfigs.clear();
        prefixes.clear();

        // Save bundled defaults if they don't already exist on disk
        saveDefaultLang("en_US");
        saveDefaultLang("pt_PT");
        saveDefaultLang("fr_FR");

        // Load every .yml file found in the lang/ folder
        File langFolder = new File(plugin.getDataFolder(), "lang");
        if (langFolder.exists() && langFolder.isDirectory()) {
            File[] files = langFolder.listFiles((dir, name) -> name.endsWith(".yml"));
            if (files != null) {
                for (File file : files) {
                    String locale = file.getName().replace(".yml", "");
                    YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
                    languageConfigs.put(locale, cfg);
                    prefixes.put(locale, cfg.getString("prefix", ""));
                }
            }
        }

        // Ensure the configured default language is available
        if (!languageConfigs.containsKey(defaultLanguage)) {
            plugin.getLogger().warning("Language file '" + defaultLanguage + ".yml' not found, falling back to en_US.");
            defaultLanguage = "en_US";
        }
    }

    private void saveDefaultLang(String locale) {
        File langFolder = new File(plugin.getDataFolder(), "lang");
        File target = new File(langFolder, locale + ".yml");
        if (!target.exists()) {
            langFolder.mkdirs();
            String resourcePath = "lang/" + locale + ".yml";
            InputStream in = plugin.getResource(resourcePath);
            if (in != null) {
                try {
                    Files.copy(in, target.toPath());
                } catch (IOException e) {
                    plugin.getLogger().severe("Failed to save default lang file: " + locale + ".yml");
                }
            }
        }
    }

    // --- Language resolution ---

    /**
     * Determines the language to use for a given player.
     * Checks PlayerSettings first, then falls back to the global default.
     */
    public String getPlayerLanguage(Player player) {
        if (playerSettingsHook != null && playerSettingsHook.isAvailable()) {
            String lang = playerSettingsHook.getLanguage(player);
            if (lang != null && languageConfigs.containsKey(lang)) {
                return lang;
            }
        }
        return defaultLanguage;
    }

    // --- Per-player messages ---

    /**
     * Gets a translated message for a specific player (uses their language preference).
     */
    public Component getMessage(Player player, String key, String... placeholders) {
        String locale = getPlayerLanguage(player);
        return getMessageForLocale(locale, key, placeholders);
    }

    /**
     * Gets a translated message using the server's default language.
     * Use this when there is no player context (e.g. console, shared logic).
     */
    public Component getMessage(String key, String... placeholders) {
        return getMessageForLocale(defaultLanguage, key, placeholders);
    }

    /**
     * Gets the raw MiniMessage string for a specific player.
     */
    public String getRaw(Player player, String key, String... placeholders) {
        String locale = getPlayerLanguage(player);
        return getRawForLocale(locale, key, placeholders);
    }

    /**
     * Gets the raw MiniMessage string using the server's default language.
     */
    public String getRaw(String key, String... placeholders) {
        return getRawForLocale(defaultLanguage, key, placeholders);
    }

    // --- Internal ---

    private Component getMessageForLocale(String locale, String key, String... placeholders) {
        String raw = resolveRaw(locale, key, placeholders);
        if (raw.isEmpty()) return Component.empty();
        return MINI.deserialize(raw);
    }

    private String getRawForLocale(String locale, String key, String... placeholders) {
        return resolveRaw(locale, key, placeholders);
    }

    private String resolveRaw(String locale, String key, String... placeholders) {
        YamlConfiguration cfg = languageConfigs.get(locale);
        if (cfg == null) cfg = languageConfigs.get(defaultLanguage);
        if (cfg == null) return "";

        String raw = cfg.getString(key, "");
        if (raw.isEmpty()) return "";

        String prefix = prefixes.getOrDefault(locale, "");
        raw = raw.replace("{prefix}", prefix);

        for (int i = 0; i + 1 < placeholders.length; i += 2) {
            raw = raw.replace("{" + placeholders[i] + "}", placeholders[i + 1]);
        }

        return raw;
    }
}
