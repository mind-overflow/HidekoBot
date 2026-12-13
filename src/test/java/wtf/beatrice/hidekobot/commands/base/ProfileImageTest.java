package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.entities.Mentions;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.User.Profile;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.requests.restaction.CacheRestAction;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.requests.restaction.interactions.ReplyCallbackAction;
import net.dv8tion.jda.api.utils.ImageProxy;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.OptionalInt;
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
        User user = user();
        ImageProxy image = new ImageProxy("https://cdn.discordapp.com/avatars/12345678901234567890/a_1234567890abcdef1234567890abcdef.gif");
        when(user.getAvatar()).thenReturn(image);

        MessageEmbed embed = ProfileImage.buildResponse(4096, user, AVATAR, url -> OptionalInt.of(4096)).embed();

        assertTrue(embed.getImage().getUrl().endsWith(".gif?size=4096"));
        String links = assertSingleResolutionList(embed, image);
        assertEquals(String.join("| ", sizeLinks(image)), links);
        verify(user, never()).retrieveProfile();
    }

    @Test
    void avatarCappedAt256DoesNotAdvertiseLargerSizes()
    {
        User user = user();
        ImageProxy image = new ImageProxy("https://cdn.discordapp.com/avatars/42/hash.png");
        when(user.getAvatar()).thenReturn(image);

        MessageEmbed embed = ProfileImage.buildResponse(1024, user, AVATAR, url -> {
            assertEquals(image.getUrl(4096), url);
            return OptionalInt.of(256);
        }).embed();

        assertEquals(image.getUrl(256), embed.getImage().getUrl());
        assertEquals(List.of("User", "Requested CDN size", "Available resolutions"),
                embed.getFields().stream().map(MessageEmbed.Field::getName).toList());
        assertEquals("1024 px (showing 256 px)", embed.getFields().get(1).getValue());
        assertEquals("**" + String.join(" | ", sizeLinks(image).subList(0, 5)) + "**", embed.getFields().getLast().getValue());
        verify(user, never()).retrieveProfile();
    }

    @Test
    void unknownCdnSizeDoesNotAdvertiseUnverifiedResolutions()
    {
        User user = user();
        ImageProxy image = new ImageProxy("https://cdn.discordapp.com/avatars/42/hash.png");
        when(user.getAvatar()).thenReturn(image);

        MessageEmbed embed = ProfileImage.buildResponse(512, user, AVATAR, url -> OptionalInt.empty()).embed();

        assertEquals(image.getUrl(512), embed.getImage().getUrl());
        assertEquals("Could not verify available sizes.", embed.getFields().getLast().getValue());
    }

    @Test
    void defaultAvatarDoesNotAdvertiseResizingAndPrefixUsesResolvedMention()
    {
        User user = user();
        MessageReceivedEvent event = mock(MessageReceivedEvent.class);
        Message message = mock(Message.class);
        Mentions mentions = mock(Mentions.class);
        MessageCreateAction reply = mock(MessageCreateAction.class);
        String avatar = "https://cdn.discordapp.com/embed/avatars/0.png";
        when(user.getDefaultAvatarUrl()).thenReturn(avatar);
        when(event.getMessage()).thenReturn(message);
        when(message.getMentions()).thenReturn(mentions);
        when(mentions.getUsers()).thenReturn(List.of(user));
        when(message.replyEmbeds(any(MessageEmbed.class))).thenReturn(reply);

        ProfileImageReplies.send(event, "avatar", new String[]{"<@42>", "1024"}, AVATAR);

        ArgumentCaptor<MessageEmbed> captured = org.mockito.ArgumentCaptor.forClass(MessageEmbed.class);
        verify(message).replyEmbeds(captured.capture());
        assertEquals(avatar, captured.getValue().getImage().getUrl());
        assertNull(captured.getValue().getDescription());
        assertEquals(List.of("User", "Image"), captured.getValue().getFields().stream().map(MessageEmbed.Field::getName).toList());
        verify(event, never()).getJDA();
        verify(user, never()).retrieveProfile();
    }

    @Test
    void slashDefaultAvatarRepliesImmediatelyWithoutDeferringOrFetching()
    {
        SlashCommandInteractionEvent event = mock(SlashCommandInteractionEvent.class);
        User user = user();
        ReplyCallbackAction reply = mock(ReplyCallbackAction.class);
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
    void customBannerShowsAllLinksUnderOneHeading()
    {
        User user = user();
        ImageProxy image = new ImageProxy("https://cdn.discordapp.com/banners/123456789012345678/1234567890abcdef1234567890abcdef.png");
        Profile profile = mock(User.Profile.class);
        CacheRestAction<User.Profile> request = mock(CacheRestAction.class, RETURNS_SELF);
        when(user.retrieveProfile()).thenReturn(request);
        when(request.submit()).thenReturn(CompletableFuture.completedFuture(profile));
        when(profile.getBanner()).thenReturn(image);

        MessageEmbed embed = ProfileImage.buildResponse(1024, user, BANNER, url -> OptionalInt.of(600)).embed();

        assertEquals(image.getUrl(4096), embed.getImage().getUrl());
        assertEquals("1024 px (showing 600 px)", embed.getFields().get(1).getValue());
        assertEquals("**" + String.join(" | ", sizeLinks(image).subList(0, 6))
                + " | [600px](" + image.getUrl(4096) + ")**", embed.getFields().getLast().getValue());
    }

    @Test
    @SuppressWarnings("unchecked")
    void bannerDistinguishesMissingImageFromTransportTimeout()
    {
        User user = user();
        Profile profile = mock(User.Profile.class);
        CacheRestAction<User.Profile> request = mock(CacheRestAction.class, RETURNS_SELF);
        when(user.retrieveProfile()).thenReturn(request);
        when(request.submit()).thenReturn(CompletableFuture.completedFuture(profile),
                CompletableFuture.failedFuture(new TimeoutException()));

        assertEquals("I couldn't find <@42>'s banner!", ProfileImage.buildResponse(1024, user, BANNER).content());
        CompletionException error = assertThrows(CompletionException.class, () -> ProfileImage.buildResponse(1024, user, BANNER));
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

    private static String assertSingleResolutionList(MessageEmbed embed, ImageProxy image)
    {
        assertNull(embed.getDescription());
        assertEquals(List.of("User", "Requested CDN size", "Available resolutions"),
                embed.getFields().stream().map(MessageEmbed.Field::getName).toList());
        String links = embed.getFields().getLast().getValue();
        assertTrue(links.length() <= MessageEmbed.VALUE_MAX_LENGTH);
        for (String expected : sizeLinks(image)) assertTrue(links.contains(expected), expected);
        return links;
    }

    private static List<String> sizeLinks(ImageProxy image)
    {
        return List.of(16, 32, 64, 128, 256, 512, 1024, 2048, 4096).stream()
                .map(size -> "[" + size + "px](" + image.getUrl(size) + ")").toList();
    }

    private static User user()
    {
        User user = mock(User.class);
        when(user.getAsMention()).thenReturn("<@42>");
        return user;
    }
}
