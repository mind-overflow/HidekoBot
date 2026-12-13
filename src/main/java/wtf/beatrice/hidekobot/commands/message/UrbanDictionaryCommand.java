package wtf.beatrice.hidekobot.commands.message;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionary;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionary.PageView;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;

import java.util.LinkedList;
import java.util.List;
import java.util.function.Function;

public class UrbanDictionaryCommand implements MessageCommand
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
    public LinkedList<String> getCommandLabels()
    {
        return UrbanDictionary.getCommandLabels();
    }

    @Nullable
    @Override
    public List<Permission> getPermissions()
    {
        return null; //anyone can use it
    }

    @Override
    public boolean passRawArgs()
    {
        return false;
    }

    @NotNull
    @Override
    public String getDescription()
    {
        return "Look something up in the Urban Dictionary.";
    }

    @Nullable
    @Override
    public String getUsage()
    {
        return "<query>";
    }

    @NotNull
    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.FUN;
    }


    @Override
    public void runCommand(MessageReceivedEvent event, String label, String[] args)
    {
        String term = UrbanDictionarySearch.normalizeTerm(String.join(" ", args));
        if (term.isEmpty())
        {
            event.getMessage().reply(UrbanDictionary.getNoArgsError()).queue();
            return;
        }

        switch (lookup.apply(term))
        {
            case UrbanDictionarySearch.Failure failure -> event.getMessage().reply(UrbanDictionary.getSearchError(failure)).queue();
            case UrbanDictionarySearch.Results results -> {
                PageView page = UrbanDictionary.render(results, event.getAuthor(), 0);
                event.getChannel().sendMessageEmbeds(page.embed()).addComponents(page.buttons()).queue(message ->
                        UrbanDictionary.track(message, event.getAuthor(), results));
            }
        }
    }
}
