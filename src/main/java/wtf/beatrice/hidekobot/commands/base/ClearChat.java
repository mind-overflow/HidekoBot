package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.interactions.components.buttons.Button;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.OffsetDateTime;
import java.util.List;

public final class ClearChat
{
    private static final Logger LOGGER = LoggerFactory.getLogger(ClearChat.class);
    public static final int MAX_AMOUNT = 1000;
    private static final int BATCH_SIZE = 100;

    private ClearChat() { }

    public static String getLabel() { return "clear"; }
    public static String getDescription() { return "Clear the current channel's chat."; }
    public static Permission getPermission() { return Permission.MESSAGE_MANAGE; }

    public static String checkDeleteAmount(long amount)
    {
        return amount < 1 || amount > MAX_AMOUNT ? "Choose a number between 1 and " + MAX_AMOUNT + "." : null;
    }

    public static Result delete(int amount, long beforeMessageId, TextChannel channel)
    {
        return delete(amount, beforeMessageId, channel, OffsetDateTime.now());
    }

    static Result delete(int amount, long beforeMessageId, TextChannel channel, OffsetDateTime now)
    {
        int deleted = 0;
        // Discord's bulk endpoint rejects messages older than 14 days. Leave a small margin for network delay.
        OffsetDateTime cutoff = now.minusDays(14).plusSeconds(5);
        try
        {
            while (deleted < amount)
            {
                int limit = Math.min(BATCH_SIZE, amount - deleted);
                List<Message> history = channel.getHistoryBefore(beforeMessageId, limit).complete().getRetrievedHistory();
                List<Message> recent = history.stream().takeWhile(message -> message.getTimeCreated().isAfter(cutoff)).toList();
                if (recent.size() == 1) recent.getFirst().delete().complete();
                else if (!recent.isEmpty()) channel.deleteMessages(recent).complete();
                deleted += recent.size();
                if (recent.size() < limit) break;
                beforeMessageId = recent.getLast().getIdLong();
            }
        } catch (RuntimeException e)
        {
            LOGGER.warn("Could not finish clearing channel {} ({})", channel.getId(), e.getClass().getSimpleName());
            return new Result(deleted, true);
        }
        return new Result(deleted, false);
    }

    public static Button getDismissButton()
    {
        return Button.primary("generic_dismiss", "Dismiss").withEmoji(Emoji.fromUnicode("❌"));
    }

    public record Result(int deleted, boolean failed)
    {
        public String summary()
        {
            if (deleted == 0) return failed ? "Couldn't clear any message!" : "No recent messages to clear.";
            return "✂ Cleared " + deleted + (deleted == 1 ? " message" : " messages")
                    + (failed ? ", but couldn't finish the request." : "!");
        }
    }
}
