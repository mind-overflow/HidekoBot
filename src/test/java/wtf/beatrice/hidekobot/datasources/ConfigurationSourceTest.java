package wtf.beatrice.hidekobot.datasources;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ConfigurationSourceTest
{
    @TempDir Path directory;

    @Test
    void loadsQuotedOwnerIdAndDefaultsWithoutRewritingExistingYaml() throws IOException
    {
        Path file = directory.resolve("config.yml");
        String original = "# keep this comment\nbot-owner-id: '123456789012345678'\ncustom-key: keep-this-too\n";
        Files.writeString(file, original);
        ConfigurationSource source = new ConfigurationSource(file);
        assertFalse(source.initConfig());
        assertEquals(123456789012345678L, source.getConfigValue(ConfigurationEntry.BOT_OWNER_ID));
        assertEquals("", source.getConfigValue(ConfigurationEntry.HEARTBEAT_LINK));
        assertEquals(original, Files.readString(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bot-token: [test-marker", "bot-token: test-marker\nbot-token: duplicated\n",
            "bot-token: test-marker\nbot-owner-id: wrong\n", "[test-marker]\n"})
    void rejectsMalformedOrInvalidYamlWithoutLeakingOrOverwritingIt(String original) throws IOException
    {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, original);
        var error = assertThrows(IOException.class, () -> new ConfigurationSource(file).initConfig());
        assertFalse(error.getMessage().contains("test-marker"));
        assertEquals(original, Files.readString(file));
    }
}
