package wtf.beatrice.hidekobot.commands.base;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CdnImageSizeTest
{
    @Test
    void probesOnlyImageHeaderAndCachesVerifiedDimensions() throws Exception
    {
        byte[] headers = png(256, 256);
        AtomicInteger requests = new AtomicInteger();
        AtomicReference<String> range = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/avatar", exchange -> {
            try (exchange)
            {
                requests.incrementAndGet();
                range.set(exchange.getRequestHeaders().getFirst("Range"));
                exchange.getResponseHeaders().set("Content-Type", "image/png");
                exchange.getResponseHeaders().set("Content-Range", "bytes 0-29/10000");
                exchange.sendResponseHeaders(206, headers.length);
                exchange.getResponseBody().write(headers);
            }
        });
        server.start();
        try
        {
            CdnImageSize lookup = new CdnImageSize();
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/avatar?size=4096";
            assertEquals(OptionalInt.of(256), lookup.maxDimension(url));
            assertEquals(OptionalInt.of(256), lookup.maxDimension(url));
            assertEquals("bytes=0-29", range.get());
            assertEquals(1, requests.get());
        } finally
        {
            server.stop(0);
        }
    }

    @Test
    void readsGifAndAnimatedWebpCanvasDimensions() throws Exception
    {
        byte[] gif = ByteBuffer.allocate(10).putInt(0x47494638).put((byte) '9').put((byte) 'a')
                .order(ByteOrder.LITTLE_ENDIAN).putShort((short) 128).putShort((short) 256).array();
        byte[] webp = ByteBuffer.allocate(30).putInt(0, 0x52494646).putInt(8, 0x57454250).putInt(12, 0x56503858)
                .put(24, (byte) 0xFF).put(25, (byte) 0x01).put(27, (byte) 0xFF).array();
        assertEquals(256, CdnImageSize.readMaxDimension(gif));
        assertEquals(512, CdnImageSize.readMaxDimension(webp));
        assertThrows(IOException.class, () -> CdnImageSize.readMaxDimension(new byte[8]));
    }

    private static byte[] png(int width, int height)
    {
        return ByteBuffer.allocate(30).putLong(0x89504E470D0A1A0AL).putInt(13).putInt(0x49484452)
                .putInt(width).putInt(height).array();
    }
}
