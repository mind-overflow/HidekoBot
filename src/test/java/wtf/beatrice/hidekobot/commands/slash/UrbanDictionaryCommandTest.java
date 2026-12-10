package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.requests.restaction.WebhookMessageEditAction;
import net.dv8tion.jda.api.requests.restaction.interactions.ReplyCallbackAction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionary;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch.Failure;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UrbanDictionaryCommandTest
{
    @Test
    void emptySearchRepliesPrivatelyWithoutDeferringOrFetching()
    {
        var event = mock(SlashCommandInteractionEvent.class);
        var reply = mock(ReplyCallbackAction.class);
        when(event.getOption(eq("term"), any())).thenReturn(" !!! ");
        when(event.reply(UrbanDictionary.getNoArgsError())).thenReturn(reply);
        when(reply.setEphemeral(true)).thenReturn(reply);

        new UrbanDictionaryCommand(term -> fail("Should not look up an empty term")).runSlashCommand(event);

        verify(event, never()).deferReply();
        verify(reply).setEphemeral(true);
        verify(reply).queue();
    }

    @ParameterizedTest
    @EnumSource(Failure.class)
    @SuppressWarnings("unchecked")
    void failedSearchEditsTheDeferredReply(Failure failure)
    {
        var event = mock(SlashCommandInteractionEvent.class);
        var defer = mock(ReplyCallbackAction.class);
        var hook = mock(InteractionHook.class);
        var edit = mock(WebhookMessageEditAction.class);
        when(event.getOption(eq("term"), any())).thenReturn(" eXample ");
        when(event.deferReply()).thenReturn(defer);
        when(event.getHook()).thenReturn(hook);
        when(hook.editOriginal(UrbanDictionary.getSearchError(failure))).thenReturn(edit);

        new UrbanDictionaryCommand(term -> {
            assertEquals("Example", term);
            return failure;
        }).runSlashCommand(event);

        var order = inOrder(defer, edit);
        order.verify(defer).queue();
        order.verify(edit).queue();
        verify(event, never()).reply(anyString());
    }
}
