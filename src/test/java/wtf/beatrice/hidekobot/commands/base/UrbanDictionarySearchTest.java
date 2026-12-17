package wtf.beatrice.hidekobot.commands.base;

import org.jsoup.HttpStatusException;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch.Failure;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch.Results;
import wtf.beatrice.hidekobot.objects.fun.UrbanDefinition;

import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UrbanDictionarySearchTest
{
    @Test
    void normalizesTheTermAndParsesSavedHtmlWithMissingMetadata()
    {
        String term = UrbanDictionarySearch.normalizeTerm("  HELLO   wOrLd !  ");
        UrbanDictionarySearch search = new UrbanDictionarySearch(url -> {
            assertEquals("https://www.urbandictionary.com/define.php?term=Hello+World", url);
            try (InputStream html = Objects.requireNonNull(getClass().getResourceAsStream("/urban/definitions.html")))
            {
                return Jsoup.parse(html, StandardCharsets.UTF_8.name(), url);
            }
        });

        Results results = assertInstanceOf(Results.class, search.lookup(term));
        assertEquals("Hello World", results.term());
        assertEquals(2, results.entries().size());
        assertEquals(new UrbanDefinition("A sample & a test.\nSecond line.", "A simple example.", "Alice", "January 2, 2024"),
                results.entries().getFirst());
        assertEquals(new UrbanDefinition("An alternative meaning without metadata.", "", "Unknown", ""),
                results.entries().getLast());
    }

    @Test
    void keepsAccentedLettersAndDigitsButDropsPunctuation()
    {
        assertEquals("Café", UrbanDictionarySearch.normalizeTerm(" café! "));
        assertEquals("Naïve Day", UrbanDictionarySearch.normalizeTerm("naïve   DAY?"));
        assertEquals("B2b", UrbanDictionarySearch.normalizeTerm("b2b"));
        assertEquals("", UrbanDictionarySearch.normalizeTerm("!!!"));
    }

    @Test
    void distinguishesMissingResultsFromProviderErrors()
    {
        assertEquals(Failure.NOT_FOUND, new UrbanDictionarySearch(url -> Jsoup.parse("<p>No results</p>")).lookup("Term"));
        assertEquals(Failure.NOT_FOUND, new UrbanDictionarySearch(url -> { throw new HttpStatusException("Not found", 404, url); }).lookup("Term"));
        assertEquals(Failure.UNAVAILABLE, new UrbanDictionarySearch(url -> { throw new HttpStatusException("Too many requests", 429, url); }).lookup("Term"));
        assertEquals(Failure.UNAVAILABLE, new UrbanDictionarySearch(url -> { throw new SocketTimeoutException(); }).lookup("Term"));
        assertEquals("", UrbanDictionarySearch.normalizeTerm(" !?! "));
    }
}
