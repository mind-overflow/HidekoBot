package wtf.beatrice.hidekobot.util;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class CommandExecutorTest
{
    @Test
    void refusesExcessWorkAndStopsRunningTasks()
            throws InterruptedException
    {
        CommandExecutor executor = new CommandExecutor(1);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch block = new CountDownLatch(1);
        AtomicBoolean virtual = new AtomicBoolean();
        AtomicBoolean interrupted = new AtomicBoolean();
        try
        {
            assertTrue(executor.tryExecute("first", () -> {
                virtual.set(Thread.currentThread().isVirtual());
                started.countDown();
                try
                {
                    block.await();
                } catch (InterruptedException e)
                {
                    interrupted.set(true);
                    Thread.currentThread().interrupt();
                }
            }));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            assertTrue(virtual.get());
            assertFalse(executor.tryExecute("second", () -> { }));
        } finally
        {
            executor.stop();
        }
        assertTrue(executor.awaitStop(5, TimeUnit.SECONDS));
        assertTrue(interrupted.get());
        assertFalse(executor.tryExecute("after-stop", () -> { }));
    }
}
