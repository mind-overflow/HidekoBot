package wtf.beatrice.hidekobot.commands.message;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wtf.beatrice.hidekobot.commands.base.LoveCalculator;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;

import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;

public class LoveCalculatorCommand implements MessageCommand
{


    @Override
    public LinkedList<String> getCommandLabels()
    {
        return new LinkedList<>(Arrays.asList("lovecalc", "lovecalculator", "lc"));
    }

    @Nullable
    @Override
    public List<Permission> getPermissions()
    {
        return null; //anyone can use it
    }

    @Override
    public boolean passRawArgs()
    {
        return false;
    }

    @NotNull
    @Override
    public String getDescription()
    {
        return "Calculate how much two people love each other. You can mention two people or just one.";
    }

    @Nullable
    @Override
    public String getUsage()
    {
        return "<person 1> [person 2]";
    }

    @NotNull
    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.FUN;
    }

    @Override
    public void runCommand(MessageReceivedEvent event, String label, String[] args)
    {

        List<User> mentions = event.getMessage().getMentions().getUsers();

        if (args.length == 0 || mentions.isEmpty())
        {
            event.getMessage()
                    .reply("\uD83D\uDE22 I need to know who to check! Please mention them.")
                    .queue();
            return;
        }

        User user1 = mentions.getFirst();
        User user2 = mentions.size() == 1 ? event.getAuthor() : mentions.get(1);

        MessageEmbed embed = LoveCalculator.buildEmbedAndCacheResult(event.getAuthor(), user1, user2);
        event.getChannel().sendMessageEmbeds(embed).queue();

    }
}
