package wtf.beatrice.hidekobot.listeners;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.jetbrains.annotations.NotNull;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.commands.base.ModerationPolicy;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;
import wtf.beatrice.hidekobot.objects.comparators.MessageCommandAliasesComparator;
import wtf.beatrice.hidekobot.util.CommandErrors;
import wtf.beatrice.hidekobot.util.CommandExecutor;

import java.util.HashMap;
import java.util.LinkedList;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

public class MessageCommandListener extends ListenerAdapter
{
    private final TreeMap<LinkedList<String>, MessageCommand> registeredCommands =
            new TreeMap<>(new MessageCommandAliasesComparator());
    private final Map<String, MessageCommand> aliases = new HashMap<>();
    private final CommandExecutor executor;

    public MessageCommandListener(CommandExecutor executor)
    {
        this.executor = executor;
    }

    public void registerCommand(MessageCommand command)
    {
        LinkedList<String> labels = command.getCommandLabels();
        for (String label : labels)
        {
            String normalized = label.toLowerCase(Locale.ROOT);
            if (aliases.putIfAbsent(normalized, command) != null)
                throw new IllegalArgumentException("Duplicate command alias: " + label);
        }
        registeredCommands.put(labels, command);
    }

    public MessageCommand getRegisteredCommand(String label)
    {
        return aliases.get(label.toLowerCase(Locale.ROOT));
    }

    public LinkedList<MessageCommand> getRegisteredCommands()
    {
        return new LinkedList<>(registeredCommands.values());
    }

    @Override
    public void onMessageReceived(@NotNull MessageReceivedEvent event)
    {
        if (event.getAuthor().isBot() || event.isWebhookMessage()) return;

        var invocation = PrefixCommandParser.parse(event.getMessage().getContentRaw());
        if (invocation == null) return;
        String label = invocation.label();
        if (label.isEmpty())
        {
            event.getMessage().reply("Hello there! ✨ Type `" + Cache.getBotPrefix() + " help` to get started!")
                    .queue();
            return;
        }

        MessageCommand command = getRegisteredCommand(label);
        if (command == null) return;
        var onFailure = CommandErrors.forMessage(label, event.getMessage());
        CommandErrors.run(() -> dispatch(event, invocation, command, label, onFailure), onFailure);
    }

    private void dispatch(MessageReceivedEvent event, PrefixCommandParser.Invocation invocation,
                          MessageCommand command, String label, Consumer<Throwable> onFailure)
    {
        var permissions = command.getPermissions();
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
