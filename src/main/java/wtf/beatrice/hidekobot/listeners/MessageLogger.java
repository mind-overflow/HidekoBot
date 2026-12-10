package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MessageLogger extends ListenerAdapter
{
    // this class only gets loaded as a listener if verbosity is set to true on startup.

    private static final Logger LOGGER = LoggerFactory.getLogger(MessageLogger.class);

    @Override
    public void onMessageReceived(@NotNull MessageReceivedEvent event)
    {
        if (!event.isFromGuild()) return;
        LOGGER.info("Guild message received: guild={}, channel={}, message={}",
                event.getGuild().getId(), event.getChannel().getId(), event.getMessageId());
    }
}
