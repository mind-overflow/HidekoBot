package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.apache.commons.text.WordUtils;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;

import java.util.List;

public final class HelpOverview
{
    private HelpOverview() { }

    public static MessageEmbed render(String instructions, List<Entry> commands)
    {
        EmbedBuilder embed = new EmbedBuilder().setColor(Cache.getBotColor()).setTitle("Bot Help");
        embed.addField("General Help", instructions + "\nYou will find a list of commands organized in categories below.", false);
        for (CommandCategory category : CommandCategory.values())
        {
            String heading = category.getEmoji() + " " + WordUtils.capitalizeFully(category.name().replace('_', ' '));
            StringBuilder field = new StringBuilder();
            for (Entry command : commands)
            {
                if (command.category() != category) continue;
                String label = "`" + command.label() + "`";
                if (!field.isEmpty() && field.length() + 2 + label.length() > MessageEmbed.VALUE_MAX_LENGTH)
                {
                    embed.addField(heading, field.toString(), false);
                    field.setLength(0);
                }
                if (!field.isEmpty()) field.append(", ");
                field.append(label);
            }
            if (!field.isEmpty()) embed.addField(heading, field.toString(), false);
        }
        return embed.build();
    }

    public record Entry(CommandCategory category, String label) { }
}
