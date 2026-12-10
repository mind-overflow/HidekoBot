package wtf.beatrice.hidekobot.commands.base;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.BiConsumer;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

final class LoveResultCache
{
    private static final Duration TTL = Duration.ofMinutes(10);
    private final ConcurrentMap<Pair, Result> scores = new ConcurrentHashMap<>();
    private final LongSupplier nanoTime;
    private final BiConsumer<Runnable, Duration> scheduleRemoval;

    LoveResultCache(LongSupplier nanoTime, BiConsumer<Runnable, Duration> scheduleRemoval)
    {
        this.nanoTime = nanoTime;
        this.scheduleRemoval = scheduleRemoval;
    }

    int get(String first, String second, IntSupplier generate)
    {
        Pair key = first.compareTo(second) <= 0 ? new Pair(first, second) : new Pair(second, first);
        return scores.compute(key, (pair, previous) -> {
            long now = nanoTime.getAsLong();
            if (previous != null && now - previous.createdAt() < TTL.toNanos()) return previous;
            Result next = new Result(generate.getAsInt(), now);
            scheduleRemoval.accept(() -> scores.remove(pair, next), TTL);
            return next;
        }).value();
    }

    private record Pair(String first, String second) { }
    private record Result(int value, long createdAt) { }
}
