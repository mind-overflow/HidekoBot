package wtf.beatrice.hidekobot.util;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** A non-blocking, per-message lease held until the Discord action is confirmed or fails. */
public final class MessageInteractionGuard
{
    public static final String BUSY = "This message is already being updated. Try again in a moment.";
    private static final ConcurrentMap<String, Lease> ACTIVE = new ConcurrentHashMap<>();

    private MessageInteractionGuard() { }

    public static Lease tryAcquire(String messageId)
    {
        Lease lease = new Lease(messageId);
        return ACTIVE.putIfAbsent(messageId, lease) == null ? lease : null;
    }

    public static final class Lease implements AutoCloseable
    {
        private final String messageId;

        private Lease(String messageId)
        {
            this.messageId = messageId;
        }

        @Override
        public void close()
        {
            ACTIVE.remove(messageId, this);
        }
    }
}
