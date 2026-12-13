package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageHistory;
import net.dv8tion.jda.api.entities.MessageHistory.MessageRetrieveAction;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import wtf.beatrice.hidekobot.commands.base.ClearChat.Result;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClearChatTest
{
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-03-15T12:00:00Z");
    private final TextChannel channel = mock(TextChannel.class);

    @Test
    void waitsForSingleDeletionAndCountsItOnce()
    {
        Message message = recent(70);
        AuditableRestAction<Void> deletion = deletion();
        when(message.delete()).thenReturn(deletion);
        MessageRetrieveAction page = page(List.of(message));
        when(channel.getHistoryBefore(100L, 1)).thenReturn(page);

        assertEquals(new ClearChat.Result(1, false), ClearChat.delete(1, 100, channel, NOW));
        verify(deletion).complete();
    }

    @Test
    void usesExclusiveCursorWithoutCountingFailedDeletes()
    {
        List<Message> batch = LongStream.iterate(199, n -> n - 1).limit(100).mapToObj(this::recent).toList();
        Message last = recent(99);
        AuditableRestAction<Void> bulkDelete = deletion();
        AuditableRestAction<Void> failedDelete = deletion();
        when(failedDelete.complete()).thenThrow(new IllegalStateException("test deletion failure"));
        when(last.delete()).thenReturn(failedDelete);
        MessageRetrieveAction firstPage = page(batch);
        MessageRetrieveAction lastPage = page(List.of(last));
        when(channel.getHistoryBefore(200L, 100)).thenReturn(firstPage);
        when(channel.getHistoryBefore(100L, 1)).thenReturn(lastPage);
        when(channel.deleteMessages(batch)).thenReturn(bulkDelete);

        Result result = ClearChat.delete(101, 200, channel, NOW);
        assertEquals(new ClearChat.Result(100, true), result);
        assertTrue(result.summary().contains("couldn't finish"));
        InOrder order = inOrder(channel, bulkDelete, failedDelete);
        order.verify(channel).getHistoryBefore(200L, 100);
        order.verify(bulkDelete).complete();
        order.verify(channel).getHistoryBefore(100L, 1);
        order.verify(failedDelete).complete();
    }

    @Test
    void skipsMessagesTooOldForBulkDeletion()
    {
        Message old = mock(Message.class);
        when(old.getTimeCreated()).thenReturn(NOW.minusDays(15));
        MessageRetrieveAction page = page(List.of(old));
        when(channel.getHistoryBefore(100L, 5)).thenReturn(page);
        assertEquals(new ClearChat.Result(0, false), ClearChat.delete(5, 100, channel, NOW));
        verify(old, never()).delete();
        verify(channel, never()).deleteMessages(anyCollection());
    }

    private Message recent(long id)
    {
        Message message = mock(Message.class);
        when(message.getIdLong()).thenReturn(id);
        when(message.getTimeCreated()).thenReturn(NOW.minusHours(1));
        return message;
    }

    private static MessageHistory.MessageRetrieveAction page(List<Message> messages)
    {
        MessageHistory history = mock(MessageHistory.class);
        when(history.getRetrievedHistory()).thenReturn(messages);
        MessageRetrieveAction retrieve = mock(MessageHistory.MessageRetrieveAction.class);
        when(retrieve.complete()).thenReturn(history);
        return retrieve;
    }

    @SuppressWarnings("unchecked")
    private static AuditableRestAction<Void> deletion()
    {
        return mock(AuditableRestAction.class);
    }
}
