package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.jetbrains.annotations.NotNull;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.objects.commands.SlashCommand;
import wtf.beatrice.hidekobot.util.CommandErrors;
import wtf.beatrice.hidekobot.util.CommandExecutor;

public class SlashCommandListener extends ListenerAdapter
{
    private final CommandCatalog catalog;
    private final CommandExecutor executor;

    public SlashCommandListener(CommandCatalog catalog, CommandExecutor executor)
    {
        this.catalog = catalog;
        this.executor = executor;
    }

    @Override
    public void onSlashCommandInteraction(@NotNull SlashCommandInteractionEvent event)
    {
        String commandName = event.getName();
        SlashCommand command = catalog.slashCommand(commandName);
        if (command == null) return;

        if (!executor.tryExecute(commandName, () -> CommandErrors.run(() -> command.runSlashCommand(event),
                CommandErrors.forInteraction(commandName, event))))
            event.reply(CommandErrors.BUSY).setEphemeral(true).queue();
    }
}
