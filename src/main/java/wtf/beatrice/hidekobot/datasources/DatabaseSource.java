package wtf.beatrice.hidekobot.datasources;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.Cache;

import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class DatabaseSource
{
    private static final Logger LOGGER = LoggerFactory.getLogger(DatabaseSource.class);
    private static final DateTimeFormatter EXPIRY_FORMAT = DateTimeFormatter.ofPattern(Cache.getExpiryTimestampFormat());
    private final String dbPath;
    private Connection connection;

    public DatabaseSource(String dbPath)
    {
        this.dbPath = dbPath;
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
        List<String> schema = List.of("""
                CREATE TABLE IF NOT EXISTS pending_disabled_messages (
                    guild_id TEXT NOT NULL, channel_id TEXT NOT NULL,
                    message_id TEXT NOT NULL, expiry_timestamp TEXT NOT NULL);
                """, """
                CREATE TABLE IF NOT EXISTS command_runners (
                    guild_id TEXT NOT NULL, channel_id TEXT NOT NULL, message_id TEXT NOT NULL,
                    user_id TEXT NOT NULL, channel_type TEXT NOT NULL);
                """, """
                CREATE TABLE IF NOT EXISTS urban_dictionary (
                    message_id TEXT NOT NULL, page INTEGER NOT NULL, meanings TEXT NOT NULL,
                    examples TEXT NOT NULL, contributors TEXT NOT NULL, dates TEXT NOT NULL, term TEXT NOT NULL);
                """,
                "CREATE INDEX IF NOT EXISTS idx_pending_expiry ON pending_disabled_messages(expiry_timestamp)",
                "CREATE INDEX IF NOT EXISTS idx_pending_message ON pending_disabled_messages(message_id)",
                "CREATE INDEX IF NOT EXISTS idx_command_runner_message ON command_runners(message_id)",
                "CREATE INDEX IF NOT EXISTS idx_urban_message ON urban_dictionary(message_id)");
        try (Statement statement = connection.createStatement())
        {
            for (String sql : schema) statement.execute(sql);
            return true;
        } catch (SQLException e)
        {
            LOGGER.error("Database exception", e);
            return false;
        }
    }

    public synchronized boolean trackRanCommandReply(Message message, User user)
    {
        ChannelType type = message.getChannelType();
        return write("""
                INSERT INTO command_runners (guild_id, channel_id, message_id, user_id, channel_type)
                VALUES (?, ?, ?, ?, ?)
                """, type.isGuild() ? message.getGuild().getId() : user.getId(), message.getChannel().getId(),
                message.getId(), user.getId(), type.name());
    }

    public synchronized boolean queueDisabling(Message message)
    {
        return write("""
                INSERT INTO pending_disabled_messages (guild_id, channel_id, message_id, expiry_timestamp)
                VALUES (?, ?, ?, ?)
                """, message.getChannelType().isGuild() ? message.getGuild().getId() : "PRIVATE",
                message.getChannel().getId(), message.getId(), nextExpiry());
    }

    public synchronized boolean isUserTrackedFor(String userId, String messageId)
    {
        return userId.equals(read("""
                SELECT r.user_id FROM command_runners r
                JOIN pending_disabled_messages p ON p.message_id = r.message_id
                WHERE r.message_id = ? AND r.user_id = ? AND p.expiry_timestamp > ?
                """, row -> row.next() ? row.getString(1) : null,
                messageId, userId, EXPIRY_FORMAT.format(LocalDateTime.now())));
    }

    public synchronized List<String> getDueMessageIds(LocalDateTime cutoff, int limit)
    {
        var result = read("""
                SELECT message_id FROM pending_disabled_messages
                WHERE expiry_timestamp <= ? ORDER BY expiry_timestamp LIMIT ?
                """, rows -> {
            var ids = new ArrayList<String>();
            while (rows.next()) ids.add(rows.getString("message_id"));
            return ids;
        }, EXPIRY_FORMAT.format(cutoff), limit);
        return result == null ? List.of() : result;
    }

    public synchronized PendingInteraction getPendingInteraction(String messageId)
    {
        return read("""
                SELECT p.guild_id, p.channel_id, p.expiry_timestamp, r.user_id, r.channel_type
                FROM pending_disabled_messages p LEFT JOIN command_runners r ON r.message_id = p.message_id
                WHERE p.message_id = ?
                """, row -> row.next() ? new PendingInteraction(row.getString("guild_id"), row.getString("channel_id"),
                row.getString("user_id"), row.getString("channel_type"), row.getString("expiry_timestamp")) : null, messageId);
    }

    public synchronized boolean expireNow(String messageId, LocalDateTime cutoff)
    {
        String now = EXPIRY_FORMAT.format(cutoff);
        return write("UPDATE pending_disabled_messages SET expiry_timestamp = ? WHERE message_id = ? AND expiry_timestamp > ?",
                now, messageId, now);
    }

    public synchronized boolean untrackExpiredMessage(String messageId)
    {
        if (connection == null) return false;
        try
        {
            connection.setAutoCommit(false);
            try
            {
                executeWrite("DELETE FROM pending_disabled_messages WHERE message_id = ?", messageId);
                executeWrite("DELETE FROM command_runners WHERE message_id = ?", messageId);
                executeWrite("DELETE FROM urban_dictionary WHERE message_id = ?", messageId);
                connection.commit();
            } catch (SQLException e)
            {
                connection.rollback();
                throw e;
            } finally
            {
                connection.setAutoCommit(true);
            }
            return true;
        } catch (SQLException e)
        {
            LOGGER.error("Database exception", e);
            return false;
        }
    }

    public synchronized boolean trackUrban(String meanings, String examples, String contributors, String dates,
                                           Message message, String term)
    {
        return write("""
                INSERT INTO urban_dictionary (message_id, page, meanings, examples, contributors, dates, term)
                VALUES (?, 0, ?, ?, ?, ?, ?)
                """, message.getId(), meanings, examples, contributors, dates, term);
    }

    public synchronized UrbanState getUrbanState(String messageId)
    {
        return read("""
                SELECT r.user_id, d.page, d.term, d.meanings, d.examples, d.contributors, d.dates
                FROM urban_dictionary d JOIN command_runners r ON r.message_id = d.message_id
                JOIN pending_disabled_messages p ON p.message_id = d.message_id
                WHERE d.message_id = ? AND p.expiry_timestamp > ?
                """, row -> row.next() ? new UrbanState(row.getString("user_id"), row.getInt("page"), row.getString("term"),
                row.getString("meanings"), row.getString("examples"), row.getString("contributors"), row.getString("dates")) : null,
                messageId, EXPIRY_FORMAT.format(LocalDateTime.now()));
    }

    public synchronized boolean setUrbanPage(String messageId, int page)
    {
        return write("UPDATE urban_dictionary SET page = ? WHERE message_id = ?", page, messageId);
    }

    public synchronized boolean resetExpiryTimestamp(String messageId)
    {
        return write("UPDATE pending_disabled_messages SET expiry_timestamp = ? WHERE message_id = ?", nextExpiry(), messageId);
    }

    private static String nextExpiry()
    {
        return EXPIRY_FORMAT.format(LocalDateTime.now().plusSeconds(Cache.getExpiryTimeSeconds()));
    }

    private <T> T read(String query, RowReader<T> reader, Object... args)
    {
        if (connection == null) return null;
        try (PreparedStatement statement = connection.prepareStatement(query))
        {
            bind(statement, args);
            try (ResultSet rows = statement.executeQuery())
            {
                return reader.read(rows);
            }
        } catch (SQLException e)
        {
            LOGGER.error("Database exception", e);
            return null;
        }
    }

    private boolean write(String sql, Object... args)
    {
        if (connection == null) return false;
        try
        {
            return executeWrite(sql, args) > 0;
        } catch (SQLException e)
        {
            LOGGER.error("Database exception", e);
            return false;
        }
    }

    private int executeWrite(String sql, Object... args) throws SQLException
    {
        try (PreparedStatement statement = connection.prepareStatement(sql))
        {
            bind(statement, args);
            return statement.executeUpdate();
        }
    }

    private static void bind(PreparedStatement statement, Object[] args) throws SQLException
    {
        for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
    }

    @FunctionalInterface
    private interface RowReader<T>
    {
        T read(ResultSet rows) throws SQLException;
    }

    public record PendingInteraction(String guildId, String channelId, String userId, String channelType, String expiry)
    {
        public boolean isDue(LocalDateTime cutoff)
        {
            return expiry.compareTo(EXPIRY_FORMAT.format(cutoff)) <= 0;
        }
    }

    public record UrbanState(String ownerId, int page, String term, String meanings, String examples,
                             String contributors, String dates) { }
}
