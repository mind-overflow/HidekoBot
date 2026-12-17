package wtf.beatrice.hidekobot.integrations;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import wtf.beatrice.hidekobot.util.Json;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class RandomOrgClient
{
    private static final URI ENDPOINT = URI.create("https://api.random.org/json-rpc/4/invoke");
    private static final int SEED_BYTES = 160;
    private static final int MAX_RESPONSE_BYTES = 16 * 1024;
    private static final int REQUEST_ID = 1;
    private final String apiKey;
    private final URI endpoint;
    private final Duration timeout;

    public RandomOrgClient(String apiKey)
    {
        this(apiKey, ENDPOINT, Duration.ofSeconds(5));
    }

    RandomOrgClient(String apiKey, URI endpoint, Duration timeout)
    {
        this.apiKey = apiKey;
        this.endpoint = endpoint;
        this.timeout = timeout;
    }

    public Seed requestSeed() throws IOException, InterruptedException
    {
        ObjectNode payload = Json.MAPPER.createObjectNode().put("jsonrpc", "2.0").put("id", REQUEST_ID)
                .put("method", "generateBlobs");
        payload.putObject("params").put("apiKey", apiKey).put("n", 1).put("size", SEED_BYTES * Byte.SIZE)
                .put("format", "base64");
        HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(timeout)
                .header("Content-Type", "application/json").header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString())).build();
        // Refreshes are minutes apart. Own the client per refresh and stop it even when a peer stalls mid-body.
        HttpClient client = HttpClient.newBuilder().connectTimeout(timeout).build();
        try
        {
            CompletableFuture<HttpResponse<String>> pending = client.sendAsync(request, RandomOrgClient::bodySubscriber);
            HttpResponse<String> reply;
            try
            {
                reply = pending.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
            } catch (TimeoutException e)
            {
                pending.cancel(true);
                throw new HttpTimeoutException("Random.org request timed out");
            } catch (InterruptedException e)
            {
                pending.cancel(true);
                throw e;
            } catch (ExecutionException e)
            {
                if (e.getCause() instanceof IOException io) throw io;
                throw new IOException("Could not read Random.org response", e.getCause());
            }
            if (reply.statusCode() != 200) throw new ProviderException("HTTP " + reply.statusCode());
            return readSeed(reply.body());
        } finally
        {
            client.shutdownNow();
        }
    }

    private static HttpResponse.BodySubscriber<String> bodySubscriber(HttpResponse.ResponseInfo info)
    {
        if (info.statusCode() != 200) return HttpResponse.BodySubscribers.replacing("");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        return HttpResponse.BodySubscribers.mapping(HttpResponse.BodySubscribers.ofByteArrayConsumer(chunk -> chunk.ifPresent(data -> {
            if (data.length > MAX_RESPONSE_BYTES - bytes.size()) throw new IllegalStateException("Random.org response too large");
            bytes.writeBytes(data);
        })), ignored -> bytes.toString(StandardCharsets.UTF_8));
    }

    private static Seed readSeed(String body) throws IOException
    {
        try
        {
            JsonNode payload = Json.MAPPER.readTree(body);
            if (!"2.0".equals(payload.path("jsonrpc").asText()) || payload.path("id").asLong(-1) != REQUEST_ID)
                throw new IOException("Unexpected Random.org response identifier");
            JsonNode error = payload.get("error");
            if (error != null) throw new ProviderException("JSON-RPC error " + error.path("code").asText("unknown"));
            JsonNode result = payload.path("result");
            JsonNode data = result.path("random").path("data");
            if (!data.isArray() || data.size() != 1) throw new IOException("Unexpected Random.org blob count");
            byte[] seed = Base64.getDecoder().decode(data.get(0).asText());
            if (seed.length != SEED_BYTES) throw new IOException("Unexpected Random.org seed length");
            long waitMillis = Math.clamp(result.path("advisoryDelay").asLong(0), 0, Duration.ofDays(1).toMillis());
            return new Seed(seed, Duration.ofMillis(waitMillis));
        } catch (IllegalArgumentException e)
        {
            throw new IOException("Invalid Random.org response", e);
        }
    }

    public record Seed(byte[] bytes, Duration advisoryDelay) { }

    /** Contains only a locally formatted numeric status, not provider error text. */
    public static final class ProviderException extends IOException
    {
        private ProviderException(String status) { super(status); }
    }
}
