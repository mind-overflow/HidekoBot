package wtf.beatrice.hidekobot.commands.base;

import org.jsoup.Jsoup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;
import java.util.OptionalInt;

final class CdnImageSize
{
    private static final Logger LOGGER = LoggerFactory.getLogger(CdnImageSize.class);
    private static final int HEADER_BYTES = 30;
    private static final int MAX_CACHE_ENTRIES = 512;
    private final HeaderFetcher fetcher;
    private final LinkedHashMap<String, Integer> cache = new LinkedHashMap<>(16, 0.75f, true);

    CdnImageSize()
    {
        this(url -> Jsoup.connect(url).ignoreContentType(true).followRedirects(false).timeout(3000)
                .header("Range", "bytes=0-" + (HEADER_BYTES - 1)).maxBodySize(HEADER_BYTES)
                .execute().bodyAsBytes());
    }

    CdnImageSize(HeaderFetcher fetcher)
    {
        this.fetcher = fetcher;
    }

    OptionalInt maxDimension(String url)
    {
        synchronized (cache)
        {
            Integer known = cache.get(url);
            if (known != null) return OptionalInt.of(known);
        }
        try
        {
            int size = readMaxDimension(fetcher.fetch(url));
            // Discord CDN URLs include the image hash, so successful dimensions can be reused.
            synchronized (cache)
            {
                cache.put(url, size);
                if (cache.size() > MAX_CACHE_ENTRIES) cache.pollFirstEntry();
            }
            return OptionalInt.of(size);
        } catch (IOException e)
        {
            LOGGER.debug("Could not verify Discord image dimensions ({})", e.getClass().getSimpleName());
            return OptionalInt.empty();
        }
    }

    static int readMaxDimension(byte[] bytes) throws IOException
    {
        ByteBuffer header = ByteBuffer.wrap(bytes);
        if (bytes.length >= 24 && header.getLong(0) == 0x89504E470D0A1A0AL && header.getInt(12) == 0x49484452)
            return dimensions(header.getInt(16), header.getInt(20)); // PNG IHDR
        if (bytes.length >= 10 && header.getInt(0) == 0x47494638 && (bytes[4] == '7' || bytes[4] == '9') && bytes[5] == 'a')
        {
            header.order(ByteOrder.LITTLE_ENDIAN);
            return dimensions(Short.toUnsignedInt(header.getShort(6)), Short.toUnsignedInt(header.getShort(8)));
        }
        if (bytes.length >= 25 && header.getInt(0) == 0x52494646 && header.getInt(8) == 0x57454250) // RIFF WEBP
        {
            int chunk = header.getInt(12);
            if (chunk == 0x56503858 && bytes.length >= 30) // VP8X, including animated WebP
                return dimensions(1 + little24(bytes, 24), 1 + little24(bytes, 27));
            header.order(ByteOrder.LITTLE_ENDIAN);
            if (chunk == 0x5650384C && bytes[20] == 0x2F) // VP8L
            {
                int size = header.getInt(21);
                return dimensions(1 + (size & 0x3FFF), 1 + ((size >>> 14) & 0x3FFF));
            }
            if (chunk == 0x56503820 && bytes.length >= 30 && little24(bytes, 23) == 0x2A019D) // VP8 key frame
                return dimensions(header.getShort(26) & 0x3FFF, header.getShort(28) & 0x3FFF);
        }
        throw new IOException("Unrecognized or incomplete Discord image header");
    }

    private static int little24(byte[] data, int offset)
    {
        return Byte.toUnsignedInt(data[offset]) | Byte.toUnsignedInt(data[offset + 1]) << 8
                | Byte.toUnsignedInt(data[offset + 2]) << 16;
    }

    private static int dimensions(int width, int height) throws IOException
    {
        if (width <= 0 || height <= 0) throw new IOException("Invalid Discord image dimensions");
        return Math.max(width, height);
    }

    @FunctionalInterface
    interface HeaderFetcher { byte[] fetch(String url) throws IOException; }
}
