package wtf.beatrice.hidekobot.commands.base;

import org.apache.commons.text.StringEscapeUtils;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import wtf.beatrice.hidekobot.objects.fun.TriviaCategory;
import wtf.beatrice.hidekobot.objects.fun.TriviaQuestion;
import wtf.beatrice.hidekobot.util.Json;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;

public final class OpenTriviaClient
{
    private static final String CATEGORIES = "https://opentdb.com/api_category.php";
    private static final String QUESTIONS = "https://opentdb.com/api.php?amount=10&type=multiple&category=";
    private static final Duration REQUEST_INTERVAL = Duration.ofSeconds(5);
    private static final Duration CATEGORY_TTL = Duration.ofMinutes(10);

    private final Fetcher fetcher;
    private final LongSupplier nanoTime;
    private final AtomicReference<Long> nextQuestionRequest = new AtomicReference<>();
    private final ReentrantLock categoryRefresh = new ReentrantLock();
    private volatile CategoryCache cachedCategories;

    public OpenTriviaClient()
    {
        this(url -> {
            Connection.Response response = Jsoup.connect(url).timeout(5000).maxBodySize(512 * 1024)
                    .ignoreContentType(true).ignoreHttpErrors(true).execute();
            return new Response(response.statusCode(), response.header("Retry-After"), response.body());
        }, System::nanoTime);
    }

    OpenTriviaClient(Fetcher fetcher, LongSupplier nanoTime)
    {
        this.fetcher = fetcher;
        this.nanoTime = nanoTime;
    }

    public List<TriviaCategory> categories() throws Failure
    {
        CategoryCache current = cachedCategories;
        if (isFresh(current)) return current.categories();
        if (!categoryRefresh.tryLock())
        {
            // Avoid making every waiting command issue another request when the provider is slow.
            if (current != null) return current.categories();
            throw new Failure(Reason.UNAVAILABLE);
        }
        try
        {
            current = cachedCategories;
            if (isFresh(current)) return current.categories();
            CategoryList payload = get(CATEGORIES, CategoryList.class);
            List<CategoryRow> rows = payload == null ? null : payload.trivia_categories();
            if (rows == null) throw new Failure(Reason.UNAVAILABLE);
            ArrayList<TriviaCategory> categories = new ArrayList<>();
            for (CategoryRow row : rows)
            {
                if (row == null || row.name() == null) throw new Failure(Reason.UNAVAILABLE);
                String name = row.name().strip();
                int id = row.id();
                if (!name.isEmpty() && name.length() <= 100 && id > 0) categories.add(new TriviaCategory(name, id));
            }
            List<TriviaCategory> result = List.copyOf(categories);
            cachedCategories = new CategoryCache(result, nanoTime.getAsLong());
            return result;
        } finally
        {
            categoryRefresh.unlock();
        }
    }

    private boolean isFresh(CategoryCache cache)
    {
        return cache != null && nanoTime.getAsLong() - cache.fetchedAt() < CATEGORY_TTL.toNanos();
    }

    public List<TriviaQuestion> questions(int categoryId) throws Failure
    {
        reserveQuestionRequest();
        try
        {
            QuestionList payload = get(QUESTIONS + categoryId, QuestionList.class);
            if (payload == null || payload.response_code() == null) throw new Failure(Reason.UNAVAILABLE);
            switch (payload.response_code())
            {
                case 0 -> { }
                case 1 -> throw new Failure(Reason.NO_QUESTIONS);
                case 5 -> throw new Failure(Reason.RATE_LIMITED);
                default -> throw new Failure(Reason.UNAVAILABLE);
            }
            if (payload.results() == null) throw new Failure(Reason.UNAVAILABLE);
            ArrayList<TriviaQuestion> questions = new ArrayList<>();
            for (QuestionRow row : payload.results().subList(0, Math.min(payload.results().size(), 10)))
            {
                if (row == null || row.question() == null || row.correct_answer() == null
                        || row.incorrect_answers() == null || row.incorrect_answers().size() != 3
                        || row.incorrect_answers().stream().anyMatch(Objects::isNull)) continue;
                String question = decode(row.question());
                String correct = decode(row.correct_answer());
                if (question.isEmpty() || correct.isEmpty()) continue;
                List<String> incorrect = new ArrayList<>(3);
                for (String wrong : row.incorrect_answers()) incorrect.add(decode(wrong));
                if (incorrect.stream().anyMatch(String::isEmpty)) continue;
                questions.add(new TriviaQuestion(question, correct, List.copyOf(incorrect)));
            }
            if (questions.isEmpty()) throw new Failure(Reason.NO_QUESTIONS);
            return List.copyOf(questions);
        } catch (Failure e)
        {
            if (e.reason() == Reason.RATE_LIMITED) extendCooldown(e.retryDelay);
            throw e;
        }
    }

    private static String decode(String html)
    {
        return StringEscapeUtils.unescapeHtml4(html).strip();
    }

    private <T> T get(String url, Class<T> type) throws Failure
    {
        try
        {
            Response response = fetcher.fetch(url);
            if (response.status() == 429) throw new Failure(Reason.RATE_LIMITED, null, retryDelay(response.retryAfter()));
            if (response.status() < 200 || response.status() >= 300) throw new Failure(Reason.UNAVAILABLE);
            return Json.MAPPER.readValue(response.body(), type);
        } catch (Failure e)
        {
            throw e;
        } catch (IOException e)
        {
            throw new Failure(Reason.UNAVAILABLE, e);
        }
    }

    private void reserveQuestionRequest() throws Failure
    {
        while (true)
        {
            Long previous = nextQuestionRequest.get();
            long now = nanoTime.getAsLong();
            if (previous != null && previous - now > 0) throw new Failure(Reason.RATE_LIMITED);
            if (nextQuestionRequest.compareAndSet(previous, now + REQUEST_INTERVAL.toNanos())) return;
        }
    }

    private void extendCooldown(Duration delay)
    {
        long now = nanoTime.getAsLong();
        long deadline = now + delay.toNanos();
        nextQuestionRequest.updateAndGet(previous -> previous == null || deadline - previous > 0 ? deadline : previous);
    }

    private static Duration retryDelay(String header)
    {
        if (header != null)
        {
            try
            {
                return Duration.ofSeconds(Math.clamp(Long.parseLong(header.strip()), REQUEST_INTERVAL.toSeconds(), 300));
            } catch (NumberFormatException ignored) { }
        }
        return REQUEST_INTERVAL;
    }

    @FunctionalInterface
    interface Fetcher { Response fetch(String url) throws IOException; }
    record Response(int status, String retryAfter, String body) { }
    record CategoryRow(String name, int id) { }
    record CategoryList(List<CategoryRow> trivia_categories) { }
    record QuestionRow(String question, String correct_answer, List<String> incorrect_answers) { }
    record QuestionList(Integer response_code, List<QuestionRow> results) { }
    private record CategoryCache(List<TriviaCategory> categories, long fetchedAt) { }

    public enum Reason { UNAVAILABLE, NO_QUESTIONS, RATE_LIMITED }

    public static final class Failure extends IOException
    {
        private final Reason reason;
        private final Duration retryDelay;

        private Failure(Reason reason) { this(reason, null); }
        private Failure(Reason reason, Throwable cause) { this(reason, cause, REQUEST_INTERVAL); }

        private Failure(Reason reason, Throwable cause, Duration retryDelay)
        {
            super(reason.name(), cause);
            this.reason = reason;
            this.retryDelay = retryDelay;
        }

        public Reason reason() { return reason; }
    }
}
