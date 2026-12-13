package wtf.beatrice.hidekobot.datasources;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import wtf.beatrice.hidekobot.objects.fun.UrbanDefinition;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Base64;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static wtf.beatrice.hidekobot.datasources.DatabaseSource.InteractionAccess.*;

class LegacyInteractionMigrationTest
{
    private static final Instant START = Instant.parse("2026-12-03T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(START, ZoneId.of("Europe/Rome"));
    @TempDir Path temp;

    @Test
    void migratesExistingRowsToUtcAndJsonWithoutAuthorizingBrokenRows() throws Exception
    {
        Path file = temp.resolve("legacy.sqlite");
        createLegacy(file);
        List<UrbanDefinition> entries = List.of(new UrbanDefinition("One", "Example 1", "作者", ""),
                new UrbanDefinition("Two", "Quoted \"example\"", "Author", "2026-12-03"));
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file);
             Statement statement = connection.createStatement();
             PreparedStatement search = connection.prepareStatement("INSERT INTO urban_dictionary VALUES (?, ?, ?, ?, ?, ?, ?)"))
        {
            statement.executeUpdate("""
                    INSERT INTO pending_disabled_messages VALUES
                    ('1', '2', 'active', '26/12/03 11:00:01'), ('1', '2', 'active', '26/12/03 11:00:25'),
                    ('PRIVATE', '6', 'dm', '26/12/03 11:00:08'), ('1', '2', 'broken', '26/12/03 11:00:25'),
                    ('1', '2', 'orphan', '26/12/03 11:00:25'), ('1', '2', 'bad-date', 'not a timestamp')
                    """);
            statement.executeUpdate("""
                    INSERT INTO command_runners VALUES
                    ('1', '2', 'active', '99', 'TEXT'), ('1', '2', 'active', '42', 'TEXT'),
                    ('43', '6', 'dm', '43', 'PRIVATE'), ('1', '2', 'broken', '42', 'TEXT'),
                    ('1', '2', 'no-expiry', '42', 'TEXT'), ('1', '2', 'bad-date', '42', 'TEXT')
                    """);
            DatabaseSource.bind(search, "active", 1, legacy("One", "Two"), legacy("Example 1", "Quoted \"example\""),
                    legacy("作者", "Author"), legacy("", "2026-12-03"), "Example");
            search.executeUpdate();
            DatabaseSource.bind(search, "broken", 0, legacy("One"), legacy("Example 1"), legacy("Author"), legacy(), "Broken");
            search.executeUpdate();
            statement.executeUpdate("CREATE TABLE unrelated (value TEXT)");
            statement.executeUpdate("INSERT INTO unrelated VALUES ('keep')");
        }

        DatabaseSource db = new DatabaseSource(file.toString(), CLOCK);
        assertTrue(db.connect());
        try
        {
            assertTrue(db.initDb());
            assertTrue(db.initDb());
            assertEquals(new DatabaseSource.UrbanState("42", 1, "Example", entries), db.getUrbanState("active"));
            assertEquals(ALLOWED, db.checkInteractionAccess("42", "active"));
            assertEquals(NOT_OWNER, db.checkInteractionAccess("99", "active"));
            assertEquals(START.plusSeconds(25), db.getPendingInteraction("active").expiresAt());
            assertEquals(START.plusSeconds(25), db.getPendingInteraction("active").cleanupAt());
            assertNull(db.getPendingInteraction("dm").guildId());
            assertEquals(ALLOWED, db.checkInteractionAccess("43", "dm"));
            assertEquals(EXPIRED, db.checkInteractionAccess("42", "broken"));
            assertNull(db.getUrbanState("broken"));
            assertNull(db.getPendingInteraction("orphan").ownerId());
            assertEquals(Set.of("broken", "orphan", "no-expiry", "bad-date"), Set.copyOf(db.getDueMessageIds(START, 10)));
        } finally
        {
            db.close();
        }
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file); Statement statement = connection.createStatement())
        {
            assertEquals(1, schemaVersion(statement));
            assertEquals(1, count(statement, "SELECT COUNT(*) FROM tracked_interactions WHERE message_id = 'active' AND json_valid(urban_data)"));
            assertEquals(1, count(statement, "SELECT COUNT(*) FROM unrelated WHERE value = 'keep'"));
            assertEquals(0, count(statement, "SELECT COUNT(*) FROM sqlite_schema WHERE name IN ('pending_disabled_messages', 'command_runners', 'urban_dictionary')"));
        }
    }

    @Test
    void rollsBackAnIncompatibleImportWithoutDiscardingLegacyRows() throws Exception
    {
        Path file = temp.resolve("incompatible.sqlite");
        createLegacy(file);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file); Statement statement = connection.createStatement())
        {
            statement.executeUpdate("INSERT INTO pending_disabled_messages VALUES ('1', '2', 'kept', '26/12/03 11:00:15')");
            statement.executeUpdate("ALTER TABLE urban_dictionary RENAME COLUMN dates TO old_dates");
        }
        DatabaseSource db = new DatabaseSource(file.toString(), CLOCK);
        assertTrue(db.connect());
        try
        {
            assertFalse(db.initDb());
        } finally
        {
            db.close();
        }
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file); Statement statement = connection.createStatement())
        {
            assertEquals(0, schemaVersion(statement));
            assertEquals(1, count(statement, "SELECT COUNT(*) FROM pending_disabled_messages WHERE message_id = 'kept'"));
            assertEquals(0, count(statement, "SELECT COUNT(*) FROM sqlite_schema WHERE name = 'tracked_interactions'"));
        }
    }

    private static void createLegacy(Path file) throws IOException, SQLException
    {
        try (InputStream data = LegacyInteractionMigrationTest.class.getResourceAsStream("/sql/legacy-interactions.sql");
             Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file); Statement statement = connection.createStatement())
        {
            assertNotNull(data);
            for (String sql : new String(data.readAllBytes(), StandardCharsets.UTF_8).split(";"))
                if (!sql.isBlank()) statement.executeUpdate(sql);
        }
    }

    private static int schemaVersion(Statement statement) throws SQLException
    {
        return count(statement, "PRAGMA user_version");
    }

    private static int count(Statement statement, String query) throws SQLException
    {
        try (ResultSet row = statement.executeQuery(query))
        {
            assertTrue(row.next());
            return row.getInt(1);
        }
    }

    private static String legacy(String... strings) throws IOException
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream output = new ObjectOutputStream(bytes))
        {
            output.writeObject(new LinkedList<>(List.of(strings)));
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }
}
