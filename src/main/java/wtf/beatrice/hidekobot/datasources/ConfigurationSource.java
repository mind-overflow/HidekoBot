package wtf.beatrice.hidekobot.datasources;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

public class ConfigurationSource
{
    private final Map<ConfigurationEntry, Object> values = new EnumMap<>(ConfigurationEntry.class);
    private final Path path;

    public ConfigurationSource(Path path)
    {
        this.path = path;
    }

    /** @return true if a configuration template was created and needs editing. */
    public boolean initConfig() throws IOException
    {
        if (Files.notExists(path))
        {
            Map<String, Object> defaults = new LinkedHashMap<>();
            for (ConfigurationEntry entry : ConfigurationEntry.values())
                defaults.put(entry.getPath(), entry.getDefaultValue());

            DumperOptions options = new DumperOptions();
            options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
            try (BufferedWriter writer = Files.newBufferedWriter(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE))
            {
                new Yaml(options).dump(defaults, writer);
            }
            return true;
        }

        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Object document;
        try (BufferedReader reader = Files.newBufferedReader(path))
        {
            document = new Yaml(new SafeConstructor(options)).load(reader);
        } catch (YAMLException e)
        {
            // Parser errors may contain source lines with credentials.
            throw new IOException("Invalid YAML in " + path);
        }
        if (!(document instanceof Map<?, ?> entries))
            throw new IOException("Expected a YAML mapping in " + path);

        Map<ConfigurationEntry, Object> loaded = new EnumMap<>(ConfigurationEntry.class);
        for (ConfigurationEntry entry : ConfigurationEntry.values())
        {
            String key = entry.getPath();
            Object value = entries.containsKey(key) ? entries.get(key) : entry.getDefaultValue();
            if (entry == ConfigurationEntry.BOT_OWNER_ID)
            {
                try
                {
                    value = Long.parseUnsignedLong(String.valueOf(value));
                } catch (NumberFormatException e)
                {
                    throw new IOException("Expected a Discord user ID for " + key + " in " + path);
                }
            } else if (entry == ConfigurationEntry.PREFIX_COMMANDS_ENABLED)
            {
                if (!(value instanceof Boolean))
                    throw new IOException("Expected a boolean for " + key + " in " + path);
            } else if (!(value instanceof String))
            {
                throw new IOException("Expected a string for " + key + " in " + path);
            }
            loaded.put(entry, value);
        }
        values.putAll(loaded);
        return false;
    }

    public boolean prefixCommandsEnabled()
    {
        return (Boolean) getConfigValue(ConfigurationEntry.PREFIX_COMMANDS_ENABLED);
    }

    public Object getConfigValue(ConfigurationEntry key)
    {
        return values.get(key);
    }
}
