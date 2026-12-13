package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.requests.restaction.WebhookMessageCreateAction;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import wtf.beatrice.hidekobot.commands.base.OpenTriviaClient.Response;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static wtf.beatrice.hidekobot.datasources.DatabaseSource.InteractionAccess.ALLOWED;

class TriviaWiringTest
{
    @Test
    @SuppressWarnings("unchecked")
    void eachTriviaInstanceOwnsItsSessionsAndUsesItsInjectedSchedulerAndExpiry()
    {
        var database = mock(DatabaseSource.class);
        var timer = mock(ScheduledExecutorService.class);
        var expired = new ArrayList<String>();
        var first = new Trivia(provider(), timer, database, expired::add, Color.PINK);
        var otherTimer = mock(ScheduledExecutorService.class);
        var other = new Trivia(provider(), otherTimer, mock(DatabaseSource.class),
                id -> fail("An independent instance should not expire this message"), Color.BLUE);
        var menu = mock(StringSelectInteractionEvent.class);
        var user = mock(User.class);
        var hook = mock(InteractionHook.class);
        var reply = mock(WebhookMessageCreateAction.class, RETURNS_SELF);
        var channel = mock(TextChannel.class, withSettings().extraInterfaces(MessageChannelUnion.class));
        when(menu.getUser()).thenReturn(user);
        when(user.getId()).thenReturn("42");
        when(menu.getMessageId()).thenReturn("100");
        when(menu.getChannel()).thenReturn((MessageChannelUnion) channel);
        when(channel.getId()).thenReturn("200");
        when(menu.getSelectedOptions()).thenReturn(List.of(SelectOption.of("History", "23")));
        when(database.checkInteractionAccess("42", "100")).thenReturn(ALLOWED);
        when(hook.sendMessage("Starting new Trivia session!")).thenReturn(reply);
        when(reply.complete()).thenReturn(mock(Message.class));
        var post = mock(MessageCreateAction.class, RETURNS_SELF);
        when(post.submit()).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("test Discord error")));
        when(channel.sendMessageEmbeds(any(MessageEmbed.class))).thenReturn(post);

        first.handleMenuSelection(menu, hook);

        assertTrue(first.isRunning("200"));
        assertFalse(other.isRunning("200"));
        assertEquals(List.of("100"), expired);
        verifyNoInteractions(otherTimer);
        var task = ArgumentCaptor.forClass(Runnable.class);
        verify(timer).schedule(task.capture(), eq(0L), eq(TimeUnit.SECONDS));
        task.getValue().run();
        assertFalse(first.isRunning("200"), "A failed post should release this instance's reservation");
    }

    @Test
    void usesTheConfiguredColorAndOnlyTheInjectedMessageStore()
    {
        var database = mock(DatabaseSource.class);
        var trivia = new Trivia(provider(), mock(ScheduledExecutorService.class), database,
                id -> { }, Color.BLUE);
        var author = mock(User.class);
        var message = mock(Message.class);

        assertEquals(Color.BLUE, trivia.generateMainScreen().embed().getColor());
        trivia.trackMessage(message, author);
        verify(database).trackInteraction(message, author);
    }

    private static OpenTriviaClient provider()
    {
        return new OpenTriviaClient(url -> new Response(200, null, url.endsWith("api_category.php")
                ? "{\"trivia_categories\":[{\"id\":23,\"name\":\"History\"}]}"
                : """
                  {"response_code":0,"results":[{"question":"Question?","correct_answer":"Yes",
                  "incorrect_answers":["1","2","3"]}]}
                  """), () -> 0L);
    }
}
