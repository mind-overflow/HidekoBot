package wtf.beatrice.hidekobot.runnables;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import wtf.beatrice.hidekobot.objects.fun.TriviaCategory;
import wtf.beatrice.hidekobot.objects.fun.TriviaQuestion;
import wtf.beatrice.hidekobot.objects.fun.TriviaRound;
import wtf.beatrice.hidekobot.objects.fun.TriviaSession;

import java.awt.Color;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TriviaTaskTest
{
    private static final TriviaCategory CATEGORY = new TriviaCategory("History", 23);
    private static final TriviaQuestion QUESTION = new TriviaQuestion("Question?", "Right", List.of("A", "B", "C"));

    @Test
    void anOutstandingDiscordRequestDoesNotBlockAnotherChannelOrTheSharedTimer() throws Exception
    {
        ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
        MessageChannel slow = mock(MessageChannel.class);
        MessageChannel fast = mock(MessageChannel.class);
        CountDownLatch slowStarted = new CountDownLatch(1);
        CountDownLatch markers = new CountDownLatch(2);
        MessageCreateAction slowSend = mock(MessageCreateAction.class, RETURNS_SELF);
        CompletableFuture<Message> outstanding = new CompletableFuture<>();
        when(slow.sendMessageEmbeds(any(MessageEmbed.class))).thenReturn(slowSend);
        when(slowSend.submit()).thenAnswer(invocation -> { slowStarted.countDown(); return outstanding; });
        MessageCreateAction fastSend = post(CompletableFuture.completedFuture(message("fast")));
        when(fast.sendMessageEmbeds(any(MessageEmbed.class))).thenReturn(fastSend);

        try
        {
            task(slow, new TriviaSession(), timer, message -> fail("The pending post should not have completed"), id -> { }, () -> { })
                    .scheduleNext(0);
            assertTrue(slowStarted.await(5, TimeUnit.SECONDS));
            task(fast, new TriviaSession(), timer, message -> markers.countDown(), id -> { }, () -> { }).scheduleNext(0);
            timer.execute(markers::countDown); // represents the expiry task running on the same timer
            assertTrue(markers.await(5, TimeUnit.SECONDS));
            assertFalse(outstanding.isDone());
            verify(slowSend, never()).complete();
        } finally
        {
            timer.shutdownNow();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void aDeletedQuestionDoesNotStopTheNextRound()
    {
        MessageChannel channel = mock(MessageChannel.class);
        ScheduledExecutorService timer = mock(ScheduledExecutorService.class);
        Message first = message("first");
        Message next = message("second");
        CompletableFuture<Message> reveal = new CompletableFuture<>();
        MessageCreateAction revealAction = post(reveal);
        MessageCreateAction firstAction = post(CompletableFuture.completedFuture(first));
        MessageCreateAction secondAction = post(CompletableFuture.completedFuture(next));
        when(first.reply(anyString())).thenReturn(revealAction);
        when(channel.sendMessageEmbeds(any(MessageEmbed.class))).thenReturn(firstAction, secondAction);
        TriviaSession session = new TriviaSession();
        Runnable finish = mock(Runnable.class);
        Consumer<String> expire = mock(Consumer.class);
        TriviaTask task = task(channel, session, timer, message -> { }, expire, finish);
        long player = 42L;

        task.run();
        String firstChoice = sentChoice(firstAction, "Right");
        assertEquals(TriviaSession.Answer.CORRECT, session.answer("first", player, firstChoice));
        task.run();
        verify(expire).accept("first");
        assertEquals(TriviaSession.Answer.INACTIVE, session.answer("first", player, firstChoice));
        ErrorResponseException deleted = mock(ErrorResponseException.class);
        when(deleted.getErrorResponse()).thenReturn(ErrorResponse.UNKNOWN_MESSAGE);
        reveal.completeExceptionally(deleted);

        assertEquals(TriviaSession.Answer.INACTIVE, session.answer("second", player, firstChoice));
        assertEquals(TriviaSession.Answer.WRONG, session.answer("second", player, sentChoice(secondAction, "A")));
        verify(timer, times(2)).schedule(task, 15, TimeUnit.SECONDS);
        verifyNoInteractions(finish);
    }

    @Test
    void aFailedQuestionPostClosesTheSessionWithoutSchedulingMoreRounds()
    {
        MessageChannel channel = mock(MessageChannel.class);
        ScheduledExecutorService timer = mock(ScheduledExecutorService.class);
        Runnable finish = mock(Runnable.class);
        MessageCreateAction failedAction = post(CompletableFuture.failedFuture(new IllegalStateException("test Discord error")));
        when(channel.sendMessageEmbeds(any(MessageEmbed.class))).thenReturn(failedAction);
        task(channel, new TriviaSession(), timer, message -> { }, id -> { }, finish).run();
        verify(finish).run();
        verifyNoInteractions(timer);
    }

    private static TriviaTask task(MessageChannel channel, TriviaSession session, ScheduledExecutorService timer,
                                   Consumer<Message> track, Consumer<String> expire, Runnable finish)
    {
        return new TriviaTask(channel, CATEGORY, List.of(QUESTION, QUESTION), session, timer, Color.PINK, track, expire, finish);
    }

    private static Message message(String id)
    {
        Message message = mock(Message.class);
        when(message.getId()).thenReturn(id);
        return message;
    }

    private static String sentChoice(MessageCreateAction action, String label)
    {
        ArgumentCaptor<ActionRow> row = ArgumentCaptor.forClass(ActionRow.class);
        verify(action).setComponents(row.capture());
        List<Button> buttons = row.getValue().getButtons();
        assertEquals(4, buttons.stream().map(button -> button.getCustomId()).distinct().count());
        for (Button button : buttons)
        {
            String id = button.getCustomId();
            assertTrue(id.startsWith(TriviaRound.CHOICE_PREFIX));
            assertDoesNotThrow(() -> UUID.fromString(id.substring(TriviaRound.CHOICE_PREFIX.length())));
        }
        return buttons.stream().filter(button -> button.getLabel().equals(label)).findFirst().orElseThrow().getCustomId();
    }

    private static MessageCreateAction post(CompletableFuture<Message> future)
    {
        MessageCreateAction action = mock(MessageCreateAction.class, RETURNS_SELF);
        when(action.submit()).thenReturn(future);
        return action;
    }
}
