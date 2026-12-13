package wtf.beatrice.hidekobot.commands.completer;

import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.interactions.AutoCompleteQuery;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.requests.restaction.interactions.AutoCompleteCallbackAction;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import wtf.beatrice.hidekobot.commands.slash.AvatarCommand;

import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ProfileImageCommandCompleterTest
{
    @Test
    void offersAllSupportedDiscordSizesAndFiltersByPrefix()
    {
        ProfileImageCommandCompleter completer = new ProfileImageCommandCompleter(new AvatarCommand());
        CommandAutoCompleteInteractionEvent event = mock(CommandAutoCompleteInteractionEvent.class);
        AutoCompleteQuery focus = mock(AutoCompleteQuery.class);
        AutoCompleteCallbackAction callback = mock(AutoCompleteCallbackAction.class);
        when(event.getFocusedOption()).thenReturn(focus);
        when(focus.getName()).thenReturn("size");
        when(focus.getValue()).thenReturn("", "2");
        when(event.replyChoices(anyCollection())).thenReturn(callback);

        completer.runCompletion(event);
        completer.runCompletion(event);

        ArgumentCaptor<Collection<Command.Choice>> choices = ArgumentCaptor.captor();
        verify(event, times(2)).replyChoices(choices.capture());
        assertEquals(List.of(16L, 32L, 64L, 128L, 256L, 512L, 1024L, 2048L, 4096L), sizes(choices.getAllValues().getFirst()));
        assertEquals(List.of(256L, 2048L), sizes(choices.getAllValues().getLast()));
    }

    @Test
    void ignoresOtherOptions()
    {
        ProfileImageCommandCompleter completer = new ProfileImageCommandCompleter(new AvatarCommand());
        CommandAutoCompleteInteractionEvent event = mock(CommandAutoCompleteInteractionEvent.class);
        AutoCompleteQuery focus = mock(AutoCompleteQuery.class);
        when(event.getFocusedOption()).thenReturn(focus);
        when(focus.getName()).thenReturn("user");

        completer.runCompletion(event);

        verify(event, never()).replyChoices(anyCollection());
    }

    private static List<Long> sizes(Collection<Command.Choice> choices)
    {
        return choices.stream().map(Command.Choice::getAsLong).toList();
    }
}
