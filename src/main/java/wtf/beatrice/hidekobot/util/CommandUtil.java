package wtf.beatrice.hidekobot.util;


import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.requests.RestAction;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.HidekoBot;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.datasources.DatabaseSource.PendingInteraction;
import wtf.beatrice.hidekobot.objects.commands.SlashCommand;

import java.time.LocalDateTime;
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
                    event.getMessage().delete().queue(ignored -> finishExpiry(id, database, lease), error -> failed.run());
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


    /** Close a tracked message immediately, e.g. when a trivia round ends. */
    public static void disableExpired(String messageId, DatabaseSource database, JDA api)
    {
        disableTrackedMessage(messageId, null, database, api);
    }

    public static void disableDueMessage(String messageId, LocalDateTime cutoff)
    {
        disableTrackedMessage(messageId, cutoff, Cache.getDatabaseSource(), HidekoBot.getAPI());
    }

    static void disableTrackedMessage(String id, LocalDateTime cutoff, DatabaseSource database, JDA api)
    {
        var lease = MessageInteractionGuard.tryAcquire(id);
        if (lease == null) return;
        boolean queued = false;
        Runnable finish = () -> finishExpiry(id, database, lease);
        try
        {
            // Read after acquiring the lease: a page change may have extended the original deadline.
            PendingInteraction pending = database.getPendingInteraction(id);
            if (pending == null || (cutoff != null && !pending.isDue(cutoff))) return;

            var lookup = retrieveTrackedMessage(id, pending, api);
            if (lookup == null)
            {
                finish.run();
                return;
            }
            lookup.queue(message -> {
                try
                {
                    message.editMessageComponents(message.getComponentTree().asDisabled())
                            .queue(ignored -> finish.run(), error -> finish.run());
                } catch (RuntimeException e)
                {
                    LOGGER.warn("Could not disable expired message {} ({})", id, e.getClass().getSimpleName());
                    finish.run();
                }
            }, error -> finish.run());
            queued = true;
        } catch (RuntimeException e)
        {
            LOGGER.warn("Could not look up expired message {} ({})", id, e.getClass().getSimpleName());
            finish.run();
        } finally
        {
            if (!queued) lease.close();
        }
    }

    private static RestAction<Message> retrieveTrackedMessage(String id, PendingInteraction pending, JDA api)
    {
        if (pending.channelType() == null) return null;
        ChannelType type = ChannelType.valueOf(pending.channelType());
        if (!type.isMessage()) return null;
        if (!type.isGuild())
        {
            return pending.userId() == null ? null : api.retrieveUserById(pending.userId())
                    .flatMap(User::openPrivateChannel).flatMap(channel -> channel.retrieveMessageById(id));
        }
        Guild guild = api.getGuildById(pending.guildId());
        MessageChannel channel = guild == null ? null : guild.getChannelById(GuildMessageChannel.class, pending.channelId());
        return channel == null || channel.isDetached() || channel.isObfuscated() ? null : channel.retrieveMessageById(id);
    }

    private static void finishExpiry(String id, DatabaseSource database, MessageInteractionGuard.Lease lease)
    {
        try (lease)
        {
            database.untrackExpiredMessage(id);
        }
    }
}
