package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.utils.ImageProxy;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.objects.MessageResponse;

import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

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

        embed.setImage(image.getUrl(resolution)).addField("Requested CDN size", resolution + " px", false);
        appendSizeLinks(embed, image);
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

    private static void appendSizeLinks(EmbedBuilder embed, ImageProxy image)
    {
        var links = new StringBuilder();
        String title = "Available resolutions";
        for (int size : SUPPORTED_SIZES)
        {
            String link = "**[" + size + "px](" + image.getUrl(size) + ")**";
            if (!links.isEmpty() && links.length() + 3 + link.length() > MessageEmbed.VALUE_MAX_LENGTH)
            {
                embed.addField(title, links.toString(), false);
                title = "More resolutions";
                links.setLength(0);
            }
            if (!links.isEmpty()) links.append(" | ");
            links.append(link);
        }
        embed.addField(title, links.toString(), false);
    }

    public enum ImageType
    {
        AVATAR("Profile avatar"), BANNER("Profile banner");

        private final String title;

        ImageType(String title) { this.title = title; }
    }
}
