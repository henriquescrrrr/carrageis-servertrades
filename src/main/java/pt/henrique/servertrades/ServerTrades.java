package pt.henrique.servertrades;

import pt.henrique.servertrades.chat.TradeChatManager;
import pt.henrique.servertrades.combat.CombatLogHook;
import pt.henrique.servertrades.command.TradeCommand;
import pt.henrique.servertrades.config.ConfigManager;
import pt.henrique.servertrades.config.LangManager;
import pt.henrique.servertrades.gui.GuiListener;
import pt.henrique.servertrades.hook.PlayerSettingsHook;
import pt.henrique.servertrades.listener.CombatListener;
import pt.henrique.servertrades.listener.PlayerListener;
import pt.henrique.servertrades.listener.TradeProtectionListener;
import pt.henrique.servertrades.storage.PendingTradeStorage;
import pt.henrique.servertrades.trade.TradeManager;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

public final class ServerTrades extends JavaPlugin {

    private ConfigManager configManager;
    private LangManager langManager;
    private CombatLogHook combatLogHook;
    private PlayerSettingsHook playerSettingsHook;
    private PendingTradeStorage storage;
    private TradeManager tradeManager;

    @Override
    public void onEnable() {
        // Paper plugins IGNORE the permissions: block in paper-plugin.yml, so the nodes
        // must be registered at runtime. Without this, an undeclared node resolves to
        // "op-only" (hasPermission returns false for non-ops), which would silently lock
        // every regular player out of /trade despite the documented default of true.
        registerPermissions();

        configManager = new ConfigManager(this);

        playerSettingsHook = new PlayerSettingsHook();
        playerSettingsHook.init(getLogger());

        langManager = new LangManager(this, configManager, playerSettingsHook);
        combatLogHook = new CombatLogHook();
        storage = new PendingTradeStorage(this);
        tradeManager = new TradeManager(this, configManager, langManager, combatLogHook, storage);

        // Register listeners
        getServer().getPluginManager().registerEvents(new GuiListener(this, tradeManager, configManager, langManager), this);
        getServer().getPluginManager().registerEvents(new PlayerListener(tradeManager, configManager, langManager), this);
        getServer().getPluginManager().registerEvents(new TradeProtectionListener(tradeManager), this);
        getServer().getPluginManager().registerEvents(new TradeChatManager(this, tradeManager, configManager, langManager), this);

        // Register CombatListener only if CombatLOG is available
        if (combatLogHook.isAvailable()) {
            getServer().getPluginManager().registerEvents(new CombatListener(tradeManager, configManager, langManager), this);
            getLogger().info("CombatLOG detected — combat integration enabled.");
        } else {
            getLogger().info("CombatLOG not found — combat checks disabled.");
        }

        // Register commands
        new TradeCommand(this, tradeManager, configManager, langManager).register();

        getLogger().info("ServerTrades enabled.");
    }

    @Override
    public void onDisable() {
        if (tradeManager != null) {
            tradeManager.cancelAll();
        }
        if (storage != null) {
            storage.close();
        }
        getLogger().info("ServerTrades disabled.");
    }

    /**
     * Registers permission nodes at runtime. Required because Paper plugins do not read
     * the permissions: block from paper-plugin.yml. Idempotent — skips nodes already
     * present so a /reload or re-enable does not throw on duplicate registration.
     */
    private void registerPermissions() {
        PluginManager pm = getServer().getPluginManager();
        addPermissionIfAbsent(pm, "servertrades.use",
                "Use trade commands (/trade and its subcommands)", PermissionDefault.TRUE);
        addPermissionIfAbsent(pm, "servertrades.admin",
                "Access to admin commands (e.g. /trade reload)", PermissionDefault.OP);
    }

    private void addPermissionIfAbsent(PluginManager pm, String node, String description, PermissionDefault def) {
        if (pm.getPermission(node) != null) return;
        pm.addPermission(new Permission(node, description, def));
    }

    public ConfigManager getConfigManager() {
        return configManager;
    }

    public LangManager getLangManager() {
        return langManager;
    }

    public CombatLogHook getCombatLogHook() {
        return combatLogHook;
    }

    public TradeManager getTradeManager() {
        return tradeManager;
    }

    public PlayerSettingsHook getPlayerSettingsHook() {
        return playerSettingsHook;
    }
}
