package pt.henrique.servertrades.trade;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.UUID;

public final class TradeSession {

    private final UUID playerA;
    private final UUID playerB;
    private final ItemStack[] offersA;
    private final ItemStack[] offersB;
    private boolean acceptedA;
    private boolean acceptedB;
    private boolean chatModeA;
    private boolean chatModeB;
    private boolean guiOpenA;
    private boolean guiOpenB;
    private TradeState state;
    private BukkitTask countdownTask;
    private BukkitTask timeoutTaskA;
    private BukkitTask timeoutTaskB;
    private BossBar bossBarA;
    private BossBar bossBarB;

    public TradeSession(UUID playerA, UUID playerB) {
        this.playerA = playerA;
        this.playerB = playerB;
        this.offersA = new ItemStack[8];
        this.offersB = new ItemStack[8];
        this.guiOpenA = true;
        this.guiOpenB = true;
        this.state = TradeState.OFFERING;
    }

    // --- Participant helpers ---

    public boolean isParticipant(UUID player) {
        return playerA.equals(player) || playerB.equals(player);
    }

    public UUID getOther(UUID player) {
        if (playerA.equals(player)) return playerB;
        if (playerB.equals(player)) return playerA;
        return null;
    }

    public UUID getPlayerA() {
        return playerA;
    }

    public UUID getPlayerB() {
        return playerB;
    }

    // --- Offers ---

    /**
     * Adds an item to the player's offer slots.
     *
     * @return the slot index (0-7) where the item was placed, or -1 if full
     */
    public int addOffer(UUID player, ItemStack item) {
        ItemStack[] offers = getOffersFor(player);
        if (offers == null) return -1;

        for (int i = 0; i < offers.length; i++) {
            if (offers[i] == null) {
                offers[i] = item.clone();
                resetAccepts();
                return i;
            }
        }
        return -1;
    }

    /**
     * Removes an item from the player's offer at the given slot.
     *
     * @return the removed ItemStack, or null if slot was empty
     */
    public ItemStack removeOffer(UUID player, int slot) {
        ItemStack[] offers = getOffersFor(player);
        if (offers == null || slot < 0 || slot >= offers.length || offers[slot] == null) {
            return null;
        }
        ItemStack removed = offers[slot];
        offers[slot] = null;
        resetAccepts();
        return removed;
    }

    /**
     * @return the offer array for the given player (their own items), or null if not a participant
     */
    public ItemStack[] getOffersFor(UUID player) {
        if (playerA.equals(player)) return offersA;
        if (playerB.equals(player)) return offersB;
        return null;
    }

    /**
     * @return the other player's offer array (items being offered to this player)
     */
    public ItemStack[] getOffersAgainst(UUID player) {
        if (playerA.equals(player)) return offersB;
        if (playerB.equals(player)) return offersA;
        return null;
    }

    /**
     * @return the number of non-null items in this player's offers
     */
    public int getOfferCount(UUID player) {
        ItemStack[] offers = getOffersFor(player);
        if (offers == null) return 0;
        int count = 0;
        for (ItemStack item : offers) {
            if (item != null) count++;
        }
        return count;
    }

    // --- Accept / Decline ---

    /**
     * Marks this player as having accepted. Returns true if BOTH players have now accepted.
     */
    public boolean accept(UUID player) {
        if (playerA.equals(player)) acceptedA = true;
        else if (playerB.equals(player)) acceptedB = true;

        if (acceptedA && acceptedB) {
            state = TradeState.ACCEPTED;
            return true;
        }
        return false;
    }

    /**
     * Resets both players' accepted flags, cancels any running countdown,
     * and returns the state to OFFERING.
     */
    public void decline(UUID player) {
        acceptedA = false;
        acceptedB = false;
        if (state == TradeState.ACCEPTED || state == TradeState.COUNTDOWN) {
            cancelCountdown();
            state = TradeState.OFFERING;
        }
    }

    public boolean hasAccepted(UUID player) {
        if (playerA.equals(player)) return acceptedA;
        if (playerB.equals(player)) return acceptedB;
        return false;
    }

    /**
     * Resets both accepted flags and cancels any running countdown.
     */
    private void resetAccepts() {
        acceptedA = false;
        acceptedB = false;
        if (state == TradeState.COUNTDOWN || state == TradeState.ACCEPTED) {
            state = TradeState.OFFERING;
        }
        cancelCountdown();
    }

