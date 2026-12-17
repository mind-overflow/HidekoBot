package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.jetbrains.annotations.NotNull;
import wtf.beatrice.hidekobot.commands.base.Trivia;
import wtf.beatrice.hidekobot.objects.MessageResponse;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.SlashCommandImpl;
import wtf.beatrice.hidekobot.util.CommandErrors;

import java.util.function.Consumer;

public class TriviaCommand extends SlashCommandImpl
{
    private final Trivia trivia;

    public TriviaCommand(Trivia trivia)
    {
        this.trivia = trivia;
    }

    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.FUN;
    }

    @Override
    public CommandData getSlashCommandData()
    {

        return Commands.slash("trivia",
                "Start a Trivia session and play with others!");
    }

    @Override
    public void runSlashCommand(@NotNull SlashCommandInteractionEvent event)
    {
        if (!(event.getChannel() instanceof TextChannel channel))
        {
            event.reply(Trivia.getNoDMsError()).queue();
            return;
        }

        if (channel.isDetached() || channel.isObfuscated())
        {
            event.reply(Trivia.getChannelAccessError()).setEphemeral(true).queue();
            return;
        }

        if (trivia.isRunning(channel.getId()))
        {
            event.reply(Trivia.getTriviaAlreadyRunningError()).setEphemeral(true).queue();
            return;
        }

        // if we got here, this might take a bit
        event.deferReply().queue();
        MessageResponse response = trivia.generateMainScreen();
        Consumer<Throwable> onFailure = CommandErrors.forInteraction("trivia", event);

        if (response.content() != null)
        {
            event.getHook().editOriginal(response.content()).queue(ignored -> { }, onFailure);
            return;
        }
        event.getHook().editOriginalEmbeds(response.embed()).setComponents(response.components())
                .queue(message -> trivia.trackMessage(message, event.getUser()), onFailure);
    }
}
