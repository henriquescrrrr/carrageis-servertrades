package pt.henrique.servertrades.trade;

import org.bukkit.scheduler.BukkitTask;

import java.util.UUID;

public final class TradeRequest {

    private final UUID sender;
    private final UUID target;
    private final long creationTime;
    private BukkitTask expiryTask;

    public TradeRequest(UUID sender, UUID target, BukkitTask expiryTask) {
        this.sender = sender;
        this.target = target;
        this.creationTime = System.currentTimeMillis();
        this.expiryTask = expiryTask;
    }

    public UUID getSender() {
        return sender;
    }

    public UUID getTarget() {
        return target;
    }

    public long getCreationTime() {
        return creationTime;
    }

    public BukkitTask getExpiryTask() {
        return expiryTask;
    }

    public boolean isExpired() {
        return expiryTask != null && expiryTask.isCancelled();
    }

    public void cancel() {
        if (expiryTask != null && !expiryTask.isCancelled()) {
            expiryTask.cancel();
        }
    }
}

