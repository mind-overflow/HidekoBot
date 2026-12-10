package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.util.MessageInteractionGuard;
import wtf.beatrice.hidekobot.util.RandomUtil;

public class CoinFlip
{
    private static final Logger LOGGER = LoggerFactory.getLogger(CoinFlip.class);

    private CoinFlip()
    {
        throw new IllegalStateException("Utility class");
    }

    public static Button getReflipButton()
    {
        return Button.primary("coinflip_reflip", "Flip again")
                .withEmoji(Emoji.fromUnicode("\uD83E\uDE99"));
    }

    public static String genRandom()
    {
        int rand = RandomUtil.getRandomNumber(0, 1);
        String msg;

        if (rand == 1)
        {
            msg = ":coin: It's **Heads**!";
        } else
        {
            msg = "It's **Tails**! :coin:";
        }

        return msg;
    }

    public static void buttonReFlip(ButtonInteractionEvent event)
    {
        String id = event.getMessageId();
        var lease = MessageInteractionGuard.tryAcquire(id);
        if (lease == null)
        {
            event.reply(MessageInteractionGuard.BUSY).setEphemeral(true).queue();
            return;
        }

        var database = Cache.getDatabaseSource();
        boolean queued = false;
        try
        {
            if (!database.isUserTrackedFor(event.getUser().getId(), id))
            {
                event.reply("❌ This flip is no longer available to you!").setEphemeral(true).queue();
                return;
            }
            // Consume the old control after Discord disabled it and before publishing the next flip.
            event.editComponents(event.getMessage().getComponentTree().asDisabled()).queue(hook -> {
                try (lease)
                {
                    if (database.untrackExpiredMessage(id))
                    {
                        hook.sendMessage(genRandom()).addComponents(ActionRow.of(getReflipButton()))
                                .queue(message -> trackAndRestrict(message, event.getUser()));
                    } else
                    {
                        hook.sendMessage("I couldn't continue this flip. Run the command again.").setEphemeral(true).queue();
                    }
                }
            }, error -> {
                lease.close();
                LOGGER.warn("Could not disable the old coin flip {} ({})", id, error.getClass().getSimpleName());
            });
            queued = true;
        } finally
        {
            if (!queued) lease.close();
        }
    }

    public static void trackAndRestrict(Message replyMessage, User user)
    {
        Cache.getDatabaseSource().trackRanCommandReply(replyMessage, user);
        Cache.getDatabaseSource().queueDisabling(replyMessage);
    }
}
