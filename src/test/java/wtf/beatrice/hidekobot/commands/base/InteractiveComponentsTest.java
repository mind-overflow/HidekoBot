package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.tree.MessageComponentTree;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.requests.restaction.interactions.MessageEditCallbackAction;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.objects.fun.TriviaCategory;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InteractiveComponentsTest
{
    @Test
    void triviaCategoryMenuCanBeSentWithAnEmbedWithoutEnablingComponentsV2()
    {
        var response = Trivia.categoryScreen(List.of(new TriviaCategory("History", 23)));
        try (var data = new MessageCreateBuilder().setEmbeds(response.embed())
                .setComponents(response.components()).build())
        {
            assertFalse(data.isUsingComponentsV2());
            assertEquals(1, data.getEmbeds().size());
            var menu = data.getComponents().getFirst().asActionRow().getComponents().getFirst().asStringSelectMenu();
            assertEquals("trivia_categories", menu.getCustomId());
            assertEquals("23", menu.getOptions().getFirst().getValue());
        }
    }

    @Test
    void reflipAcknowledgementDisablesTheOriginalButtonWithoutMutatingTheMessage()
    {
        var original = MessageComponentTree.of(ActionRow.of(CoinFlip.getReflipButton()));
        var event = mock(ButtonInteractionEvent.class);
        var message = mock(Message.class);
        var user = mock(User.class);
        var database = mock(DatabaseSource.class);
        var callback = mock(MessageEditCallbackAction.class);
        when(event.getUser()).thenReturn(user);
        when(user.getId()).thenReturn("42");
        when(event.getMessageId()).thenReturn("25");
        when(database.isUserTrackedFor("42", "25")).thenReturn(true);
        when(event.getMessage()).thenReturn(message);
        when(message.getComponentTree()).thenReturn(original);
        when(event.editComponents(any(MessageComponentTree.class))).thenReturn(callback);

        var previousDatabase = Cache.getDatabaseSource();
        Cache.setDatabaseSourceInstance(database);
        try
        {
            CoinFlip.buttonReFlip(event);
        } finally
        {
            Cache.setDatabaseSourceInstance(previousDatabase);
        }

        var captured = ArgumentCaptor.forClass(MessageComponentTree.class);
        verify(event).editComponents(captured.capture());
        verify(callback).queue(any());
        var updatedButton = captured.getValue().getComponents().getFirst().asActionRow().getButtons().getFirst();
        assertEquals("coinflip_reflip", updatedButton.getCustomId());
        assertTrue(updatedButton.isDisabled());
        assertFalse(original.getComponents().getFirst().asActionRow().getButtons().getFirst().isDisabled());
    }
}
