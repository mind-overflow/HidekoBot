package wtf.beatrice.hidekobot.integrations;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import wtf.beatrice.hidekobot.util.Json;
import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.integrations.RandomOrgClient.ProviderException;
import wtf.beatrice.hidekobot.integrations.RandomOrgClient.Seed;
import wtf.beatrice.hidekobot.util.RandomUtil;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class RandomOrgClientTest
{
    @Test
    void requestsOneBlobAndValidatesReturnedEntropy() throws Exception
    {
        byte[] expected = new byte[160];
        expected[1] = 42;
        AtomicReference<JsonNode> received = new AtomicReference<>();
        AtomicReference<String> method = new AtomicReference<>();
        HttpServer server = server(exchange -> {
            method.set(exchange.getRequestMethod());
            try
            {
                received.set(Json.MAPPER.readTree(exchange.getRequestBody().readAllBytes()));
            }
            catch (IOException e)
            {
                throw new UncheckedIOException(e);
            }
            reply(exchange, 200, seedResponse(expected, 2500));
        });
        try
        {
            Seed seed = client(server, Duration.ofSeconds(5)).requestSeed();
            assertArrayEquals(expected, seed.bytes());
            assertEquals(Duration.ofMillis(2500), seed.advisoryDelay());
            assertEquals("POST", method.get());
            assertEquals("generateBlobs", received.get().path("method").asText());
            JsonNode params = received.get().path("params");
            assertEquals("test-key-not-a-secret", params.path("apiKey").asText());
            assertEquals(1, params.path("n").asInt());
            assertEquals(1280, params.path("size").asInt());
            assertEquals("base64", params.path("format").asText());
        } finally
        {
            server.stop(0);
        }
    }

    @Test
    void rejectsHttpErrorsMalformedPayloadsAndWrongBlobSizes() throws Exception
    {
        HttpServer server = server(exchange -> reply(exchange, 429, "provider error"));
        try
        {
            ProviderException failure = assertThrows(RandomOrgClient.ProviderException.class, client(server, Duration.ofSeconds(5))::requestSeed);
            assertEquals("HTTP 429", failure.getMessage());
        } finally
        {
            server.stop(0);
        }
        for (String body : List.of("not JSON", seedResponse(new byte[159], 0), "x".repeat(17 * 1024)))
        {
            HttpServer broken = server(exchange -> reply(exchange, 200, body));
            try
            {
                assertThrows(IOException.class, client(broken, Duration.ofSeconds(5))::requestSeed);
            } finally
            {
                broken.stop(0);
            }
        }
    }

    @Test
    void reportsProviderErrorCodeWithoutEchoingProviderText() throws Exception
    {
        HttpServer server = server(exchange -> reply(exchange, 200,
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"error\":{\"code\":400,\"message\":\"private response text\"}}"));
        try
        {
            ProviderException failure = assertThrows(RandomOrgClient.ProviderException.class, client(server, Duration.ofSeconds(5))::requestSeed);
            assertEquals("JSON-RPC error 400", failure.getMessage());
        } finally
        {
            server.stop(0);
        }
    }

    @Test
    void cancelsRequestWhenServerStallsAfterSendingHeaders() throws Exception
    {
        CountDownLatch bodyStarted = new CountDownLatch(1);
        CountDownLatch releaseServer = new CountDownLatch(1);
        HttpServer server = server(exchange -> {
            try (exchange)
            {
                exchange.sendResponseHeaders(200, 200);
                exchange.getResponseBody().write('{');
                exchange.getResponseBody().flush();
                bodyStarted.countDown();
                releaseServer.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
        });
        try
        {
            assertTimeoutPreemptively(Duration.ofSeconds(6), () -> {
                assertThrows(HttpTimeoutException.class, client(server, Duration.ofSeconds(2))::requestSeed);
                assertTrue(bodyStarted.await(1, TimeUnit.SECONDS));
            });
        } finally
        {
            releaseServer.countDown();
            server.stop(0);
        }
    }

    @Test
    void localGeneratorNeedsNoProviderAndHandlesExtremeBounds()
    {
        assertFalse(RandomUtil.isRandomOrgConfigured(" 00000000-0000-0000-0000-000000000000 "));
        assertFalse(RandomUtil.isRandomOrgConfigured(null));
        assertTrue(RandomUtil.isRandomOrgConfigured("test-key-not-a-secret"));
        assertEquals(Integer.MAX_VALUE, RandomUtil.getRandomNumber(Integer.MAX_VALUE, Integer.MAX_VALUE));
        RandomUtil.getRandomNumber(Integer.MAX_VALUE, Integer.MIN_VALUE);
        int result = RandomUtil.getRandomNumber(7, 6);
        assertTrue(result == 6 || result == 7);
    }

    private static HttpServer server(HttpHandler handler) throws IOException
    {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/invoke", handler);
        server.start();
        return server;
    }

    private static RandomOrgClient client(HttpServer server, Duration timeout)
    {
        return new RandomOrgClient("test-key-not-a-secret", URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/invoke"), timeout);
    }

    private static String seedResponse(byte[] seed, int waitMillis)
    {
        ObjectNode random = Json.MAPPER.createObjectNode();
        random.set("data", Json.MAPPER.valueToTree(List.of(Base64.getEncoder().encodeToString(seed))));
        ObjectNode result = Json.MAPPER.createObjectNode().put("advisoryDelay", waitMillis);
        result.set("random", random);
        return Json.MAPPER.createObjectNode().put("jsonrpc", "2.0").put("id", 1).set("result", result).toString();
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException
    {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        try (exchange)
        {
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}
