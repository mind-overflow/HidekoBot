package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.util.FormatUtil;
import wtf.beatrice.hidekobot.util.RandomUtil;

import java.lang.management.ManagementFactory;
import java.text.DecimalFormat;
import java.util.List;

public class BotInfo
{
    private BotInfo()
    {
        throw new IllegalStateException("Utility class");
    }

    public static MessageEmbed generateEmbed(CommandCatalog catalog, List<String> commandLabels, String avatarUrl)
    {
        EmbedBuilder embedBuilder = new EmbedBuilder();
        embedBuilder.setColor(Cache.getBotColor());
        embedBuilder.setTitle(Cache.getBotName());

        embedBuilder.setThumbnail(avatarUrl);

        long ownerId = Cache.getBotOwnerId();
        String help = catalog.prefixCommands().isEmpty() ? "Type `/help` for a list of slash commands."
                : "Type `" + Cache.getBotPrefix() + " help` for prefix commands or `/help` for slash commands.";
        embedBuilder.addField("Getting started",
                (ownerId == 0 ? "" : "This instance is run by <@" + Long.toUnsignedString(ownerId) + ">.\n") + help,
                false);

        // type-specific commands list field
        StringBuilder commandsListBuilder = new StringBuilder();
        commandsListBuilder.append(commandLabels.size()).append(" total - ");
        for (int i = 0; i < commandLabels.size(); i++)
        {
            commandsListBuilder.append("`").append(commandLabels.get(i)).append("`");

            if (i + 1 != commandLabels.size()) // don't add comma in last iteration
            {
                commandsListBuilder.append(", ");
            }

        }
        embedBuilder.addField("Type commands", commandsListBuilder.toString(), false);

        int commandsCount = catalog.prefixCommands().size() + catalog.slashCommands().size();
        embedBuilder.addField("Message commands", availability(catalog.prefixCommands()), true);
        embedBuilder.addField("Slash commands", availability(catalog.slashCommands()), true);

        // random.org integration field
        String randomOrgInfo = switch (RandomUtil.randomOrgStatus())
        {
            case DISABLED -> "❌ disabled";
            case WAITING -> "⏳ waiting for first seed";
            case SEEDED -> "✅ entropy refreshed";
            case REFRESH_FAILED -> "⚠️ refresh failed; rolls still available";
        };
        embedBuilder.addField("Random.org", randomOrgInfo, true);

        // commands count fields
        embedBuilder.addField("Total commands", "Loaded: `" + commandsCount + "`", true);

        // version field
        embedBuilder.addField("Version", "v" + Cache.getBotVersion(), true);

        // jvm version field
        String jvmVersion = ManagementFactory.getRuntimeMXBean().getVmVersion();
        // only keep the important part "v19.0.1" and omit "v19.0.1+10"
        jvmVersion = jvmVersion.replaceAll("\\+.*", "");
        embedBuilder.addField("JVM Version", "v" + jvmVersion, true);

        // used ram field
        long usedRamBytes = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory());
        double usedRamMB = usedRamBytes / 1024.0 / 1024.0; // bytes -> kB -> MB
        DecimalFormat ramMBFormatter = new DecimalFormat("#.##");
        embedBuilder.addField("RAM Usage", ramMBFormatter.format(usedRamMB) + " MB", true);

        // developer field
        String developerMention = "<@" + Cache.getBotMaintainerId() + ">";
        embedBuilder.addField("Maintainer", developerMention, true);

        // uptime field
        embedBuilder.addField("Uptime", FormatUtil.getNiceTimeDiff(Cache.getStartupTime()), true);

        // issue tracker field

        String link = "[Issue tracker](" + Cache.getRepositoryUrl() + "issues)";
        embedBuilder.addField("Support",
                link, true);

        // bot birthday field
        embedBuilder.addField("Bot age",
                Cache.getBotName() + " was created " + FormatUtil.getNiceTimeDiff(Cache.getBotBirthDate()) + "ago!",
                false);

        return embedBuilder.build();
    }

    private static String availability(List<?> commands)
    {
        return commands.isEmpty() ? "❌ disabled" : "✅ available";
    }
}
