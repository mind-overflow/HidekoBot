package wtf.beatrice.hidekobot.runnables;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.integrations.RandomOrgClient;
import wtf.beatrice.hidekobot.integrations.RandomOrgClient.Seed;
import wtf.beatrice.hidekobot.util.RandomUtil;

import java.io.IOException;

/** Periodically supplements secure local randomness without putting network I/O on the command path. */
public final class RandomOrgSeedTask implements Runnable
{
    private static final Logger LOGGER = LoggerFactory.getLogger(RandomOrgSeedTask.class);
    private final RandomOrgClient client;
    private Long nextAllowedRequest;

    public RandomOrgSeedTask(RandomOrgClient client)
    {
        this.client = client;
    }

    @Override
    public void run()
    {
        if (nextAllowedRequest != null && nextAllowedRequest - System.nanoTime() > 0) return;
        try
        {
            Seed seed = client.requestSeed();
            nextAllowedRequest = System.nanoTime() + seed.advisoryDelay().toNanos();
            RandomUtil.addRandomOrgSeed(seed.bytes());
            LOGGER.debug("Refreshed Random.org entropy");
        } catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
        } catch (IOException e)
        {
            RandomUtil.randomOrgRefreshFailed();
            String status = e instanceof RandomOrgClient.ProviderException ? e.getMessage() : e.getClass().getSimpleName();
            LOGGER.warn("Could not refresh Random.org entropy ({}); local generator remains available", status);
        }
    }
}
