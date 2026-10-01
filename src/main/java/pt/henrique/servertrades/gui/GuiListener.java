package pt.henrique.servertrades.gui;

import pt.henrique.servertrades.config.ConfigManager;
import pt.henrique.servertrades.config.LangManager;
import pt.henrique.servertrades.trade.TradeManager;
import pt.henrique.servertrades.trade.TradeSession;
import pt.henrique.servertrades.trade.TradeState;
import pt.henrique.servertrades.util.ContainerItemUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.UUID;

public final class GuiListener implements Listener {

    private final JavaPlugin plugin;
    private final TradeManager tradeManager;
    private final ConfigManager configManager;
    private final LangManager langManager;

    // Track status indicator clear tasks to cancel them if needed
    private BukkitTask statusClearTask;

    // Track title revert tasks (accept/decline title → default title after 3s)
    private BukkitTask titleRevertTask;

    public GuiListener(JavaPlugin plugin, TradeManager tradeManager, ConfigManager configManager, LangManager langManager) {
        this.plugin = plugin;
        this.tradeManager = tradeManager;
        this.configManager = configManager;
        this.langManager = langManager;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        UUID playerId = player.getUniqueId();
        TradeSession session = tradeManager.getSession(playerId);
        if (session == null) return;

        TradeGui gui = tradeManager.getGui(session);
        if (gui == null) return;

        Inventory clickedInv = event.getClickedInventory();
        Inventory topInv = event.getView().getTopInventory();

        // If this isn't our trade GUI at all, ignore
        if (!gui.isTradeInventory(topInv)) return;

        // --- Click in the BOTTOM (player) inventory → try to add item to offer ---
        if (clickedInv != null && clickedInv.equals(event.getView().getBottomInventory())) {
            event.setCancelled(true);

            if (session.getState() == TradeState.COUNTDOWN || session.getState() == TradeState.COMPLETED
                    || session.getState() == TradeState.CANCELLED) return;

            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType() == Material.AIR) return;

            // Blacklist check — material and lore patterns
            if (isBlacklisted(clicked)) {
                player.sendMessage(langManager.getMessage(player, "item-blacklisted"));
                return;
            }

            // The same rules over everything the item carries. A shulker box, a bundle or a
            // loaded SULFUR_CUBE_BUCKET crosses the trade intact, so a blacklisted material
            // or lore keyword inside one reaches the other player untouched.
            for (ItemStack nested : ContainerItemUtil.flattenPayload(clicked)) {
                if (isBlacklisted(nested)) {
                    player.sendMessage(langManager.getMessage(player, "item-blacklisted-content"));
                    return;
                }
            }

            // Max items check
            if (session.getOfferCount(playerId) >= configManager.getMaxItemsPerTrade()) {
                player.sendMessage(langManager.getMessage(player, "max-items-reached"));
                return;
            }

            // Add the item to the session
            int slotIndex = session.addOffer(playerId, clicked);
            if (slotIndex == -1) {
                player.sendMessage(langManager.getMessage(player, "max-items-reached"));
                return;
            }

            // Remove from player inventory
            event.getView().getBottomInventory().setItem(event.getSlot(), null);

            // Notify offer changed — status indicator
            showOfferChangedStatus(session, gui, player);

            // Refresh GUI & play sound
            gui.refreshBoth();
            playSound(player, configManager.getSoundItemAdd());
            return;
        }

        // --- Click in the TOP (trade GUI) inventory ---
        event.setCancelled(true);

        if (clickedInv == null || !gui.isTradeInventory(clickedInv)) return;

        int slot = event.getRawSlot();

        // Our offer slots (1-8): remove item if filled
        if (TradeGui.isOurOfferSlot(slot)) {
            if (session.getState() == TradeState.COUNTDOWN || session.getState() == TradeState.COMPLETED
                    || session.getState() == TradeState.CANCELLED) return;

            int offerIndex = TradeGui.guiSlotToOfferIndex(slot);
            ItemStack removed = session.removeOffer(playerId, offerIndex);
            if (removed != null) {
                // Return to player's inventory; overflow drops at feet
                var leftover = player.getInventory().addItem(removed);
                leftover.values().forEach(item ->
                        player.getWorld().dropItemNaturally(player.getLocation(), item));

                showOfferChangedStatus(session, gui, player);
                gui.refreshBoth();
                playSound(player, configManager.getSoundItemRemove());
            }
            return;
        }

