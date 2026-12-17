package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.commands.base.CoinFlip;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.SlashCommandImpl;
import wtf.beatrice.hidekobot.util.CommandErrors;

import java.util.function.Consumer;

public class CoinFlipCommand extends SlashCommandImpl
{
    private static final Logger LOGGER = LoggerFactory.getLogger(CoinFlipCommand.class);

    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.FUN;
    }

    @Override
    public CommandData getSlashCommandData()
    {
        return Commands.slash("coinflip",
                "Flip a coin and get head or tails.");
    }

    @Override
    public void runSlashCommand(@NotNull SlashCommandInteractionEvent event)
    {
        // perform coin flip
        Consumer<Throwable> onFailure = CommandErrors.forInteraction("coinflip", event);
        event.reply(CoinFlip.genRandom())
                .addComponents(ActionRow.of(CoinFlip.getReflipButton()))
                .queue(interaction -> interaction.retrieveOriginal().queue(
                        message -> CoinFlip.trackAndRestrict(message, event.getUser()),
                        error -> LOGGER.warn("Could not track coin flip message ({})", error.getClass().getSimpleName())),
                        onFailure);
    }


}
