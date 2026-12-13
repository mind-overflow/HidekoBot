package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.objects.MessageResponse;
import wtf.beatrice.hidekobot.util.FormatUtil;

import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class UserPunishment
{
    private static final Logger LOGGER = LoggerFactory.getLogger(UserPunishment.class);
    private static final Duration MAX_TIMEOUT = Duration.ofDays(28);
    private static final Duration MIN_TIMEOUT = Duration.ofSeconds(30);
    private static final Pattern USER_MENTION = Pattern.compile("<@!?(\\d+)>");

    private UserPunishment() { }

    public static void handle(SlashCommandInteractionEvent event, PunishmentType type)
    {
        String denied = ModerationPolicy.check(event.getMember(), event.getChannel(), type.permission, type.permission);
        if (denied != null)
        {
            event.reply(denied).setEphemeral(true).queue();
            return;
        }
        User target;
        try
        {
            target = event.getOption("target", OptionMapping::getAsUser);
        } catch (IllegalStateException e)
        {
            // Old Discord command schemas may still expose a mentionable option during propagation.
            target = null;
        }
        if (target == null)
        {
            event.reply("Choose a user to moderate.").setEphemeral(true).queue();
            return;
        }

        event.deferReply().queue();
        Arguments arguments = new Arguments(event.getOption("duration", OptionMapping::getAsString),
                event.getOption("reason", OptionMapping::getAsString));
        MessageResponse response = execute(event.getMember(), target, type, arguments);
        if (response.embed() != null) event.getHook().editOriginalEmbeds(response.embed()).queue();
        else event.getHook().editOriginal(response.content()).queue();
    }

    public static void handle(MessageReceivedEvent event, String[] args, PunishmentType type)
    {
        String denied = ModerationPolicy.check(event.getMember(), event.getChannel(), type.permission, type.permission);
        if (denied != null)
        {
            event.getMessage().reply(denied).queue();
            return;
        }
        String targetId = mentionId(args);
        User target = event.getMessage().getMentions().getUsers().stream()
                .filter(user -> user.getId().equals(targetId)).findFirst().orElse(null);
        if (target == null)
        {
            event.getMessage().reply("Mention the user you want to moderate as the first argument.").queue();
            return;
        }
        MessageResponse response = execute(event.getMember(), target, type, Arguments.fromPrefix(type, args));
        if (response.embed() != null) event.getMessage().replyEmbeds(response.embed()).queue();
        else event.getMessage().reply(response.content()).queue();
    }

    static String mentionId(String[] args)
    {
        if (args.length == 0) return null;
        Matcher match = USER_MENTION.matcher(args[0]);
        return match.matches() ? match.group(1) : null;
    }

    record Arguments(String duration, String reason)
    {
        Arguments
        {
            reason = reason == null ? "" : reason.strip();
        }

        static Arguments fromPrefix(PunishmentType type, String[] args)
        {
            boolean timeout = type == PunishmentType.TIMEOUT;
            int reasonIndex = timeout ? 2 : 1;
            return new Arguments(timeout && args.length > 1 ? args[1] : null,
                    args.length > reasonIndex ? String.join(" ", Arrays.copyOfRange(args, reasonIndex, args.length)) : "");
        }
    }

    static Duration timeoutDuration(String value)
    {
        Duration duration = FormatUtil.parseDuration(value);
        return duration != null && duration.compareTo(MIN_TIMEOUT) >= 0 && duration.compareTo(MAX_TIMEOUT) <= 0
                ? duration : null;
    }

    private static MessageResponse execute(Member actor, User target, PunishmentType type, Arguments arguments)
    {
        Guild guild = actor.getGuild();
        Duration duration = type == PunishmentType.TIMEOUT ? timeoutDuration(arguments.duration()) : null;
        if (type == PunishmentType.TIMEOUT && duration == null)
            return error("Specify a timeout between 30 seconds and 28 days (for example `10m`).");

        String actionName = type.name().toLowerCase(Locale.ROOT);
        try
        {
            Member targetMember = findMember(guild, target);
            if (targetMember != null)
            {
                String denied = ModerationPolicy.checkTarget(actor, targetMember, type == PunishmentType.TIMEOUT);
                if (denied != null) return error(denied);
            } else if (type != PunishmentType.BAN)
            {
                return error("That user is not a member of this server.");
            }

            AuditableRestAction<Void> action = switch (type)
            {
                case BAN -> guild.ban(target, 0, TimeUnit.SECONDS);
                case KICK -> guild.kick(targetMember);
                case TIMEOUT -> guild.timeoutFor(targetMember, duration);
            };
            if (!arguments.reason().isEmpty())
                action.reason(limit("[" + actor.getUser().getName() + " (" + actor.getId() + ")] " + arguments.reason(), 512));
            action.complete();
        } catch (RuntimeException e)
        {
            LOGGER.warn("Could not {} user {} in guild {} ({})", actionName, target.getId(), guild.getId(),
                    e.getClass().getSimpleName());
            return error("Sorry, I couldn't " + actionName + " that user!");
        }

        User author = actor.getUser();
        EmbedBuilder embed = new EmbedBuilder().setAuthor(author.getEffectiveName(), null, author.getEffectiveAvatarUrl())
                .setColor(Cache.getBotColor()).setTitle("User " + type.pastTense)
                .addField("User", target.getAsMention(), false).addField("By", author.getAsMention(), false);
        if (duration != null) embed.addField("Duration", FormatUtil.getNiceDuration(duration), false);
        embed.addField("Reason", arguments.reason().isEmpty() ? "*No reason specified*" : limit(arguments.reason(), 1024), false);
        return new MessageResponse(null, embed.build());
    }

    private static Member findMember(Guild guild, User target)
    {
        try
        {
            return guild.retrieveMember(target).complete();
        } catch (ErrorResponseException e)
        {
            if (e.getErrorResponse() == ErrorResponse.UNKNOWN_MEMBER) return null;
            throw e;
        }
    }

    private static MessageResponse error(String message)
    {
        return new MessageResponse(message, null);
    }

    private static String limit(String value, int maxLength)
    {
        if (value.length() <= maxLength) return value;
        int end = maxLength - 1;
        if (Character.isHighSurrogate(value.charAt(end - 1))) end--;
        return value.substring(0, end) + "…";
    }

    public enum PunishmentType
    {
        KICK("kicked", Permission.KICK_MEMBERS),
        BAN("banned", Permission.BAN_MEMBERS),
        TIMEOUT("timed out", Permission.MODERATE_MEMBERS);

        private final String pastTense;
        private final Permission permission;

        PunishmentType(String pastTense, Permission permission)
        {
            this.pastTense = pastTense;
            this.permission = permission;
        }

        public Permission permission()
        {
            return permission;
        }
    }
}
