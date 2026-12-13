package wtf.beatrice.hidekobot.commands.message;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wtf.beatrice.hidekobot.commands.base.Trivia;
import wtf.beatrice.hidekobot.objects.MessageResponse;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;
import wtf.beatrice.hidekobot.util.CommandErrors;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class TriviaCommand implements MessageCommand
{
    private final Trivia trivia;

    public TriviaCommand(Trivia trivia)
    {
        this.trivia = trivia;
    }

    @Override
    public LinkedList<String> getCommandLabels()
    {
        return new LinkedList<>(Collections.singletonList("trivia"));
    }

    @Nullable
    @Override
    public List<Permission> getPermissions()
    {
        return null;
    }

    @Override
    public boolean passRawArgs()
    {
        return false;
    }

    @NotNull
    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.FUN;
    }

    @NotNull
    @Override
    public String getDescription()
    {
        return "Start a Trivia session and play with others!";
    }

    @Nullable
    @Override
    public String getUsage()
    {
        return null;
    }

    @Override
    public void runCommand(MessageReceivedEvent event, String label, String[] args)
    {
        MessageChannel channel = event.getChannel();

        if (!(channel instanceof TextChannel))
        {
            channel.sendMessage(Trivia.getNoDMsError()).queue();
            return;
        }

        if (trivia.isRunning(channel.getId()))
        {
            event.getMessage().reply(Trivia.getTriviaAlreadyRunningError())
                    .queue(message -> message.delete().queueAfter(10, TimeUnit.SECONDS, ignored -> { }, error -> { }));
            return;
        }

        MessageResponse response = trivia.generateMainScreen();

        Message recvMessage = event.getMessage();
        MessageCreateAction responseAction = null;
        if (response.content() != null) responseAction = recvMessage.reply(response.content());
        else if (response.embed() != null) responseAction = recvMessage.replyEmbeds(response.embed());

        if (responseAction != null)
        {
            Consumer<Throwable> onFailure = CommandErrors.forMessage("trivia", recvMessage);
            if (response.components().length == 0)
            {
                responseAction.queue(ignored -> { }, onFailure);
                return;
            }
            responseAction.addComponents(response.components())
                    .queue(message -> trivia.trackMessage(message, event.getAuthor()), onFailure);
        }


    }
}
