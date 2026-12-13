package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.jetbrains.annotations.NotNull;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.commands.base.ModerationPolicy;
import wtf.beatrice.hidekobot.listeners.PrefixCommandParser.Invocation;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;
import wtf.beatrice.hidekobot.util.CommandErrors;
import wtf.beatrice.hidekobot.util.CommandExecutor;

import java.util.List;
import java.util.function.Consumer;

public class MessageCommandListener extends ListenerAdapter
{
    private final CommandCatalog catalog;
    private final CommandExecutor executor;

    public MessageCommandListener(CommandCatalog catalog, CommandExecutor executor)
    {
        this.catalog = catalog;
        this.executor = executor;
    }

    @Override
    public void onMessageReceived(@NotNull MessageReceivedEvent event)
    {
        if (event.getAuthor().isBot() || event.isWebhookMessage()) return;

        Invocation invocation = PrefixCommandParser.parse(event.getMessage().getContentRaw());
        if (invocation == null) return;
        String label = invocation.label();
        if (label.isEmpty())
        {
            event.getMessage().reply("Hello there! ✨ Type `" + Cache.getBotPrefix() + " help` to get started!")
                    .queue();
            return;
        }

        MessageCommand command = catalog.prefixCommand(label);
        if (command == null) return;
        Consumer<Throwable> onFailure = CommandErrors.forMessage(label, event.getMessage());
        CommandErrors.run(() -> dispatch(event, invocation, command, label, onFailure), onFailure);
    }

    private void dispatch(MessageReceivedEvent event, PrefixCommandParser.Invocation invocation,
                          MessageCommand command, String label, Consumer<Throwable> onFailure)
    {
        List<Permission> permissions = command.getPermissions();
        if (permissions != null)
        {
            for (Permission permission : permissions)
            {
                String denied = ModerationPolicy.check(event.getMember(), event.getChannel(), permission);
                if (denied != null)
                {
                    event.getMessage().reply(denied).queue();
                    return;
                }
            }
        }
        String[] arguments = invocation.arguments(command.passRawArgs());
        if (!executor.tryExecute(label, () -> CommandErrors.run(() -> command.runCommand(event, label, arguments), onFailure)))
            event.getMessage().reply(CommandErrors.BUSY).queue();
    }
}
