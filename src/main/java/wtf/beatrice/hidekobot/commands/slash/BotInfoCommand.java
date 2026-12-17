package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.jetbrains.annotations.NotNull;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.commands.base.BotInfo;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.SlashCommandImpl;

import java.util.List;

public class BotInfoCommand extends SlashCommandImpl
{
    private final CommandCatalog catalog;

    public BotInfoCommand(CommandCatalog catalog)
    {
        this.catalog = catalog;
    }

    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.TOOLS;
    }

    @Override
    public CommandData getSlashCommandData()
    {
        return Commands.slash("botinfo", "Get info about the bot.");
    }

    @Override
    public void runSlashCommand(@NotNull SlashCommandInteractionEvent event)
    {
        // defer reply because this might take a moment
        event.deferReply().queue();

        List<String> names = catalog.slashCommands().stream().map(command -> "/" + command.getCommandName()).toList();
        MessageEmbed embed = BotInfo.generateEmbed(catalog, names, event.getJDA().getSelfUser().getEffectiveAvatarUrl());
        event.getHook().editOriginalEmbeds(embed).queue();
    }
}
