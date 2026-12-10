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
    private final CommandExecutor executor;
    private final Trivia trivia;

    public SelectMenuInteractionListener(CommandExecutor executor, Trivia trivia)
    {
        this.executor = executor;
        this.trivia = trivia;
    }

    @Override
    public void onStringSelectInteraction(StringSelectInteractionEvent event)
    {
        switch (event.getComponentId())
        {

            // trivia
            case "trivia_categories" -> {
                var onFailure = CommandErrors.forInteraction(event.getComponentId(), event);
                if (!executor.tryExecute(event.getComponentId(), () -> CommandErrors.run(() -> trivia.handleMenuSelection(event), onFailure)))
                    event.reply(CommandErrors.BUSY).setEphemeral(true).queue();
            }

            // error handling
            default -> LOGGER.warn("Received unhandled {}", event.getClass().getSimpleName());
        }
    }
}
