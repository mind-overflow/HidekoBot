package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.commands.base.Trivia;
import wtf.beatrice.hidekobot.util.CommandExecutor;

public class SelectMenuInteractionListener extends ListenerAdapter
{

    private static final Logger LOGGER = LoggerFactory.getLogger(SelectMenuInteractionListener.class);
    private final CommandExecutor executor;

    public SelectMenuInteractionListener(CommandExecutor executor)
    {
        this.executor = executor;
    }

    @Override
    public void onStringSelectInteraction(StringSelectInteractionEvent event)
    {
        switch (event.getComponentId())
        {

            // trivia
            case "trivia_categories" -> {
                if (!executor.tryExecute("trivia_categories", () -> Trivia.handleMenuSelection(event)))
                    event.reply("The bot is busy. Please try again shortly.").setEphemeral(true).queue();
            }

            // error handling
            default -> LOGGER.warn("Received unhandled {}", event.getClass().getSimpleName());
        }
    }
}