        // Their offer slots, separator, heads, filler → blocked (already cancelled)
        if (TradeGui.isTheirOfferSlot(slot) || TradeGui.isFillerSlot(slot)) {
            return;
        }

        // Accept button
        if (slot == TradeGui.SLOT_ACCEPT) {
            if (session.getState() == TradeState.COUNTDOWN || session.getState() == TradeState.COMPLETED
                    || session.getState() == TradeState.CANCELLED) return;

            // Block empty trades — no items offered by either side
            if (session.getOfferCount(session.getPlayerA()) == 0 && session.getOfferCount(session.getPlayerB()) == 0) {
                player.sendMessage(langManager.getMessage(player, "trade-empty"));
                return;
            }

            boolean bothAccepted = session.accept(playerId);

            // Show status indicator instead of chat message
            int acceptCount = (session.hasAccepted(session.getPlayerA()) ? 1 : 0)
                    + (session.hasAccepted(session.getPlayerB()) ? 1 : 0);

            playSound(player, configManager.getSoundPlayerAccepted());
            Player other = getOtherPlayer(session, playerId);
            if (other != null) {
                playSound(other, configManager.getSoundPlayerAccepted());
            }

            if (bothAccepted) {
                // Show "both accepted" status on slot 13
                gui.setStatusIndicator("gui-status-both-accepted", Material.YELLOW_STAINED_GLASS_PANE);

                gui.refreshBoth();

                // Update inventory title (set once, stays during countdown)
                cancelTitleRevert();
                gui.showTitleStatus("gui-status-both-accepted");

                // Start countdown
                int countdownSeconds = configManager.getAcceptCountdown();
                session.startCountdown(plugin, countdownSeconds,
                        // onTick
                        (remaining) -> {
                            gui.updateCountdown(remaining);
                            gui.setStatusIndicator("gui-countdown", Material.YELLOW_STAINED_GLASS_PANE,
                                    "seconds", String.valueOf(remaining));
                            Player a = getPlayer(session.getPlayerA());
                            Player b = getPlayer(session.getPlayerB());
                            if (a != null) {
                                playSound(a, remaining == 1
                                        ? configManager.getSoundCountdownFinal()
                                        : configManager.getSoundCountdownTick());
                            }
                            if (b != null) {
                                playSound(b, remaining == 1
                                        ? configManager.getSoundCountdownFinal()
                                        : configManager.getSoundCountdownTick());
                            }
                        },
                        // onComplete
                        () -> tradeManager.completeTrade(session)
                );
            } else {
                // Show single-accept status, clear after 3 seconds
                gui.setStatusIndicator("gui-status-accepted", Material.LIME_STAINED_GLASS_PANE,
                        "player", player.getName(), "count", String.valueOf(acceptCount));
                scheduleStatusClear(gui);

                gui.refreshBoth();

                // Update inventory title, revert after 3 seconds
                gui.showTitleStatus("gui-status-accepted",
                        "player", player.getName(), "count", String.valueOf(acceptCount));
                scheduleTitleRevert(gui, session);
            }

            return;
        }

        // Decline button
        if (slot == TradeGui.SLOT_DECLINE) {
            if (session.getState() == TradeState.COMPLETED || session.getState() == TradeState.CANCELLED) return;

            session.decline(playerId);

            // Show decline status indicator
            gui.setStatusIndicator("gui-status-declined", Material.RED_STAINED_GLASS_PANE,
                    "player", player.getName());
            scheduleStatusClear(gui);

            playSound(player, configManager.getSoundPlayerDeclined());
            Player other = getOtherPlayer(session, playerId);
            if (other != null) {
                playSound(other, configManager.getSoundPlayerDeclined());
            }

            gui.refreshBoth();

            // Update inventory title, revert after 3 seconds
            gui.showTitleStatus("gui-status-declined", "player", player.getName());
            scheduleTitleRevert(gui, session);
            return;
        }

        // Chat button
        if (slot == TradeGui.SLOT_CHAT) {
            session.toggleChatMode(playerId);
            if (session.isChatMode(playerId)) {
                // Chat mode turned ON → close GUI to let player type
                player.sendMessage(langManager.getMessage(player, "chat-enabled"));
                gui.refreshFor(playerId); // update glint before closing
                // closeInventory will trigger onInventoryClose → starts background timeout
                player.closeInventory();
            } else {
                // Chat mode turned OFF → stay in GUI
                player.sendMessage(langManager.getMessage(player, "chat-disabled"));
                gui.refreshFor(playerId);
            }
            return;
        }

