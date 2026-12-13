package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.User.Profile;
import net.dv8tion.jda.api.utils.ImageProxy;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.objects.MessageResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

public final class ProfileImage
{
    public static final List<Integer> SUPPORTED_SIZES = List.of(16, 32, 64, 128, 256, 512, 1024, 2048, 4096);
    public static final int DEFAULT_SIZE = 512;
    private static final long PROFILE_TIMEOUT_SECONDS = 5;
    private static final CdnImageSize CDN_SIZE = new CdnImageSize();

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
        return buildResponse(resolution, user, type, CDN_SIZE::maxDimension);
    }

    static MessageResponse buildResponse(int resolution, User user, ImageType type, Function<String, OptionalInt> probe)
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

        int ceiling = SUPPORTED_SIZES.getLast();
        String source = image.getUrl(ceiling);
        OptionalInt measured = probe.apply(source);
        if (measured.isEmpty())
        {
            embed.setImage(image.getUrl(resolution)).addField("Requested CDN size", resolution + " px", false)
                    .addField("Available resolutions", "Could not verify available sizes.", false);
            return new MessageResponse(null, embed.build());
        }

        int maxSize = Math.min(ceiling, measured.getAsInt());
        int displayed = Math.min(resolution, maxSize);
        String requested = resolution + " px" + (displayed < resolution ? " (showing " + displayed + " px)" : "");
        embed.setImage(sizeUrl(image, source, displayed))
                .addField("Requested CDN size", requested, false)
                .addField("Available resolutions", formatSizeLinks(image, source, maxSize), false);
        return new MessageResponse(null, embed.build());
    }

    private static String sizeUrl(ImageProxy image, String source, int size)
    {
        return SUPPORTED_SIZES.contains(size) ? image.getUrl(size) : source;
    }

    private static String formatSizeLinks(ImageProxy image, String source, int maxSize)
    {
        ArrayList<Integer> sizes = new ArrayList<>();
        for (int size : SUPPORTED_SIZES)
            if (size <= maxSize) sizes.add(size);
        // A non-power-of-two source can be served at its native size but is not a valid CDN size parameter.
        if (!SUPPORTED_SIZES.contains(maxSize)) sizes.add(maxSize);
        List<String> links = sizes.stream().map(size -> "[" + size + "px](" + sizeUrl(image, source, size) + ")").toList();
        String separated = String.join(" | ", links);
        if (separated.length() + 4 <= MessageEmbed.VALUE_MAX_LENGTH) return "**" + separated + "**";
        if (separated.length() <= MessageEmbed.VALUE_MAX_LENGTH) return separated;
        String compact = String.join("| ", links);
        if (compact.length() <= MessageEmbed.VALUE_MAX_LENGTH) return compact;
        // Animated URLs can be longer. Keep every verified size in one field, linking the largest one.
        List<String> labels = sizes.stream().map(size -> size + "px").toList();
        return String.join(" | ", labels.subList(0, labels.size() - 1)) + " | " + links.getLast();
    }

    private static User.Profile loadProfile(User user)
    {
        CompletableFuture<Profile> pending = user.retrieveProfile().timeout(PROFILE_TIMEOUT_SECONDS, TimeUnit.SECONDS).submit();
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
