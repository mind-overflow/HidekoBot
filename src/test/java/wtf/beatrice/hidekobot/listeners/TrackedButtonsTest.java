package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.components.MessageTopLevelComponent;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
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
import org.mockito.InOrder;
import wtf.beatrice.hidekobot.commands.base.CoinFlip;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionary.Navigation;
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
        DatabaseSource database = mock(DatabaseSource.class);
        TrackedButtons buttons = new TrackedButtons(database);
        ButtonInteractionEvent event = event("25");
        Message originalMessage = mock(Message.class);
        MessageComponentTree original = MessageComponentTree.of(ActionRow.of(CoinFlip.getReflipButton()));
        when(event.getMessage()).thenReturn(originalMessage);
        when(originalMessage.getComponentTree()).thenReturn(original);
        when(database.checkInteractionAccess("42", "25")).thenReturn(ALLOWED, EXPIRED);
        when(database.untrackInteraction("25")).thenReturn(true);
        InteractionHook hook = hook();
        InteractionHook overlapping = hook();
        WebhookMessageEditAction<Message> edit = mock(WebhookMessageEditAction.class, RETURNS_SELF);
        when(hook.editOriginalComponents(any(MessageComponentTree.class))).thenReturn(edit);
        when(edit.complete()).thenAnswer(call -> {
            buttons.reflip(event, overlapping);
            verify(overlapping).sendMessage(MessageInteractionGuard.BUSY);
            verify(database, never()).untrackInteraction("25");
            return originalMessage;
        });
        Message next = mock(Message.class);
        when(database.trackInteraction(next, event.getUser())).thenReturn(true);
        WebhookMessageCreateAction<Message> followUp = mock(WebhookMessageCreateAction.class, RETURNS_SELF);
        when(hook.sendMessage(anyString())).thenReturn(followUp);
        when(followUp.complete()).thenReturn(next);

        buttons.reflip(event, hook);
        InteractionHook late = hook();
        buttons.reflip(event, late);
        verify(late).sendMessage(contains("expired"));
        verify(database).untrackInteraction("25");
        verify(database).trackInteraction(next, event.getUser());
        verify(followUp).complete();
        ArgumentCaptor<MessageComponentTree> captured = ArgumentCaptor.forClass(MessageComponentTree.class);
        verify(hook).editOriginalComponents(captured.capture());
        Button updated = captured.getValue().getComponents().getFirst().asActionRow().getButtons().getFirst();
        assertEquals("coinflip_reflip", updated.getCustomId());
        assertTrue(updated.isDisabled());
        assertFalse(original.getComponents().getFirst().asActionRow().getButtons().getFirst().isDisabled());
    }

    @Test
    @SuppressWarnings("unchecked")
    void paginationPersistsOnlyAfterDiscordConfirmsTheEdit()
    {
        DatabaseSource db = mock(DatabaseSource.class);
        TrackedButtons buttons = new TrackedButtons(db);
        ButtonInteractionEvent event = event("101");
        InteractionHook hook = hook();
        InteractionHook overlapping = hook();
        WebhookMessageEditAction<Message> edit = mock(WebhookMessageEditAction.class, RETURNS_SELF);
        when(db.checkInteractionAccess("42", "101")).thenReturn(ALLOWED);
        when(db.getUrbanState("101")).thenReturn(state());
        when(db.advanceUrbanPage("101", 0, 1)).thenReturn(true);
        when(hook.editOriginalComponents(any(MessageTopLevelComponent.class))).thenReturn(edit);
        when(edit.complete()).thenAnswer(call -> {
            buttons.changePage(event, overlapping, Navigation.parse("urban_nextpage:0"));
            verify(overlapping).sendMessage(MessageInteractionGuard.BUSY);
            verify(db, never()).advanceUrbanPage(anyString(), anyInt(), anyInt());
            return null;
        });

        buttons.changePage(event, hook, Navigation.parse("urban_nextpage:0"));
        verify(edit).setEmbeds(any(MessageEmbed.class));
        verify(db).advanceUrbanPage("101", 0, 1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void failedEditLeavesThePageUnchangedAndAllowsRetry()
    {
        DatabaseSource db = mock(DatabaseSource.class);
        TrackedButtons buttons = new TrackedButtons(db);
        ButtonInteractionEvent event = event("102");
        InteractionHook hook = hook();
        WebhookMessageEditAction<Message> edit = mock(WebhookMessageEditAction.class, RETURNS_SELF);
        when(db.checkInteractionAccess("42", "102")).thenReturn(ALLOWED);
        when(db.getUrbanState("102")).thenReturn(state());
        when(hook.editOriginalComponents(any(MessageTopLevelComponent.class))).thenReturn(edit);
        when(edit.complete()).thenThrow(new IllegalStateException("test Discord error"));

        Navigation next = Navigation.parse("urban_nextpage:0");
        assertThrows(IllegalStateException.class, () -> buttons.changePage(event, hook, next));
        verify(db, never()).advanceUrbanPage(anyString(), anyInt(), anyInt());
        InteractionHook retry = hook();
        buttons.changePage(event, retry, Navigation.parse("urban_previouspage"));
        verify(retry).sendMessage("There is no page in that direction.");
    }

    @Test
    @SuppressWarnings("unchecked")
    void failedSaveRestoresTheSavedPageAndItsButtons()
    {
        DatabaseSource db = mock(DatabaseSource.class);
        TrackedButtons buttons = new TrackedButtons(db);
        ButtonInteractionEvent event = event("103");
        InteractionHook hook = hook();
        when(db.checkInteractionAccess("42", "103")).thenReturn(ALLOWED);
        when(db.getUrbanState("103")).thenReturn(state());
        WebhookMessageEditAction<Message> edit = mock(WebhookMessageEditAction.class, RETURNS_SELF);
        WebhookMessageEditAction<Message> restore = mock(WebhookMessageEditAction.class, RETURNS_SELF);
        when(hook.editOriginalComponents(any(MessageTopLevelComponent.class))).thenReturn(edit, restore);

        buttons.changePage(event, hook, Navigation.parse("urban_nextpage"));

        InOrder order = inOrder(edit, db, restore);
        order.verify(edit).complete();
        order.verify(db).advanceUrbanPage("103", 0, 1);
        order.verify(restore).complete();
        ArgumentCaptor<MessageEmbed> embed = ArgumentCaptor.forClass(MessageEmbed.class);
        verify(restore).setEmbeds(embed.capture());
        assertEquals("One", embed.getValue().getFields().getFirst().getValue());
        ArgumentCaptor<ActionRow> rows = ArgumentCaptor.forClass(ActionRow.class);
        verify(hook, times(2)).editOriginalComponents(rows.capture());
        List<Button> restored = rows.getValue().getButtons();
        assertTrue(restored.getFirst().isDisabled());
        assertEquals("urban_nextpage:0", restored.get(1).getCustomId());
        verify(hook).sendMessage(contains("restored the previous page"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void afterAFailedRestoreClickingTheUnsavedPageRepairsItWithoutNavigating()
    {
        DatabaseSource db = mock(DatabaseSource.class);
        TrackedButtons buttons = new TrackedButtons(db);
        ButtonInteractionEvent event = event("104");
        when(db.checkInteractionAccess("42", "104")).thenReturn(ALLOWED);
        when(db.getUrbanState("104")).thenReturn(state());
        InteractionHook hook = hook();
        WebhookMessageEditAction<Message> edit = mock(WebhookMessageEditAction.class, RETURNS_SELF);
        when(hook.editOriginalComponents(any(MessageTopLevelComponent.class))).thenReturn(edit);
        when(edit.complete()).thenReturn(null).thenThrow(new IllegalStateException("restore failed"));

        buttons.changePage(event, hook, Navigation.parse("urban_nextpage:0"));
        verify(hook).sendMessage(contains("couldn't save or restore"));
        ArgumentCaptor<ActionRow> rows = ArgumentCaptor.forClass(ActionRow.class);
        verify(hook, times(2)).editOriginalComponents(rows.capture());
        String backOnUnsavedPage = rows.getAllValues().getFirst().getButtons().getFirst().getCustomId();

        InteractionHook retry = hook();
        WebhookMessageEditAction<Message> repair = mock(WebhookMessageEditAction.class, RETURNS_SELF);
        when(retry.editOriginalComponents(any(MessageTopLevelComponent.class))).thenReturn(repair);
        buttons.changePage(event, retry, Navigation.parse(backOnUnsavedPage));

        verify(db).advanceUrbanPage(anyString(), anyInt(), anyInt());
        ArgumentCaptor<MessageEmbed> embed = ArgumentCaptor.forClass(MessageEmbed.class);
        verify(repair).setEmbeds(embed.capture());
        verify(repair).complete();
        assertEquals("One", embed.getValue().getFields().getFirst().getValue());
        verify(retry).sendMessage(contains("restored the saved page"));
    }

    private static UrbanState state()
    {
        return new UrbanState("42", 0, "Term", List.of(
                new UrbanDefinition("One", "One", "One", "One"), new UrbanDefinition("Two", "Two", "Two", "Two")));
    }

    static ButtonInteractionEvent event(String id)
    {
        ButtonInteractionEvent event = mock(ButtonInteractionEvent.class);
        User user = mock(User.class);
        when(user.getId()).thenReturn("42");
        when(user.getEffectiveName()).thenReturn("reader");
        when(event.getMessageId()).thenReturn(id);
        when(event.getUser()).thenReturn(user);
        return event;
    }

    @SuppressWarnings("unchecked")
    private static InteractionHook hook()
    {
        InteractionHook hook = mock(InteractionHook.class);
        when(hook.sendMessage(anyString())).thenReturn(mock(WebhookMessageCreateAction.class, RETURNS_SELF));
        return hook;
    }
}
