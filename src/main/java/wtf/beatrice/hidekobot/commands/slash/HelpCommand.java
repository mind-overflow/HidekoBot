package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import org.jetbrains.annotations.NotNull;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.objects.commands.SlashCommand;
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
    public CommandData getSlashCommandData()
    {
        return Commands.slash("help",
                "Get general help on the bot.");
    }

    @Override
    public void runSlashCommand(@NotNull SlashCommandInteractionEvent event)
    {
        MessageEmbed embed = new EmbedBuilder().setColor(Cache.getBotColor()).setTitle("Help")
                .setDescription(describe(catalog.slashCommands())).build();
        event.replyEmbeds(embed).queue();
    }

    static String describe(List<SlashCommand> commands)
    {
        StringBuilder text = new StringBuilder("Type `/` to see which commands are available here.\n");
        String more = "\n…";
        for (SlashCommand command : commands)
        {
            if (!(command.getSlashCommandData() instanceof SlashCommandData entry)) continue;
            String line = "\n`/" + entry.getName() + "` — " + entry.getDescription();
            if (text.length() + line.length() + more.length() > MessageEmbed.DESCRIPTION_MAX_LENGTH)
            {
                text.append(more);
                break;
            }
            text.append(line);
        }
        return text.toString();
    }
}
