package wtf.beatrice.hidekobot;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommandContractTest
{
    private static final String FIXTURE = "contracts/commands.json";
    private static final String UPDATE_PROPERTY = "hideko.updateCommandContracts";

    @BeforeEach
    void registerCommands()
    {
        HidekoBot.registerListeners(mock(JDA.class), mock(DatabaseSource.class));
    }

    @Test
    void registeredCommandsMatchVersionedContract() throws IOException
    {
        JSONObject actual = snapshot();
        if (Boolean.getBoolean(UPDATE_PROPERTY))
        {
            Path path = Path.of("src", "test", "resources", FIXTURE);
            Files.createDirectories(path.getParent());
            Files.writeString(path, actual.toString(2) + "\n", StandardCharsets.UTF_8);
            return;
        }

        try (var source = getClass().getResourceAsStream("/" + FIXTURE))
        {
            assertNotNull(source, "Missing command contract fixture");
            JSONObject expected = new JSONObject(new String(source.readAllBytes(), StandardCharsets.UTF_8));
            assertAll(() -> assertSection(expected, actual, "slash"), () -> assertSection(expected, actual, "prefix"),
                    () -> assertEquals(expected.getJSONArray("autocomplete").toList(), actual.getJSONArray("autocomplete").toList()));
        }
    }

    private static JSONObject snapshot()
    {
        var slash = new JSONObject();
        for (var command : Cache.getSlashCommandListener().getRegisteredCommands())
        {
            var schema = command.getSlashCommandData();
            slash.put(schema.getName(), new JSONObject(schema.toData().toString()));
        }
        var prefix = new JSONObject();
        var listener = Cache.getMessageCommandListener();
        for (var command : listener.getRegisteredCommands())
        {
            var labels = command.getCommandLabels();
            for (String alias : labels)
            {
                assertSame(command, listener.getRegisteredCommand(alias), alias);
                assertSame(command, listener.getRegisteredCommand(alias.toUpperCase(Locale.ROOT)), alias);
            }
            var permissions = Optional.ofNullable(command.getPermissions()).orElseGet(List::of);
            prefix.put(labels.getFirst(), new JSONObject().put("labels", labels).put("category", command.getCategory().name())
                    .put("description", command.getDescription()).put("usage", Optional.ofNullable(command.getUsage()).orElse(""))
                    .put("rawArguments", command.passRawArgs()).put("permissions", permissions.stream().map(Permission::name).sorted().toList()));
        }
        var completers = Cache.getSlashCommandCompletionListener().getRegisteredCompleters().stream()
                .map(completer -> completer.getCommand().getCommandName()).sorted().toList();
        return new JSONObject().put("slash", slash).put("prefix", prefix).put("autocomplete", completers);
    }

    private static void assertSection(JSONObject expected, JSONObject actual, String section)
    {
        JSONObject baseline = expected.getJSONObject(section);
        JSONObject registered = actual.getJSONObject(section);
        assertEquals(baseline.keySet(), registered.keySet(), section + " command names");
        for (String command : baseline.keySet())
        {
            var previous = baseline.getJSONObject(command);
            var current = registered.getJSONObject(command);
            assertTrue(previous.similar(current), () -> section + " command changed: " + command
                    + "\nexpected: " + previous.toString(2) + "\nactual: " + current.toString(2)
                    + "\nIf intentional, regenerate with -Dtest=CommandContractTest -D" + UPDATE_PROPERTY + "=true.");
        }
    }
}
