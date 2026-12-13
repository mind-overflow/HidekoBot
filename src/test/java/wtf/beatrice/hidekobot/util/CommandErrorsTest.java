package wtf.beatrice.hidekobot.util;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.exceptions.PermissionException;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.requests.restaction.WebhookMessageCreateAction;
import net.dv8tion.jda.api.requests.restaction.interactions.ReplyCallbackAction;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommandErrorsTest
{
    @Test
    void anUnacknowledgedInteractionGetsOnePrivateReplyWithoutExceptionDetails()
    {
        IReplyCallback event = mock(IReplyCallback.class);
        ReplyCallbackAction reply = mock(ReplyCallbackAction.class, RETURNS_SELF);
        when(event.reply(anyString())).thenReturn(reply);
        Consumer<Throwable> report = CommandErrors.forInteraction("example", event);
        NumberFormatException input = new NumberFormatException("private input");

        CommandErrors.run(() -> { throw input; }, report);
        report.accept(new IllegalStateException("another failure"));

        verify(event).reply("Please check the command arguments and try again.");
        verify(reply).setEphemeral(true);
        verify(reply).queue(any(), any());
        verify(event, never()).getHook();
    }

    @Test
    @SuppressWarnings("unchecked")
    void anAcknowledgedInteractionUsesTheHookInsteadOfReplyingAgain()
    {
        IReplyCallback event = mock(IReplyCallback.class);
        InteractionHook hook = mock(InteractionHook.class);
        WebhookMessageCreateAction<Message> response = mock(WebhookMessageCreateAction.class, RETURNS_SELF);
        when(event.isAcknowledged()).thenReturn(true);
        when(event.getHook()).thenReturn(hook);
        when(hook.sendMessage(anyString())).thenReturn(response);

        CommandErrors.forInteraction("example", event).accept(new CompletionException(new TimeoutException("internal URL")));

        verify(event, never()).reply(anyString());
        verify(hook).sendMessage("The service is temporarily unavailable. Please try again later.");
        verify(response).setEphemeral(true);
        verify(response).queue(any(), any());
    }

    @Test
    void prefixCommandErrorsReplyWithoutMentioningTheAuthor()
    {
        Message original = mock(Message.class);
        MessageCreateAction reply = mock(MessageCreateAction.class, RETURNS_SELF);
        when(original.reply(anyString())).thenReturn(reply);

        CommandErrors.forMessage("example", original).accept(new PermissionException("private channel details"));

        verify(original).reply("I don't have permission to complete that action here.");
        verify(reply).setAllowedMentions(List.of());
        verify(reply).mentionRepliedUser(false);
        verify(reply).queue(any(), any());
    }

    @Test
    void anExpiredInteractionIsNotAcknowledgedAgain()
    {
        ErrorResponseException error = mock(ErrorResponseException.class);
        when(error.getErrorResponse()).thenReturn(ErrorResponse.UNKNOWN_INTERACTION);
        IReplyCallback event = mock(IReplyCallback.class);
        CommandErrors.forInteraction("example", event).accept(error);
        verifyNoInteractions(event);
    }

    @Test
    void mapsDiscordAndTransportFailuresToSafeMessages()
    {
        ErrorResponseException missing = mock(ErrorResponseException.class);
        when(missing.getErrorResponse()).thenReturn(ErrorResponse.UNKNOWN_MEMBER);
        assertEquals("I couldn't find that user or member.", CommandErrors.messageFor(missing));
        assertEquals("The service is temporarily unavailable. Please try again later.", CommandErrors.messageFor(new IOException()));
        assertEquals("Something went wrong while running this command.", CommandErrors.messageFor(new IllegalStateException("internal")));
    }
}
