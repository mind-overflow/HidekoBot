package wtf.beatrice.hidekobot.commands.base;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class LoveResultCacheTest
{
    @Test
    void simultaneousLookupsInBothOrdersCreateOneResult()
            throws Exception
    {
        var generated = new AtomicInteger();
        var scheduled = new AtomicInteger();
        var cache = new LoveResultCache(() -> 0L, (task, duration) -> scheduled.incrementAndGet());
        List<Callable<Integer>> calls = new ArrayList<>();
        for (int i = 0; i < 10; i++)
        {
            calls.add(() -> cache.get("41", "42", generated::incrementAndGet));
            calls.add(() -> cache.get("42", "41", generated::incrementAndGet));
        }
        try (var executor = Executors.newVirtualThreadPerTaskExecutor())
        {
            for (var result : executor.invokeAll(calls)) assertEquals(1, result.get());
        }
        assertEquals(1, generated.get());
        assertEquals(1, scheduled.get());
    }

    @Test
    void expiresByClockEvenIfCleanupIsLateAndDoesNotEvictAReplacement()
    {
        var clock = new AtomicLong();
        var tasks = new ArrayList<Runnable>();
        var ttl = Duration.ofMinutes(10);
        var cache = new LoveResultCache(clock::get, (task, delay) -> {
            assertEquals(ttl, delay);
            tasks.add(task);
        });
        assertEquals(10, cache.get("41", "42", () -> 10));
        clock.set(ttl.toNanos() - 1);
        assertEquals(10, cache.get("42", "41", () -> 20));
        clock.incrementAndGet();
        assertEquals(20, cache.get("42", "41", () -> 20));
        tasks.getFirst().run();
        assertEquals(20, cache.get("41", "42", () -> 30));
        assertEquals(2, tasks.size());
    }
}
