package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch.Entry;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch.Failure;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch.Results;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.datasources.DatabaseSource.UrbanState;
import wtf.beatrice.hidekobot.util.SerializationUtil;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

public final class UrbanDictionary
{
    private static final Logger LOGGER = LoggerFactory.getLogger(UrbanDictionary.class);
    private static final Set<String> EDITS_IN_PROGRESS = ConcurrentHashMap.newKeySet();
    private static final String EXPIRED = "These Urban Dictionary results have expired. Run the command again.";

    private UrbanDictionary() { }

    public static LinkedList<String> getCommandLabels()
    {
        return new LinkedList<>(List.of("urban", "urbandictionary", "ud"));
    }

    public static String getNoArgsError()
    {
        return "😢 I need to know what to search for!";
    }

    public static String getSearchError(Failure failure)
    {
        return switch (failure)
        {
            case NOT_FOUND -> "😢 I couldn't find that term!";
            case UNAVAILABLE -> "😢 Urban Dictionary is unavailable right now. Please try again later.";
        };
    }

    public record PageView(MessageEmbed embed, ActionRow buttons) { }

    public static PageView render(Results results, User author, int page)
    {
        Entry entry = results.entries().get(page);
        String submission = "*Entry " + (page + 1) + " | Sent by " + entry.author().strip();
        if (!entry.date().isBlank()) submission += " on " + entry.date().strip();
        MessageEmbed embed = new EmbedBuilder().setColor(Cache.getBotColor())
                .setTitle(results.term() + ", on Urban Dictionary", UrbanDictionarySearch.urlFor(results.term()))
                .setAuthor(author.getAsTag(), null, author.getAvatarUrl())
                .addField("📖 Definition", field(entry.meaning()), false)
                .addField("💭 Example", field(entry.example()), false)
                .addField("📌 Submission", field(submission + "*"), false)
                .build();
        ActionRow buttons = ActionRow.of(
                Button.primary("urban_previouspage", "Back").withEmoji(Emoji.fromUnicode("⬅️")).withDisabled(page == 0),
                Button.primary("urban_nextpage", "Next").withEmoji(Emoji.fromUnicode("➡️"))
                        .withDisabled(page == results.entries().size() - 1),
                Button.danger("generic_dismiss", "Delete").withEmoji(Emoji.fromUnicode("🗑️")));
        return new PageView(embed, buttons);
    }

    private static String field(String text)
    {
        if (text.isBlank()) return " ";
        if (text.length() <= MessageEmbed.VALUE_MAX_LENGTH) return text;
        int end = MessageEmbed.VALUE_MAX_LENGTH - 3;
        if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end) + "...";
    }

    public static void track(Message message, User user, Results results)
    {
        DatabaseSource database = Cache.getDatabaseSource();
        // Keep the existing SQLite schema and payload format for responses created by earlier releases.
        List<Entry> entries = results.entries();
        if (!(database.trackRanCommandReply(message, user)
                && database.trackUrban(serialize(entries, Entry::meaning), serialize(entries, Entry::example),
                        serialize(entries, Entry::author), serialize(entries, Entry::date), message, results.term())
                && database.queueDisabling(message)))
        {
            database.untrackExpiredMessage(message.getId());
            message.editMessageComponents(message.getComponentTree().asDisabled()).queue();
        }
    }

    private static String serialize(List<Entry> entries, Function<Entry, String> field)
    {
        var values = new LinkedList<String>();
        entries.forEach(entry -> values.add(field.apply(entry)));
        return SerializationUtil.serializeBase64(values);
    }

    private static Results restore(UrbanState state)
    {
        List<String> meanings = SerializationUtil.deserializeBase64(state.meanings());
        List<String> examples = SerializationUtil.deserializeBase64(state.examples());
        List<String> authors = SerializationUtil.deserializeBase64(state.contributors());
        List<String> dates = SerializationUtil.deserializeBase64(state.dates());
        if (meanings.size() != examples.size() || meanings.size() != authors.size() || meanings.size() != dates.size())
            throw new IllegalArgumentException("Inconsistent saved search");
        var entries = new ArrayList<Entry>(meanings.size());
        // Iterate sequentially: the legacy serialized columns store LinkedList instances.
        var example = examples.iterator();
        var author = authors.iterator();
        var date = dates.iterator();
        for (String meaning : meanings) entries.add(new Entry(meaning, example.next(), author.next(), date.next()));
        return new Results(state.term(), entries);
    }

    public static void changePage(ButtonInteractionEvent event, ChangeType direction)
    {
        changePage(event, direction, Cache.getDatabaseSource());
    }

    static void changePage(ButtonInteractionEvent event, ChangeType direction, DatabaseSource database)
    {
        String id = event.getMessageId();
        if (!EDITS_IN_PROGRESS.add(id))
        {
            replyPrivately(event, "This page is already being updated. Try again in a moment.");
            return;
        }

        boolean queued = false;
        try
        {
            UrbanState state = database.getUrbanState(id);
            if (state == null)
            {
                replyPrivately(event, EXPIRED);
                return;
            }
            if (!state.ownerId().equals(event.getUser().getId()))
            {
                replyPrivately(event, "❌ You did not run this command!");
                return;
            }
            Results results = restore(state);
            int current = state.page();
            if (current < 0 || current >= results.entries().size())
            {
                replyPrivately(event, EXPIRED);
                return;
            }
            int next = current + (direction == ChangeType.NEXT ? 1 : -1);
            if (next < 0 || next >= results.entries().size())
            {
                replyPrivately(event, "There is no page in that direction.");
                return;
            }
            PageView page = render(results, event.getUser(), next);
            event.editComponents(page.buttons()).setEmbeds(page.embed()).queue(ignored -> {
                try
                {
                    if (database.setUrbanPage(id, next)) database.resetExpiryTimestamp(id);
                } finally
                {
                    EDITS_IN_PROGRESS.remove(id);
                }
            }, error -> {
                EDITS_IN_PROGRESS.remove(id);
                LOGGER.warn("Could not edit Urban Dictionary message {} ({})", id, error.getClass().getSimpleName());
            });
            queued = true;
        } catch (RuntimeException e)
        {
            LOGGER.warn("Could not update Urban Dictionary message {} ({})", id, e.getClass().getSimpleName());
            if (!event.isAcknowledged()) replyPrivately(event, EXPIRED);
        } finally
        {
            if (!queued) EDITS_IN_PROGRESS.remove(id);
        }
    }

    private static void replyPrivately(ButtonInteractionEvent event, String message)
    {
        event.reply(message).setEphemeral(true).queue();
    }

    public enum ChangeType { NEXT, PREVIOUS }
}
