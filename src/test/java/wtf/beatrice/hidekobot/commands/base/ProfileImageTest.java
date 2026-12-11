package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.entities.Mentions;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.requests.restaction.CacheRestAction;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.requests.restaction.interactions.ReplyCallbackAction;
import net.dv8tion.jda.api.utils.ImageProxy;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static wtf.beatrice.hidekobot.commands.base.ProfileImage.ImageType.AVATAR;
import static wtf.beatrice.hidekobot.commands.base.ProfileImage.ImageType.BANNER;

class ProfileImageTest
{
    @Test
    void customAvatarUsesOnlyUserDataAndSupportsAllCdnSizes()
    {
        var user = user();
        when(user.getAvatar()).thenReturn(new ImageProxy("https://cdn.discordapp.com/avatars/123456789012345678/a_1234567890abcdef1234567890abcdef.gif"));

        var embed = ProfileImage.buildResponse(4096, user, AVATAR).embed();

        assertTrue(embed.getImage().getUrl().endsWith(".gif?size=4096"));
        assertTrue(embed.getFields().stream().allMatch(field -> field.getValue().length() <= MessageEmbed.VALUE_MAX_LENGTH));
        for (int size : ProfileImage.SUPPORTED_SIZES)
            assertTrue(embed.getFields().stream().anyMatch(field -> field.getValue().contains("[" + size + "px]")));
        verify(user, never()).retrieveProfile();
    }

    @Test
    void defaultAvatarDoesNotAdvertiseResizingAndPrefixUsesResolvedMention()
    {
        var user = user();
        var event = mock(MessageReceivedEvent.class);
        var message = mock(Message.class);
        var mentions = mock(Mentions.class);
        var reply = mock(MessageCreateAction.class);
        String avatar = "https://cdn.discordapp.com/embed/avatars/0.png";
        when(user.getDefaultAvatarUrl()).thenReturn(avatar);
        when(event.getMessage()).thenReturn(message);
        when(message.getMentions()).thenReturn(mentions);
        when(mentions.getUsers()).thenReturn(List.of(user));
        when(message.replyEmbeds(any(MessageEmbed.class))).thenReturn(reply);

        ProfileImageReplies.send(event, "avatar", new String[]{"<@42>", "1024"}, AVATAR);

        var captured = org.mockito.ArgumentCaptor.forClass(MessageEmbed.class);
        verify(message).replyEmbeds(captured.capture());
        assertEquals(avatar, captured.getValue().getImage().getUrl());
        assertTrue(captured.getValue().getFields().stream().noneMatch(field -> field.getName().equals("Available resolutions")));
        verify(event, never()).getJDA();
        verify(user, never()).retrieveProfile();
    }

    @Test
    void slashAvatarRepliesImmediatelyWithoutDeferringOrFetching()
    {
        var event = mock(SlashCommandInteractionEvent.class);
        var user = user();
        var reply = mock(ReplyCallbackAction.class);
        when(event.getUser()).thenReturn(user);
        when(event.getOption(eq("user"), same(user), any())).thenReturn(user);
        when(event.getOption(eq("size"), eq(512L), any())).thenReturn(512L);
        when(user.getDefaultAvatarUrl()).thenReturn("https://cdn.discordapp.com/embed/avatars/0.png");
        when(event.replyEmbeds(any(MessageEmbed.class))).thenReturn(reply);

        new wtf.beatrice.hidekobot.commands.slash.AvatarCommand().runSlashCommand(event);

        verify(reply).queue(any(), any());
        verify(event, never()).deferReply();
        verify(user, never()).retrieveProfile();
    }

    @Test
    @SuppressWarnings("unchecked")
    void bannerDistinguishesMissingImageFromTransportTimeout()
    {
        var user = user();
        var profile = mock(User.Profile.class);
        CacheRestAction<User.Profile> request = mock(CacheRestAction.class, RETURNS_SELF);
        when(user.retrieveProfile()).thenReturn(request);
        when(request.submit()).thenReturn(CompletableFuture.completedFuture(profile),
                CompletableFuture.failedFuture(new TimeoutException()));

        assertEquals("I couldn't find <@42>'s banner!", ProfileImage.buildResponse(1024, user, BANNER).content());
        var error = assertThrows(CompletionException.class, () -> ProfileImage.buildResponse(1024, user, BANNER));
        assertInstanceOf(TimeoutException.class, error.getCause());
        verify(request, times(2)).timeout(5, TimeUnit.SECONDS);
    }

    @Test
    void sizesClampAndRoundWithoutOverflow()
    {
        assertEquals(16, ProfileImage.parseResolution(Long.MIN_VALUE));
        assertEquals(4096, ProfileImage.parseResolution(Long.MAX_VALUE));
        assertEquals(1024, ProfileImage.parseResolution(1536));
        assertEquals(2048, ProfileImageReplies.prefixSize(new String[]{"<@42>", "2000"}));
        assertEquals(512, ProfileImageReplies.prefixSize(new String[]{"<@42>"}));
    }

    private static User user()
    {
        var user = mock(User.class);
        when(user.getAsMention()).thenReturn("<@42>");
        return user;
    }
}
