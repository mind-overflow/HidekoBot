package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import wtf.beatrice.hidekobot.commands.base.ProfileImage.ImageType;
import wtf.beatrice.hidekobot.objects.MessageResponse;
import wtf.beatrice.hidekobot.util.CommandErrors;

import java.util.List;
import java.util.function.Consumer;

public final class ProfileImageReplies
{
    private ProfileImageReplies() { }

    public static void send(SlashCommandInteractionEvent event, ImageType type)
    {
        User user = event.getOption("user", event.getUser(), OptionMapping::getAsUser);
        int size = ProfileImage.parseResolution(event.getOption("size", (long) ProfileImage.DEFAULT_SIZE, OptionMapping::getAsLong));
        Consumer<Throwable> onFailure = CommandErrors.forInteraction(event.getName(), event);
        if (type == ImageType.AVATAR && user.getAvatar() == null)
        {
            event.replyEmbeds(ProfileImage.buildResponse(size, user, type).embed()).queue(ignored -> { }, onFailure);
            return;
        }
        event.deferReply().queue();
        MessageResponse response = ProfileImage.buildResponse(size, user, type);
        if (response.content() != null) event.getHook().editOriginal(response.content()).queue(ignored -> { }, onFailure);
        else event.getHook().editOriginalEmbeds(response.embed()).queue(ignored -> { }, onFailure);
    }

    public static void send(MessageReceivedEvent event, String label, String[] args, ImageType type)
    {
        Message message = event.getMessage();
        List<User> mentions = message.getMentions().getUsers();
        User user = mentions.isEmpty() ? event.getAuthor() : mentions.getFirst();
        MessageResponse response = ProfileImage.buildResponse(prefixSize(args), user, type);
        MessageCreateAction reply = response.content() != null ? message.reply(response.content()) : message.replyEmbeds(response.embed());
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
