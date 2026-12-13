package wtf.beatrice.hidekobot.commands.message;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.commands.base.BotInfo;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;

import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;

public class BotInfoCommand implements MessageCommand
{
    private final CommandCatalog catalog;

    public BotInfoCommand(CommandCatalog catalog)
    {
        this.catalog = catalog;
    }

    @Override
    public LinkedList<String> getCommandLabels()
    {
        return new LinkedList<>(Arrays.asList("botinfo", "info"));
    }

    @Nullable
    @Override
    public List<Permission> getPermissions()
    {
        return null; // anyone can use it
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
        return "Get general info about the bot.";
    }

    @Nullable
    @Override
    public String getUsage()
    {
        return null;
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
        List<String> commandNames = catalog.prefixCommands().stream().map(command -> command.getCommandLabels().getFirst()).toList();
        MessageEmbed embed = BotInfo.generateEmbed(catalog, commandNames, event.getJDA().getSelfUser().getEffectiveAvatarUrl());
        event.getMessage().replyEmbeds(embed).queue();
    }
}
