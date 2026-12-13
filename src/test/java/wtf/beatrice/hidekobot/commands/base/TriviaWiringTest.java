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
import net.dv8tion.jda.api.requests.restaction.WebhookMessageEditAction;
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
        DatabaseSource database = mock(DatabaseSource.class);
        ScheduledExecutorService timer = mock(ScheduledExecutorService.class);
        ArrayList<String> expired = new ArrayList<>();
        Trivia first = new Trivia(provider(), timer, database, expired::add, Color.PINK);
        ScheduledExecutorService otherTimer = mock(ScheduledExecutorService.class);
        Trivia other = new Trivia(provider(), otherTimer, mock(DatabaseSource.class),
                id -> fail("An independent instance should not expire this message"), Color.BLUE);
        StringSelectInteractionEvent menu = mock(StringSelectInteractionEvent.class);
        User user = mock(User.class);
        InteractionHook hook = mock(InteractionHook.class);
        WebhookMessageCreateAction<Message> reply = mock(WebhookMessageCreateAction.class, RETURNS_SELF);
        TextChannel channel = mock(TextChannel.class, withSettings().extraInterfaces(MessageChannelUnion.class));
        when(menu.getUser()).thenReturn(user);
        when(user.getId()).thenReturn("42");
        when(menu.getMessageId()).thenReturn("100");
        when(menu.getChannel()).thenReturn((MessageChannelUnion) channel);
        when(channel.getId()).thenReturn("200");
        when(menu.getSelectedOptions()).thenReturn(List.of(SelectOption.of("History", "23")));
        when(database.checkInteractionAccess("42", "100")).thenReturn(ALLOWED);
        when(hook.sendMessage("Starting new Trivia session!")).thenReturn(reply);
        when(reply.complete()).thenReturn(mock(Message.class));
        MessageCreateAction post = mock(MessageCreateAction.class, RETURNS_SELF);
        when(post.submit()).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("test Discord error")));
        when(channel.sendMessageEmbeds(any(MessageEmbed.class))).thenReturn(post);

        first.handleMenuSelection(menu, hook);

        assertTrue(first.isRunning("200"));
        assertFalse(other.isRunning("200"));
        assertEquals(List.of("100"), expired);
        verifyNoInteractions(otherTimer);
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(timer).schedule(task.capture(), eq(0L), eq(TimeUnit.SECONDS));
        task.getValue().run();
        assertFalse(first.isRunning("200"), "A failed post should release this instance's reservation");
    }

    @Test
    void usesTheConfiguredColorAndOnlyTheInjectedMessageStore()
    {
        DatabaseSource database = mock(DatabaseSource.class);
        Trivia trivia = new Trivia(provider(), mock(ScheduledExecutorService.class), database,
                id -> { }, Color.BLUE);
        User author = mock(User.class);
        Message message = mock(Message.class);

        assertEquals(Color.BLUE, trivia.generateMainScreen().embed().getColor());
        trivia.trackMessage(message, author);
        verify(database).trackInteraction(message, author);
    }

    @Test
    void skipsOversizedQuestionsAndSendsAQuestionAtTheEmbedLimit()
    {
        String valid = "Q".repeat(MessageEmbed.VALUE_MAX_LENGTH);
        TriviaStart start = startTrivia(question(valid + "?") + "," + question(valid));
        MessageCreateAction post = mock(MessageCreateAction.class, RETURNS_SELF);
        Message message = mock(Message.class);
        when(start.channel().sendMessageEmbeds(any(MessageEmbed.class))).thenReturn(post);
        when(post.submit()).thenReturn(CompletableFuture.completedFuture(message));

        start.trivia().handleMenuSelection(start.menu(), start.hook());
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(start.timer()).schedule(task.capture(), eq(0L), eq(TimeUnit.SECONDS));
        task.getValue().run();
        ArgumentCaptor<MessageEmbed> embed = ArgumentCaptor.forClass(MessageEmbed.class);
        verify(start.channel()).sendMessageEmbeds(embed.capture());
        assertEquals(valid, embed.getValue().getFields().getFirst().getValue());
        assertTrue(embed.getValue().getTitle().endsWith("(1/1)"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void anUnusableSetReleasesTheChannelWithoutSchedulingARound()
    {
        TriviaStart start = startTrivia(question("Q".repeat(MessageEmbed.VALUE_MAX_LENGTH + 1)));
        WebhookMessageEditAction<Message> edit = mock(WebhookMessageEditAction.class);
        when(start.hook().editMessageById(eq("300"), anyString())).thenReturn(edit);

        start.trivia().handleMenuSelection(start.menu(), start.hook());
        assertFalse(start.trivia().isRunning("200"));
        verify(start.hook()).editMessageById(eq("300"), contains("No questions fit"));
        verify(edit).queue();
        verifyNoInteractions(start.timer());
    }

    @SuppressWarnings("unchecked")
    private static TriviaStart startTrivia(String questions)
    {
        DatabaseSource database = mock(DatabaseSource.class);
        ScheduledExecutorService timer = mock(ScheduledExecutorService.class);
        StringSelectInteractionEvent menu = mock(StringSelectInteractionEvent.class);
        User user = mock(User.class);
        TextChannel channel = mock(TextChannel.class, withSettings().extraInterfaces(MessageChannelUnion.class));
        InteractionHook hook = mock(InteractionHook.class);
        WebhookMessageCreateAction<Message> reply = mock(WebhookMessageCreateAction.class, RETURNS_SELF);
        Message announcement = mock(Message.class);
        when(announcement.getId()).thenReturn("300");
        when(hook.sendMessage("Starting new Trivia session!")).thenReturn(reply);
        when(reply.complete()).thenReturn(announcement);
        when(menu.getUser()).thenReturn(user);
        when(user.getId()).thenReturn("42");
        when(menu.getMessageId()).thenReturn("100");
        when(menu.getChannel()).thenReturn((MessageChannelUnion) channel);
        when(channel.getId()).thenReturn("200");
        when(menu.getSelectedOptions()).thenReturn(List.of(SelectOption.of("History", "23")));
        when(database.checkInteractionAccess("42", "100")).thenReturn(ALLOWED);
        OpenTriviaClient provider = new OpenTriviaClient(url -> new Response(200, null,
                "{\"response_code\":0,\"results\":[" + questions + "]}"), () -> 0L);
        return new TriviaStart(new Trivia(provider, timer, database, id -> { }, Color.PINK), timer, channel, menu, hook);
    }

    private static String question(String question)
    {
        return """
                {"question":"%s","correct_answer":"Yes","incorrect_answers":["1","2","3"]}
                """.formatted(question);
    }

    private record TriviaStart(Trivia trivia, ScheduledExecutorService timer, TextChannel channel,
                               StringSelectInteractionEvent menu, InteractionHook hook) { }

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
