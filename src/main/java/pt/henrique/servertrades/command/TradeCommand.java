package pt.henrique.servertrades.command;

import pt.henrique.servertrades.config.ConfigManager;
import pt.henrique.servertrades.config.LangManager;
import pt.henrique.servertrades.trade.TradeManager;
import pt.henrique.servertrades.trade.TradeSession;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

@SuppressWarnings("UnstableApiUsage")
public final class TradeCommand {

    private final JavaPlugin plugin;
    private final TradeManager tradeManager;
    private final ConfigManager configManager;
    private final LangManager langManager;

    public TradeCommand(JavaPlugin plugin, TradeManager tradeManager, ConfigManager configManager, LangManager langManager) {
        this.plugin = plugin;
        this.tradeManager = tradeManager;
        this.configManager = configManager;
        this.langManager = langManager;
    }

    public void register() {
        LifecycleEventManager<Plugin> manager = plugin.getLifecycleManager();
        manager.registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            final Commands commands = event.registrar();

            LiteralCommandNode<CommandSourceStack> tradeNode = Commands.literal("trade")
                    // Gate the whole command tree behind the documented base permission
                    // (default true) so servers can actually restrict who may trade.
                    .requires(src -> src.getSender().hasPermission("servertrades.use"))
                    // /trade (no args) — reopen GUI if in active trade
                    .executes(ctx -> {
                        if (!(ctx.getSource().getExecutor() instanceof Player player)) return 0;
                        UUID playerId = player.getUniqueId();
                        TradeSession session = tradeManager.getSession(playerId);
                        if (session != null && !session.isGuiOpen(playerId)) {
                            tradeManager.reopenGui(player);
                            return Command.SINGLE_SUCCESS;
                        }
                        // No active trade — show usage or do nothing
                        return 0;
                    })
                    // /trade accept
                    .then(Commands.literal("accept")
                            .executes(ctx -> {
                                if (!(ctx.getSource().getExecutor() instanceof Player player)) return 0;
                                tradeManager.acceptRequest(player);
                                return Command.SINGLE_SUCCESS;
                            }))
                    // /trade deny
                    .then(Commands.literal("deny")
                            .executes(ctx -> {
                                if (!(ctx.getSource().getExecutor() instanceof Player player)) return 0;
                                tradeManager.denyRequest(player);
                                return Command.SINGLE_SUCCESS;
                            }))
                    // /trade cancel
                    .then(Commands.literal("cancel")
                            .executes(ctx -> {
                                if (!(ctx.getSource().getExecutor() instanceof Player player)) return 0;
                                UUID playerId = player.getUniqueId();
                                TradeSession session = tradeManager.getSession(playerId);
                                if (session != null) {
                                    tradeManager.cancelSession(session, "trade-cancelled");
                                } else if (tradeManager.hasOutgoingRequest(playerId)) {
                                    tradeManager.cancelOutgoingRequest(playerId);
                                    player.sendMessage(langManager.getMessage(player, "request-cancelled"));
                                } else {
                                    player.sendMessage(langManager.getMessage(player, "no-pending-request"));
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                    // /trade toggle
                    .then(Commands.literal("toggle")
                            .executes(ctx -> {
                                if (!(ctx.getSource().getExecutor() instanceof Player player)) return 0;
                                boolean accepting = tradeManager.toggleRequests(player.getUniqueId());
                                player.sendMessage(langManager.getMessage(player, accepting ? "toggle-on" : "toggle-off"));
                                return Command.SINGLE_SUCCESS;
                            }))
                    // /trade chat — toggle trade chat from command line
                    .then(Commands.literal("chat")
                            .executes(ctx -> {
                                if (!(ctx.getSource().getExecutor() instanceof Player player)) return 0;
                                UUID playerId = player.getUniqueId();
                                TradeSession session = tradeManager.getSession(playerId);
                                if (session == null) {
                                    player.sendMessage(langManager.getMessage(player, "no-pending-request"));
                                    return 0;
                                }
                                session.toggleChatMode(playerId);
                                if (session.isChatMode(playerId)) {
                                    player.sendMessage(langManager.getMessage(player, "chat-enabled"));
                                } else {
                                    player.sendMessage(langManager.getMessage(player, "chat-disabled"));
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                    // /trade reload
                    .then(Commands.literal("reload")
                            .requires(src -> src.getSender().hasPermission("servertrades.admin"))
                            .executes(ctx -> {
                                try {
                                    configManager.load();
                                    langManager.load();
                                    if (ctx.getSource().getSender() instanceof Player player) {
                                        player.sendMessage(langManager.getMessage(player, "reload-success"));
                                    } else {
                                        ctx.getSource().getSender().sendMessage(langManager.getMessage("reload-success"));
                                    }
                                } catch (Exception e) {
                                    if (ctx.getSource().getSender() instanceof Player player) {
                                        player.sendMessage(langManager.getMessage(player, "reload-failed", "error", e.getMessage()));
                                    } else {
                                        ctx.getSource().getSender().sendMessage(
                                                langManager.getMessage("reload-failed", "error", e.getMessage()));
                                    }
                                }
                                return Command.SINGLE_SUCCESS;
                            }))
                    // /trade <player> — must be last (catches unmatched single-word args)
                    .then(Commands.argument("player", StringArgumentType.word())
                            .suggests((context, builder) -> {
                                if (!(context.getSource().getSender() instanceof Player sender)) {
                                    return builder.buildFuture();
                                }
                                String input = builder.getRemaining().toLowerCase();
                                for (Player online : Bukkit.getOnlinePlayers()) {
                                    if (online.getUniqueId().equals(sender.getUniqueId())) continue;
                                    if (online.getName().toLowerCase().startsWith(input)) {
                                        builder.suggest(online.getName());
                                    }
                                }
                                return builder.buildFuture();
                            })
                            .executes(ctx -> {
                                if (!(ctx.getSource().getExecutor() instanceof Player player)) return 0;
                                String targetName = StringArgumentType.getString(ctx, "player");
                                Player target = Bukkit.getPlayer(targetName);
                                if (target == null || !target.isOnline()) {
                                    player.sendMessage(langManager.getMessage(player, "player-not-found"));
                                    return 0;
                                }
                                // Self-trade guard at the command level
                                if (player.getUniqueId().equals(target.getUniqueId())) {
                                    player.sendMessage(langManager.getMessage(player, "cannot-trade-self"));
                                    return 0;
                                }

                                tradeManager.sendRequest(player, target);

                                // Send plain request notification (no clickable components)
                                sendRequestNotification(target, player.getName());
                                return Command.SINGLE_SUCCESS;
                            }))
                    .build();

            commands.register(tradeNode, "Send and manage trade requests", java.util.List.of("t"));
        });
    }

    /**
     * Sends the request notification to the target player.
     */
    private void sendRequestNotification(Player target, String senderName) {
        target.sendMessage(langManager.getMessage(target, "request-instructions"));

        // Play request-received sound
        String sound = configManager.getSoundRequestReceived();
        if (sound != null && !sound.isEmpty()) {
            target.playSound(target.getLocation(), sound,
                    configManager.getSoundVolume(), configManager.getSoundPitch());
        }
    }
}
