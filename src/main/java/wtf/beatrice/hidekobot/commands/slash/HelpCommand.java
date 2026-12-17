package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.jetbrains.annotations.NotNull;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.commands.base.HelpOverview;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.SlashCommandImpl;

import java.util.List;

public class HelpCommand extends SlashCommandImpl
{
    private final CommandCatalog catalog;

    public HelpCommand(CommandCatalog catalog)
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
        return Commands.slash("help",
                "Get general help on the bot.");
    }

    @Override
    public void runSlashCommand(@NotNull SlashCommandInteractionEvent event)
    {
        List<HelpOverview.Entry> commands = catalog.slashCommands().stream().map(command -> {
            String name = command.getCommandName();
            return new HelpOverview.Entry(catalog.slashCategory(name), "/" + name);
        }).toList();
        MessageEmbed overview = HelpOverview.render("Type `/` to see which slash commands are available here.", commands);
        event.replyEmbeds(overview).queue();
    }
}
