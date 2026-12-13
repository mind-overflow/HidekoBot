package wtf.beatrice.hidekobot.runnables;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.concrete.PrivateChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.exceptions.PermissionException;
import net.dv8tion.jda.api.requests.RestAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.datasources.DatabaseSource.PendingInteraction;
import wtf.beatrice.hidekobot.util.MessageInteractionGuard;
import wtf.beatrice.hidekobot.util.MessageInteractionGuard.Lease;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

public final class ExpiredMessageTask implements Runnable
{
    private static final Logger LOGGER = LoggerFactory.getLogger(ExpiredMessageTask.class);
    private static final int BATCH_SIZE = 100;
    private static final long REQUEST_TIMEOUT_SECONDS = 10;
    private static final List<Long> RETRY_SECONDS = List.of(5L, 15L, 45L);
    private final DatabaseSource messages;
    private final JDA api;
    private final Clock clock;

    public ExpiredMessageTask(DatabaseSource messages, JDA api)
    {
        this(messages, api, Clock.systemUTC());
    }

    ExpiredMessageTask(DatabaseSource messages, JDA api, Clock clock)
    {
        this.messages = messages;
        this.api = api;
        this.clock = clock;
    }

    @Override
    public void run()
    {
        Instant cutoff = clock.instant();
        for (String id : messages.getDueMessageIds(cutoff, BATCH_SIZE)) disable(id, cutoff, false);
    }

    /** Invalidate an active control before attempting to disable it, e.g. when a trivia round ends. */
    public void expireNow(String id)
    {
        disable(id, clock.instant(), true);
    }

    void disable(String id, Instant cutoff, boolean force)
    {
        Lease lease = MessageInteractionGuard.tryAcquire(id);
        if (lease == null) return;
        boolean queued = false;
        int failures = 0;
        try
        {
            // Re-read under the same lease used by pagination, which can extend the deadline.
            PendingInteraction pending = messages.getPendingInteraction(id);
            if (pending == null) return;
            if (pending.isExpired(cutoff))
            {
                if (!pending.isCleanupDue(cutoff)) return;
                failures = pending.cleanupAttempts();
            } else if (!force || !messages.expireNow(id, cutoff)) return;

            RestAction<Message> lookup = retrieve(id, pending);
            if (lookup == null)
            {
                finish(id, failures, null, lease);
                return;
            }
            int previousFailures = failures;
            lookup.timeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS).submit().thenCompose(message ->
                    message.getComponents().isEmpty() ? CompletableFuture.completedFuture(null)
                            : message.editMessageComponents(message.getComponentTree().asDisabled())
                                    .timeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS).submit())
                    .whenComplete((message, error) -> finish(id, previousFailures, error, lease));
            queued = true;
        } catch (RuntimeException error)
        {
            finish(id, failures, error, lease);
        } finally
        {
            if (!queued) lease.close();
        }
    }

    private RestAction<Message> retrieve(String id, PendingInteraction pending)
    {
        if (pending.guildId() == null)
        {
            PrivateChannel cached = api.getPrivateChannelById(pending.channelId());
            if (cached != null) return cached.retrieveMessageById(id);
            return pending.ownerId() == null ? null : api.openPrivateChannelById(pending.ownerId())
                    .flatMap(channel -> channel.retrieveMessageById(id));
        }
        Guild guild = api.getGuildById(pending.guildId());
        if (guild == null && api.isUnavailable(Long.parseUnsignedLong(pending.guildId())))
            throw new IllegalStateException("Guild temporarily unavailable");
        GuildMessageChannel channel = guild == null ? null : guild.getChannelById(GuildMessageChannel.class, pending.channelId());
        return channel == null || channel.isDetached() || channel.isObfuscated() ? null : channel.retrieveMessageById(id);
    }

    private void finish(String id, int failures, Throwable error, MessageInteractionGuard.Lease lease)
    {
        try (lease)
        {
            if (error == null || isPermanent(error))
            {
                messages.untrackInteraction(id);
                return;
            }

            if (failures >= RETRY_SECONDS.size())
            {
                LOGGER.warn("Could not disable expired interaction {} after {} attempts ({})",
                        id, failures + 1, unwrap(error).getClass().getSimpleName());
                messages.untrackInteraction(id);
                return;
            }
            if (messages.rescheduleCleanup(id, failures + 1, clock.instant().plusSeconds(RETRY_SECONDS.get(failures))))
                LOGGER.debug("Will retry disabling expired interaction {} ({})", id, unwrap(error).getClass().getSimpleName());
        }
    }

    private static boolean isPermanent(Throwable error)
    {
        Throwable cause = unwrap(error);
        if (cause instanceof PermissionException) return true;
        if (!(cause instanceof ErrorResponseException discord)) return false;
        return switch (discord.getErrorResponse())
        {
            case UNKNOWN_MESSAGE, UNKNOWN_CHANNEL, UNKNOWN_GUILD, UNKNOWN_USER,
                 MISSING_ACCESS, MISSING_PERMISSIONS, CANNOT_SEND_TO_USER -> true;
            default -> false;
        };
    }

    private static Throwable unwrap(Throwable error)
    {
        while (error instanceof CompletionException && error.getCause() != null) error = error.getCause();
        return error;
    }
}
