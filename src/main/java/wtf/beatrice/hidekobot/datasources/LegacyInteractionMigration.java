package wtf.beatrice.hidekobot.datasources;

import net.dv8tion.jda.api.entities.channel.ChannelType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.objects.fun.UrbanDefinition;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedList;
import java.util.List;

/** Import only; no new state is stored in the old Java serialization format. */
final class LegacyInteractionMigration
{
    private static final Logger LOGGER = LoggerFactory.getLogger(LegacyInteractionMigration.class);
    private static final DateTimeFormatter LOCAL_TIMESTAMP = DateTimeFormatter.ofPattern("uu/MM/dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final ObjectInputFilter LEGACY_LIST = ObjectInputFilter.Config
            .createFilter("maxdepth=3;maxrefs=20000;maxbytes=8388608;java.util.LinkedList;!*");

    private LegacyInteractionMigration() { }

    static void copyAndRetire(Connection connection, Clock clock) throws SQLException
    {
        String query = """
                WITH p AS (%s), r AS (%s), d AS (%s), ids AS (
                    SELECT message_id FROM p UNION SELECT message_id FROM r
                )
                SELECT ids.message_id, p.guild_id AS queued_guild, r.guild_id AS runner_guild,
                       COALESCE(p.channel_id, r.channel_id) AS channel_id, r.channel_type, r.user_id,
                       p.expiry_timestamp, d.term, d.page, d.meanings, d.examples, d.contributors, d.dates
                FROM ids
                LEFT JOIN p ON p.message_id = ids.message_id
                LEFT JOIN r ON r.message_id = ids.message_id
                LEFT JOIN d ON d.message_id = ids.message_id
                """.formatted(
                newest(connection, "pending_disabled_messages", "message_id", "guild_id", "channel_id", "expiry_timestamp"),
                newest(connection, "command_runners", "message_id", "guild_id", "channel_id", "channel_type", "user_id"),
                newest(connection, "urban_dictionary", "message_id", "term", "page", "meanings", "examples", "contributors", "dates"));
        int retiredPages = 0;
        long now = clock.millis();
        try (Statement select = connection.createStatement(); ResultSet rows = select.executeQuery(query);
             PreparedStatement insert = connection.prepareStatement(DatabaseSource.INSERT_INTERACTION))
        {
            while (rows.next())
            {
                long expiresAt = expiry(rows.getString("expiry_timestamp"), clock, now);
                String term = rows.getString("term");
                int page = rows.getInt("page");
                String json = null;
                if (term != null)
                {
                    try
                    {
                        List<UrbanDefinition> definitions = readDefinitions(rows);
                        if (page < 0 || page >= definitions.size()) throw new IOException("Invalid saved page");
                        json = UrbanDefinitionsJson.encode(definitions);
                    } catch (IOException | ClassNotFoundException | IllegalArgumentException e)
                    {
                        // A broken search can no longer be rendered, but its Discord controls still need cleanup.
                        retiredPages++;
                        term = null;
                        page = 0;
                        expiresAt = Math.min(now, expiresAt);
                    }
                }
                String ownerId = rows.getString("user_id");
                if (ownerId == null) expiresAt = Math.min(now, expiresAt);
                DatabaseSource.bind(insert, rows.getString("message_id"), ownerId, guildId(rows),
                        rows.getString("channel_id"), expiresAt, expiresAt, term, page, json);
                insert.executeUpdate();
            }
        }
        try (Statement statement = connection.createStatement())
        {
            for (String table : List.of("pending_disabled_messages", "command_runners", "urban_dictionary"))
                statement.executeUpdate("DROP TABLE IF EXISTS " + table);
        }
        if (retiredPages > 0) LOGGER.warn("Retired {} unreadable legacy Urban Dictionary pages", retiredPages);
    }

    private static long expiry(String value, Clock clock, long fallback)
    {
        if (value == null) return fallback;
        try
        {
            return LocalDateTime.parse(value, LOCAL_TIMESTAMP).atZone(clock.getZone()).toInstant().toEpochMilli();
        } catch (DateTimeParseException e)
        {
            return fallback;
        }
    }

    private static String guildId(ResultSet row) throws SQLException
    {
        String queuedGuild = row.getString("queued_guild");
        if (queuedGuild != null) return queuedGuild.equals("PRIVATE") ? null : queuedGuild;
        String channelType = row.getString("channel_type");
        if (channelType == null) return null;
        try
        {
            return ChannelType.valueOf(channelType).isGuild() ? row.getString("runner_guild") : null;
        } catch (IllegalArgumentException e)
        {
            return null;
        }
    }

    /** Each legacy table allowed duplicate ids; use the last registered row for each id. */
    private static String newest(Connection connection, String table, String... columns) throws SQLException
    {
        try (PreparedStatement check = connection.prepareStatement("SELECT 1 FROM sqlite_schema WHERE type = 'table' AND name = ?"))
        {
            check.setString(1, table);
            try (ResultSet rows = check.executeQuery())
            {
                if (rows.next()) return "SELECT * FROM " + table
                        + " WHERE rowid IN (SELECT MAX(rowid) FROM " + table + " GROUP BY message_id)";
            }
        }
        ArrayList<String> empty = new ArrayList<>();
        for (String column : columns) empty.add("NULL AS " + column);
        return "SELECT " + String.join(", ", empty) + " WHERE 0";
    }

    private static List<UrbanDefinition> readDefinitions(ResultSet row) throws SQLException, IOException, ClassNotFoundException
    {
        List<String> meanings = readList(row.getString("meanings"));
        List<String> examples = readList(row.getString("examples"));
        List<String> authors = readList(row.getString("contributors"));
        List<String> dates = readList(row.getString("dates"));
        if (meanings.size() != examples.size() || meanings.size() != authors.size() || meanings.size() != dates.size())
            throw new IOException("Inconsistent saved search");
        ArrayList<UrbanDefinition> entries = new ArrayList<>(meanings.size());
        for (int i = 0; i < meanings.size(); i++)
            entries.add(new UrbanDefinition(meanings.get(i), examples.get(i), authors.get(i), dates.get(i)));
        return entries;
    }

    private static List<String> readList(String encoded) throws IOException, ClassNotFoundException
    {
        if (encoded == null || encoded.length() > 12 * 1024 * 1024) throw new IOException("Invalid legacy payload size");
        byte[] bytes = Base64.getDecoder().decode(encoded);
        if (bytes.length > 8 * 1024 * 1024) throw new IOException("Invalid legacy payload size");
        try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes)))
        {
            input.setObjectInputFilter(LEGACY_LIST);
            if (!(input.readObject() instanceof LinkedList<?> values)) throw new IOException("Expected a list of strings");
            ArrayList<String> strings = new ArrayList<>(values.size());
            for (Object value : values)
            {
                if (!(value instanceof String text)) throw new IOException("Expected a legacy string");
                strings.add(text);
            }
            return strings;
        }
    }
}
