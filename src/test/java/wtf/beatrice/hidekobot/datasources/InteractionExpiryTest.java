package wtf.beatrice.hidekobot.datasources;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import wtf.beatrice.hidekobot.Cache;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InteractionExpiryTest
{
    @TempDir Path temp;

    @Test
    void selectsOnlyDueRowsInExpiryOrderAndConsumesTheirState()
            throws Exception
    {
        Path file = temp.resolve("expiry.sqlite");
        var db = new DatabaseSource(file.toString());
        var now = LocalDateTime.now().withNano(0);
        assertTrue(db.connect());
        try
        {
            assertTrue(db.initDb());
            try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file);
                 var expiry = connection.prepareStatement("INSERT INTO pending_disabled_messages VALUES ('1', '2', ?, ?)");
                 var statement = connection.createStatement())
            {
                var format = DateTimeFormatter.ofPattern(Cache.getExpiryTimestampFormat());
                for (int offset : List.of(600, -5, -10))
                {
                    expiry.setString(1, "id" + offset);
                    expiry.setString(2, format.format(now.plusSeconds(offset)));
                    expiry.executeUpdate();
                }
                statement.executeUpdate("INSERT INTO command_runners VALUES ('1', '2', 'id600', '42', 'TEXT'), ('1', '2', 'id-5', '42', 'TEXT')");
                statement.executeUpdate("INSERT INTO urban_dictionary VALUES ('id600', 0, 'm', 'e', 'c', 'd', 'Term')");
            }
            assertEquals(List.of("id-10"), db.getDueMessageIds(now, 1));
            assertEquals(List.of("id-10", "id-5"), db.getDueMessageIds(now, 10));
            assertFalse(db.isUserTrackedFor("42", "id-5"));
            var active = db.getPendingInteraction("id600");
            assertNotNull(active);
            assertEquals("42", active.userId());
            assertFalse(active.isDue(now));
            assertTrue(db.isUserTrackedFor("42", "id600"));
            assertTrue(db.getPendingInteraction("id-5").isDue(now));
            assertTrue(db.setUrbanPage("id600", 1));
            assertEquals(1, db.getUrbanState("id600").page());
            assertTrue(db.expireNow("id600", now));
            assertTrue(db.getPendingInteraction("id600").isDue(now));
            assertFalse(db.isUserTrackedFor("42", "id600"));
            assertNull(db.getUrbanState("id600"));
            assertTrue(db.untrackExpiredMessage("id600"));
            assertNull(db.getPendingInteraction("id600"));
            assertNull(db.getUrbanState("id600"));
            assertFalse(db.setUrbanPage("id600", 1));
        } finally
        {
            db.close();
        }
    }
}
