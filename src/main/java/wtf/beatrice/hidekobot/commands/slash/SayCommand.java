package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.jetbrains.annotations.NotNull;
import wtf.beatrice.hidekobot.commands.base.ModerationPolicy;
import wtf.beatrice.hidekobot.commands.base.Say;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.SlashCommandImpl;

import java.util.List;

public class SayCommand extends SlashCommandImpl
{
    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.TOOLS;
    }

    @Override
    public CommandData getSlashCommandData()
    {
        return ModerationPolicy.restrict(Commands.slash("say", "Make the bot say something.")
                .addOption(OptionType.STRING, "text", "The message to send.", true), Say.getPermission());
    }

    @Override
    public void runSlashCommand(@NotNull SlashCommandInteractionEvent event)
    {
        String denied = Say.check(event.getMember(), event.getChannel());
        if (denied != null)
        {
            event.reply(denied).setEphemeral(true).queue();
            return;
        }
        String text = event.getOption("text", "", OptionMapping::getAsString);
        if (text.isBlank() || text.length() > 2000)
        {
            event.reply("Enter a message between 1 and 2000 characters.").setEphemeral(true).queue();
            return;
        }

        event.deferReply(true).queue();
        event.getChannel().sendMessage(text).setAllowedMentions(List.of()).queue(
                message -> event.getHook().editOriginal("Message sent! ✨").queue(),
                error -> event.getHook().editOriginal("I couldn't send that message.").queue());
    }
}
