package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch.Failure;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch.Results;

import java.util.LinkedList;
import java.util.List;

public final class UrbanDictionary
{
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
        var entry = results.entries().get(page);
        String submission = "*Entry " + (page + 1) + " | Sent by " + entry.author().strip();
        if (!entry.date().isBlank()) submission += " on " + entry.date().strip();
        MessageEmbed embed = new EmbedBuilder().setColor(Cache.getBotColor())
                .setTitle(results.term() + ", on Urban Dictionary", UrbanDictionarySearch.urlFor(results.term()))
                .setAuthor(author.getEffectiveName(), null, author.getEffectiveAvatarUrl())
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
        if (!Cache.getDatabaseSource().trackUrban(message, user, results.term(), results.entries()))
            message.editMessageComponents(message.getComponentTree().asDisabled()).queue();
    }
}
