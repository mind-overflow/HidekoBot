package wtf.beatrice.hidekobot;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.requests.GatewayIntent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.listeners.ButtonInteractionListener;
import wtf.beatrice.hidekobot.listeners.MessageCommandListener;
import wtf.beatrice.hidekobot.listeners.SelectMenuInteractionListener;
import wtf.beatrice.hidekobot.listeners.SlashCommandCompletionListener;
import wtf.beatrice.hidekobot.listeners.SlashCommandListener;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StartupTest
{
    @TempDir Path directory;

    @Test
    void firstLaunchCreatesConfigAndStopsBeforeOpeningSqlite() throws Exception
    {
        Result result = start();
        assertEquals(0, result.exitCode(), result.output());
        assertTrue(result.output().contains("Set bot-token"), result.output());
        assertTrue(Files.isRegularFile(directory.resolve("config.yml")));
        assertFalse(Files.exists(directory.resolve("db.sqlite")));
    }

    @Test
    void emptyTokenFailsWithoutOpeningSqlite() throws Exception
    {
        Files.writeString(directory.resolve("config.yml"), "bot-token: '   '\n");
        Result result = start();
        assertEquals(1, result.exitCode(), result.output());
        assertTrue(result.output().contains("Set bot-token"), result.output());
        assertFalse(Files.exists(directory.resolve("db.sqlite")));
    }

    @Test
    void unavailableDatabaseFailsBeforeConnectingToDiscord() throws Exception
    {
        Files.writeString(directory.resolve("config.yml"), "bot-token: not-used-by-this-test\n");
        Files.createDirectory(directory.resolve("db.sqlite"));
        Result result = start();
        assertEquals(1, result.exitCode(), result.output());
        assertTrue(result.output().contains("Cannot initialize SQLite"), result.output());
        assertFalse(result.output().contains("not-used-by-this-test"));
    }

    @Test
    void registersExistingCommandInventoryWithoutAliasCollisions()
    {
        JDA api = mock(JDA.class);
        CommandCatalog catalog = HidekoBot.registerListeners(api, mock(DatabaseSource.class), true).catalog();
        verify(api).addEventListener(isA(MessageCommandListener.class));
        assertEquals(18, catalog.slashCommands().size());
        assertEquals(18, catalog.prefixCommands().size());
        assertEquals(2, catalog.completers().size());
        catalog.slashCommands().forEach(command -> assertDoesNotThrow(() -> command.getSlashCommandData().toData()));
    }

    @Test
    void slashOnlyOmitsThePrefixListenerAndThePrivilegedIntent()
    {
        EnumSet<GatewayIntent> intentsWithPrefix = HidekoBot.gatewayIntents(true);
        assertTrue(intentsWithPrefix.remove(GatewayIntent.MESSAGE_CONTENT));
        assertEquals(intentsWithPrefix, HidekoBot.gatewayIntents(false));

        JDA api = mock(JDA.class);
        CommandCatalog catalog = HidekoBot.registerListeners(api, mock(DatabaseSource.class), false).catalog();
        assertTrue(catalog.prefixCommands().isEmpty());
        assertEquals(18, catalog.slashCommands().size());
        assertEquals(2, catalog.completers().size());
        verify(api).addEventListener(isA(SlashCommandListener.class), isA(SlashCommandCompletionListener.class),
                isA(ButtonInteractionListener.class), isA(SelectMenuInteractionListener.class));
        verifyNoMoreInteractions(api);
    }

    private Result start() throws IOException, InterruptedException
    {
        Path output = directory.resolve("startup.log");
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        String java = ProcessHandle.current().info().command().orElseThrow();
        Process process = new ProcessBuilder(java, "-cp", classpath, HidekoBot.class.getName())
                .directory(directory.toFile()).redirectErrorStream(true).redirectOutput(output.toFile()).start();
        try
        {
            assertTrue(process.waitFor(15, TimeUnit.SECONDS), "Startup subprocess did not exit");
            return new Result(process.exitValue(), Files.readString(output));
        } finally
        {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    private record Result(int exitCode, String output) { }
}
