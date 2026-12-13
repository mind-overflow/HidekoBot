package wtf.beatrice.hidekobot;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;
import wtf.beatrice.hidekobot.objects.commands.SlashCommand;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommandContractTest
{
    private static final String FIXTURE = "contracts/commands.json";
    private static final String UPDATE_PROPERTY = "hideko.updateCommandContracts";
    private CommandCatalog catalog;

    @BeforeEach
    void registerCommands()
    {
        catalog = HidekoBot.registerListeners(mock(JDA.class), mock(DatabaseSource.class), true).catalog();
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

        try (InputStream source = getClass().getResourceAsStream("/" + FIXTURE))
        {
            assertNotNull(source, "Missing command contract fixture");
            JSONObject expected = new JSONObject(new String(source.readAllBytes(), StandardCharsets.UTF_8));
            assertAll(() -> assertSection(expected, actual, "slash"), () -> assertSection(expected, actual, "prefix"),
                    () -> assertEquals(expected.getJSONArray("autocomplete").toList(), actual.getJSONArray("autocomplete").toList()));
        }
    }

    private JSONObject snapshot()
    {
        JSONObject slash = new JSONObject();
        for (SlashCommand command : catalog.slashCommands())
        {
            CommandData schema = command.getSlashCommandData();
            slash.put(schema.getName(), new JSONObject(schema.toData().toString()));
        }
        JSONObject prefix = new JSONObject();
        for (MessageCommand command : catalog.prefixCommands())
        {
            LinkedList<String> labels = command.getCommandLabels();
            for (String alias : labels)
            {
                assertSame(command, catalog.prefixCommand(alias), alias);
                assertSame(command, catalog.prefixCommand(alias.toUpperCase(Locale.ROOT)), alias);
            }
            List<Permission> permissions = Optional.ofNullable(command.getPermissions()).orElseGet(List::of);
            prefix.put(labels.getFirst(), new JSONObject().put("labels", labels).put("category", command.getCategory().name())
                    .put("description", command.getDescription()).put("usage", Optional.ofNullable(command.getUsage()).orElse(""))
                    .put("rawArguments", command.passRawArgs()).put("permissions", permissions.stream().map(Permission::name).sorted().toList()));
        }
        List<String> completers = catalog.completers().stream()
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
            JSONObject previous = baseline.getJSONObject(command);
            JSONObject current = registered.getJSONObject(command);
            assertTrue(previous.similar(current), () -> section + " command changed: " + command
                    + "\nexpected: " + previous.toString(2) + "\nactual: " + current.toString(2)
                    + "\nIf intentional, regenerate with -Dtest=CommandContractTest -D" + UPDATE_PROPERTY + "=true.");
        }
    }
}
