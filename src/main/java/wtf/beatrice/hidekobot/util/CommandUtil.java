package wtf.beatrice.hidekobot.util;


import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.objects.commands.SlashCommand;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public class CommandUtil
{

    private static final Logger LOGGER = LoggerFactory.getLogger(CommandUtil.class);

    private CommandUtil()
    {
        throw new IllegalStateException("Utility class");
    }

    /**
     * Method to update slash commands registered on Discord's side.
     * It runs automatically every time the bot starts, but only updates the commands in case differences
     * are found, unless forced.
     *
     * @param force a boolean specifying if the update should be forced even if no differences were found.
     */
    public static void updateSlashCommands(JDA api, CommandCatalog catalog, boolean force)
    {
        List<CommandData> local = catalog.slashCommands().stream().map(SlashCommand::getSlashCommandData).toList();
        Runnable update = () -> api.updateCommands().addCommands(local).queue(
                commands -> LOGGER.info("Synchronized {} Discord commands", commands.size()),
                error -> LOGGER.warn("Could not update Discord commands", error));
        if (force)
        {
            update.run();
            return;
        }
        api.retrieveCommands(true).queue(commands -> {
            List<CommandData> remote = commands.stream().map(CommandData::fromCommand).toList();
            if (needsCommandSync(local, remote)) update.run();
        }, error -> LOGGER.warn("Could not retrieve Discord commands for synchronization", error));
    }

    static boolean needsCommandSync(List<CommandData> local, List<CommandData> remote)
    {
        if (local.size() != remote.size()) return true;
        Map<String, CommandData> byKey = remote.stream().collect(Collectors.toMap(CommandUtil::commandKey, Function.identity()));
        return local.stream().anyMatch(expected -> {
            CommandData current = byKey.get(commandKey(expected));
            return current == null || !sameJson(expected.toData().toString(), current.toData().toString());
        });
    }

    /** Compares by JSON structure, so key order does not matter. */
    private static boolean sameJson(String left, String right)
    {
        try
        {
            JsonNode parsed = Json.MAPPER.readTree(left);
            return parsed.equals(Json.MAPPER.readTree(right));
        }
        catch (JsonProcessingException e)
        {
            throw new IllegalStateException("Could not compare command definitions", e);
        }
    }

    private static String commandKey(CommandData command)
    {
        return command.getType() + ":" + command.getName();
    }

}
