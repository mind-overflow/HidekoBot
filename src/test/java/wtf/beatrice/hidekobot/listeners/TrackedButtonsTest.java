package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.components.MessageTopLevelComponent;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.tree.MessageComponentTree;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.requests.restaction.WebhookMessageCreateAction;
import net.dv8tion.jda.api.requests.restaction.WebhookMessageEditAction;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import wtf.beatrice.hidekobot.commands.base.CoinFlip;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.datasources.DatabaseSource.UrbanState;
import wtf.beatrice.hidekobot.objects.fun.UrbanDefinition;
import wtf.beatrice.hidekobot.util.MessageInteractionGuard;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static wtf.beatrice.hidekobot.datasources.DatabaseSource.InteractionAccess.*;

class TrackedButtonsTest
{
    @Test
    @SuppressWarnings("unchecked")
    void simultaneousAndLateReflipsOnlyCreateOneFollowUp()
    {
        var database = mock(DatabaseSource.class);
        var buttons = new TrackedButtons(database);
        var event = event("25");
        var originalMessage = mock(Message.class);
        var original = MessageComponentTree.of(ActionRow.of(CoinFlip.getReflipButton()));
        when(event.getMessage()).thenReturn(originalMessage);
        when(originalMessage.getComponentTree()).thenReturn(original);
        when(database.checkInteractionAccess("42", "25")).thenReturn(ALLOWED, EXPIRED);
        when(database.untrackInteraction("25")).thenReturn(true);
        var hook = hook();
        var overlapping = hook();
        var edit = mock(WebhookMessageEditAction.class, RETURNS_SELF);
        when(hook.editOriginalComponents(any(MessageComponentTree.class))).thenReturn(edit);
        when(edit.complete()).thenAnswer(call -> {
            buttons.reflip(event, overlapping);
            verify(overlapping).sendMessage(MessageInteractionGuard.BUSY);
            verify(database, never()).untrackInteraction("25");
            return originalMessage;
        });
        var next = mock(Message.class);
        when(database.trackInteraction(next, event.getUser())).thenReturn(true);
        var followUp = mock(WebhookMessageCreateAction.class, RETURNS_SELF);
        when(hook.sendMessage(anyString())).thenReturn(followUp);
        when(followUp.complete()).thenReturn(next);

        buttons.reflip(event, hook);
        var late = hook();
        buttons.reflip(event, late);
        verify(late).sendMessage(contains("expired"));
        verify(database).untrackInteraction("25");
        verify(database).trackInteraction(next, event.getUser());
        verify(followUp).complete();
        var captured = ArgumentCaptor.forClass(MessageComponentTree.class);
        verify(hook).editOriginalComponents(captured.capture());
        var updated = captured.getValue().getComponents().getFirst().asActionRow().getButtons().getFirst();
        assertEquals("coinflip_reflip", updated.getCustomId());
        assertTrue(updated.isDisabled());
        assertFalse(original.getComponents().getFirst().asActionRow().getButtons().getFirst().isDisabled());
    }

    @Test
    @SuppressWarnings("unchecked")
    void paginationPersistsOnlyAfterDiscordConfirmsTheEdit()
    {
        var db = mock(DatabaseSource.class);
        var buttons = new TrackedButtons(db);
        var event = event("101");
        var hook = hook();
        var overlapping = hook();
        var edit = mock(WebhookMessageEditAction.class, RETURNS_SELF);
        when(db.checkInteractionAccess("42", "101")).thenReturn(ALLOWED);
        when(db.getUrbanState("101")).thenReturn(state());
        when(db.advanceUrbanPage("101", 0, 1)).thenReturn(true);
        when(hook.editOriginalComponents(any(MessageTopLevelComponent.class))).thenReturn(edit);
        when(edit.complete()).thenAnswer(call -> {
            buttons.changePage(event, overlapping, 1);
            verify(overlapping).sendMessage(MessageInteractionGuard.BUSY);
            verify(db, never()).advanceUrbanPage(anyString(), anyInt(), anyInt());
            return null;
        });

        buttons.changePage(event, hook, 1);
        verify(edit).setEmbeds(any(MessageEmbed.class));
        verify(db).advanceUrbanPage("101", 0, 1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void failedEditLeavesThePageUnchangedAndAllowsRetry()
    {
        var db = mock(DatabaseSource.class);
        var buttons = new TrackedButtons(db);
        var event = event("102");
        var hook = hook();
        var edit = mock(WebhookMessageEditAction.class, RETURNS_SELF);
        when(db.checkInteractionAccess("42", "102")).thenReturn(ALLOWED);
        when(db.getUrbanState("102")).thenReturn(state());
        when(hook.editOriginalComponents(any(MessageTopLevelComponent.class))).thenReturn(edit);
        when(edit.complete()).thenThrow(new IllegalStateException("test Discord error"));

        assertThrows(IllegalStateException.class, () -> buttons.changePage(event, hook, 1));
        verify(db, never()).advanceUrbanPage(anyString(), anyInt(), anyInt());
        var retry = hook();
        buttons.changePage(event, retry, -1);
        verify(retry).sendMessage("There is no page in that direction.");
    }

    private static UrbanState state()
    {
        return new UrbanState("42", 0, "Term", List.of(
                new UrbanDefinition("One", "One", "One", "One"), new UrbanDefinition("Two", "Two", "Two", "Two")));
    }

    static ButtonInteractionEvent event(String id)
    {
        var event = mock(ButtonInteractionEvent.class);
        var user = mock(User.class);
        when(user.getId()).thenReturn("42");
        when(user.getEffectiveName()).thenReturn("reader");
        when(event.getMessageId()).thenReturn(id);
        when(event.getUser()).thenReturn(user);
        return event;
    }

    @SuppressWarnings("unchecked")
    private static InteractionHook hook()
    {
        var hook = mock(InteractionHook.class);
        when(hook.sendMessage(anyString())).thenReturn(mock(WebhookMessageCreateAction.class, RETURNS_SELF));
        return hook;
    }
}
