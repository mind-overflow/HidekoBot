package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.commands.base.Trivia;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionary.Navigation;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.objects.fun.TriviaRound;
import wtf.beatrice.hidekobot.util.CommandErrors;
import wtf.beatrice.hidekobot.util.CommandExecutor;

import java.util.Locale;

public class ButtonInteractionListener extends ListenerAdapter
{

    private static final Logger LOGGER = LoggerFactory.getLogger(ButtonInteractionListener.class);
    private final Trivia trivia;
    private final DeferredComponents deferred;
    private final TrackedButtons tracked;

    public ButtonInteractionListener(CommandExecutor executor, Trivia trivia, DatabaseSource messages)
    {
        this.trivia = trivia;
        deferred = new DeferredComponents(executor);
        tracked = new TrackedButtons(messages);
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event)
    {
        CommandErrors.run(() -> dispatch(event), CommandErrors.forInteraction(event.getComponentId(), event));
    }

    private void dispatch(ButtonInteractionEvent event)
    {
        String id = event.getComponentId().toLowerCase(Locale.ROOT);
        Navigation navigation = Navigation.parse(id);
        if (navigation != null)
        {
            deferred.dispatch(id, event, hook -> tracked.changePage(event, hook, navigation));
            return;
        }
        switch (id)
        {
            case "coinflip_reflip" -> deferred.dispatch(id, event, hook -> tracked.reflip(event, hook));
            case "generic_dismiss" -> deferred.dispatch(id, event, hook -> tracked.delete(event, hook));
            // old questions have no active round after a restart
            case "trivia_correct", "trivia_wrong_1", "trivia_wrong_2", "trivia_wrong_3" -> trivia.handleAnswer(event);
            default -> {
                if (id.startsWith(TriviaRound.CHOICE_PREFIX)) trivia.handleAnswer(event);
                else LOGGER.warn("Received unhandled {}", event.getClass().getSimpleName());
            }
        }
    }

}
