package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.requests.RestAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.commands.base.CoinFlip;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionary;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch.Results;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.util.MessageInteractionGuard;

import java.util.concurrent.TimeUnit;

final class TrackedButtons
{
    private static final Logger LOGGER = LoggerFactory.getLogger(TrackedButtons.class);
    private static final long REST_TIMEOUT_SECONDS = 10;
    private static final String EXPIRED = "This control has expired. Run the command again.";
    private static final String NOT_OWNER = "❌ You did not run this command!";
    private final DatabaseSource messages;

    TrackedButtons(DatabaseSource messages)
    {
        this.messages = messages;
    }

    void reflip(ButtonInteractionEvent event, InteractionHook hook)
    {
        withAccess(event, hook, () -> {
            complete(hook.editOriginalComponents(event.getMessage().getComponentTree().asDisabled()));
            if (!messages.untrackInteraction(event.getMessageId()))
            {
                reply(hook, "I couldn't continue this flip. Run the command again.");
                return;
            }
            var next = complete(hook.sendMessage(CoinFlip.genRandom()).addComponents(ActionRow.of(CoinFlip.getReflipButton())));
            if (!messages.trackInteraction(next, event.getUser()))
                complete(next.editMessageComponents(next.getComponentTree().asDisabled()));
        });
    }

    void delete(ButtonInteractionEvent event, InteractionHook hook)
    {
        withAccess(event, hook, () -> {
            complete(event.getMessage().delete());
            messages.untrackInteraction(event.getMessageId());
        });
    }

    void changePage(ButtonInteractionEvent event, InteractionHook hook, int offset)
    {
        withAccess(event, hook, () -> {
            String id = event.getMessageId();
            var state = messages.getUrbanState(id);
            if (state == null || state.page() < 0 || state.page() >= state.entries().size())
            {
                reply(hook, EXPIRED);
                return;
            }
            int next = state.page() + offset;
            if (next < 0 || next >= state.entries().size())
            {
                reply(hook, "There is no page in that direction.");
                return;
            }
            var page = UrbanDictionary.render(new Results(state.term(), state.entries()), event.getUser(), next);
            complete(hook.editOriginalComponents(page.buttons()).setEmbeds(page.embed()));
            if (!messages.advanceUrbanPage(id, state.page(), next))
            {
                LOGGER.warn("Could not save page for Urban Dictionary message {}", id);
                reply(hook, "I couldn't save that page. Run the command again.");
            }
        });
    }

    private void withAccess(ButtonInteractionEvent event, InteractionHook hook, Runnable action)
    {
        String id = event.getMessageId();
        try (var lease = MessageInteractionGuard.tryAcquire(id))
        {
            if (lease == null)
            {
                reply(hook, MessageInteractionGuard.BUSY);
                return;
            }
            switch (messages.checkInteractionAccess(event.getUser().getId(), id))
            {
                case ALLOWED -> action.run();
                case NOT_OWNER -> reply(hook, NOT_OWNER);
                case EXPIRED -> reply(hook, EXPIRED);
            }
        }
    }

    private static void reply(InteractionHook hook, String text)
    {
        hook.sendMessage(text).setEphemeral(true).queue();
    }

    private static <T> T complete(RestAction<T> action)
    {
        // runs on a bounded command worker and keeps the message lease until Discord responds
        return action.timeout(REST_TIMEOUT_SECONDS, TimeUnit.SECONDS).complete();
    }
}
