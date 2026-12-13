package wtf.beatrice.hidekobot.commands;

import wtf.beatrice.hidekobot.commands.base.Trivia;
import wtf.beatrice.hidekobot.commands.completer.ProfileImageCommandCompleter;
import wtf.beatrice.hidekobot.commands.message.AliasCommand;
import wtf.beatrice.hidekobot.commands.message.HelloCommand;
import wtf.beatrice.hidekobot.commands.slash.*;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;
import wtf.beatrice.hidekobot.objects.commands.SlashArgumentsCompleter;
import wtf.beatrice.hidekobot.objects.commands.SlashCommand;

import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

public final class CommandCatalog
{
    private final Map<String, SlashCommand> slashByName;
    private final Map<String, CommandCategory> slashCategories;
    private final Map<String, MessageCommand> prefixByAlias;
    private final Map<String, SlashArgumentsCompleter> completerByName;
    private final List<SlashCommand> slashCommands;
    private final List<MessageCommand> prefixCommands;
    private final List<SlashArgumentsCompleter> completers;

    public static CommandCatalog forBot(Trivia trivia, boolean prefixCommandsEnabled)
    {
        return new CommandCatalog(catalog -> {
            AvatarCommand avatar = new AvatarCommand();
            BannerCommand banner = new BannerCommand();
            return new Definitions(List.of(avatar, new BanCommand(), banner, new BotInfoCommand(catalog), new ClearCommand(),
                    new CoinFlipCommand(), new DiceRollCommand(), new DieCommand(), new HelpCommand(catalog), new InviteCommand(),
                    new KickCommand(), new LoveCalculatorCommand(), new MagicBallCommand(), new PingCommand(),
                    new SayCommand(), new TimeoutCommand(), new TriviaCommand(trivia), new UrbanDictionaryCommand()),
                    List.of(new HelloCommand(), new AliasCommand(catalog),
                            new wtf.beatrice.hidekobot.commands.message.AvatarCommand(),
                            new wtf.beatrice.hidekobot.commands.message.BanCommand(),
                            new wtf.beatrice.hidekobot.commands.message.BannerCommand(),
                            new wtf.beatrice.hidekobot.commands.message.BotInfoCommand(catalog),
                            new wtf.beatrice.hidekobot.commands.message.ClearCommand(),
                            new wtf.beatrice.hidekobot.commands.message.CoinFlipCommand(),
                            new wtf.beatrice.hidekobot.commands.message.DiceRollCommand(),
                            new wtf.beatrice.hidekobot.commands.message.HelpCommand(catalog),
                            new wtf.beatrice.hidekobot.commands.message.InviteCommand(),
                            new wtf.beatrice.hidekobot.commands.message.KickCommand(),
                            new wtf.beatrice.hidekobot.commands.message.LoveCalculatorCommand(),
                            new wtf.beatrice.hidekobot.commands.message.MagicBallCommand(),
                            new wtf.beatrice.hidekobot.commands.message.SayCommand(),
                            new wtf.beatrice.hidekobot.commands.message.TimeoutCommand(),
                            new wtf.beatrice.hidekobot.commands.message.TriviaCommand(trivia),
                            new wtf.beatrice.hidekobot.commands.message.UrbanDictionaryCommand()),
                    List.of(new ProfileImageCommandCompleter(avatar), new ProfileImageCommandCompleter(banner)),
                    prefixCommandsEnabled);
        });
    }

    CommandCatalog(List<SlashCommand> slash, List<MessageCommand> prefix, List<SlashArgumentsCompleter> completers)
    {
        this(unused -> new Definitions(slash, prefix, completers, true));
    }

    private CommandCatalog(Function<CommandCatalog, Definitions> factory)
    {
        // catalog-aware handlers retain the reference but only read it after startup registers the listeners
        Definitions definitions = factory.apply(this);
        Map<String, SlashCommand> slash = new TreeMap<>();
        for (SlashCommand command : definitions.slash())
            addUnique(slash, command.getCommandName(), command, "slash command");
        slashCommands = List.copyOf(slash.values());
        slashByName = Map.copyOf(slash);

        Map<String, MessageCommand> primary = new TreeMap<>();
        Map<String, MessageCommand> aliases = new HashMap<>();
        for (MessageCommand command : definitions.prefix())
        {
            LinkedList<String> labels = command.getCommandLabels();
            if (labels.isEmpty()) throw new IllegalArgumentException("Prefix command requires a primary label");
            for (String label : labels) addUnique(aliases, normalize(label), command, "prefix alias");
            primary.put(normalize(labels.getFirst()), command);
        }
        // shared commands keep the same category even when prefix dispatch is disabled
        Map<String, CommandCategory> categories = new HashMap<>();
        for (String name : slash.keySet())
        {
            MessageCommand counterpart = aliases.get(name);
            CommandCategory category = counterpart == null
                    ? ("die".equals(name) ? CommandCategory.MODERATION : CommandCategory.TOOLS)
                    : counterpart.getCategory();
            categories.put(name, category);
        }
        slashCategories = Map.copyOf(categories);
        prefixCommands = definitions.prefixEnabled() ? List.copyOf(primary.values()) : List.of();
        prefixByAlias = definitions.prefixEnabled() ? Map.copyOf(aliases) : Map.of();

        Map<String, SlashArgumentsCompleter> completion = new TreeMap<>();
        for (SlashArgumentsCompleter completer : definitions.completers())
        {
            String name = completer.getCommand().getCommandName();
            if (slash.get(name) != completer.getCommand())
                throw new IllegalArgumentException("Completer requires a registered slash command: " + name);
            addUnique(completion, name, completer, "completer");
        }
        completers = List.copyOf(completion.values());
        completerByName = Map.copyOf(completion);
    }

    private static <T> void addUnique(Map<String, T> index, String key, T entry, String type)
    {
        if (index.putIfAbsent(key, entry) != null) throw new IllegalArgumentException("Duplicate " + type + ": " + key);
    }

    private static String normalize(String label)
    {
        return label.toLowerCase(Locale.ROOT);
    }

    public SlashCommand slashCommand(String name) { return slashByName.get(name); }
    public CommandCategory slashCategory(String name) { return slashCategories.get(name); }
    public MessageCommand prefixCommand(String label) { return prefixByAlias.get(normalize(label)); }
    public SlashArgumentsCompleter completer(String name) { return completerByName.get(name); }
    public List<SlashCommand> slashCommands() { return slashCommands; }
    public List<MessageCommand> prefixCommands() { return prefixCommands; }
    public List<SlashArgumentsCompleter> completers() { return completers; }

    private record Definitions(List<SlashCommand> slash, List<MessageCommand> prefix,
                               List<SlashArgumentsCompleter> completers, boolean prefixEnabled) { }
}
