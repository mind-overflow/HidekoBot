package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.commands.base.Trivia;
import wtf.beatrice.hidekobot.util.CommandErrors;
import wtf.beatrice.hidekobot.util.CommandExecutor;

public class SelectMenuInteractionListener extends ListenerAdapter
{
    private static final Logger LOGGER = LoggerFactory.getLogger(SelectMenuInteractionListener.class);
    private final DeferredComponents deferred;
    private final Trivia trivia;

    public SelectMenuInteractionListener(CommandExecutor executor, Trivia trivia)
    {
        deferred = new DeferredComponents(executor);
        this.trivia = trivia;
    }

    @Override
    public void onStringSelectInteraction(StringSelectInteractionEvent event)
    {
        String id = event.getComponentId();
        if ("trivia_categories".equals(id))
            CommandErrors.run(() -> deferred.dispatch(id, event, hook -> trivia.handleMenuSelection(event, hook)),
                    CommandErrors.forInteraction(id, event));
        else LOGGER.warn("Received unhandled {}", event.getClass().getSimpleName());
    }
}
