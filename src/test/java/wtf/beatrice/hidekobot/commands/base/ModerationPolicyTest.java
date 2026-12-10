package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.SelfMember;
import net.dv8tion.jda.api.entities.channel.concrete.PrivateChannel;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.Cache;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModerationPolicyTest
{
    private final Guild guild = mock(Guild.class);
    private final Member actor = mock(Member.class);
    private final SelfMember bot = mock(SelfMember.class);
    private final Member target = mock(Member.class);
    private final TextChannel channel = mock(TextChannel.class);

    @BeforeEach
    void context()
    {
        when(channel.getGuild()).thenReturn(guild);
        when(actor.getGuild()).thenReturn(guild);
        when(guild.getSelfMember()).thenReturn(bot);
    }

    @Test
    void rejectsDirectMessagesAndMissingMembers()
    {
        assertNotNull(ModerationPolicy.check(actor, mock(PrivateChannel.class), Permission.MESSAGE_MANAGE));
        assertNotNull(ModerationPolicy.check(null, channel, Permission.MESSAGE_MANAGE));
    }

    @Test
    void requiresGuildPermissionsOnBothSides()
    {
        assertNotNull(ModerationPolicy.check(actor, channel, Permission.BAN_MEMBERS, Permission.BAN_MEMBERS));
        when(actor.hasPermission(Permission.BAN_MEMBERS)).thenReturn(true);
        assertNotNull(ModerationPolicy.check(actor, channel, Permission.BAN_MEMBERS, Permission.BAN_MEMBERS));
        when(bot.hasPermission(Permission.BAN_MEMBERS)).thenReturn(true);
        assertNull(ModerationPolicy.check(actor, channel, Permission.BAN_MEMBERS, Permission.BAN_MEMBERS));
    }

    @Test
    void usesEffectiveChannelPermissionsForClear()
    {
        when(actor.hasPermission(channel, Permission.MESSAGE_MANAGE)).thenReturn(true);
        when(bot.hasPermission(channel, Permission.MESSAGE_HISTORY)).thenReturn(true);
        assertNotNull(ModerationPolicy.check(actor, channel, Permission.MESSAGE_MANAGE,
                Permission.MESSAGE_HISTORY, Permission.MESSAGE_MANAGE));
        when(bot.hasPermission(channel, Permission.MESSAGE_MANAGE)).thenReturn(true);
        assertNull(ModerationPolicy.check(actor, channel, Permission.MESSAGE_MANAGE,
                Permission.MESSAGE_HISTORY, Permission.MESSAGE_MANAGE));
    }

    @Test
    void rejectsChannelActionsOnDetachedInteractionSnapshots()
    {
        when(channel.isDetached()).thenReturn(true);
        when(actor.hasPermission(channel, Permission.MESSAGE_MANAGE)).thenReturn(true);

        String denial = ModerationPolicy.check(actor, channel, Permission.MESSAGE_MANAGE,
                Permission.VIEW_CHANNEL, Permission.MESSAGE_HISTORY);

        assertEquals("I don't have access to this channel.", denial);
        verify(actor).hasPermission(channel, Permission.MESSAGE_MANAGE);
        verifyNoInteractions(bot);
    }

    @Test
    void rejectsChannelActionsOnObfuscatedCachedChannels()
    {
        when(channel.isObfuscated()).thenReturn(true);
        when(actor.hasPermission(channel, Permission.MESSAGE_MANAGE)).thenReturn(true);
        assertNotNull(ModerationPolicy.check(actor, channel, Permission.MESSAGE_MANAGE, Permission.VIEW_CHANNEL));
        verifyNoInteractions(bot);
    }

    @Test
    void deniesModerationWhenTheGuildIsNotAccessibleToTheBot()
    {
        when(guild.isDetached()).thenReturn(true);
        assertNotNull(ModerationPolicy.check(actor, channel, Permission.BAN_MEMBERS, Permission.BAN_MEMBERS));
        verify(guild, never()).getSelfMember();
    }

    @Test
    void checksRoleHierarchyAndRejectsAdministratorTimeouts()
    {
        assertNotNull(ModerationPolicy.checkTarget(actor, target, false));
        when(actor.canInteract(target)).thenReturn(true);
        assertNotNull(ModerationPolicy.checkTarget(actor, target, false));
        when(bot.canInteract(target)).thenReturn(true);
        assertNull(ModerationPolicy.checkTarget(actor, target, false));
        when(target.hasPermission(Permission.ADMINISTRATOR)).thenReturn(true);
        assertNotNull(ModerationPolicy.checkTarget(actor, target, true));
    }

    @Test
    void inviteDoesNotRequestAdministrator()
    {
        String encoded = Cache.getInviteUrl().split("permissions=", 2)[1];
        long permissions = Long.parseUnsignedLong(encoded);
        assertEquals(0, permissions & Permission.ADMINISTRATOR.getRawValue());
        assertNotEquals(0, permissions & Permission.MESSAGE_SEND.getRawValue());
    }
}
