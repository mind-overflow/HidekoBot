package wtf.beatrice.hidekobot.commands.completer;

import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.interactions.AutoCompleteQuery;
import net.dv8tion.jda.api.interactions.commands.Command;
import org.jetbrains.annotations.NotNull;
import wtf.beatrice.hidekobot.commands.base.ProfileImage;
import wtf.beatrice.hidekobot.objects.commands.SlashArgumentsCompleterImpl;
import wtf.beatrice.hidekobot.objects.commands.SlashCommand;

import java.util.ArrayList;
import java.util.List;

public class ProfileImageCommandCompleter extends SlashArgumentsCompleterImpl
{

    public ProfileImageCommandCompleter(SlashCommand parentCommand)
    {
        super(parentCommand);
    }

    @Override
    public void runCompletion(@NotNull CommandAutoCompleteInteractionEvent event)
    {
        AutoCompleteQuery focused = event.getFocusedOption();
        if (!focused.getName().equals("size")) return;

        String input = focused.getValue();
        List<Command.Choice> options = new ArrayList<>();
        for (int size : ProfileImage.SUPPORTED_SIZES)
        {
            String label = Integer.toString(size);
            if (label.startsWith(input)) options.add(new Command.Choice(label, size));
        }
        event.replyChoices(options).queue();
    }
}
