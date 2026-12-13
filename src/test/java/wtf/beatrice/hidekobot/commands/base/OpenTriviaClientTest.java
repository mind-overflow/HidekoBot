package wtf.beatrice.hidekobot.commands.base;

import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.commands.base.OpenTriviaClient.Failure;
import wtf.beatrice.hidekobot.commands.base.OpenTriviaClient.Reason;
import wtf.beatrice.hidekobot.commands.base.OpenTriviaClient.Response;
import wtf.beatrice.hidekobot.objects.fun.TriviaCategory;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class OpenTriviaClientTest
{
    @Test
    void cachesCategoriesUntilTheTtlExpires()
            throws Exception
    {
        AtomicLong now = new AtomicLong();
        AtomicInteger requests = new AtomicInteger();
        OpenTriviaClient client = new OpenTriviaClient(url -> {
            requests.incrementAndGet();
            return ok("{\"trivia_categories\":[{\"id\":23,\"name\":\"History\"}]}");
        }, now::get);
        assertEquals(List.of(new TriviaCategory("History", 23)), client.categories());
        assertEquals(client.categories(), client.categories());
        assertEquals(1, requests.get());
        now.set(Duration.ofMinutes(10).toNanos());
        client.categories();
        assertEquals(2, requests.get());
    }

    @Test
    void honorsHttpRetryAfterAndDoesNotSendRequestsInsideTheCooldown()
    {
        AtomicLong now = new AtomicLong();
        AtomicInteger requests = new AtomicInteger();
        OpenTriviaClient client = new OpenTriviaClient(url -> {
            if (requests.getAndIncrement() == 0) return new Response(429, "15", "");
            return ok("{\"response_code\":1}");
        }, now::get);
        assertEquals(Reason.RATE_LIMITED, assertThrows(Failure.class, () -> client.questions(23)).reason());
        now.set(Duration.ofSeconds(14).toNanos());
        assertEquals(Reason.RATE_LIMITED, assertThrows(Failure.class, () -> client.questions(9)).reason());
        assertEquals(1, requests.get());
        now.set(Duration.ofSeconds(15).toNanos());
        assertEquals(Reason.NO_QUESTIONS, assertThrows(Failure.class, () -> client.questions(9)).reason());
        assertEquals(2, requests.get());
    }

    @Test
    void handlesProviderRateLimitPayloadAndTimeouts()
    {
        OpenTriviaClient limited = new OpenTriviaClient(url -> ok("{\"response_code\":5}"), () -> 0L);
        assertEquals(Reason.RATE_LIMITED, assertThrows(Failure.class, () -> limited.questions(23)).reason());
        OpenTriviaClient timeout = new OpenTriviaClient(url -> { throw new SocketTimeoutException(); }, () -> 0L);
        assertEquals(Reason.UNAVAILABLE, assertThrows(Failure.class, timeout::categories).reason());
        assertEquals(Reason.UNAVAILABLE, assertThrows(Failure.class, () -> timeout.questions(23)).reason());
    }

    @Test
    void decodesValidQuestionsAndAppliesTheDefaultRequestInterval() throws Exception
    {
        OpenTriviaClient client = new OpenTriviaClient(url -> ok("""
                {"response_code":0,"results":[{"question":"A &amp; B?","correct_answer":"Yes",
                "incorrect_answers":["1","2","3"]}]}
                """), () -> 0L);
        assertEquals("A & B?", client.questions(23).getFirst().question());
        assertEquals(Reason.RATE_LIMITED, assertThrows(Failure.class, () -> client.questions(23)).reason());
    }

    private static Response ok(String body) { return new Response(200, null, body); }
}
