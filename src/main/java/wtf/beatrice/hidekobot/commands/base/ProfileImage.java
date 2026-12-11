package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.utils.ImageProxy;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.objects.MessageResponse;

import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

public final class ProfileImage
{
    public static final List<Integer> SUPPORTED_SIZES = List.of(16, 32, 64, 128, 256, 512, 1024, 2048, 4096);
    public static final int DEFAULT_SIZE = 512;
    private static final long PROFILE_TIMEOUT_SECONDS = 5;

    private ProfileImage() { }

    public static int parseResolution(long requested)
    {
        long size = Math.clamp(requested, SUPPORTED_SIZES.getFirst(), SUPPORTED_SIZES.getLast());
        int closest = SUPPORTED_SIZES.getFirst();
        for (int candidate : SUPPORTED_SIZES)
        {
            if (Math.abs(candidate - size) < Math.abs(closest - size)) closest = candidate;
        }
        return closest;
    }

    public static MessageResponse buildResponse(int resolution, User user, ImageType type)
    {
        EmbedBuilder embed = new EmbedBuilder().setColor(Cache.getBotColor()).setTitle(type.title)
                .addField("User", user.getAsMention(), false);
        ImageProxy image = type == ImageType.AVATAR ? user.getAvatar() : loadProfile(user).getBanner();
        if (image == null)
        {
            if (type == ImageType.BANNER)
                return new MessageResponse("I couldn't find " + user.getAsMention() + "'s banner!", null);
            // Discord ignores the CDN size parameter for default avatars.
            return new MessageResponse(null, embed.setImage(user.getDefaultAvatarUrl())
                    .addField("Image", "Default Discord avatar (fixed size)", false).build());
        }

        String links = SUPPORTED_SIZES.stream().map(size -> "**[" + size + "px](" + image.getUrl(size) + ")**")
                .collect(Collectors.joining(" | "));
        // Unlike an embed field, the description has room for all nine full CDN URLs.
        embed.setDescription("**Available resolutions**\n" + links)
                .setImage(image.getUrl(resolution)).addField("Requested CDN size", resolution + " px", false);
        return new MessageResponse(null, embed.build());
    }

    private static User.Profile loadProfile(User user)
    {
        var pending = user.retrieveProfile().timeout(PROFILE_TIMEOUT_SECONDS, TimeUnit.SECONDS).submit();
        try
        {
            return pending.get(PROFILE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e)
        {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            throw new CompletionException(e);
        } catch (TimeoutException e)
        {
            pending.cancel(true);
            throw new CompletionException(e);
        } catch (ExecutionException e)
        {
            throw new CompletionException(e.getCause());
        }
    }

    public enum ImageType
    {
        AVATAR("Profile avatar"), BANNER("Profile banner");

        private final String title;

        ImageType(String title) { this.title = title; }
    }
}
