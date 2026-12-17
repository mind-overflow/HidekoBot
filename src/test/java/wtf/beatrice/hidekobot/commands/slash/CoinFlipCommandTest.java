package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.requests.restaction.interactions.ReplyCallbackAction;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;

class CoinFlipCommandTest
{
    @Test
    void deliveryFailuresReachTheUserInsteadOfBeingDropped()
    {
        SlashCommandInteractionEvent event = mock(SlashCommandInteractionEvent.class);
        ReplyCallbackAction reply = mock(ReplyCallbackAction.class, RETURNS_SELF);
        when(event.reply(any(String.class))).thenReturn(reply);

        new CoinFlipCommand().runSlashCommand(event);

        ArgumentCaptor<Consumer<Object>> onSuccess = ArgumentCaptor.captor();
        ArgumentCaptor<Consumer<Throwable>> onFailure = ArgumentCaptor.captor();
        verify(reply).queue(onSuccess.capture(), onFailure.capture());
        onFailure.getValue().accept(new RuntimeException("ignored"));

        verify(event).reply(contains("Something went wrong"));
        verify(reply).setEphemeral(true);
    }
}
