package wtf.beatrice.hidekobot.runnables;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.Cache;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;

public class HeartBeatTask implements Runnable
{
    private static final Logger LOGGER = LoggerFactory.getLogger(HeartBeatTask.class);

    @Override
    public void run()
    {
        String url = Cache.getFullHeartBeatLink();
        if (url == null || url.isBlank()) return;

        HttpURLConnection connection = null;
        try
        {
            URI uri = URI.create(url.strip());
            if ("your-heartbeat-api.com".equalsIgnoreCase(uri.getHost())) return; // legacy config template
            if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme()))
                throw new IllegalArgumentException("Expected an HTTP URL");

            connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            int code = connection.getResponseCode();
            if (code >= 200 && code < 300)
            {
                if (Cache.isVerbose()) LOGGER.info("Heartbeat response code: {}", code);
            } else
            {
                LOGGER.warn("Heartbeat returned HTTP {}", code);
            }
        } catch (IllegalArgumentException | IOException e)
        {
            // The heartbeat URL may contain a credential in its path or query.
            LOGGER.warn("Could not send heartbeat ({})", e.getClass().getSimpleName());
        } finally
        {
            if (connection != null) connection.disconnect();
        }
    }
}
