package pt.henrique.servertrades.trade;

import pt.henrique.servertrades.combat.CombatLogHook;
import pt.henrique.servertrades.config.ConfigManager;
import pt.henrique.servertrades.config.LangManager;
import pt.henrique.servertrades.gui.TradeGui;
import pt.henrique.servertrades.storage.PendingTradeStorage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public final class TradeManager {

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private final LangManager langManager;
    private final CombatLogHook combatLogHook;
    private final PendingTradeStorage storage;
    private final Logger logger;

    // Active sessions keyed by participant UUID (both players map to the same session)
    private final ConcurrentHashMap<UUID, TradeSession> activeSessions = new ConcurrentHashMap<>();

    // GUI instances keyed by session (identity-based)
    private final Map<TradeSession, TradeGui> activeGuis = Collections.synchronizedMap(new IdentityHashMap<>());

    // Outgoing requests: sender UUID → TradeRequest
    private final ConcurrentHashMap<UUID, TradeRequest> outgoingRequests = new ConcurrentHashMap<>();

    // Incoming requests: target UUID → TradeRequest
    private final ConcurrentHashMap<UUID, TradeRequest> incomingRequests = new ConcurrentHashMap<>();

    // Cooldowns: player UUID → expiry timestamp (millis)
    private final ConcurrentHashMap<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    // Players who have toggled off trade requests
    private final Set<UUID> toggledOff = ConcurrentHashMap.newKeySet();

    // Distance check task
    private BukkitTask distanceCheckTask;

    public TradeManager(JavaPlugin plugin, ConfigManager configManager, LangManager langManager,
                        CombatLogHook combatLogHook, PendingTradeStorage storage) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.langManager = langManager;
        this.combatLogHook = combatLogHook;
        this.storage = storage;
        this.logger = plugin.getLogger();
        startDistanceCheckTask();
    }

    // --- Requests ---

    public void sendRequest(Player sender, Player target) {
        UUID senderId = sender.getUniqueId();
        UUID targetId = target.getUniqueId();

        // Cannot trade yourself
        if (senderId.equals(targetId)) {
            sender.sendMessage(langManager.getMessage(sender, "cannot-trade-self"));
            return;
        }

        // Already in a trade
        if (activeSessions.containsKey(senderId)) {
            sender.sendMessage(langManager.getMessage(sender, "request-already-in-trade"));
            return;
        }
        if (activeSessions.containsKey(targetId)) {
            sender.sendMessage(langManager.getMessage(sender, "target-already-in-trade"));
            return;
        }

        // Already has a pending outgoing request
        if (outgoingRequests.containsKey(senderId)) {
            sender.sendMessage(langManager.getMessage(sender, "request-already-pending"));
            return;
        }

        // Target has toggled off
        if (toggledOff.contains(targetId)) {
            sender.sendMessage(langManager.getMessage(sender, "target-not-accepting"));
            return;
        }

        // Cooldown check
        Long cooldownExpiry = cooldowns.get(senderId);
        if (cooldownExpiry != null && System.currentTimeMillis() < cooldownExpiry) {
            long remaining = (cooldownExpiry - System.currentTimeMillis()) / 1000 + 1;
            sender.sendMessage(langManager.getMessage(sender, "request-cooldown", "seconds", String.valueOf(remaining)));
            return;
        }

        // Combat checks
        if (configManager.isBlockInCombat() && combatLogHook.isAvailable()) {
            if (combatLogHook.isInCombat(senderId)) {
                sender.sendMessage(langManager.getMessage(sender, "sender-in-combat"));
                return;
            }
            if (combatLogHook.isInCombat(targetId)) {
                sender.sendMessage(langManager.getMessage(sender, "target-in-combat"));
                return;
            }
        }

        // Create expiry task
        int timeoutSeconds = configManager.getRequestTimeout();
        BukkitTask expiryTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            expireRequest(senderId);
        }, timeoutSeconds * 20L);

        TradeRequest request = new TradeRequest(senderId, targetId, expiryTask);
        outgoingRequests.put(senderId, request);
        incomingRequests.put(targetId, request);

        // Set cooldown
        cooldowns.put(senderId, System.currentTimeMillis() + configManager.getRequestCooldown() * 1000L);

        // Notify both players
        sender.sendMessage(langManager.getMessage(sender, "request-sent",
                "target", target.getName(),
                "timeout", String.valueOf(timeoutSeconds)));
        target.sendMessage(langManager.getMessage(target, "request-received",
                "player", sender.getName()));
    }

    private void expireRequest(UUID senderId) {
        TradeRequest request = outgoingRequests.remove(senderId);
        if (request == null) return;
        incomingRequests.remove(request.getTarget());

        Player sender = Bukkit.getPlayer(senderId);
        Player target = Bukkit.getPlayer(request.getTarget());
        if (sender != null) sender.sendMessage(langManager.getMessage(sender, "request-expired"));
        if (target != null) target.sendMessage(langManager.getMessage(target, "request-expired"));
    }

    public void acceptRequest(Player target) {
        UUID targetId = target.getUniqueId();
        TradeRequest request = incomingRequests.remove(targetId);
        if (request == null) {
            target.sendMessage(langManager.getMessage(target, "no-pending-request"));
            return;
        }
        outgoingRequests.remove(request.getSender());
        request.cancel();

        Player sender = Bukkit.getPlayer(request.getSender());
        if (sender == null || !sender.isOnline()) {
            target.sendMessage(langManager.getMessage(target, "player-not-found"));
            return;
        }

        // Re-check: already in a trade
        if (activeSessions.containsKey(targetId)) {
            target.sendMessage(langManager.getMessage(target, "request-already-in-trade"));
            return;
        }
        if (activeSessions.containsKey(request.getSender())) {
            target.sendMessage(langManager.getMessage(target, "target-already-in-trade"));
            return;
        }

        // Combat checks before starting
        if (configManager.isBlockInCombat() && combatLogHook.isAvailable()) {
            if (combatLogHook.isInCombat(targetId)) {
                target.sendMessage(langManager.getMessage(target, "sender-in-combat"));
                return;
            }
            if (combatLogHook.isInCombat(request.getSender())) {
                target.sendMessage(langManager.getMessage(target, "target-in-combat"));
                return;
            }
        }

        // Create session
        TradeSession session = new TradeSession(request.getSender(), targetId);
        activeSessions.put(request.getSender(), session);
        activeSessions.put(targetId, session);

        // Create and open GUI
        TradeGui gui = new TradeGui(session, configManager, langManager);
        activeGuis.put(session, gui);
        gui.open();

        // Notify
        sender.sendMessage(langManager.getMessage(sender, "trade-opened", "player", target.getName()));
        target.sendMessage(langManager.getMessage(target, "trade-opened", "player", sender.getName()));

        // Play open sound
        playSound(sender, configManager.getSoundTradeOpen());
        playSound(target, configManager.getSoundTradeOpen());
    }

    public void denyRequest(Player target) {
        UUID targetId = target.getUniqueId();
        TradeRequest request = incomingRequests.remove(targetId);
        if (request == null) {
            target.sendMessage(langManager.getMessage(target, "no-pending-request"));
            return;
        }
        outgoingRequests.remove(request.getSender());
        request.cancel();

        Player sender = Bukkit.getPlayer(request.getSender());
        if (sender != null) sender.sendMessage(langManager.getMessage(sender, "request-denied"));
        target.sendMessage(langManager.getMessage(target, "request-denied"));
    }

    // --- Session access ---

    public TradeSession getSession(UUID playerId) {
        return activeSessions.get(playerId);
    }

    public TradeGui getGui(TradeSession session) {
        return activeGuis.get(session);
    }

    public void removeSession(TradeSession session) {
        activeSessions.remove(session.getPlayerA());
        activeSessions.remove(session.getPlayerB());
        activeGuis.remove(session);
    }

    /**
     * Reopens the trade GUI for a player who closed it.
     */
    public void reopenGui(Player player) {
        UUID playerId = player.getUniqueId();
        TradeSession session = getSession(playerId);
        if (session == null) return;
        if (session.getState() == TradeState.COMPLETED || session.getState() == TradeState.CANCELLED) return;
        // Already viewing the GUI — nothing to reopen (guards against /trade spam re-creating
        // the inventory and desyncing the client).
        if (session.isGuiOpen(playerId)) return;

        TradeGui gui = getGui(session);
        if (gui == null) return;

        // Cancel the background timeout and remove BossBar
        session.cancelBackgroundTimeout(playerId);
        session.setGuiOpen(playerId, true);

        // Reopen the GUI
        gui.reopenFor(playerId);

        player.sendMessage(langManager.getMessage(player, "trade-gui-reopened"));
        playSound(player, configManager.getSoundTradeOpen());
    }

    // --- Toggle ---

    public boolean toggleRequests(UUID playerId) {
        if (toggledOff.contains(playerId)) {
            toggledOff.remove(playerId);
            return true; // now accepting
        } else {
            toggledOff.add(playerId);
            return false; // now not accepting
        }
    }

    // --- Distance check ---

    private void startDistanceCheckTask() {
        int maxDistance = configManager.getMaxDistance();
        if (maxDistance <= 0) return;

        distanceCheckTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            // Collect unique sessions to avoid processing each session twice
            Set<TradeSession> checked = Collections.newSetFromMap(new IdentityHashMap<>());
            for (TradeSession session : activeSessions.values()) {
                if (!checked.add(session)) continue;
                if (session.getState() == TradeState.COMPLETED || session.getState() == TradeState.CANCELLED) continue;

                Player a = Bukkit.getPlayer(session.getPlayerA());
                Player b = Bukkit.getPlayer(session.getPlayerB());
                if (a == null || b == null) continue;

                if (!a.getWorld().equals(b.getWorld()) || a.getLocation().distanceSquared(b.getLocation()) > (double) maxDistance * maxDistance) {
                    cancelSession(session, "trade-cancelled-distance");
                }
            }
        }, 20L, 20L);
    }

    /**
     * Cancels a trade session, returning items and notifying players.
     * If a player is offline and persist-interrupted-trades is enabled, items are saved to storage.
     */
    public void cancelSession(TradeSession session, String reasonKey) {
        cancelSession(session, reasonKey, null);
    }

    /**
     * Cancels a trade session. {@code forceOfflineId}, if non-null, is treated as offline for
     * the item return (items are persisted to storage rather than added to a live inventory).
     * This is used from the quit handler: during PlayerQuitEvent the leaving player still
     * reports {@code isOnline() == true}, so adding their offered items back to the "live"
     * inventory is fragile (the profile may already have been snapshotted for saving),
     * risking silent item loss or a stray world-drop. Persisting is deterministic.
     */
    public void cancelSession(TradeSession session, String reasonKey, UUID forceOfflineId) {
        if (session.getState() == TradeState.CANCELLED || session.getState() == TradeState.COMPLETED) return;
        session.setState(TradeState.CANCELLED);
        session.cancelCountdown();
        session.cleanupBackgroundState();
        session.resetAllChatModes();
        removeSession(session);

        Player a = Bukkit.getPlayer(session.getPlayerA());
        Player b = Bukkit.getPlayer(session.getPlayerB());

        // Return items to player A (persist if this is the player who is quitting)
        returnOrPersist(a, session.getPlayerA(), session.getOffersFor(session.getPlayerA()),
                session.getPlayerA().equals(forceOfflineId));
        // Return items to player B (persist if this is the player who is quitting)
        returnOrPersist(b, session.getPlayerB(), session.getOffersFor(session.getPlayerB()),
                session.getPlayerB().equals(forceOfflineId));

        // Close GUIs (state is already CANCELLED, so close event won't re-cancel)
        if (a != null) {
            a.closeInventory();
            a.sendMessage(langManager.getMessage(a, reasonKey));
            playSound(a, configManager.getSoundTradeCancelled());
        }
        if (b != null) {
            b.closeInventory();
            b.sendMessage(langManager.getMessage(b, reasonKey));
            playSound(b, configManager.getSoundTradeCancelled());
        }
    }

    /**
     * Completes a trade — atomic item swap between both players.
     * If a player is offline, items are persisted to storage.
     * Logs the trade if enabled.
     */
    public void completeTrade(TradeSession session) {
        if (session.getState() == TradeState.CANCELLED || session.getState() == TradeState.COMPLETED) return;
        session.setState(TradeState.COMPLETED);
        session.cleanupBackgroundState();
        session.resetAllChatModes();
        removeSession(session);

        Player a = Bukkit.getPlayer(session.getPlayerA());
        Player b = Bukkit.getPlayer(session.getPlayerB());

        // Give A's offers to B, B's offers to A
        giveOrPersist(b, session.getPlayerB(), session.getOffersFor(session.getPlayerA()));
        giveOrPersist(a, session.getPlayerA(), session.getOffersFor(session.getPlayerB()));

        if (a != null) {
            a.closeInventory();
            a.sendMessage(langManager.getMessage(a, "trade-completed"));
            playSound(a, configManager.getSoundTradeComplete());
        }
        if (b != null) {
            b.closeInventory();
            b.sendMessage(langManager.getMessage(b, "trade-completed"));
            playSound(b, configManager.getSoundTradeComplete());
        }

        // Log the trade
        if (configManager.isLogTrades()) {
            String nameA = a != null ? a.getName() : session.getPlayerA().toString();
            String nameB = b != null ? b.getName() : session.getPlayerB().toString();
            int countA = countNonNull(session.getOffersFor(session.getPlayerA()));
            int countB = countNonNull(session.getOffersFor(session.getPlayerB()));
            logger.info("Trade completed: " + nameA + " (" + countA + " items) ↔ "
                    + nameB + " (" + countB + " items)");
        }
    }

    /**
     * Returns items to a player, or persists them if the player is offline.
     */
    private void returnOrPersist(Player player, UUID playerId, ItemStack[] items) {
        returnOrPersist(player, playerId, items, false);
    }

    /**
     * Returns items to a player, or persists them if the player is offline.
     * When {@code forceOffline} is true the player is treated as offline regardless of
     * {@link Player#isOnline()} (used during quit — see {@link #cancelSession}).
     */
    private void returnOrPersist(Player player, UUID playerId, ItemStack[] items, boolean forceOffline) {
        List<ItemStack> nonNull = collectNonNull(items);
        if (nonNull.isEmpty()) return;

        if (!forceOffline && player != null && player.isOnline()) {
            for (ItemStack item : nonNull) {
                var leftover = player.getInventory().addItem(item);
                leftover.values().forEach(i ->
                        player.getWorld().dropItemNaturally(player.getLocation(), i));
            }
        } else if (configManager.isPersistInterruptedTrades()) {
            storage.saveItems(playerId, nonNull);
        } else if (forceOffline && player != null) {
            // Persistence is disabled but we must not add to the (quitting) player's live
            // inventory. Drop at their last location so the offered items are recoverable
            // instead of being silently destroyed.
            for (ItemStack item : nonNull) {
                player.getWorld().dropItemNaturally(player.getLocation(), item);
            }
        }
    }

    /**
     * Gives items to a player (from the other player's offers), or persists them if offline.
     */
    private void giveOrPersist(Player player, UUID playerId, ItemStack[] items) {
        List<ItemStack> nonNull = collectNonNull(items);
        if (nonNull.isEmpty()) return;

        if (player != null && player.isOnline()) {
            for (ItemStack item : nonNull) {
                var leftover = player.getInventory().addItem(item);
                leftover.values().forEach(i ->
                        player.getWorld().dropItemNaturally(player.getLocation(), i));
            }
        } else if (configManager.isPersistInterruptedTrades()) {
            storage.saveItems(playerId, nonNull);
        }
    }

    private List<ItemStack> collectNonNull(ItemStack[] items) {
        if (items == null) return List.of();
        List<ItemStack> result = new ArrayList<>();
        for (ItemStack item : items) {
            if (item != null) result.add(item);
        }
        return result;
    }

    private int countNonNull(ItemStack[] items) {
        if (items == null) return 0;
        int count = 0;
        for (ItemStack item : items) {
            if (item != null) count++;
        }
        return count;
    }

    private void playSound(Player player, String sound) {
        if (player == null || sound == null || sound.isEmpty()) return;
        player.playSound(player.getLocation(), sound,
                configManager.getSoundVolume(), configManager.getSoundPitch());
    }

    // --- Shutdown ---

    public void cancelAll() {
        if (distanceCheckTask != null && !distanceCheckTask.isCancelled()) {
            distanceCheckTask.cancel();
        }

        // Cancel all pending requests
        for (TradeRequest request : outgoingRequests.values()) {
            request.cancel();
        }
        outgoingRequests.clear();
        incomingRequests.clear();

        // Cancel all active sessions
        Set<TradeSession> cancelled = Collections.newSetFromMap(new IdentityHashMap<>());
        for (TradeSession session : activeSessions.values()) {
            if (cancelled.add(session)) {
                cancelSession(session, "trade-cancelled");
            }
        }
        activeSessions.clear();
    }

    // --- Accessors for other managers ---

    public boolean hasOutgoingRequest(UUID playerId) {
        return outgoingRequests.containsKey(playerId);
    }

    public boolean hasIncomingRequest(UUID playerId) {
        return incomingRequests.containsKey(playerId);
    }

    public TradeRequest getIncomingRequest(UUID playerId) {
        return incomingRequests.get(playerId);
    }

    public TradeRequest getOutgoingRequest(UUID playerId) {
        return outgoingRequests.get(playerId);
    }

    /**
     * Cancels any outgoing request from this player.
     */
    public void cancelOutgoingRequest(UUID senderId) {
        TradeRequest request = outgoingRequests.remove(senderId);
        if (request != null) {
            incomingRequests.remove(request.getTarget());
            request.cancel();
        }
    }

    public PendingTradeStorage getStorage() {
        return storage;
    }
}

