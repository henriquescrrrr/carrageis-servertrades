package pt.henrique.servertrades.chat;

import pt.henrique.servertrades.config.ConfigManager;
import pt.henrique.servertrades.config.LangManager;
import pt.henrique.servertrades.trade.TradeManager;
import pt.henrique.servertrades.trade.TradeSession;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

public final class TradeChatManager implements Listener {

    private final JavaPlugin plugin;
    private final TradeManager tradeManager;
    private final ConfigManager configManager;
    private final LangManager langManager;

    public TradeChatManager(JavaPlugin plugin, TradeManager tradeManager, ConfigManager configManager, LangManager langManager) {
        this.plugin = plugin;
        this.tradeManager = tradeManager;
        this.configManager = configManager;
        this.langManager = langManager;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        TradeSession session = tradeManager.getSession(playerId);
        if (session == null) return;
        if (!session.isChatMode(playerId)) return;

        // Cancel the public chat message
        event.setCancelled(true);

        // Get the plain text message, then escape any MiniMessage tags so that
        // player-supplied input cannot inject formatting, clickable/hover components
        // (e.g. <click:run_command:...>) or trigger a parser DoS when the format
        // string is later deserialized by MiniMessage.
        String rawText = PlainTextComponentSerializer.plainText().serialize(event.message());
        String messageText = MiniMessage.miniMessage().escapeTags(rawText);

        // Schedule on main thread for safety
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player other = Bukkit.getPlayer(session.getOther(playerId));

            // Each player sees the chat format in their own language
            player.sendMessage(langManager.getMessage(player, "chat-format",
                    "player", player.getName(),
                    "message", messageText));
            if (other != null) {
                other.sendMessage(langManager.getMessage(other, "chat-format",
                        "player", player.getName(),
                        "message", messageText));
                playSound(other, configManager.getSoundChatMessage());
            }
            playSound(player, configManager.getSoundChatMessage());
        });
    }

    private void playSound(Player player, String sound) {
        if (player == null || sound == null || sound.isEmpty()) return;
        player.playSound(player.getLocation(), sound,
                configManager.getSoundVolume(), configManager.getSoundPitch());
    }
}

