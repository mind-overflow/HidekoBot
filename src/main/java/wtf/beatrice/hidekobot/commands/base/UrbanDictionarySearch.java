package wtf.beatrice.hidekobot.commands.base;

import org.apache.commons.text.WordUtils;
import org.jsoup.HttpStatusException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.objects.fun.UrbanDefinition;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class UrbanDictionarySearch
{
    private static final Logger LOGGER = LoggerFactory.getLogger(UrbanDictionarySearch.class);
    private static final String BASE_URL = "https://www.urbandictionary.com/define.php?term=";
    private final PageLoader loader;

    public UrbanDictionarySearch()
    {
        this(url -> Jsoup.connect(url).timeout(5000).maxBodySize(2 * 1024 * 1024).get());
    }

    UrbanDictionarySearch(PageLoader loader)
    {
        this.loader = loader;
    }

    public static String normalizeTerm(String raw)
    {
        if (raw == null) return "";
        String term = raw.replaceAll("[^\\p{L}\\p{N}\\s]", "").replaceAll("\\s+", " ").strip();
        return WordUtils.capitalizeFully(term.substring(0, Math.min(64, term.length())).stripTrailing());
    }

    static String urlFor(String normalizedTerm)
    {
        return BASE_URL + URLEncoder.encode(normalizedTerm, StandardCharsets.UTF_8);
    }

    /** Look up a term already validated and normalized by the command adapter. */
    public Outcome lookup(String normalizedTerm)
    {
        try
        {
            List<UrbanDefinition> entries = parse(loader.load(urlFor(normalizedTerm)));
            return entries.isEmpty() ? Failure.NOT_FOUND : new Results(normalizedTerm, entries);
        } catch (HttpStatusException e)
        {
            if (e.getStatusCode() == 404) return Failure.NOT_FOUND;
            LOGGER.warn("Urban Dictionary returned HTTP {}", e.getStatusCode());
            return Failure.UNAVAILABLE;
        } catch (IOException e)
        {
            LOGGER.warn("Could not load Urban Dictionary ({})", e.getClass().getSimpleName());
            return Failure.UNAVAILABLE;
        }
    }

    static List<UrbanDefinition> parse(Document document)
    {
        List<UrbanDefinition> entries = new ArrayList<>();
        for (Element definition : document.getElementsByClass("definition"))
        {
            Element meaning = definition.selectFirst(".meaning");
            if (meaning == null || meaning.wholeText().isBlank()) continue;
            Element example = definition.selectFirst(".example");
            Element contributor = definition.selectFirst(".contributor");
            Element authorLink = contributor == null ? null : contributor.selectFirst("a");
            String author = authorLink == null || authorLink.text().isBlank() ? "Unknown" : authorLink.text();
            String date = "";
            if (authorLink != null)
            {
                Element submission = contributor.clone();
                submission.select("a").remove();
                date = submission.text();
            }
            entries.add(new UrbanDefinition(meaning.wholeText().strip(), example == null ? "" : example.wholeText().strip(), author, date));
        }
        return entries;
    }

    @FunctionalInterface
    interface PageLoader
    {
        Document load(String url) throws IOException;
    }

    public sealed interface Outcome permits Results, Failure { }

    public record Results(String term, List<UrbanDefinition> entries) implements Outcome
    {
        public Results
        {
            entries = List.copyOf(entries);
        }
    }

    public enum Failure implements Outcome { NOT_FOUND, UNAVAILABLE }
}
