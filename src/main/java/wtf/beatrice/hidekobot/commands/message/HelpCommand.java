package wtf.beatrice.hidekobot.commands.message;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import org.apache.commons.text.WordUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.commands.base.Alias;
import wtf.beatrice.hidekobot.commands.base.HelpOverview;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;

public class HelpCommand implements MessageCommand
{
    private final CommandCatalog catalog;

    public HelpCommand(CommandCatalog catalog)
    {
        this.catalog = catalog;
    }

    @Override
    public LinkedList<String> getCommandLabels()
    {
        return new LinkedList<>(Collections.singletonList("help"));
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
    public String getDescription()
    {
        return "Get general help on the bot. Specify a command if you want specific help about that command.";
    }

    @Nullable
    @Override
    public String getUsage()
    {
        return "[command]";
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
        if (args.length == 0)
        {
            List<HelpOverview.Entry> commands = catalog.prefixCommands().stream()
                    .map(command -> new HelpOverview.Entry(command.getCategory(), command.getCommandLabels().getFirst()))
                    .toList();
            String instructions = "Type `" + Cache.getBotPrefix() + " help [command]` to get help on a specific command.";
            MessageEmbed overview = HelpOverview.render(instructions, commands);
            event.getMessage().replyEmbeds(overview).queue();
        } else
        {

            String commandLabel = args[0].toLowerCase(Locale.ROOT);
            MessageCommand command = catalog.prefixCommand(commandLabel);
            if (command == null)
            {
                event.getMessage().reply("Unrecognized command: `" + commandLabel + "`!").queue(); // todo prettier
                return;
            }

            commandLabel = command.getCommandLabels().get(0);
            String usage = "`" + Cache.getBotPrefix() + " " + commandLabel;
            String internalUsage = command.getUsage();
            if (internalUsage != null) usage += " " + internalUsage;
            usage += "`";

            String aliases = Alias.generateNiceAliases(command);

            List<Permission> permissions = command.getPermissions();
            StringBuilder permissionsStringBuilder = new StringBuilder();
            if (permissions == null)
            {
                permissionsStringBuilder = new StringBuilder("Available to everyone");
            } else
            {
                for (int i = 0; i < permissions.size(); i++)
                {
                    Permission permission = permissions.get(i);
                    permissionsStringBuilder.append("**").append(permission.getName()).append("**");

                    if (i + 1 != permissions.size())
                        permissionsStringBuilder.append(", "); // separate with comma expect on last iteration
                }
            }

            String title = command.getCategory().getEmoji() +
                    " \"" + WordUtils.capitalizeFully(commandLabel + "\" help");

            EmbedBuilder embedBuilder = new EmbedBuilder();

            embedBuilder.setColor(Cache.getBotColor());
            embedBuilder.setTitle(title);

            embedBuilder.addField("Description", command.getDescription(), false);
            embedBuilder.addField("Usage", usage, false);
            embedBuilder.addField("Aliases", aliases, false);
            embedBuilder.addField("Permissions", permissionsStringBuilder.toString(), false);

            event.getMessage().replyEmbeds(embedBuilder.build()).queue();
        }
    }
}