    // --- Chat mode ---

    public void toggleChatMode(UUID player) {
        if (playerA.equals(player)) chatModeA = !chatModeA;
        else if (playerB.equals(player)) chatModeB = !chatModeB;
    }

    public boolean isChatMode(UUID player) {
        if (playerA.equals(player)) return chatModeA;
        if (playerB.equals(player)) return chatModeB;
        return false;
    }

    // --- Countdown ---

    /**
     * Starts a countdown that ticks every second.
     *
     * @param plugin     the plugin instance for scheduling
     * @param seconds    total countdown duration
     * @param onTick     called each tick with the remaining seconds (runs on main thread)
     * @param onComplete called when countdown reaches 0 (runs on main thread)
     */
    public void startCountdown(JavaPlugin plugin, int seconds, java.util.function.IntConsumer onTick, Runnable onComplete) {
        cancelCountdown();
        state = TradeState.COUNTDOWN;

        final int[] remaining = {seconds};
        countdownTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (remaining[0] <= 0) {
                cancelCountdown();
                onComplete.run();
                return;
            }
            onTick.accept(remaining[0]);
            remaining[0]--;
        }, 0L, 20L);
    }

    public void cancelCountdown() {
        if (countdownTask != null && !countdownTask.isCancelled()) {
            countdownTask.cancel();
            countdownTask = null;
        }
    }

    // --- State ---

    public TradeState getState() {
        return state;
    }

    public void setState(TradeState state) {
        this.state = state;
    }

    // --- GUI open tracking ---

    public void setGuiOpen(UUID player, boolean open) {
        if (playerA.equals(player)) guiOpenA = open;
        else if (playerB.equals(player)) guiOpenB = open;
    }

    public boolean isGuiOpen(UUID player) {
        if (playerA.equals(player)) return guiOpenA;
        if (playerB.equals(player)) return guiOpenB;
        return false;
    }

    // --- Background timeout (when GUI is closed) ---

    /**
     * Starts a background timeout for a player who closed the GUI.
     * Shows a BossBar and cancels the trade if the timeout expires.
     */
    public void startBackgroundTimeout(UUID player, JavaPlugin plugin, int totalSeconds,
                                       Component barTitle, Runnable onExpire) {
        cancelBackgroundTimeout(player);

        BossBar bar = BossBar.bossBar(barTitle, 1.0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        Player p = Bukkit.getPlayer(player);
        if (p != null) p.showBossBar(bar);

        final int[] remaining = {totalSeconds};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            remaining[0]--;
            if (remaining[0] <= 0) {
                cancelBackgroundTimeout(player);
                onExpire.run();
                return;
            }
            bar.progress(Math.max(0f, (float) remaining[0] / totalSeconds));
        }, 20L, 20L);

        if (playerA.equals(player)) {
            bossBarA = bar;
            timeoutTaskA = task;
        } else {
            bossBarB = bar;
            timeoutTaskB = task;
        }
    }

    /**
     * Cancels the background timeout and removes the BossBar for a player.
     */
    public void cancelBackgroundTimeout(UUID player) {
        if (playerA.equals(player)) {
            if (timeoutTaskA != null && !timeoutTaskA.isCancelled()) {
                timeoutTaskA.cancel();
                timeoutTaskA = null;
            }
            if (bossBarA != null) {
                Player p = Bukkit.getPlayer(playerA);
                if (p != null) p.hideBossBar(bossBarA);
                bossBarA = null;
            }
        } else if (playerB.equals(player)) {
            if (timeoutTaskB != null && !timeoutTaskB.isCancelled()) {
                timeoutTaskB.cancel();
                timeoutTaskB = null;
            }
            if (bossBarB != null) {
                Player p = Bukkit.getPlayer(playerB);
                if (p != null) p.hideBossBar(bossBarB);
                bossBarB = null;
            }
        }
    }

    /**
     * Cleans up all background state (bossbars, timeouts) for both players.
     * Called when the trade ends (complete or cancel).
     */
    public void cleanupBackgroundState() {
        cancelBackgroundTimeout(playerA);
        cancelBackgroundTimeout(playerB);
    }

    /**
     * Resets chat mode for both players. Called when the trade ends.
     */
    public void resetAllChatModes() {
        chatModeA = false;
        chatModeB = false;
    }
}

