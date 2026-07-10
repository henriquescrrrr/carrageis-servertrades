package pt.henrique.servertrades.config;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.stream.Collectors;

public final class ConfigManager {

    private final JavaPlugin plugin;

    // trade
    private int requestTimeout;
    private int requestCooldown;
    private int acceptCountdown;
    private int maxDistance;
    private boolean cancelOnDamage;
    private boolean cancelOnMove;
    private int backgroundTimeoutSeconds;
    private int maxItemsPerTrade;
    private List<Material> blacklistedItems;
    private boolean blacklistByLoreEnabled;
    private List<String> blacklistByLorePatterns;

    // combat
    private boolean blockInCombat;
    private boolean cancelOnCombat;

    // gui
    private String guiTitle;
    private Material separatorMaterial;
    private Material acceptMaterial;
    private Material declineMaterial;
    private Material chatMaterial;
    private Material cancelMaterial;
    private Material countdownMaterial;
    private String statusReady;
    private String statusNotReady;
    private String statusCountdown;

    // sounds
    private String soundTradeOpen;
    private String soundItemAdd;
    private String soundItemRemove;
    private String soundPlayerAccepted;
    private String soundPlayerDeclined;
    private String soundCountdownTick;
    private String soundCountdownFinal;
    private String soundTradeComplete;
    private String soundTradeCancelled;
    private String soundChatMessage;
    private String soundRequestReceived;
    private float soundVolume;
    private float soundPitch;

