package wtf.beatrice.hidekobot.util;

import net.dv8tion.jda.api.JDA;
import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.datasources.DatabaseSource.PendingInteraction;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MessageInteractionGuardTest
{
    @Test
    void staleCleanupCannotDisableARefreshedOrBusyMessage()
    {
        var db = mock(DatabaseSource.class);
        var api = mock(JDA.class);
        var cutoff = LocalDateTime.of(2026, 12, 3, 10, 0);
        try (var lease = MessageInteractionGuard.tryAcquire("busy"))
        {
            assertNotNull(lease);
            CommandUtil.disableTrackedMessage("busy", cutoff, db, api);
            verifyNoInteractions(db, api);
        }
        when(db.getPendingInteraction("busy")).thenReturn(new PendingInteraction("1", "2", "3", "TEXT", "26/12/03 10:00:15"));
        CommandUtil.disableTrackedMessage("busy", cutoff, db, api);
        verify(db, never()).untrackExpiredMessage(anyString());
        verifyNoInteractions(api);
        try (var lease = MessageInteractionGuard.tryAcquire("busy"))
        {
            assertNotNull(lease);
        }
    }

    @Test
    void repeatedReleaseCannotUnlockANewerActionForTheSameMessage()
    {
        var first = MessageInteractionGuard.tryAcquire("repeat");
        assertNotNull(first);
        first.close();
        try (var second = MessageInteractionGuard.tryAcquire("repeat"))
        {
            assertNotNull(second);
            first.close();
            assertNull(MessageInteractionGuard.tryAcquire("repeat"));
        }
    }
}
