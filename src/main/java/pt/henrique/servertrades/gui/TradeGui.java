package pt.henrique.servertrades.gui;

import com.destroystokyo.paper.profile.PlayerProfile;
import pt.henrique.servertrades.config.ConfigManager;
import pt.henrique.servertrades.config.LangManager;
import pt.henrique.servertrades.trade.TradeSession;
import pt.henrique.servertrades.trade.TradeState;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;
import java.util.UUID;

public final class TradeGui {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    // Slot constants
    public static final int SLOT_OUR_HEAD = 0;
    public static final int SLOT_THEIR_HEAD = 18;
    public static final int SLOT_ACCEPT = 30;
    public static final int SLOT_CHAT = 31;
    public static final int SLOT_DECLINE = 32;
    public static final int SLOT_CANCEL = 35;
    public static final int SLOT_STATUS = 13; // center of separator row — status indicator

    // Offer slot ranges (GUI slots)
    public static final int OUR_OFFER_START = 1;   // slots 1-8
    public static final int OUR_OFFER_END = 8;
    public static final int THEIR_OFFER_START = 19; // slots 19-26
    public static final int THEIR_OFFER_END = 26;

    // Separator row
    public static final int SEPARATOR_START = 9;
    public static final int SEPARATOR_END = 17;

    // Bottom row filler slots
    private static final int[] BOTTOM_FILLER = {27, 28, 29, 33, 34};

    private final TradeSession session;
    private final ConfigManager configManager;
    private final LangManager langManager;

    // One inventory per player — each sees their own perspective
    private Inventory inventoryA; // for playerA
    private Inventory inventoryB; // for playerB

    // Flag to prevent close handler from reacting to title-update reopens
    private boolean reopening = false;

    public TradeGui(TradeSession session, ConfigManager configManager, LangManager langManager) {
        this.session = session;
        this.configManager = configManager;
        this.langManager = langManager;
    }

    /**
     * Creates both inventories and opens them for both players.
     */
    public void open() {
        Player playerA = Bukkit.getPlayer(session.getPlayerA());
        Player playerB = Bukkit.getPlayer(session.getPlayerB());
        if (playerA == null || playerB == null) return;

        // Build title for each perspective
        Component titleA = MINI.deserialize(
                configManager.getGuiTitle()
                        .replace("{player}", playerA.getName())
                        .replace("{target}", playerB.getName()));
        Component titleB = MINI.deserialize(
                configManager.getGuiTitle()
                        .replace("{player}", playerB.getName())
                        .replace("{target}", playerA.getName()));

        inventoryA = Bukkit.createInventory(null, 36, titleA);
        inventoryB = Bukkit.createInventory(null, 36, titleB);

        buildInventory(inventoryA, session.getPlayerA());
        buildInventory(inventoryB, session.getPlayerB());

        playerA.openInventory(inventoryA);
        playerB.openInventory(inventoryB);
    }

    /**
     * Refreshes both inventories in-place.
     */
    public void refreshBoth() {
        if (inventoryA != null) buildInventory(inventoryA, session.getPlayerA());
        if (inventoryB != null) buildInventory(inventoryB, session.getPlayerB());
    }

    /**
     * Refreshes a single player's inventory.
     */
    public void refreshFor(UUID playerId) {
        Inventory inv = getInventoryFor(playerId);
        if (inv != null) buildInventory(inv, playerId);
    }

    /**
     * Gets the inventory for a specific player.
     */
    public Inventory getInventoryFor(UUID playerId) {
        if (session.getPlayerA().equals(playerId)) return inventoryA;
        if (session.getPlayerB().equals(playerId)) return inventoryB;
        return null;
    }

    /**
     * Checks if the given inventory is one of this trade's GUI inventories.
     */
    public boolean isTradeInventory(Inventory inventory) {
        return inventory != null && (inventory.equals(inventoryA) || inventory.equals(inventoryB));
    }

    // --- Build ---

