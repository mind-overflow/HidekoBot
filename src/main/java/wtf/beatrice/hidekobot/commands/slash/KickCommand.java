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

import static wtf.beatrice.hidekobot.commands.base.UserPunishment.PunishmentType.KICK;

public class KickCommand extends SlashCommandImpl
{
    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.MODERATION;
    }

    @Override
    public CommandData getSlashCommandData()
    {

        return ModerationPolicy.restrict(Commands.slash("kick", "Kick someone from the guild.")
                .addOption(OptionType.USER, "target",
                        "The member user to kick.",
                        true,
                        false)
                .addOption(OptionType.STRING, "reason",
                        "The reason for the punishment.",
                        false), KICK.permission());
    }

    @Override
    public void runSlashCommand(@NotNull SlashCommandInteractionEvent event)
    {
        UserPunishment.handle(event, KICK);
    }
}
