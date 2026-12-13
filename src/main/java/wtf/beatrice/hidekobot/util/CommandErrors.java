package wtf.beatrice.hidekobot.util;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.exceptions.HttpException;
import net.dv8tion.jda.api.exceptions.PermissionException;
import net.dv8tion.jda.api.exceptions.RateLimitedException;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.datasources.DatabaseSource.StorageException;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class CommandErrors
{
    public static final String BUSY = "The bot is busy. Please try again shortly.";
    private static final Logger LOGGER = LoggerFactory.getLogger(CommandErrors.class);
    private static final String INVALID_INPUT = "Please check the command arguments and try again.";
    private static final String PERMISSION_DENIED = "I don't have permission to complete that action here.";
    private static final String USER_NOT_FOUND = "I couldn't find that user or member.";
    private static final String UNAVAILABLE = "The service is temporarily unavailable. Please try again later.";
    private static final String UNEXPECTED = "Something went wrong while running this command.";

    private CommandErrors() { }

    public static void run(Runnable command, Consumer<Throwable> onFailure)
    {
        try
        {
            command.run();
        } catch (RuntimeException failure)
        {
            onFailure.accept(failure);
        }
    }

    public static Consumer<Throwable> forInteraction(String operation, IReplyCallback interaction)
    {
        return reporter(operation, text -> {
            if (!interaction.isAcknowledged())
            {
                interaction.reply(text).setEphemeral(true).queue(ignored -> { }, error -> reportReplyFailure(operation, error));
                return;
            }
            // the first hook message may complete a deferReply, inheriting its visibility
            sendThroughHook(operation, interaction.getHook(), text);
        });
    }

    public static Consumer<Throwable> forDeferredInteraction(String operation, InteractionHook hook)
    {
        return reporter(operation, text -> sendThroughHook(operation, hook, text));
    }

    private static void sendThroughHook(String operation, InteractionHook hook, String text)
    {
        if (!hook.isExpired())
            hook.sendMessage(text).setEphemeral(true).queue(ignored -> { }, error -> reportReplyFailure(operation, error));
    }

    public static Consumer<Throwable> forMessage(String operation, Message message)
    {
        return reporter(operation, text -> message.reply(text).setAllowedMentions(List.of()).mentionRepliedUser(false)
                .queue(ignored -> { }, error -> reportReplyFailure(operation, error)));
    }

    private static Consumer<Throwable> reporter(String operation, Consumer<String> reply)
    {
        AtomicBoolean reported = new AtomicBoolean();
        return failure -> {
            Throwable cause = unwrap(failure);
            if (cause instanceof CancellationException || cause instanceof InterruptedException) return;
            if (!reported.compareAndSet(false, true)) return;
            String context = cause instanceof ErrorResponseException discord
                    ? discord.getErrorResponse().name() : cause.getClass().getSimpleName();
            LOGGER.warn("Discord action {} failed ({})", operation, context);
            if (cause instanceof ErrorResponseException discord && discord.getErrorResponse() == ErrorResponse.UNKNOWN_INTERACTION)
                return; // the interaction can no longer be acknowledged or edited
            try
            {
                reply.accept(messageFor(cause));
            } catch (RuntimeException error)
            {
                reportReplyFailure(operation, error);
            }
        };
    }

    static String messageFor(Throwable failure)
    {
        if (failure instanceof NumberFormatException) return INVALID_INPUT;
        if (failure instanceof PermissionException) return PERMISSION_DENIED;
        if (failure instanceof IOException || failure instanceof TimeoutException
                || failure instanceof HttpException || failure instanceof RateLimitedException || failure instanceof StorageException)
            return UNAVAILABLE;
        if (failure instanceof ErrorResponseException discord)
        {
            return switch (discord.getErrorResponse())
            {
                case MISSING_ACCESS, MISSING_PERMISSIONS, CANNOT_SEND_TO_USER -> PERMISSION_DENIED;
                case UNKNOWN_USER, UNKNOWN_MEMBER -> USER_NOT_FOUND;
                case SERVER_ERROR, SERVICE_RESOURCE_RATE_LIMIT, CHANNEL_WRITE_RATE_LIMIT, GUILD_WRITE_RATE_LIMIT -> UNAVAILABLE;
                default -> UNEXPECTED;
            };
        }
        return UNEXPECTED;
    }

    private static Throwable unwrap(Throwable failure)
    {
        while ((failure instanceof CompletionException || failure instanceof ExecutionException) && failure.getCause() != null)
            failure = failure.getCause();
        return failure;
    }

    private static void reportReplyFailure(String operation, Throwable error)
    {
        LOGGER.debug("Could not send error reply for {} ({})", operation, error.getClass().getSimpleName());
    }
}
