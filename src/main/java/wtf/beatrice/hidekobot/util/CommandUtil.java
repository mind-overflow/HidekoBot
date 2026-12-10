package wtf.beatrice.hidekobot.util;


import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.components.LayoutComponent;
import net.dv8tion.jda.api.requests.RestAction;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.HidekoBot;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.objects.commands.SlashCommand;

import java.util.ArrayList;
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
        // check if the user interacting is the same one who ran the command
        if (!(Cache.getDatabaseSource().isUserTrackedFor(event.getUser().getId(), event.getMessageId())))
        {
            event.reply("❌ You did not run this command!").setEphemeral(true).queue();
            return;
        }

        event.deferEdit().queue(hook -> event.getMessage().delete().queue(
                ignored -> Cache.getDatabaseSource().untrackExpiredMessage(event.getMessageId()),
                error -> hook.sendMessage("I couldn't delete that message.").setEphemeral(true).queue()));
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


    /**
     * Method to disable all buttons from an expired message.
     *
     * @param messageId the message id to disable.
     */
    public static void disableExpired(String messageId)
    {
        DatabaseSource databaseSource = Cache.getDatabaseSource();

        String channelId = databaseSource.getQueuedExpiringMessageChannel(messageId);

        // todo: warning, the following method + related if check are thread-locking.
        // todo: we should probably merge the two tables somehow, since they have redundant information.
        ChannelType msgChannelType = databaseSource.getTrackedMessageChannelType(messageId);

        MessageChannel textChannel = null;

        // this should never happen, but only message channels are supported.
        if (msgChannelType == null || !msgChannelType.isMessage())
        {
            databaseSource.untrackExpiredMessage(messageId);
            return;
        }

        // if this is a DM
        if (!(msgChannelType.isGuild()))
        {
            String userId = databaseSource.getTrackedReplyUserId(messageId);
            User user = userId == null ? null : HidekoBot.getAPI().retrieveUserById(userId).complete();
            if (user == null)
            {
                // if user is not found, consider it expired
                // (deleted profile, or blocked the bot)
                databaseSource.untrackExpiredMessage(messageId);
                return;
            }

            textChannel = user.openPrivateChannel().complete();
        } else
        {
            String guildId = databaseSource.getQueuedExpiringMessageGuild(messageId);
            Guild guild = guildId == null ? null : HidekoBot.getAPI().getGuildById(guildId);
            if (guild == null)
            {
                // if guild is not found, consider it expired
                // (server was deleted or bot was kicked)
                databaseSource.untrackExpiredMessage(messageId);
                return;
            }
            textChannel = guild.getTextChannelById(channelId);
        }

        if (textChannel == null)
        {
            // if channel is not found, count it as expired
            // (channel was deleted or bot permissions restricted)
            databaseSource.untrackExpiredMessage(messageId);
            return;
        }

        RestAction<Message> retrieveAction = textChannel.retrieveMessageById(messageId);


        if (Cache.isVerbose()) LOGGER.info("cleaning up: {}", messageId);

        retrieveAction.queue(
                message -> {
                    if (message == null)
                    {
                        databaseSource.untrackExpiredMessage(messageId);
                        return;
                    }

                    List<LayoutComponent> components = message.getComponents();
                    List<LayoutComponent> newComponents = new ArrayList<>();
                    for (LayoutComponent component : components)
                    {
                        component = component.asDisabled();
                        newComponents.add(component);
                    }

                    message.editMessageComponents(newComponents).queue();
                    databaseSource.untrackExpiredMessage(messageId);
                },

                error -> databaseSource.untrackExpiredMessage(messageId));
    }
}
