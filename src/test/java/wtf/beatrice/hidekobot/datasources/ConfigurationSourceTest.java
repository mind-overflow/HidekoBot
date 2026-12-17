package wtf.beatrice.hidekobot.datasources;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.Color;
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
        assertTrue(source.prefixCommandsEnabled());
        assertEquals(original, Files.readString(file));
    }

    @ParameterizedTest
    @CsvSource(value = {"'\"#12AbEf\"', 18, 171, 239", "blue, 0, 0, 255"}, quoteCharacter = '\'')
    void resolvesHexAndLegacyNamedColors(String value, int red, int green, int blue) throws IOException
    {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, "bot-color: " + value + "\n");
        ConfigurationSource source = new ConfigurationSource(file);
        assertFalse(source.initConfig());
        assertEquals(new Color(red, green, blue), source.botColor());
    }

    @Test
    void newConfigurationsDefaultToPinkAndUnknownColorsFallBackToIt() throws IOException
    {
        Path file = directory.resolve("config.yml");
        ConfigurationSource created = new ConfigurationSource(file);
        assertTrue(created.initConfig());
        ConfigurationSource reloaded = new ConfigurationSource(file);
        assertFalse(reloaded.initConfig());
        assertEquals(Color.PINK, reloaded.botColor());

        for (String invalid : new String[]{"not-a-color", "'#12G'", "1221583", ""})
        {
            Files.writeString(file, "bot-color: " + invalid + "\n");
            ConfigurationSource invalidColor = new ConfigurationSource(file);
            assertFalse(invalidColor.initConfig(), invalid);
            assertEquals(Color.PINK, invalidColor.botColor(), invalid);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readsPrefixMode(boolean enabled) throws IOException
    {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, "prefix-commands-enabled: " + enabled + "\n");
        ConfigurationSource source = new ConfigurationSource(file);
        assertFalse(source.initConfig());
        assertEquals(enabled, source.prefixCommandsEnabled());
    }

    @ParameterizedTest
    @ValueSource(strings = {"bot-token: [test-marker", "bot-token: test-marker\nbot-token: duplicated\n",
            "bot-token: test-marker\nbot-owner-id: wrong\n", "prefix-commands-enabled: 'test-marker'\n", "[test-marker]\n"})
    void rejectsMalformedOrInvalidYamlWithoutLeakingOrOverwritingIt(String original) throws IOException
    {
        Path file = directory.resolve("config.yml");
        Files.writeString(file, original);
        IOException error = assertThrows(IOException.class, () -> new ConfigurationSource(file).initConfig());
        assertFalse(error.getMessage().contains("test-marker"));
        assertEquals(original, Files.readString(file));
    }
}
