package wtf.beatrice.hidekobot.commands.message;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.commands.base.ClearChat;
import wtf.beatrice.hidekobot.commands.base.ModerationPolicy;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;

public class ClearCommand implements MessageCommand
{

    @Override
    public LinkedList<String> getCommandLabels()
    {
        return new LinkedList<>(Collections.singletonList(ClearChat.getLabel()));
    }

    @Override
    public List<Permission> getPermissions()
    {
        return Collections.singletonList(ClearChat.getPermission());
    }

    @Override
    public boolean passRawArgs()
    {
        return false;
    }

    @NotNull
    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.MODERATION;
    }

    @NotNull
    @Override
    public String getDescription()
    {
        return "Clear the current channel's chat history.";
    }

    @Nullable
    @Override
    public String getUsage()
    {
        return "[amount]";
    }

    @Override
    public void runCommand(MessageReceivedEvent event, String label, String[] args)
    {
        if (!(event.getChannel() instanceof TextChannel channel))
        {
            event.getMessage().reply("I can only clear messages in a server text channel.").queue();
            return;
        }
        String error = ModerationPolicy.check(event.getMember(), channel, ClearChat.getPermission(),
                Permission.VIEW_CHANNEL, Permission.MESSAGE_HISTORY, Permission.MESSAGE_MANAGE);
        int amount = 1;
        if (args.length > 0)
        {
            try
            {
                amount = Integer.parseInt(args[0]);
            } catch (NumberFormatException e)
            {
                amount = 0;
            }
        }
        if (error == null) error = ClearChat.checkDeleteAmount(amount);
        if (error != null)
        {
            event.getMessage().reply(error).queue();
            return;
        }

        var progress = event.getMessage().reply("🚧 Clearing...").complete();
        ClearChat.Result result = ClearChat.delete(amount, event.getMessageIdLong(), channel);
        progress.editMessage(result.summary()).setComponents(ActionRow.of(ClearChat.getDismissButton())).queue(message -> {
            Cache.getDatabaseSource().trackRanCommandReply(message, event.getAuthor());
            Cache.getDatabaseSource().queueDisabling(message);
            event.getMessage().delete().queue();
        });

    }

}
