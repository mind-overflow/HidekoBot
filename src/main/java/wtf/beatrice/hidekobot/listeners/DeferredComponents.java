package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.interactions.callbacks.IMessageEditCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.util.CommandErrors;
import wtf.beatrice.hidekobot.util.CommandExecutor;

import java.util.function.Consumer;

final class DeferredComponents
{
    private static final Logger LOGGER = LoggerFactory.getLogger(DeferredComponents.class);
    private final CommandExecutor executor;

    DeferredComponents(CommandExecutor executor)
    {
        this.executor = executor;
    }

    void dispatch(String operation, IMessageEditCallback event, Consumer<InteractionHook> action)
    {
        event.deferEdit().queue(hook -> {
            Consumer<Throwable> onFailure = CommandErrors.forDeferredInteraction(operation, hook);
            CommandErrors.run(() -> {
                if (!executor.tryExecute(operation, () -> CommandErrors.run(() -> action.accept(hook), onFailure)))
                    hook.sendMessage(CommandErrors.BUSY).setEphemeral(true).queue();
            }, onFailure);
        }, error -> LOGGER.warn("Could not acknowledge component {} ({})", operation, error.getClass().getSimpleName()));
    }
}