        // Cancel button
        if (slot == TradeGui.SLOT_CANCEL) {
            tradeManager.cancelSession(session, "trade-cancelled");
            return;
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        TradeSession session = tradeManager.getSession(player.getUniqueId());
        if (session == null) return;

        TradeGui gui = tradeManager.getGui(session);
        if (gui == null || !gui.isTradeInventory(event.getView().getTopInventory())) return;

        // Cancel drag if any slot is in the top inventory (slots 0-35)
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < 36) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;

        UUID playerId = player.getUniqueId();
        TradeSession session = tradeManager.getSession(playerId);
        if (session == null) return;

        // If the trade is already completed or cancelled, don't do anything
        if (session.getState() == TradeState.COMPLETED || session.getState() == TradeState.CANCELLED) return;

        TradeGui gui = tradeManager.getGui(session);
        if (gui == null || !gui.isTradeInventory(event.getInventory())) return;

        // Skip close events caused by title updates (reopenWithTitle)
        if (gui.isReopening()) return;

        // If guiOpen is already false, this is a duplicate close event — skip
        if (!session.isGuiOpen(playerId)) return;

        // Player closed the GUI — enter background trade mode (DON'T cancel the trade)
        session.setGuiOpen(playerId, false);

        // Start background timeout with BossBar
        int timeoutSeconds = configManager.getBackgroundTimeoutSeconds();
        Component barTitle = langManager.getMessage(player, "trade-bossbar");

        session.startBackgroundTimeout(playerId, plugin, timeoutSeconds, barTitle, () -> {
            // Timeout expired — cancel the trade
            tradeManager.cancelSession(session, "trade-cancelled-timeout");
        });
    }

    // --- Helpers ---

    private void showOfferChangedStatus(TradeSession session, TradeGui gui, Player changer) {
        gui.setStatusIndicator("offer-changed", Material.ORANGE_STAINED_GLASS_PANE);
        scheduleStatusClear(gui);
    }

    private void scheduleStatusClear(TradeGui gui) {
        if (statusClearTask != null && !statusClearTask.isCancelled()) {
            statusClearTask.cancel();
        }
        statusClearTask = Bukkit.getScheduler().runTaskLater(plugin, gui::clearStatusIndicator, 60L); // 3 seconds
    }

    private void scheduleTitleRevert(TradeGui gui, TradeSession session) {
        cancelTitleRevert();
        titleRevertTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (session.getState() != TradeState.COMPLETED && session.getState() != TradeState.CANCELLED) {
                gui.resetBothTitles();
            }
        }, 60L); // 3 seconds
    }

    private void cancelTitleRevert() {
        if (titleRevertTask != null && !titleRevertTask.isCancelled()) {
            titleRevertTask.cancel();
            titleRevertTask = null;
        }
    }

    private Player getOtherPlayer(TradeSession session, UUID playerId) {
        UUID otherId = session.getOther(playerId);
        return otherId != null ? getPlayer(otherId) : null;
    }

    private Player getPlayer(UUID uuid) {
        return Bukkit.getPlayer(uuid);
    }

    private void playSound(Player player, String sound) {
        if (sound == null || sound.isEmpty()) return;
        player.playSound(player.getLocation(), sound,
                configManager.getSoundVolume(), configManager.getSoundPitch());
    }

    private boolean isBlacklisted(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;
        if (configManager.getBlacklistedItems().contains(item.getType())) return true;
        return configManager.isBlacklistByLoreEnabled() && isLoreBlacklisted(item);
    }

    private boolean isLoreBlacklisted(ItemStack item) {
        if (!item.hasItemMeta() || !item.getItemMeta().hasLore()) return false;
        List<Component> lore = item.getItemMeta().lore();
        if (lore == null) return false;

        List<String> patterns = configManager.getBlacklistByLorePatterns();
        for (Component line : lore) {
            String plain = PlainTextComponentSerializer.plainText().serialize(line);
            for (String pattern : patterns) {
                if (plain.contains(pattern)) return true;
            }
        }
        return false;
    }
}
