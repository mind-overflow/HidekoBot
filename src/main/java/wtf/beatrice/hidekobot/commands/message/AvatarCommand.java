package wtf.beatrice.hidekobot.commands.message;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wtf.beatrice.hidekobot.commands.base.ProfileImage.ImageType;
import wtf.beatrice.hidekobot.commands.base.ProfileImageReplies;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;

public class AvatarCommand implements MessageCommand
{

    @Override
    public LinkedList<String> getCommandLabels()
    {
        return new LinkedList<>(Collections.singletonList("avatar"));
    }

    @Nullable
    @Override
    public List<Permission> getPermissions()
    {
        return null; // anyone can use it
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
        return "Get someone's avatar, or your own. You can additionally specify a resolution.";
    }

    @Nullable
    @Override
    public String getUsage()
    {
        return "[mentioned user] [resolution]";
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
        ProfileImageReplies.send(event, label, args, ImageType.AVATAR);
    }
}
