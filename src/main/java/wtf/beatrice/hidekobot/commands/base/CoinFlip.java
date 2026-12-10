package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;

import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.util.RandomUtil;

public class CoinFlip
{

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
        // check if the user interacting is the same one who ran the command
        if (!(Cache.getDatabaseSource().isUserTrackedFor(event.getUser().getId(), event.getMessageId())))
        {
            event.reply("❌ You did not run this command!").setEphemeral(true).queue();
            return;
        }

        // Send the new flip only after the interaction has disabled the old button.
        event.editComponents(event.getMessage().getComponentTree().asDisabled()).queue(hook ->
                hook.sendMessage(genRandom())
                        .addComponents(ActionRow.of(getReflipButton()))
                        .queue(message -> trackAndRestrict(message, event.getUser())));
    }

    public static void trackAndRestrict(Message replyMessage, User user)
    {
        Cache.getDatabaseSource().queueDisabling(replyMessage);
        Cache.getDatabaseSource().trackRanCommandReply(replyMessage, user);
    }
}
