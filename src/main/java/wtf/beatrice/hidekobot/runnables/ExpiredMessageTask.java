package wtf.beatrice.hidekobot.runnables;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.exceptions.PermissionException;
import net.dv8tion.jda.api.requests.RestAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.datasources.DatabaseSource.PendingInteraction;
import wtf.beatrice.hidekobot.util.MessageInteractionGuard;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public final class ExpiredMessageTask implements Runnable
{
    private static final Logger LOGGER = LoggerFactory.getLogger(ExpiredMessageTask.class);
    private static final int BATCH_SIZE = 100;
    private static final long REQUEST_TIMEOUT_SECONDS = 10;
    private static final List<Long> RETRY_SECONDS = List.of(5L, 15L, 45L);
    private final DatabaseSource messages;
    private final JDA api;
    private final Clock clock;
    private final Map<String, Retry> retries = new ConcurrentHashMap<>();

    public ExpiredMessageTask(DatabaseSource messages, JDA api)
    {
        this(messages, api, Clock.systemDefaultZone());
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
        Instant now = clock.instant();
        var delayed = retries.entrySet().stream().filter(entry -> entry.getValue().nextAttempt().isAfter(now))
                .map(Map.Entry::getKey).collect(Collectors.toSet());
        LocalDateTime cutoff = LocalDateTime.ofInstant(now, clock.getZone());
        messages.getDueMessageIds(cutoff, BATCH_SIZE + delayed.size()).stream()
                .filter(id -> !delayed.contains(id)).distinct().limit(BATCH_SIZE)
                .forEach(id -> disable(id, cutoff, false));
    }

    /** Invalidate an active control before attempting to disable it, e.g. when a trivia round ends. */
    public void expireNow(String id)
    {
        disable(id, LocalDateTime.now(clock), true);
    }

    void disable(String id, LocalDateTime cutoff, boolean force)
    {
        var lease = MessageInteractionGuard.tryAcquire(id);
        if (lease == null) return;
        boolean queued = false;
        try
        {
            var retry = retries.get(id);
            if (retry != null && retry.nextAttempt().isAfter(clock.instant())) return;
            // Re-read under the same lease used by pagination, which can extend the deadline.
            var pending = messages.getPendingInteraction(id);
            if (pending == null)
            {
                retries.remove(id);
                return;
            }
            if (!pending.isDue(cutoff) && (!force || !messages.expireNow(id, cutoff))) return;

            var lookup = retrieve(id, pending);
            if (lookup == null)
            {
                finish(id, null, lease);
                return;
            }
            lookup.timeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS).submit().thenCompose(message ->
                    message.getComponents().isEmpty() ? CompletableFuture.completedFuture(null)
                            : message.editMessageComponents(message.getComponentTree().asDisabled())
                                    .timeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS).submit())
                    .whenComplete((message, error) -> finish(id, error, lease));
            queued = true;
        } catch (RuntimeException error)
        {
            finish(id, error, lease);
        } finally
        {
            if (!queued) lease.close();
        }
    }

    private RestAction<Message> retrieve(String id, PendingInteraction pending)
    {
        if (pending.channelType() == null) return null;
        ChannelType type = ChannelType.valueOf(pending.channelType());
        if (!type.isMessage()) return null;
        if (!type.isGuild())
        {
            var cached = api.getPrivateChannelById(pending.channelId());
            if (cached != null) return cached.retrieveMessageById(id);
            return pending.userId() == null ? null : api.openPrivateChannelById(pending.userId())
                    .flatMap(channel -> channel.retrieveMessageById(id));
        }
        var guild = api.getGuildById(pending.guildId());
        var channel = guild == null ? null : guild.getChannelById(GuildMessageChannel.class, pending.channelId());
        return channel == null || channel.isDetached() || channel.isObfuscated() ? null : channel.retrieveMessageById(id);
    }

    private void finish(String id, Throwable error, MessageInteractionGuard.Lease lease)
    {
        try (lease)
        {
            if (error == null || isPermanent(error))
            {
                messages.untrackExpiredMessage(id);
                retries.remove(id);
                return;
            }

            var previous = retries.get(id);
            int failures = previous == null ? 0 : previous.failures();
            if (failures == RETRY_SECONDS.size())
            {
                LOGGER.warn("Could not disable expired interaction {} after {} attempts ({})",
                        id, failures + 1, unwrap(error).getClass().getSimpleName());
                messages.untrackExpiredMessage(id);
                retries.remove(id);
                return;
            }
            retries.put(id, new Retry(failures + 1, clock.instant().plusSeconds(RETRY_SECONDS.get(failures))));
            LOGGER.debug("Will retry disabling expired interaction {} ({})", id, unwrap(error).getClass().getSimpleName());
        }
    }

    private static boolean isPermanent(Throwable error)
    {
        var cause = unwrap(error);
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

    private record Retry(int failures, Instant nextAttempt) { }
}
