package wtf.beatrice.hidekobot.datasources;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public class PropertiesSource
{

    private Properties properties = null;
    private final String fileName = "default.properties";

    public void load() throws IOException
    {
        properties = new Properties();

        try (InputStream internalPropertiesStream = getClass()
                .getClassLoader()
                .getResourceAsStream(fileName))
        {
            if (internalPropertiesStream == null)
                throw new IOException("Missing application resource: " + fileName);
            properties.load(internalPropertiesStream);
        }
    }

    public String getProperty(String property)
    {
        return properties == null ? "" : properties.getProperty(property);
    }
}
