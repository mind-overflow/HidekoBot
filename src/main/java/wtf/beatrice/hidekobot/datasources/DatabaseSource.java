package wtf.beatrice.hidekobot.datasources;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.objects.fun.UrbanDefinition;

import java.sql.*;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class DatabaseSource
{
    private static final Logger LOGGER = LoggerFactory.getLogger(DatabaseSource.class);
    private static final int SCHEMA_VERSION = 1;
    private static final Duration INTERACTION_TTL = Duration.ofSeconds(30);
    static final String INSERT_INTERACTION = """
            INSERT INTO tracked_interactions
                (message_id, owner_id, guild_id, channel_id, expires_at, cleanup_at, urban_term, urban_page, urban_data)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
    private final String dbPath;
    private final Clock clock;
    private Connection connection;

    public DatabaseSource(String dbPath)
    {
        this(dbPath, Clock.systemDefaultZone());
    }

    DatabaseSource(String dbPath, Clock clock)
    {
        this.dbPath = dbPath;
        this.clock = clock;
    }

    public synchronized boolean connect()
    {
        if (!close()) return false;
        try
        {
            connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
            LOGGER.info("Database connection established!");
            return true;
        } catch (SQLException e)
        {
            LOGGER.error("Database exception", e);
            return false;
        }
    }

    public synchronized boolean close()
    {
        if (connection == null) return true;
        try
        {
            connection.close();
            connection = null;
            return true;
        } catch (SQLException e)
        {
            LOGGER.error("Database exception", e);
            return false;
        }
    }

    public synchronized boolean initDb()
    {
        if (connection == null) return false;
        try
        {
            int version;
            try (Statement statement = connection.createStatement(); ResultSet row = statement.executeQuery("PRAGMA user_version"))
            {
                if (!row.next()) return false;
                version = row.getInt(1);
            }
            if (version == SCHEMA_VERSION) return true;
            if (version != 0) throw new SQLException("Unsupported database schema version " + version);

            connection.setAutoCommit(false);
            boolean restoreAutoCommit = true;
            try (Statement statement = connection.createStatement())
            {
                statement.executeUpdate("""
                        CREATE TABLE tracked_interactions (
                            message_id TEXT NOT NULL PRIMARY KEY,
                            owner_id TEXT,
                            guild_id TEXT,
                            channel_id TEXT NOT NULL,
                            expires_at INTEGER NOT NULL,
                            cleanup_at INTEGER NOT NULL CHECK (cleanup_at >= expires_at),
                            cleanup_attempts INTEGER NOT NULL DEFAULT 0 CHECK (cleanup_attempts >= 0),
                            urban_term TEXT,
                            urban_page INTEGER NOT NULL DEFAULT 0 CHECK (urban_page >= 0),
                            urban_data TEXT
                        )
                        """);
                statement.executeUpdate("CREATE INDEX idx_interaction_cleanup ON tracked_interactions(cleanup_at)");
                LegacyInteractionMigration.copyAndRetire(connection, clock);
                statement.executeUpdate("PRAGMA user_version = " + SCHEMA_VERSION);
                connection.commit();
            } catch (SQLException | RuntimeException e)
            {
                try
                {
                    connection.rollback();
                } catch (SQLException rollbackError)
                {
                    e.addSuppressed(rollbackError);
                    // If rollback failed, do not toggle autocommit on a potentially open transaction.
                    restoreAutoCommit = false;
                    close();
                }
                throw e;
            } finally
            {
                if (restoreAutoCommit) connection.setAutoCommit(true);
            }
            return true;
        } catch (SQLException | RuntimeException e)
        {
            LOGGER.error("Could not initialize interaction storage", e);
            return false;
        }
    }

    public synchronized boolean trackInteraction(Message message, User user)
    {
        return track(message, user, null, null);
    }

    public synchronized boolean trackUrban(Message message, User user, String term, List<UrbanDefinition> definitions)
    {
        return track(message, user, term, UrbanDefinitionsJson.encode(definitions));
    }

    private boolean track(Message message, User user, String term, String json)
    {
        long expiresAt = nextExpiry();
        return write(INSERT_INTERACTION + " ON CONFLICT(message_id) DO NOTHING", message.getId(), user.getId(),
                message.getChannelType().isGuild() ? message.getGuild().getId() : null, message.getChannel().getId(),
                expiresAt, expiresAt, term, 0, json);
    }

    public synchronized InteractionAccess checkInteractionAccess(String userId, String messageId)
    {
        return readRequired("""
                SELECT owner_id FROM tracked_interactions WHERE message_id = ? AND expires_at > ?
                """, row -> {
            if (!row.next()) return InteractionAccess.EXPIRED;
            return userId.equals(row.getString("owner_id")) ? InteractionAccess.ALLOWED : InteractionAccess.NOT_OWNER;
        }, messageId, clock.millis());
    }

    public synchronized List<String> getDueMessageIds(Instant cutoff, int limit)
    {
        ArrayList<String> result = read("""
                SELECT message_id FROM tracked_interactions
                WHERE cleanup_at <= ? ORDER BY cleanup_at, rowid LIMIT ?
                """, rows -> {
            ArrayList<String> ids = new ArrayList<>();
            while (rows.next()) ids.add(rows.getString("message_id"));
            return ids;
        }, cutoff.toEpochMilli(), limit);
        return result == null ? List.of() : result;
    }

    public synchronized PendingInteraction getPendingInteraction(String messageId)
    {
        return read("""
                SELECT guild_id, channel_id, owner_id, expires_at, cleanup_at, cleanup_attempts
                FROM tracked_interactions WHERE message_id = ?
                """, row -> row.next() ? new PendingInteraction(row.getString("guild_id"), row.getString("channel_id"),
                row.getString("owner_id"), Instant.ofEpochMilli(row.getLong("expires_at")),
                Instant.ofEpochMilli(row.getLong("cleanup_at")), row.getInt("cleanup_attempts")) : null, messageId);
    }

    public synchronized boolean expireNow(String messageId, Instant cutoff)
    {
        long now = cutoff.toEpochMilli();
        return write("""
                UPDATE tracked_interactions SET expires_at = ?, cleanup_at = ?, cleanup_attempts = 0
                WHERE message_id = ? AND expires_at > ?
                """, now, now, messageId, now);
    }

    public synchronized boolean rescheduleCleanup(String messageId, int failures, Instant retryAt)
    {
        return write("""
                UPDATE tracked_interactions SET cleanup_at = MAX(expires_at, ?), cleanup_attempts = ?
                WHERE message_id = ? AND cleanup_attempts = ?
                """, retryAt.toEpochMilli(), failures, messageId, failures - 1);
    }

    public synchronized boolean untrackInteraction(String messageId)
    {
        return write("DELETE FROM tracked_interactions WHERE message_id = ?", messageId);
    }

    public synchronized UrbanState getUrbanState(String messageId)
    {
        return readRequired("""
                SELECT owner_id, urban_page, urban_term, urban_data FROM tracked_interactions
                WHERE message_id = ? AND expires_at > ? AND owner_id IS NOT NULL AND urban_data IS NOT NULL
                """, row -> row.next() ? new UrbanState(row.getString("owner_id"), row.getInt("urban_page"),
                row.getString("urban_term"), UrbanDefinitionsJson.decode(row.getString("urban_data"))) : null,
                messageId, clock.millis());
    }

    public synchronized boolean advanceUrbanPage(String messageId, int current, int next)
    {
        long expiresAt = nextExpiry();
        return write("""
                UPDATE tracked_interactions SET urban_page = ?, expires_at = ?, cleanup_at = ?, cleanup_attempts = 0
                WHERE message_id = ? AND urban_page = ? AND urban_data IS NOT NULL
                """, next, expiresAt, expiresAt, messageId, current);
    }

    private long nextExpiry()
    {
        return clock.instant().plus(INTERACTION_TTL).toEpochMilli();
    }

    private <T> T read(String query, RowReader<T> reader, Object... args)
    {
        try
        {
            return readRequired(query, reader, args);
        } catch (StorageException e)
        {
            LOGGER.error("Database exception", e);
            return null;
        }
    }

    private <T> T readRequired(String query, RowReader<T> reader, Object... args)
    {
        if (connection == null) throw new StorageException("Interaction store is closed", null);
        try (PreparedStatement statement = connection.prepareStatement(query))
        {
            bind(statement, args);
            try (ResultSet rows = statement.executeQuery())
            {
                return reader.read(rows);
            }
        } catch (SQLException e)
        {
            throw new StorageException("Could not read interaction state", e);
        }
    }

    private boolean write(String sql, Object... args)
    {
        if (connection == null) return false;
        try (PreparedStatement statement = connection.prepareStatement(sql))
        {
            bind(statement, args);
            return statement.executeUpdate() > 0;
        } catch (SQLException e)
        {
            LOGGER.error("Database exception", e);
            return false;
        }
    }

    static void bind(PreparedStatement statement, Object... args) throws SQLException
    {
        for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
    }

    @FunctionalInterface
    private interface RowReader<T>
    {
        T read(ResultSet rows) throws SQLException;
    }

    public record PendingInteraction(String guildId, String channelId, String ownerId,
                                     Instant expiresAt, Instant cleanupAt, int cleanupAttempts)
    {
        public boolean isExpired(Instant at) { return !expiresAt.isAfter(at); }
        public boolean isCleanupDue(Instant at) { return !cleanupAt.isAfter(at); }
    }

    public enum InteractionAccess { ALLOWED, NOT_OWNER, EXPIRED }

    public static final class StorageException extends RuntimeException
    {
        private StorageException(String message, SQLException cause)
        {
            super(message, cause);
        }
    }

    public record UrbanState(String ownerId, int page, String term, List<UrbanDefinition> entries) { }
}
