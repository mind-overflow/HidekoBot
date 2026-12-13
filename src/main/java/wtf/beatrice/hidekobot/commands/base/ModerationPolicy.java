package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.Channel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;

public final class ModerationPolicy
{
    private ModerationPolicy() { }

    public static SlashCommandData restrict(SlashCommandData command, Permission permission)
    {
        return command.setContexts(InteractionContextType.GUILD)
                .setDefaultPermissions(DefaultMemberPermissions.enabledFor(permission));
    }

    /** Returns an explanation if the actor or bot cannot use the command, otherwise null. */
    public static String check(Member actor, Channel channel, Permission userPermission, Permission... botPermissions)
    {
        if (!(channel instanceof GuildChannel guildChannel)) return "This command only works in a server.";
        Guild guild = guildChannel.getGuild();
        if (guild.isDetached()) return "This command requires the bot to be installed in this server.";
        if (actor == null || actor.isDetached() || !guild.equals(actor.getGuild())
                || !has(actor, guildChannel, userPermission))
            return "You do not have permission to run this command here!";

        Member bot = guild.getSelfMember();
        for (Permission permission : botPermissions)
        {
            // An interaction snapshot can describe the caller's permissions, not grant the bot channel access.
            if (permission.isChannel() && (guildChannel.isDetached() || guildChannel.isObfuscated()))
                return "I don't have access to this channel.";
            if (!has(bot, guildChannel, permission))
                return "I do not have permission to run this command here (" + permission.getName() + ").";
        }
        return null;
    }

    private static boolean has(Member member, GuildChannel channel, Permission permission)
    {
        return permission.isChannel() ? member.hasPermission(channel, permission) : member.hasPermission(permission);
    }

    static String checkTarget(Member actor, Member target, boolean timeout)
    {
        Member bot = actor.getGuild().getSelfMember();
        if (actor.equals(target) || !actor.canInteract(target))
            return "You cannot moderate that member due to the server's role hierarchy.";
        if (bot.equals(target) || !bot.canInteract(target) || (timeout && target.hasPermission(Permission.ADMINISTRATOR)))
            return "I cannot moderate that member due to the server's role hierarchy or permissions.";
        return null;
    }
}
