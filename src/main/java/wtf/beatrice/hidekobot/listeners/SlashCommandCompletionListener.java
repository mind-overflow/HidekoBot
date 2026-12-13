package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import wtf.beatrice.hidekobot.commands.CommandCatalog;

public class SlashCommandCompletionListener extends ListenerAdapter
{
    private final CommandCatalog catalog;

    public SlashCommandCompletionListener(CommandCatalog catalog)
    {
        this.catalog = catalog;
    }

    @Override
    public void onCommandAutoCompleteInteraction(CommandAutoCompleteInteractionEvent event)
    {
        var completer = catalog.completer(event.getName());
        if (completer == null) return;

        // not running in a thread because nothing heavy should be done here...
        completer.runCompletion(event);
    }
}
