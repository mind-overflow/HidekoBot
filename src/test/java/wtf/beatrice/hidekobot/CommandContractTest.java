package wtf.beatrice.hidekobot;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import wtf.beatrice.hidekobot.util.Json;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;
import wtf.beatrice.hidekobot.objects.commands.SlashCommand;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommandContractTest
{
    private static final String FIXTURE = "contracts/commands.json";
    private static final String UPDATE_PROPERTY = "hideko.updateCommandContracts";
    private static final ObjectMapper MAPPER = Json.MAPPER;
    private CommandCatalog catalog;

    @BeforeEach
    void registerCommands()
    {
        catalog = HidekoBot.registerListeners(mock(JDA.class), mock(DatabaseSource.class), true).catalog();
    }

    @Test
    void registeredCommandsMatchVersionedContract() throws IOException
    {
        ObjectNode actual = snapshot();
        if (Boolean.getBoolean(UPDATE_PROPERTY))
        {
            Path path = Path.of("src", "test", "resources", FIXTURE);
            Files.createDirectories(path.getParent());
            Files.writeString(path, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(actual) + "\n", StandardCharsets.UTF_8);
            return;
        }

        try (InputStream source = getClass().getResourceAsStream("/" + FIXTURE))
        {
            assertNotNull(source, "Missing command contract fixture");
            JsonNode expected = MAPPER.readTree(source);
            assertAll(() -> assertSection(expected, actual, "slash"), () -> assertSection(expected, actual, "prefix"),
                    () -> assertEquals(expected.get("autocomplete"), actual.get("autocomplete"), "autocomplete"));
        }
    }

    private ObjectNode snapshot()
    {
        ObjectNode slash = MAPPER.createObjectNode();
        for (SlashCommand command : catalog.slashCommands())
        {
            CommandData schema = command.getSlashCommandData();
            slash.set(schema.getName(), parse(schema.toData().toString()));
        }
        ObjectNode prefix = MAPPER.createObjectNode();
        for (MessageCommand command : catalog.prefixCommands())
        {
            LinkedList<String> labels = command.getCommandLabels();
            for (String alias : labels)
            {
                assertSame(command, catalog.prefixCommand(alias), alias);
                assertSame(command, catalog.prefixCommand(alias.toUpperCase(Locale.ROOT)), alias);
            }
            List<Permission> permissions = Optional.ofNullable(command.getPermissions()).orElseGet(List::of);
            ObjectNode entry = MAPPER.createObjectNode();
            entry.set("labels", MAPPER.valueToTree(labels));
            entry.put("category", command.getCategory().name()).put("description", command.getDescription())
                    .put("usage", Optional.ofNullable(command.getUsage()).orElse("")).put("rawArguments", command.passRawArgs());
            entry.set("permissions", MAPPER.valueToTree(permissions.stream().map(Permission::name).sorted().toList()));
            prefix.set(labels.getFirst(), entry);
        }
        List<String> completers = catalog.completers().stream()
                .map(completer -> completer.getCommand().getCommandName()).sorted().toList();
        ObjectNode snapshot = MAPPER.createObjectNode();
        snapshot.set("slash", slash);
        snapshot.set("prefix", prefix);
        snapshot.set("autocomplete", MAPPER.valueToTree(completers));
        return snapshot;
    }

    private static JsonNode parse(String json)
    {
        try
        {
            return MAPPER.readTree(json);
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    private static void assertSection(JsonNode expected, JsonNode actual, String section)
    {
        JsonNode baseline = expected.get(section);
        JsonNode registered = actual.get(section);
        assertEquals(fieldNames(baseline), fieldNames(registered), section + " command names");
        for (Iterator<String> commands = baseline.fieldNames(); commands.hasNext(); )
        {
            String command = commands.next();
            JsonNode previous = baseline.get(command);
            JsonNode current = registered.get(command);
            assertTrue(previous.equals(current), () -> section + " command changed: " + command
                    + "\nexpected: " + previous.toPrettyString() + "\nactual: " + current.toPrettyString()
                    + "\nIf intentional, regenerate with -Dtest=CommandContractTest -D" + UPDATE_PROPERTY + "=true.");
        }
    }

    private static Set<String> fieldNames(JsonNode node)
    {
        Set<String> names = new TreeSet<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