    // misc
    private boolean persistInterruptedTrades;
    private boolean logTrades;

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
        load();
    }

    public void load() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration cfg = plugin.getConfig();

        // trade
        requestTimeout = cfg.getInt("trade.request-timeout", 60);
        requestCooldown = cfg.getInt("trade.request-cooldown", 10);
        acceptCountdown = cfg.getInt("trade.accept-countdown", 5);
        maxDistance = cfg.getInt("trade.max-distance", -1);
        cancelOnDamage = cfg.getBoolean("trade.cancel-on-damage", false);
        cancelOnMove = cfg.getBoolean("trade.cancel-on-move", false);
        backgroundTimeoutSeconds = cfg.getInt("trade.background-timeout-seconds", 120);
        maxItemsPerTrade = cfg.getInt("trade.max-items-per-trade", 8);
        blacklistedItems = cfg.getStringList("trade.blacklisted-items").stream()
                .map(s -> {
                    try { return Material.valueOf(s.toUpperCase()); }
                    catch (IllegalArgumentException e) {
                        plugin.getLogger().warning("Unknown blacklisted material: " + s);
                        return null;
                    }
                })
                .filter(m -> m != null)
                .collect(Collectors.toList());
        blacklistByLoreEnabled = cfg.getBoolean("trade.blacklist-by-lore.enabled", false);
        blacklistByLorePatterns = cfg.getStringList("trade.blacklist-by-lore.patterns");

        // combat
        blockInCombat = cfg.getBoolean("combat.block-in-combat", true);
        cancelOnCombat = cfg.getBoolean("combat.cancel-on-combat", true);

        // gui
        guiTitle = cfg.getString("gui.title", "<dark_gray>Trade: <white>{player}</white> ↔ <white>{target}</white>");
        separatorMaterial = parseMaterial(cfg.getString("gui.separator-material", "BLACK_STAINED_GLASS_PANE"));
        acceptMaterial = parseMaterial(cfg.getString("gui.accept-material", "LIME_STAINED_GLASS_PANE"));
        declineMaterial = parseMaterial(cfg.getString("gui.decline-material", "RED_STAINED_GLASS_PANE"));
        chatMaterial = parseMaterial(cfg.getString("gui.chat-material", "PURPLE_STAINED_GLASS_PANE"));
        cancelMaterial = parseMaterial(cfg.getString("gui.cancel-material", "RED_WOOL"));
        countdownMaterial = parseMaterial(cfg.getString("gui.countdown-material", "YELLOW_STAINED_GLASS_PANE"));
        statusReady = cfg.getString("gui.status-ready", "<green>✔ Ready");
        statusNotReady = cfg.getString("gui.status-not-ready", "<red>✘ Not Ready");
        statusCountdown = cfg.getString("gui.status-countdown", "<yellow>⏳ Trading in {seconds}s...");

        // sounds
        soundTradeOpen = cfg.getString("sounds.trade-open", "minecraft:ui.button.click");
        soundItemAdd = cfg.getString("sounds.item-add", "minecraft:entity.item.pickup");
        soundItemRemove = cfg.getString("sounds.item-remove", "minecraft:entity.item_frame.remove_item");
        soundPlayerAccepted = cfg.getString("sounds.player-accepted", "minecraft:block.note_block.pling");
        soundPlayerDeclined = cfg.getString("sounds.player-declined", "minecraft:block.note_block.bass");
        soundCountdownTick = cfg.getString("sounds.countdown-tick", "minecraft:block.note_block.hat");
        soundCountdownFinal = cfg.getString("sounds.countdown-final", "minecraft:block.note_block.bell");
        soundTradeComplete = cfg.getString("sounds.trade-complete", "minecraft:entity.player.levelup");
        soundTradeCancelled = cfg.getString("sounds.trade-cancelled", "minecraft:entity.villager.no");
        soundChatMessage = cfg.getString("sounds.chat-message", "minecraft:block.note_block.chime");
        soundRequestReceived = cfg.getString("sounds.request-received", "minecraft:entity.experience_orb.pickup");
        soundVolume = (float) cfg.getDouble("sounds.volume", 1.0);
        soundPitch = (float) cfg.getDouble("sounds.pitch", 1.0);

        // misc
        persistInterruptedTrades = cfg.getBoolean("persist-interrupted-trades", true);
        logTrades = cfg.getBoolean("log-trades", true);
    }

    private Material parseMaterial(String name) {
        try {
            return Material.valueOf(name.toUpperCase());
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Unknown material: " + name + ", defaulting to STONE");
            return Material.STONE;
        }
    }

    // --- Getters ---

    public String getLanguage() {
        return plugin.getConfig().getString("language", "pt_PT");
    }

    public int getRequestTimeout() { return requestTimeout; }
    public int getRequestCooldown() { return requestCooldown; }
    public int getAcceptCountdown() { return acceptCountdown; }
    public int getMaxDistance() { return maxDistance; }
    public boolean isCancelOnDamage() { return cancelOnDamage; }
    public boolean isCancelOnMove() { return cancelOnMove; }
    public int getBackgroundTimeoutSeconds() { return backgroundTimeoutSeconds; }
    public int getMaxItemsPerTrade() { return maxItemsPerTrade; }
    public List<Material> getBlacklistedItems() { return blacklistedItems; }
    public boolean isBlacklistByLoreEnabled() { return blacklistByLoreEnabled; }
    public List<String> getBlacklistByLorePatterns() { return blacklistByLorePatterns; }

    public boolean isBlockInCombat() { return blockInCombat; }
    public boolean isCancelOnCombat() { return cancelOnCombat; }

    public String getGuiTitle() { return guiTitle; }
    public Material getSeparatorMaterial() { return separatorMaterial; }
    public Material getAcceptMaterial() { return acceptMaterial; }
    public Material getDeclineMaterial() { return declineMaterial; }
    public Material getChatMaterial() { return chatMaterial; }
    public Material getCancelMaterial() { return cancelMaterial; }
    public Material getCountdownMaterial() { return countdownMaterial; }
    public String getStatusReady() { return statusReady; }
    public String getStatusNotReady() { return statusNotReady; }
    public String getStatusCountdown() { return statusCountdown; }

    public String getSoundTradeOpen() { return soundTradeOpen; }
    public String getSoundItemAdd() { return soundItemAdd; }
    public String getSoundItemRemove() { return soundItemRemove; }
    public String getSoundPlayerAccepted() { return soundPlayerAccepted; }
    public String getSoundPlayerDeclined() { return soundPlayerDeclined; }
    public String getSoundCountdownTick() { return soundCountdownTick; }
    public String getSoundCountdownFinal() { return soundCountdownFinal; }
    public String getSoundTradeComplete() { return soundTradeComplete; }
    public String getSoundTradeCancelled() { return soundTradeCancelled; }
    public String getSoundChatMessage() { return soundChatMessage; }
    public String getSoundRequestReceived() { return soundRequestReceived; }
    public float getSoundVolume() { return soundVolume; }
    public float getSoundPitch() { return soundPitch; }

    public boolean isPersistInterruptedTrades() { return persistInterruptedTrades; }
    public boolean isLogTrades() { return logTrades; }
}

