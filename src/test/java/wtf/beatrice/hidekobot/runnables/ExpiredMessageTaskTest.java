package wtf.beatrice.hidekobot.runnables;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.tree.MessageComponentTree;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.RestAction;
import net.dv8tion.jda.api.requests.restaction.MessageEditAction;
import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.datasources.DatabaseSource.PendingInteraction;
import wtf.beatrice.hidekobot.util.MessageInteractionGuard;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExpiredMessageTaskTest
{
    private static final String ID = "10";
    private static final PendingInteraction DUE = new PendingInteraction("1", "2", "3", "TEXT", "26/12/03 09:59:59");
    private static final PendingInteraction ACTIVE = new PendingInteraction("1", "2", "3", "TEXT", "26/12/03 10:00:30");
    private final TestClock clock = new TestClock();
    private final DatabaseSource db = mock(DatabaseSource.class);
    private final JDA api = mock(JDA.class);
    private final ExpiredMessageTask task = new ExpiredMessageTask(db, api, clock);

    @Test
    void staleCleanupCannotDisableARefreshedOrBusyMessage()
    {
        try (var lease = MessageInteractionGuard.tryAcquire(ID))
        {
            assertNotNull(lease);
            task.disable(ID, LocalDateTime.now(clock), false);
            verifyNoInteractions(db, api);
        }
        when(db.getPendingInteraction(ID)).thenReturn(ACTIVE);
        task.disable(ID, LocalDateTime.now(clock), false);
        verify(db, never()).untrackExpiredMessage(ID);
        verifyNoInteractions(api);
    }

    @Test
    void retainsExpiredMessageAfterEditFailureAndRetriesAfterBackoff()
    {
        var lookup = connectedChannel();
        var message = mock(Message.class);
        var edit = mock(MessageEditAction.class, RETURNS_SELF);
        var tree = MessageComponentTree.of(ActionRow.of(Button.primary("test", "Test")));
        when(message.getComponents()).thenReturn(tree.getComponents());
        when(message.getComponentTree()).thenReturn(tree);
        when(message.editMessageComponents(any(MessageComponentTree.class))).thenReturn(edit);
        when(lookup.submit()).thenReturn(CompletableFuture.completedFuture(message));
        when(edit.submit()).thenReturn(CompletableFuture.failedFuture(new TimeoutException()), CompletableFuture.completedFuture(message));

        task.run();
        verify(db, never()).untrackExpiredMessage(ID);
        clock.advance(4);
        task.run();
        verify(lookup).submit();
        verify(db).getDueMessageIds(LocalDateTime.now(clock), 101);
        clock.advance(1);
        task.run();
        verify(lookup, times(2)).submit();
        verify(db).untrackExpiredMessage(ID);
    }

    @Test
    void missingMessageFinishesWithoutRetry()
    {
        var lookup = connectedChannel();
        var missing = mock(ErrorResponseException.class);
        when(missing.getErrorResponse()).thenReturn(ErrorResponse.UNKNOWN_MESSAGE);
        when(lookup.submit()).thenReturn(CompletableFuture.failedFuture(missing));

        task.run();

        verify(db).untrackExpiredMessage(ID);
        verify(lookup).submit();
    }

    @Test
    void forcedExpiryInvalidatesButtonBeforeNetworkAndStopsAfterThreeRetries()
    {
        var lookup = connectedChannel();
        when(db.getPendingInteraction(ID)).thenReturn(ACTIVE, DUE);
        when(db.expireNow(ID, LocalDateTime.now(clock))).thenReturn(true);
        when(lookup.submit()).thenReturn(CompletableFuture.failedFuture(new TimeoutException()));

        task.expireNow(ID);
        var order = inOrder(db, lookup);
        order.verify(db).expireNow(ID, LocalDateTime.now(clock));
        order.verify(lookup).submit();
        for (long delay : List.of(5L, 15L))
        {
            clock.advance(delay);
            task.run();
        }
        verify(db, never()).untrackExpiredMessage(ID);
        clock.advance(44);
        task.run();
        verify(lookup, times(3)).submit();
        clock.advance(1);
        task.run();
        verify(lookup, times(4)).submit();
        verify(db).untrackExpiredMessage(ID);
    }

    @SuppressWarnings("unchecked")
    private RestAction<Message> connectedChannel()
    {
        var guild = mock(Guild.class);
        var channel = mock(GuildMessageChannel.class);
        RestAction<Message> lookup = mock(RestAction.class, RETURNS_SELF);
        when(api.getGuildById("1")).thenReturn(guild);
        when(guild.getChannelById(GuildMessageChannel.class, "2")).thenReturn(channel);
        when(channel.retrieveMessageById(ID)).thenReturn(lookup);
        when(db.getDueMessageIds(any(), anyInt())).thenReturn(List.of(ID));
        when(db.getPendingInteraction(ID)).thenReturn(DUE);
        return lookup;
    }

    private static final class TestClock extends Clock
    {
        private Instant now = Instant.parse("2026-12-03T10:00:00Z");
        void advance(long seconds) { now = now.plusSeconds(seconds); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
        @Override public Instant instant() { return now; }
    }
}
