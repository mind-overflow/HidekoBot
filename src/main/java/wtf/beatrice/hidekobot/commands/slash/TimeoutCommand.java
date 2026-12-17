package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.jetbrains.annotations.NotNull;
import wtf.beatrice.hidekobot.commands.base.ModerationPolicy;
import wtf.beatrice.hidekobot.commands.base.UserPunishment;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.SlashCommandImpl;

import static wtf.beatrice.hidekobot.commands.base.UserPunishment.PunishmentType.TIMEOUT;

public class TimeoutCommand extends SlashCommandImpl
{
    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.MODERATION;
    }

    @Override
    public CommandData getSlashCommandData()
    {

        return ModerationPolicy.restrict(Commands.slash("timeout", "Timeout someone in the guild.")
                .addOption(OptionType.USER, "target",
                        "The member user to time out.",
                        true,
                        false)
                .addOption(OptionType.STRING, "duration",
                        "The duration of the timeout.",
                        true,
                        false)
                .addOption(OptionType.STRING, "reason",
                        "The reason for the punishment.",
                        false), TIMEOUT.permission());
    }

    @Override
    public void runSlashCommand(@NotNull SlashCommandInteractionEvent event)
    {
        UserPunishment.handle(event, TIMEOUT);
    }
}