    private void buildInventory(Inventory inv, UUID viewer) {
        UUID other = session.getOther(viewer);
        if (other == null) return;

        Player viewerPlayer = Bukkit.getPlayer(viewer);
        Player otherPlayer = Bukkit.getPlayer(other);
        if (viewerPlayer == null || otherPlayer == null) return;

        // Row 0: Our head + our offers
        inv.setItem(SLOT_OUR_HEAD, buildHead(viewerPlayer,
                langManager.getMessage(viewerPlayer, "gui-your-offer")));

        ItemStack[] ourOffers = session.getOffersFor(viewer);
        for (int i = 0; i < 8; i++) {
            int slot = OUR_OFFER_START + i;
            if (ourOffers[i] != null) {
                inv.setItem(slot, ourOffers[i].clone());
            } else {
                inv.setItem(slot, buildEmptySlot(viewerPlayer));
            }
        }

        // Row 1: Separator
        ItemStack separator = buildSeparator();
        for (int slot = SEPARATOR_START; slot <= SEPARATOR_END; slot++) {
            inv.setItem(slot, separator);
        }

        // Row 2: Their head + their offers
        inv.setItem(SLOT_THEIR_HEAD, buildHead(otherPlayer,
                langManager.getMessage(viewerPlayer, "gui-their-offer", "player", otherPlayer.getName())));

        ItemStack[] theirOffers = session.getOffersAgainst(viewer);
        for (int i = 0; i < 8; i++) {
            int slot = THEIR_OFFER_START + i;
            if (theirOffers[i] != null) {
                inv.setItem(slot, theirOffers[i].clone());
            } else {
                inv.setItem(slot, new ItemStack(Material.AIR));
            }
        }

        // Row 3: Action buttons + filler
        for (int slot : BOTTOM_FILLER) {
            inv.setItem(slot, separator);
        }

        // Accept button — changes during countdown
        if (session.getState() == TradeState.COUNTDOWN) {
            inv.setItem(SLOT_ACCEPT, buildCountdownButton(0, viewerPlayer)); // updated by countdown tick
        } else {
            inv.setItem(SLOT_ACCEPT, buildAcceptButton(viewerPlayer));
        }

        // Chat button
        inv.setItem(SLOT_CHAT, buildChatButton(viewer, viewerPlayer));

        // Decline button
        inv.setItem(SLOT_DECLINE, buildDeclineButton(viewerPlayer));

        // Cancel button
        inv.setItem(SLOT_CANCEL, buildCancelButton(viewerPlayer));
    }

    // --- Item builders ---

