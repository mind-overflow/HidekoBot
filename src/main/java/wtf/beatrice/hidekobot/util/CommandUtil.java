package wtf.beatrice.hidekobot.util;


import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.HidekoBot;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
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
     * Function to delete a message when a user clicks the "delete" button attached to that message.
     * This will check in the database if that user ran the command originally.
     *
     * @param event the button interaction event.
     */
    public static void delete(ButtonInteractionEvent event)
    {
        String id = event.getMessageId();
        var lease = MessageInteractionGuard.tryAcquire(id);
        if (lease == null)
        {
            event.reply(MessageInteractionGuard.BUSY).setEphemeral(true).queue();
            return;
        }
        var database = Cache.getDatabaseSource();
        boolean queued = false;
        try
        {
            if (!database.isUserTrackedFor(event.getUser().getId(), id))
            {
                event.reply("❌ You did not run this command!").setEphemeral(true).queue();
                return;
            }
            event.deferEdit().queue(hook -> {
                Runnable failed = () -> {
                    lease.close();
                    hook.sendMessage("I couldn't delete that message.").setEphemeral(true).queue();
                };
                try
                {
                    event.getMessage().delete().queue(ignored -> finishDeletion(id, database, lease), error -> failed.run());
                } catch (RuntimeException e)
                {
                    failed.run();
                }
            }, error -> lease.close());
            queued = true;
        } finally
        {
            if (!queued) lease.close();
        }
    }


    /**
     * Method to update slash commands registered on Discord's side.
     * It runs automatically every time the bot starts, but only updates the commands in case differences
     * are found, unless forced.
     *
     * @param force a boolean specifying if the update should be forced even if no differences were found.
     */
    public static void updateSlashCommands(boolean force)
    {

        List<CommandData> local = Cache.getSlashCommandListener().getRegisteredCommands().stream()
                .map(SlashCommand::getSlashCommandData).toList();
        JDA api = HidekoBot.getAPI();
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
            return current == null || !new JSONObject(expected.toData().toString())
                    .similar(new JSONObject(current.toData().toString()));
        });
    }

    private static String commandKey(CommandData command)
    {
        return command.getType() + ":" + command.getName();
    }


    private static void finishDeletion(String id, DatabaseSource database, MessageInteractionGuard.Lease lease)
    {
        try (lease)
        {
            database.untrackExpiredMessage(id);
        }
    }
}
