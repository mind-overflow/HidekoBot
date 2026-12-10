package wtf.beatrice.hidekobot.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** Keeps blocking command work off the gateway without queueing unacknowledged interactions. */
public final class CommandExecutor
{
    private static final Logger LOGGER = LoggerFactory.getLogger(CommandExecutor.class);
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Semaphore slots;

    public CommandExecutor(int maxInFlight)
    {
        slots = new Semaphore(maxInFlight);
    }

    public boolean tryExecute(String command, Runnable action)
    {
        if (!slots.tryAcquire()) return false;
        try
        {
            executor.execute(() -> {
                try
                {
                    action.run();
                } catch (RuntimeException e)
                {
                    LOGGER.error("Command {} failed", command, e);
                } finally
                {
                    slots.release();
                }
            });
            return true;
        } catch (RejectedExecutionException e)
        {
            slots.release();
            return false;
        }
    }

    public void stop()
    {
        executor.shutdownNow();
    }

    public boolean awaitStop(long timeout, TimeUnit unit) throws InterruptedException
    {
        return executor.awaitTermination(timeout, unit);
    }
}
