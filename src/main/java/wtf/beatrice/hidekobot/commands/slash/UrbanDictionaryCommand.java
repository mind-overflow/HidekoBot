package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.jetbrains.annotations.NotNull;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionary;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionary.PageView;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.SlashCommandImpl;

import java.util.function.Function;

public class UrbanDictionaryCommand extends SlashCommandImpl
{
    private final Function<String, UrbanDictionarySearch.Outcome> lookup;

    public UrbanDictionaryCommand()
    {
        this(new UrbanDictionarySearch()::lookup);
    }

    UrbanDictionaryCommand(Function<String, UrbanDictionarySearch.Outcome> lookup)
    {
        this.lookup = lookup;
    }

    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.FUN;
    }

    @Override
    public CommandData getSlashCommandData()
    {
        return Commands.slash(UrbanDictionary.getCommandLabels().getFirst(), "Look up a term on Urban Dictionary.")
                .addOption(OptionType.STRING, "term", "The term to look up", true);
    }

    @Override
    public void runSlashCommand(@NotNull SlashCommandInteractionEvent event)
    {
        String term = UrbanDictionarySearch.normalizeTerm(event.getOption("term", OptionMapping::getAsString));
        if (term.isEmpty())
        {
            event.reply(UrbanDictionary.getNoArgsError()).setEphemeral(true).queue();
            return;
        }

        event.deferReply().queue();
        switch (lookup.apply(term))
        {
            case UrbanDictionarySearch.Failure failure -> event.getHook().editOriginal(UrbanDictionary.getSearchError(failure)).queue();
            case UrbanDictionarySearch.Results results -> {
                PageView page = UrbanDictionary.render(results, event.getUser(), 0);
                event.getHook().editOriginalEmbeds(page.embed()).setComponents(page.buttons()).queue(message ->
                        UrbanDictionary.track(message, event.getUser(), results));
            }
        }
    }
}
