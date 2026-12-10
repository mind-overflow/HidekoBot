package wtf.beatrice.hidekobot;

import net.dv8tion.jda.api.JDA;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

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
        HidekoBot.registerListeners(mock(JDA.class), mock(DatabaseSource.class));
        assertEquals(18, Cache.getSlashCommandListener().getRegisteredCommands().size());
        assertEquals(18, Cache.getMessageCommandListener().getRegisteredCommands().size());
        assertEquals(2, Cache.getSlashCommandCompletionListener().getRegisteredCompleters().size());
        Cache.getSlashCommandListener().getRegisteredCommands()
                .forEach(command -> assertDoesNotThrow(() -> command.getSlashCommandData().toData()));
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