    private ItemStack buildHead(Player player, Component displayName) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        PlayerProfile profile = Bukkit.createProfile(player.getUniqueId(), player.getName());
        profile.complete();
        meta.setPlayerProfile(profile);
        meta.displayName(noItalic(displayName));
        head.setItemMeta(meta);
        return head;
    }

    private ItemStack buildEmptySlot(Player viewer) {
        ItemStack item = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(noItalic(langManager.getMessage(viewer, "gui-empty-slot")));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildSeparator() {
        ItemStack item = new ItemStack(configManager.getSeparatorMaterial());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.empty());
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildAcceptButton(Player viewer) {
        ItemStack item = new ItemStack(configManager.getAcceptMaterial());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(noItalic(langManager.getMessage(viewer, "gui-accept")));
        meta.lore(List.of(noItalic(langManager.getMessage(viewer, "gui-accept-lore"))));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildDeclineButton(Player viewer) {
        ItemStack item = new ItemStack(configManager.getDeclineMaterial());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(noItalic(langManager.getMessage(viewer, "gui-decline")));
        meta.lore(List.of(noItalic(langManager.getMessage(viewer, "gui-decline-lore"))));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildChatButton(UUID viewerId, Player viewer) {
        ItemStack item = new ItemStack(configManager.getChatMaterial());
        ItemMeta meta = item.getItemMeta();
        boolean active = session.isChatMode(viewerId);
        if (active) {
            meta.displayName(noItalic(langManager.getMessage(viewer, "gui-chat-active")));
            meta.setEnchantmentGlintOverride(true);
        } else {
            meta.displayName(noItalic(langManager.getMessage(viewer, "gui-chat")));
            meta.setEnchantmentGlintOverride(false);
        }
        meta.lore(List.of(noItalic(langManager.getMessage(viewer, "gui-chat-lore"))));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildCancelButton(Player viewer) {
        ItemStack item = new ItemStack(configManager.getCancelMaterial());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(noItalic(langManager.getMessage(viewer, "gui-cancel")));
        meta.lore(List.of(noItalic(langManager.getMessage(viewer, "gui-cancel-lore"))));
        item.setItemMeta(meta);
        return item;
    }

    /**
     * Builds the countdown button shown during the accept countdown.
     */
    private ItemStack buildCountdownButton(int seconds, Player viewer) {
        ItemStack item = new ItemStack(configManager.getCountdownMaterial());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(noItalic(langManager.getMessage(viewer, "gui-countdown", "seconds", String.valueOf(seconds))));
        item.setItemMeta(meta);
        return item;
    }

    /**
     * Updates just the accept button slot to show a countdown value (per-player language).
     */
    public void updateCountdown(int seconds) {
        Player a = Bukkit.getPlayer(session.getPlayerA());
        Player b = Bukkit.getPlayer(session.getPlayerB());
        if (inventoryA != null && a != null) inventoryA.setItem(SLOT_ACCEPT, buildCountdownButton(seconds, a));
        if (inventoryB != null && b != null) inventoryB.setItem(SLOT_ACCEPT, buildCountdownButton(seconds, b));
    }

    /**
     * Sets a status indicator on slot 13 (center of separator row) in both inventories,
     * resolving the lang key per-player for correct language.
     */
    public void setStatusIndicator(String langKey, Material material, String... placeholders) {
        Player a = Bukkit.getPlayer(session.getPlayerA());
        Player b = Bukkit.getPlayer(session.getPlayerB());
        if (inventoryA != null) {
            Component text = a != null ? langManager.getMessage(a, langKey, placeholders) : langManager.getMessage(langKey, placeholders);
            setIndicatorItem(inventoryA, text, material);
        }
        if (inventoryB != null) {
            Component text = b != null ? langManager.getMessage(b, langKey, placeholders) : langManager.getMessage(langKey, placeholders);
            setIndicatorItem(inventoryB, text, material);
        }
    }

    private void setIndicatorItem(Inventory inv, Component text, Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(noItalic(text));
        item.setItemMeta(meta);
        inv.setItem(SLOT_STATUS, item);
    }

    /**
     * Clears the status indicator, reverting slot 13 to a normal separator.
     */
    public void clearStatusIndicator() {
        ItemStack separator = buildSeparator();
        if (inventoryA != null) inventoryA.setItem(SLOT_STATUS, separator);
        if (inventoryB != null) inventoryB.setItem(SLOT_STATUS, separator);
    }

    /**
     * Closes the GUI for one player without cancelling the trade.
     */
    public void closeFor(UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        if (player != null) {
            player.closeInventory();
        }
    }

    /**
     * Reopens the GUI for a player who previously closed it.
     * Creates a fresh inventory to allow a clean reopen.
     */
    public void reopenFor(UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) return;

        UUID other = session.getOther(playerId);
        if (other == null) return;
        Player otherPlayer = Bukkit.getPlayer(other);
        if (otherPlayer == null) return;

        Component title = MINI.deserialize(
                configManager.getGuiTitle()
                        .replace("{player}", player.getName())
                        .replace("{target}", otherPlayer.getName()));

        Inventory newInv = Bukkit.createInventory(null, 36, title);

        // Update reference BEFORE opening so the close event for the old inventory
        // won't match isTradeInventory()
        if (session.getPlayerA().equals(playerId)) {
            inventoryA = newInv;
        } else {
            inventoryB = newInv;
        }

        buildInventory(newInv, playerId);
        player.openInventory(newInv);
    }

    /**
     * Whether the GUI is currently being reopened (e.g., for a title update).
     * Used by the close handler to skip spurious close events.
     */
    public boolean isReopening() {
        return reopening;
    }

    /**
     * Reopens the inventory for a player with a new title, preserving all contents.
     */
    public void reopenWithTitle(UUID playerId, Component newTitle) {
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) return;

        Inventory oldInv = getInventoryFor(playerId);
        if (oldInv == null) return;

        Inventory newInv = Bukkit.createInventory(null, 36, newTitle);
        newInv.setContents(oldInv.getContents());

        reopening = true;
        if (session.getPlayerA().equals(playerId)) {
            inventoryA = newInv;
        } else {
            inventoryB = newInv;
        }

        player.openInventory(newInv);
        reopening = false;
    }

    /**
     * Reverts the title back to the default trade title for a player.
     */
    public void resetTitle(UUID playerId) {
        if (!session.isGuiOpen(playerId)) return;
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) return;
        UUID otherId = session.getOther(playerId);
        Player other = Bukkit.getPlayer(otherId);

        String titleStr = configManager.getGuiTitle()
                .replace("{player}", player.getName())
                .replace("{target}", other != null ? other.getName() : "???");
        Component title = MINI.deserialize(titleStr);
        reopenWithTitle(playerId, title);
    }

    /**
     * Updates the title for BOTH players to show a status message (per-player language).
     */
    public void showTitleStatus(String langKey, String... placeholders) {
        Player a = Bukkit.getPlayer(session.getPlayerA());
        Player b = Bukkit.getPlayer(session.getPlayerB());
        if (session.isGuiOpen(session.getPlayerA()) && a != null) {
            reopenWithTitle(session.getPlayerA(), langManager.getMessage(a, langKey, placeholders));
        }
        if (session.isGuiOpen(session.getPlayerB()) && b != null) {
            reopenWithTitle(session.getPlayerB(), langManager.getMessage(b, langKey, placeholders));
        }
    }

    /**
     * Resets BOTH players' titles back to the default.
     */
    public void resetBothTitles() {
        if (session.isGuiOpen(session.getPlayerA())) {
            resetTitle(session.getPlayerA());
        }
        if (session.isGuiOpen(session.getPlayerB())) {
            resetTitle(session.getPlayerB());
        }
    }

    // --- Utility ---

    private static Component noItalic(Component component) {
        return component.decoration(TextDecoration.ITALIC, false);
    }

    public static int guiSlotToOfferIndex(int guiSlot) {
        if (guiSlot >= OUR_OFFER_START && guiSlot <= OUR_OFFER_END) {
            return guiSlot - OUR_OFFER_START;
        }
        return -1;
    }

    public static boolean isOurOfferSlot(int slot) {
        return slot >= OUR_OFFER_START && slot <= OUR_OFFER_END;
    }

    public static boolean isTheirOfferSlot(int slot) {
        return slot >= THEIR_OFFER_START && slot <= THEIR_OFFER_END;
    }

    public static boolean isFillerSlot(int slot) {
        if (slot >= SEPARATOR_START && slot <= SEPARATOR_END) return true;
        if (slot == SLOT_OUR_HEAD || slot == SLOT_THEIR_HEAD) return true;
        for (int f : BOTTOM_FILLER) {
            if (slot == f) return true;
        }
        return false;
    }
}
