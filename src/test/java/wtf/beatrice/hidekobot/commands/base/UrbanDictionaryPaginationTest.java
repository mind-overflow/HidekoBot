package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.components.MessageTopLevelComponent;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.requests.restaction.interactions.MessageEditCallbackAction;
import net.dv8tion.jda.api.requests.restaction.interactions.ReplyCallbackAction;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch.Entry;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch.Results;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.datasources.DatabaseSource.UrbanState;
import wtf.beatrice.hidekobot.util.SerializationUtil;

import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static wtf.beatrice.hidekobot.commands.base.UrbanDictionary.ChangeType.*;

class UrbanDictionaryPaginationTest
{
    @Test
    void rendersTheCorrectButtonsAtBothEndsAndForASinglePage()
    {
        var user = user();
        var entry = new Entry("Meaning", "", "Unknown", "");
        var results = new Results("Term", List.of(entry, entry));
        var first = UrbanDictionary.render(results, user, 0).buttons().getButtons();
        var last = UrbanDictionary.render(results, user, 1).buttons().getButtons();
        assertTrue(first.getFirst().isDisabled());
        assertFalse(first.get(1).isDisabled());
        assertFalse(last.getFirst().isDisabled());
        assertTrue(last.get(1).isDisabled());
        var single = UrbanDictionary.render(new Results("Term", List.of(entry)), user, 0);
        assertTrue(single.buttons().getButtons().getFirst().isDisabled());
        assertTrue(single.buttons().getButtons().get(1).isDisabled());
    }

    @Test
    void blocksOverlappingClicksAndPersistsOnlyAfterDiscordConfirmsTheEdit()
    {
        var db = mock(DatabaseSource.class);
        var event = event("101");
        var overlapping = event("101");
        var edit = mock(MessageEditCallbackAction.class);
        when(db.getUrbanState("101")).thenReturn(state(0));
        when(db.setUrbanPage("101", 1)).thenReturn(true);
        when(event.editComponents(any(MessageTopLevelComponent.class))).thenReturn(edit);
        when(edit.setEmbeds(any(MessageEmbed.class))).thenReturn(edit);

        UrbanDictionary.changePage(event, NEXT, db);
        ArgumentCaptor<Consumer<InteractionHook>> success = ArgumentCaptor.captor();
        verify(edit).queue(success.capture(), any());
        try
        {
            UrbanDictionary.changePage(overlapping, NEXT, db);
            verify(overlapping).reply(contains("already being updated"));
            verify(db, never()).setUrbanPage(anyString(), anyInt());
            verify(db, never()).resetExpiryTimestamp(anyString());
        } finally
        {
            success.getValue().accept(null);
        }
        var order = inOrder(db);
        order.verify(db).setUrbanPage("101", 1);
        order.verify(db).resetExpiryTimestamp("101");
    }

    @Test
    void failedEditLeavesThePageUnchangedAndAllowsRetry()
    {
        var db = mock(DatabaseSource.class);
        var event = event("102");
        var retry = event("102");
        var edit = mock(MessageEditCallbackAction.class);
        when(db.getUrbanState("102")).thenReturn(state(0));
        when(event.editComponents(any(MessageTopLevelComponent.class))).thenReturn(edit);
        when(edit.setEmbeds(any(MessageEmbed.class))).thenReturn(edit);

        UrbanDictionary.changePage(event, NEXT, db);
        ArgumentCaptor<Consumer<Throwable>> failure = ArgumentCaptor.captor();
        verify(edit).queue(any(), failure.capture());
        failure.getValue().accept(new IllegalStateException("test Discord error"));
        verify(db, never()).setUrbanPage(anyString(), anyInt());
        UrbanDictionary.changePage(retry, PREVIOUS, db);
        verify(retry).reply("There is no page in that direction.");
    }

    private static UrbanState state(int page)
    {
        String field = SerializationUtil.serializeBase64(List.of("One", "Two"));
        return new UrbanState("42", page, "Term", field, field, field, field);
    }

    private static User user()
    {
        var user = mock(User.class);
        when(user.getId()).thenReturn("42");
        when(user.getEffectiveName()).thenReturn("reader");
        return user;
    }

    private static ButtonInteractionEvent event(String id)
    {
        var event = mock(ButtonInteractionEvent.class);
        var user = user();
        var reply = mock(ReplyCallbackAction.class);
        when(event.getMessageId()).thenReturn(id);
        when(event.getUser()).thenReturn(user);
        when(event.reply(anyString())).thenReturn(reply);
        when(reply.setEphemeral(true)).thenReturn(reply);
        return event;
    }
}
