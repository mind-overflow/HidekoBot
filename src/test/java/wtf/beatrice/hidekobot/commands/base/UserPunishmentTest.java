package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.SelfMember;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction;
import net.dv8tion.jda.api.requests.restaction.CacheRestAction;
import net.dv8tion.jda.api.requests.restaction.WebhookMessageEditAction;
import net.dv8tion.jda.api.requests.restaction.interactions.ReplyCallbackAction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import wtf.beatrice.hidekobot.commands.base.UserPunishment.Arguments;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static wtf.beatrice.hidekobot.commands.base.UserPunishment.PunishmentType.*;

class UserPunishmentTest
{
    @Test
    void preservesTheFirstWordOfSlashAndPrefixReasons()
    {
        assertEquals("Repeated spam", new UserPunishment.Arguments(null, " Repeated spam ").reason());
        String[] args = {"<@123>", "Repeated", "spam"};
        assertEquals("Repeated spam", UserPunishment.Arguments.fromPrefix(BAN, args).reason());
        assertEquals("Repeated spam", UserPunishment.Arguments.fromPrefix(KICK, args).reason());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @SuppressWarnings("unchecked")
    void slashBanPassesTheWholeReasonInAnAttachedGuildEvenIfTheChannelIsDetached(boolean detached)
    {
        SlashCommandInteractionEvent event = mock(SlashCommandInteractionEvent.class);
        Guild guild = mock(Guild.class);
        Member moderator = mock(Member.class);
        User moderatorUser = mock(User.class);
        SelfMember bot = mock(SelfMember.class);
        User target = mock(User.class);
        Member targetMember = mock(Member.class);
        TextChannel channel = mock(TextChannel.class, withSettings().extraInterfaces(MessageChannelUnion.class));
        ReplyCallbackAction reply = mock(ReplyCallbackAction.class);
        InteractionHook hook = mock(InteractionHook.class);
        AuditableRestAction<Void> action = mock(AuditableRestAction.class);
        CacheRestAction<Member> lookup = mock(CacheRestAction.class);

        when(event.getChannel()).thenReturn((MessageChannelUnion) channel);
        when(event.getMember()).thenReturn(moderator);
        when(event.getOption(eq("target"), any())).thenReturn(target);
        when(event.getOption(eq("reason"), any())).thenReturn("Repeated spam");
        when(event.deferReply()).thenReturn(reply);
        when(event.getHook()).thenReturn(hook);
        when(hook.editOriginalEmbeds(any(MessageEmbed.class))).thenReturn(mock(WebhookMessageEditAction.class));
        when(channel.getGuild()).thenReturn(guild);
        when(channel.isDetached()).thenReturn(detached);
        when(moderator.getGuild()).thenReturn(guild);
        when(moderator.getUser()).thenReturn(moderatorUser);
        when(moderatorUser.getName()).thenReturn("moderator");
        when(moderatorUser.getEffectiveName()).thenReturn("Moderator Display Name");
        when(moderator.getId()).thenReturn("10");
        when(moderatorUser.getAsMention()).thenReturn("<@10>");
        when(target.getAsMention()).thenReturn("<@20>");
        when(moderator.hasPermission(Permission.BAN_MEMBERS)).thenReturn(true);
        when(bot.hasPermission(Permission.BAN_MEMBERS)).thenReturn(true);
        when(guild.getSelfMember()).thenReturn(bot);
        when(guild.retrieveMember(target)).thenReturn(lookup);
        when(lookup.complete()).thenReturn(targetMember);
        when(moderator.canInteract(targetMember)).thenReturn(true);
        when(bot.canInteract(targetMember)).thenReturn(true);
        when(guild.ban(target, 0, TimeUnit.SECONDS)).thenReturn(action);

        UserPunishment.handle(event, BAN);

        verify(action).reason("[moderator (10)] Repeated spam");
        verify(action).complete();
    }

    @Test
    void parsesTheDurationSeparatelyAndHandlesMissingArguments()
    {
        Arguments args = UserPunishment.Arguments.fromPrefix(TIMEOUT, new String[]{"<@!123>", "10m", "Spam"});
        assertEquals("10m", args.duration());
        assertEquals("Spam", args.reason());
        assertNull(UserPunishment.Arguments.fromPrefix(TIMEOUT, new String[]{"<@123>"}).duration());
        assertEquals("123", UserPunishment.mentionId(new String[]{"<@!123>"}));
        assertNull(UserPunishment.mentionId(new String[]{"<@&123>"}));
    }

    @Test
    void acceptsMixedUnitsAndInclusiveDiscordBoundaries()
    {
        assertEquals(Duration.ofSeconds(30), UserPunishment.timeoutDuration("30s"));
        assertEquals(Duration.ofDays(28), UserPunishment.timeoutDuration("28d"));
        assertEquals(Duration.ofMinutes(62), UserPunishment.timeoutDuration("1H 2m"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"29s", "28d1s", "-30s", "9999999999d", "2m#", "5months", "10mXYZ"})
    void rejectsBadOrOutOfRangeDurations(String duration)
    {
        assertNull(UserPunishment.timeoutDuration(duration));
    }
}
