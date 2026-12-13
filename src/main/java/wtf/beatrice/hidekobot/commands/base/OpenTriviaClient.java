package wtf.beatrice.hidekobot.commands.base;

import org.apache.commons.text.StringEscapeUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import wtf.beatrice.hidekobot.objects.fun.TriviaCategory;
import wtf.beatrice.hidekobot.objects.fun.TriviaQuestion;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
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
            JSONArray rows = get(CATEGORIES).getJSONArray("trivia_categories");
            ArrayList<TriviaCategory> categories = new ArrayList<>();
            for (int i = 0; i < rows.length(); i++)
            {
                JSONObject row = rows.getJSONObject(i);
                String name = row.getString("name").strip();
                int id = row.getInt("id");
                if (!name.isEmpty() && name.length() <= 100 && id > 0) categories.add(new TriviaCategory(name, id));
            }
            List<TriviaCategory> result = List.copyOf(categories);
            cachedCategories = new CategoryCache(result, nanoTime.getAsLong());
            return result;
        } catch (JSONException e)
        {
            throw new Failure(Reason.UNAVAILABLE, e);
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
            JSONObject payload = get(QUESTIONS + categoryId);
            switch (payload.getInt("response_code"))
            {
                case 0 -> { }
                case 1 -> throw new Failure(Reason.NO_QUESTIONS);
                case 5 -> throw new Failure(Reason.RATE_LIMITED);
                default -> throw new Failure(Reason.UNAVAILABLE);
            }
            JSONArray rows = payload.getJSONArray("results");
            ArrayList<TriviaQuestion> questions = new ArrayList<>();
            for (int i = 0; i < Math.min(rows.length(), 10); i++)
            {
                JSONObject row = rows.getJSONObject(i);
                String question = decode(row.getString("question"));
                String correct = decode(row.getString("correct_answer"));
                JSONArray wrong = row.getJSONArray("incorrect_answers");
                if (question.isEmpty() || correct.isEmpty() || wrong.length() != 3) continue;
                List<String> incorrect = new ArrayList<>(3);
                for (int j = 0; j < wrong.length(); j++) incorrect.add(decode(wrong.getString(j)));
                if (incorrect.stream().anyMatch(String::isEmpty)) continue;
                questions.add(new TriviaQuestion(question, correct, List.copyOf(incorrect)));
            }
            if (questions.isEmpty()) throw new Failure(Reason.NO_QUESTIONS);
            return List.copyOf(questions);
        } catch (Failure e)
        {
            if (e.reason() == Reason.RATE_LIMITED) extendCooldown(e.retryDelay);
            throw e;
        } catch (JSONException e)
        {
            throw new Failure(Reason.UNAVAILABLE, e);
        }
    }

    private static String decode(String html)
    {
        return StringEscapeUtils.unescapeHtml4(html).strip();
    }

    private JSONObject get(String url) throws Failure
    {
        try
        {
            Response response = fetcher.fetch(url);
            if (response.status() == 429) throw new Failure(Reason.RATE_LIMITED, null, retryDelay(response.retryAfter()));
            if (response.status() < 200 || response.status() >= 300) throw new Failure(Reason.UNAVAILABLE);
            return new JSONObject(response.body());
        } catch (Failure e)
        {
            throw e;
        } catch (IOException | JSONException e)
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
