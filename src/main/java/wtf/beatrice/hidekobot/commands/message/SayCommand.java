package wtf.beatrice.hidekobot.commands.message;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wtf.beatrice.hidekobot.commands.base.Say;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;

public class SayCommand implements MessageCommand
{


    @Override
    public LinkedList<String> getCommandLabels()
    {
        return new LinkedList<>(Collections.singletonList("say"));
    }

    @Nullable
    @Override
    public List<Permission> getPermissions()
    {
        return Collections.singletonList(Say.getPermission());
    }

    @Override
    public boolean passRawArgs()
    {
        return true;
    }

    @NotNull
    @Override
    public String getDescription()
    {
        return "Make the bot say something for you.";
    }

    @Nullable
    @Override
    public String getUsage()
    {
        return "<text>";
    }

    @NotNull
    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.TOOLS;
    }

    @Override
    public void runCommand(MessageReceivedEvent event, String label, String[] args)
    {

        String denied = Say.check(event.getMember(), event.getChannel());
        if (denied != null)
        {
            event.getMessage().reply(denied).queue();
            return;
        }
        if (args.length == 0 || args[0].isBlank() || args[0].length() > 2000)
        {
            event.getMessage().reply("Enter a message between 1 and 2000 characters.").queue();
            return;
        }
        event.getChannel().sendMessage(args[0]).setAllowedMentions(List.of()).queue(message -> {
            if (event.getChannel() instanceof TextChannel)
                event.getMessage().delete().queue(ignored -> { }, error -> { });
        }, error -> event.getMessage().reply("I couldn't send that message.").queue());
    }
}
