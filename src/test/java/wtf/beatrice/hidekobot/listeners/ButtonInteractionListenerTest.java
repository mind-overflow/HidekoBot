package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.requests.restaction.WebhookMessageCreateAction;
import net.dv8tion.jda.api.requests.restaction.interactions.MessageEditCallbackAction;
import net.dv8tion.jda.api.requests.restaction.interactions.ReplyCallbackAction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import wtf.beatrice.hidekobot.commands.base.OpenTriviaClient;
import wtf.beatrice.hidekobot.commands.base.Trivia;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.util.CommandErrors;
import wtf.beatrice.hidekobot.util.CommandExecutor;

import java.awt.Color;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static wtf.beatrice.hidekobot.datasources.DatabaseSource.InteractionAccess.EXPIRED;

class ButtonInteractionListenerTest
{
    @Test
    @SuppressWarnings("unchecked")
    void acknowledgesBeforeLookupAndHandlesWorkerSaturationPrivately() throws Exception
    {
        CommandExecutor executor = new CommandExecutor(1);
        DatabaseSource database = mock(DatabaseSource.class);
        ButtonInteractionListener listener = listener(executor, database);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        when(database.checkInteractionAccess("42", "1")).thenAnswer(call -> {
            assertTrue(Thread.currentThread().isVirtual());
            started.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return EXPIRED;
        });
        ButtonInteractionEvent event = TrackedButtonsTest.event("1");
        MessageEditCallbackAction callback = mock(MessageEditCallbackAction.class);
        when(event.getComponentId()).thenReturn("generic_dismiss");
        when(event.deferEdit()).thenReturn(callback);
        InteractionHook hook = mock(InteractionHook.class);
        WebhookMessageCreateAction<Message> reply = mock(WebhookMessageCreateAction.class, RETURNS_SELF);
        when(hook.sendMessage(contains("expired"))).thenReturn(reply);
        doAnswer(call -> { finished.countDown(); return null; }).when(reply).queue();

        try
        {
            listener.onButtonInteraction(event);
            verifyNoInteractions(database);
            ArgumentCaptor<Consumer<InteractionHook>> onAck = ArgumentCaptor.captor();
            verify(callback).queue(onAck.capture(), any());
            onAck.getValue().accept(hook);
            assertTrue(started.await(5, TimeUnit.SECONDS));

            InteractionHook busyHook = mock(InteractionHook.class);
            WebhookMessageCreateAction<Message> busyReply = mock(WebhookMessageCreateAction.class, RETURNS_SELF);
            when(busyHook.sendMessage(CommandErrors.BUSY)).thenReturn(busyReply);
            ButtonInteractionEvent other = TrackedButtonsTest.event("2");
            when(other.getComponentId()).thenReturn("coinflip_reflip");
            MessageEditCallbackAction otherAck = mock(MessageEditCallbackAction.class);
            when(other.deferEdit()).thenReturn(otherAck);
            listener.onButtonInteraction(other);
            verify(otherAck).queue(onAck.capture(), any());
            onAck.getValue().accept(busyHook);
            verify(busyReply).setEphemeral(true);
            verify(database, never()).checkInteractionAccess("42", "2");

            release.countDown();
            assertTrue(finished.await(5, TimeUnit.SECONDS));
            verify(reply).setEphemeral(true);
            verify(event).deferEdit();
            verify(event, never()).reply(anyString());
            verify(other, never()).reply(anyString());
        } finally
        {
            release.countDown();
            executor.stop();
            assertTrue(executor.awaitStop(5, TimeUnit.SECONDS));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"urban_nextpage", "urban_nextpage:0"})
    @SuppressWarnings("unchecked")
    void storageFailureAfterAckUsesTheHookInsteadOfClaimingTheControlExpired(String componentId) throws Exception
    {
        CommandExecutor executor = new CommandExecutor(1);
        ButtonInteractionListener listener = listener(executor, new DatabaseSource(":memory:"));
        ButtonInteractionEvent event = TrackedButtonsTest.event("3");
        MessageEditCallbackAction callback = mock(MessageEditCallbackAction.class);
        when(event.getComponentId()).thenReturn(componentId);
        when(event.deferEdit()).thenReturn(callback);
        InteractionHook hook = mock(InteractionHook.class);
        WebhookMessageCreateAction<Message> followUp = mock(WebhookMessageCreateAction.class, RETURNS_SELF);
        CountDownLatch sent = new CountDownLatch(1);
        when(hook.sendMessage(contains("temporarily unavailable"))).thenReturn(followUp);
        doAnswer(call -> { sent.countDown(); return null; }).when(followUp).queue(any(), any());

        try
        {
            listener.onButtonInteraction(event);
            ArgumentCaptor<Consumer<InteractionHook>> onAck = ArgumentCaptor.captor();
            verify(callback).queue(onAck.capture(), any());
            onAck.getValue().accept(hook);
            assertTrue(sent.await(5, TimeUnit.SECONDS));
            verify(followUp).setEphemeral(true);
            verify(event, never()).reply(anyString());
        } finally
        {
            executor.stop();
            assertTrue(executor.awaitStop(5, TimeUnit.SECONDS));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"trivia_correct", "trivia_wrong_2", "trivia_choice:fe2eb0d4-c325-4ed8-b12f-ea1734a02fe2"})
    void expiredTriviaButtonsStillReceiveAnEphemeralAcknowledgement(String componentId)
    {
        CommandExecutor executor = new CommandExecutor(1);
        DatabaseSource database = mock(DatabaseSource.class);
        try
        {
            ButtonInteractionEvent event = TrackedButtonsTest.event("4");
            when(event.getComponentId()).thenReturn(componentId);
            when(event.getChannelId()).thenReturn("200");
            ReplyCallbackAction reply = mock(ReplyCallbackAction.class, RETURNS_SELF);
            when(event.reply(contains("no longer active"))).thenReturn(reply);

            listener(executor, database).onButtonInteraction(event);

            verify(reply).setEphemeral(true);
            verify(reply).queue();
            verifyNoInteractions(database);
        } finally
        {
            executor.stop();
        }
    }

    private static ButtonInteractionListener listener(CommandExecutor executor, DatabaseSource database)
    {
        Trivia trivia = new Trivia(new OpenTriviaClient(), mock(ScheduledExecutorService.class), database, id -> { }, Color.PINK);
        return new ButtonInteractionListener(executor, trivia, database);
    }
}
