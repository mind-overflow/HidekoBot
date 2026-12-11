package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import wtf.beatrice.hidekobot.commands.base.ProfileImage.ImageType;
import wtf.beatrice.hidekobot.util.CommandErrors;

public final class ProfileImageReplies
{
    private ProfileImageReplies() { }

    public static void send(SlashCommandInteractionEvent event, ImageType type)
    {
        var user = event.getOption("user", event.getUser(), OptionMapping::getAsUser);
        int size = ProfileImage.parseResolution(event.getOption("size", (long) ProfileImage.DEFAULT_SIZE, OptionMapping::getAsLong));
        var onFailure = CommandErrors.forInteraction(event.getName(), event);
        if (type == ImageType.AVATAR && user.getAvatar() == null)
        {
            event.replyEmbeds(ProfileImage.buildResponse(size, user, type).embed()).queue(ignored -> { }, onFailure);
            return;
        }
        event.deferReply().queue();
        var response = ProfileImage.buildResponse(size, user, type);
        if (response.content() != null) event.getHook().editOriginal(response.content()).queue(ignored -> { }, onFailure);
        else event.getHook().editOriginalEmbeds(response.embed()).queue(ignored -> { }, onFailure);
    }

    public static void send(MessageReceivedEvent event, String label, String[] args, ImageType type)
    {
        var message = event.getMessage();
        var mentions = message.getMentions().getUsers();
        var user = mentions.isEmpty() ? event.getAuthor() : mentions.getFirst();
        var response = ProfileImage.buildResponse(prefixSize(args), user, type);
        var reply = response.content() != null ? message.reply(response.content()) : message.replyEmbeds(response.embed());
        reply.queue(ignored -> { }, CommandErrors.forMessage(label, message));
    }

    static int prefixSize(String[] args)
    {
        for (String arg : args)
        {
            try
            {
                return ProfileImage.parseResolution(Long.parseLong(arg));
            } catch (NumberFormatException ignored) { }
        }
        return ProfileImage.DEFAULT_SIZE;
    }
}
