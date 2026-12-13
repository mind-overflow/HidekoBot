package wtf.beatrice.hidekobot.datasources;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import wtf.beatrice.hidekobot.datasources.DatabaseSource.PendingInteraction;
import wtf.beatrice.hidekobot.objects.fun.UrbanDefinition;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static wtf.beatrice.hidekobot.datasources.DatabaseSource.InteractionAccess.*;

class InteractionExpiryTest
{
    private static final Instant START = Instant.parse("2026-12-03T10:00:00Z");
    private static final ZoneId LOCAL_ZONE = ZoneId.of("Europe/Rome");
    @TempDir Path temp;

    @Test
    void retriesSurviveReopenWithoutReactivatingExpiredInteractions()
    {
        Path file = temp.resolve("expiry.sqlite");
        DatabaseSource db = database(file, START);
        try
        {
            assertTrue(db.trackInteraction(message("10"), user("42")));
            assertTrue(db.trackInteraction(message("11"), user("42")));
            assertEquals(ALLOWED, db.checkInteractionAccess("42", "10"));
            assertEquals(NOT_OWNER, db.checkInteractionAccess("99", "10"));
            assertEquals(EXPIRED, db.checkInteractionAccess("42", "missing"));
            assertTrue(db.expireNow("10", START));
            assertEquals(List.of("10"), db.getDueMessageIds(START, 1));
            assertTrue(db.rescheduleCleanup("10", 1, START.plusSeconds(60)));
            assertEquals(EXPIRED, db.checkInteractionAccess("42", "10"));
            assertTrue(db.getDueMessageIds(START, 10).isEmpty());
        } finally
        {
            db.close();
        }

        DatabaseSource reopened = database(file, START.plusSeconds(40));
        try
        {
            assertEquals(EXPIRED, reopened.checkInteractionAccess("42", "10"));
            assertEquals(1, reopened.getPendingInteraction("10").cleanupAttempts());
            assertEquals(List.of("11"), reopened.getDueMessageIds(START.plusSeconds(40), 10));
            assertEquals(List.of("11", "10"), reopened.getDueMessageIds(START.plusSeconds(60), 10));
            assertTrue(reopened.untrackInteraction("10"));
            assertNull(reopened.getPendingInteraction("10"));
        } finally
        {
            reopened.close();
        }
    }

    @Test
    void persistsOwnerPageAndDeadlineTogether()
    {
        Path file = temp.resolve("urban.sqlite");
        DatabaseSource first = database(file, START);
        List<UrbanDefinition> definitions = List.of(new UrbanDefinition("One", "Example 1", "Author", ""),
                new UrbanDefinition("Two", "Example 2", "Author", "2026-12-03"));
        try
        {
            assertTrue(first.trackUrban(message("15"), user("42"), "Example", definitions));
            assertFalse(first.trackInteraction(message("15"), user("99")));
            assertEquals(new DatabaseSource.UrbanState("42", 0, "Example", definitions), first.getUrbanState("15"));
        } finally
        {
            first.close();
        }
        DatabaseSource db = database(file, START.plusSeconds(10));
        try
        {
            assertFalse(db.advanceUrbanPage("15", 1, 0));
            assertEquals(START.plusSeconds(30), db.getPendingInteraction("15").expiresAt());
            assertTrue(db.advanceUrbanPage("15", 0, 1));
            PendingInteraction pending = db.getPendingInteraction("15");
            assertEquals(START.plusSeconds(40), pending.expiresAt());
            assertEquals(pending.expiresAt(), pending.cleanupAt());
            assertEquals(new DatabaseSource.UrbanState("42", 1, "Example", definitions), db.getUrbanState("15"));
        } finally
        {
            db.close();
        }
    }

    @Test
    void lockedStorageDoesNotReportAnAuthorizationMissOrAnExpiredPage() throws SQLException
    {
        Path file = temp.resolve("locked.sqlite");
        DatabaseSource db = new DatabaseSource(file.toUri() + "?busy_timeout=10", Clock.fixed(START, LOCAL_ZONE));
        assertTrue(db.connect());
        assertTrue(db.initDb());
        try (Connection writer = DriverManager.getConnection("jdbc:sqlite:" + file); Statement statement = writer.createStatement())
        {
            assertTrue(db.trackUrban(message("15"), user("42"), "Example", List.of()));
            statement.execute("BEGIN EXCLUSIVE");
            assertThrows(DatabaseSource.StorageException.class, () -> db.checkInteractionAccess("42", "15"));
            assertThrows(DatabaseSource.StorageException.class, () -> db.getUrbanState("15"));
            statement.execute("ROLLBACK");
            assertEquals(ALLOWED, db.checkInteractionAccess("42", "15"));
        } finally
        {
            db.close();
        }
    }

    private static DatabaseSource database(Path file, Instant instant)
    {
        DatabaseSource db = new DatabaseSource(file.toString(), Clock.fixed(instant, LOCAL_ZONE));
        assertTrue(db.connect());
        assertTrue(db.initDb());
        return db;
    }

    private static Message message(String id)
    {
        Message message = mock(Message.class);
        MessageChannelUnion channel = mock(MessageChannelUnion.class);
        Guild guild = mock(Guild.class);
        when(message.getId()).thenReturn(id);
        when(message.getChannel()).thenReturn(channel);
        when(channel.getId()).thenReturn("2");
        when(message.getChannelType()).thenReturn(ChannelType.TEXT);
        when(message.getGuild()).thenReturn(guild);
        when(guild.getId()).thenReturn("1");
        return message;
    }

    private static User user(String id)
    {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        return user;
    }
}
