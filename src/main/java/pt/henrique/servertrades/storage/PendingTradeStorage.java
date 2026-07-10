package pt.henrique.servertrades.storage;

import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.logging.Level;

/**
 * Flat-file storage for items from interrupted trades.
 * Each player's items are stored as a separate .dat file containing serialized ItemStack bytes.
 */
public final class PendingTradeStorage {

    private final File storageDir;
    private final JavaPlugin plugin;

    public PendingTradeStorage(JavaPlugin plugin) {
        this.plugin = plugin;
        this.storageDir = new File(plugin.getDataFolder(), "pending-trades");
        if (!storageDir.exists()) {
            storageDir.mkdirs();
        }
    }

    /**
     * Saves items for a player. Appends to any existing pending items.
     */
    public void saveItems(UUID playerId, List<ItemStack> items) {
        if (items == null || items.isEmpty()) return;

        // Load existing items first so we can append
        List<ItemStack> existing = loadItems(playerId);
        existing.addAll(items);

        // Write to a temp file first, then atomically move into place. Writing directly
        // to the final file risks a corrupt/truncated .dat (and permanent item loss) if
        // the server crashes mid-write.
        File file = getFile(playerId);
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(tmp))) {
            out.writeInt(existing.size());
            for (ItemStack item : existing) {
                byte[] data = item.serializeAsBytes();
                out.writeInt(data.length);
                out.write(data);
            }
            out.flush();
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to save pending items for " + playerId, e);
            return;
        }

        try {
            Files.move(tmp.toPath(), file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicFailure) {
            // Not all filesystems support atomic moves — fall back to a plain replace.
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to persist pending items for " + playerId, e);
            }
        }
    }

    /**
     * Loads items for a player without deleting them.
     */
    private List<ItemStack> loadItems(UUID playerId) {
        File file = getFile(playerId);
        if (!file.exists()) return new ArrayList<>();

        List<ItemStack> items = new ArrayList<>();
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                int len = in.readInt();
                byte[] data = new byte[len];
                in.readFully(data);
                items.add(ItemStack.deserializeBytes(data));
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load pending items for " + playerId, e);
        }
        return items;
    }

    /**
     * Loads and removes all pending items for a player.
     *
     * @return the list of items, or empty list if none
     */
    public List<ItemStack> loadAndClear(UUID playerId) {
        List<ItemStack> items = loadItems(playerId);
        File file = getFile(playerId);
        if (file.exists()) {
            file.delete();
        }
        return items;
    }

    /**
     * Checks if a player has pending items.
     */
    public boolean hasPendingItems(UUID playerId) {
        return getFile(playerId).exists();
    }

    /**
     * Closes storage — no-op for flat file, but available for future use.
     */
    public void close() {
        // Nothing to close for flat file storage
    }

    private File getFile(UUID playerId) {
        return new File(storageDir, playerId.toString() + ".dat");
    }
}

