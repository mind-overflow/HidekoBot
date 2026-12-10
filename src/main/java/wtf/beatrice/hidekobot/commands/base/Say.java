package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.Channel;

public class Say
{

    private Say()
    {
        throw new IllegalStateException("Utility class");
    }

    public static Permission getPermission()
    {
        return Permission.MESSAGE_MANAGE;
    }

    public static String check(Member member, Channel channel)
    {
        return ModerationPolicy.check(member, channel, getPermission(), Permission.VIEW_CHANNEL,
                channel != null && channel.getType().isThread() ? Permission.MESSAGE_SEND_IN_THREADS : Permission.MESSAGE_SEND);
    }
}
