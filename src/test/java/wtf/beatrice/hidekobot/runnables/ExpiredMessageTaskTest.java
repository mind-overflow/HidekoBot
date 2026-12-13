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
import org.mockito.InOrder;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.datasources.DatabaseSource.PendingInteraction;
import wtf.beatrice.hidekobot.util.MessageInteractionGuard;
import wtf.beatrice.hidekobot.util.MessageInteractionGuard.Lease;

import java.time.Clock;
import java.time.Instant;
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
    private static final Instant START = Instant.parse("2026-12-03T10:00:00Z");
    private final TestClock clock = new TestClock();
    private final DatabaseSource db = mock(DatabaseSource.class);
    private final JDA api = mock(JDA.class);
    private final ExpiredMessageTask task = new ExpiredMessageTask(db, api, clock);
    private PendingInteraction pending = state(START.minusSeconds(1));

    @Test
    void staleCleanupCannotDisableARefreshedOrBusyMessage()
    {
        try (Lease lease = MessageInteractionGuard.tryAcquire(ID))
        {
            assertNotNull(lease);
            task.disable(ID, START, false);
            verifyNoInteractions(db, api);
        }
        when(db.getPendingInteraction(ID)).thenReturn(state(START.plusSeconds(30)));
        task.disable(ID, START, false);
        verify(db, never()).untrackInteraction(ID);
        verifyNoInteractions(api);
    }

    @Test
    void retainsExpiredMessageAfterEditFailureAndRetriesAfterBackoff()
    {
        RestAction<Message> lookup = connectedChannel();
        Message message = mock(Message.class);
        MessageEditAction edit = mock(MessageEditAction.class, RETURNS_SELF);
        MessageComponentTree tree = MessageComponentTree.of(ActionRow.of(Button.primary("test", "Test")));
        when(message.getComponents()).thenReturn(tree.getComponents());
        when(message.getComponentTree()).thenReturn(tree);
        when(message.editMessageComponents(any(MessageComponentTree.class))).thenReturn(edit);
        when(lookup.submit()).thenReturn(CompletableFuture.completedFuture(message));
        when(edit.submit()).thenReturn(CompletableFuture.failedFuture(new TimeoutException()), CompletableFuture.completedFuture(message));

        task.run();
        verify(db, never()).untrackInteraction(ID);
        verify(db).rescheduleCleanup(ID, 1, START.plusSeconds(5));
        clock.advance(4);
        task.run();
        task.expireNow(ID); // explicitly closing an already expired control must still honor its backoff
        verify(lookup).submit();
        clock.advance(1);
        task.run();
        verify(lookup, times(2)).submit();
        verify(db).untrackInteraction(ID);
    }

    @Test
    void missingMessageFinishesWithoutRetry()
    {
        RestAction<Message> lookup = connectedChannel();
        ErrorResponseException missing = mock(ErrorResponseException.class);
        when(missing.getErrorResponse()).thenReturn(ErrorResponse.UNKNOWN_MESSAGE);
        when(lookup.submit()).thenReturn(CompletableFuture.failedFuture(missing));

        task.run();

        verify(db).untrackInteraction(ID);
        verify(db, never()).rescheduleCleanup(anyString(), anyInt(), any());
        verify(lookup).submit();
    }

    @Test
    void aTemporarilyUnavailableGuildKeepsItsCleanupRow()
    {
        RestAction<Message> lookup = connectedChannel();
        when(api.getGuildById("1")).thenReturn(null);
        when(api.isUnavailable(1L)).thenReturn(true);

        task.run();

        verify(db).rescheduleCleanup(ID, 1, START.plusSeconds(5));
        verify(db, never()).untrackInteraction(ID);
        verify(lookup, never()).submit();
    }

    @Test
    void forcedExpiryInvalidatesButtonBeforeNetworkAndStopsAfterThreeRetries()
    {
        RestAction<Message> lookup = connectedChannel();
        pending = state(START.plusSeconds(30));
        when(lookup.submit()).thenReturn(CompletableFuture.failedFuture(new TimeoutException()));

        task.expireNow(ID);
        InOrder order = inOrder(db, lookup);
        order.verify(db).expireNow(ID, START);
        order.verify(lookup).submit();
        for (long delay : List.of(5L, 15L))
        {
            clock.advance(delay);
            task.run();
        }
        verify(db, never()).untrackInteraction(ID);
        clock.advance(44);
        task.run();
        verify(lookup, times(3)).submit();
        clock.advance(1);
        task.run();
        verify(lookup, times(4)).submit();
        verify(db).untrackInteraction(ID);
    }

    @SuppressWarnings("unchecked")
    private RestAction<Message> connectedChannel()
    {
        Guild guild = mock(Guild.class);
        GuildMessageChannel channel = mock(GuildMessageChannel.class);
        RestAction<Message> lookup = mock(RestAction.class, RETURNS_SELF);
        when(api.getGuildById("1")).thenReturn(guild);
        when(guild.getChannelById(GuildMessageChannel.class, "2")).thenReturn(channel);
        when(channel.retrieveMessageById(ID)).thenReturn(lookup);
        when(db.getDueMessageIds(any(), anyInt())).thenAnswer(call ->
                pending != null && pending.isCleanupDue(call.getArgument(0)) ? List.of(ID) : List.of());
        when(db.getPendingInteraction(ID)).thenAnswer(call -> pending);
        when(db.expireNow(eq(ID), any())).thenAnswer(call -> { pending = state(call.getArgument(1)); return true; });
        when(db.rescheduleCleanup(eq(ID), anyInt(), any())).thenAnswer(call -> {
            pending = new PendingInteraction("1", "2", "3", pending.expiresAt(), call.getArgument(2), call.getArgument(1));
            return true;
        });
        when(db.untrackInteraction(ID)).thenAnswer(call -> { pending = null; return true; });
        return lookup;
    }

    private static PendingInteraction state(Instant expiry)
    {
        return new PendingInteraction("1", "2", "3", expiry, expiry, 0);
    }

    private static final class TestClock extends Clock
    {
        private Instant now = START;
        void advance(long seconds) { now = now.plusSeconds(seconds); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
        @Override public Instant instant() { return now; }
    }
}
