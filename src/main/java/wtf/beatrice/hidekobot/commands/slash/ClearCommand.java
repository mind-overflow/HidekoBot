package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import org.jetbrains.annotations.NotNull;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.commands.base.ClearChat;
import wtf.beatrice.hidekobot.commands.base.ModerationPolicy;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;
import wtf.beatrice.hidekobot.objects.commands.SlashCommandImpl;

public class ClearCommand extends SlashCommandImpl
{
    @Override
    public CommandCategory getCategory()
    {
        return CommandCategory.MODERATION;
    }

    @Override
    public CommandData getSlashCommandData()
    {
        return ModerationPolicy.restrict(Commands.slash(ClearChat.getLabel(), ClearChat.getDescription())
                .addOptions(new OptionData(OptionType.INTEGER, "amount", "The amount of recent messages to delete.")
                        .setRequiredRange(1, ClearChat.MAX_AMOUNT)), ClearChat.getPermission());
    }

    @Override
    public void runSlashCommand(@NotNull SlashCommandInteractionEvent event)
    {
        if (!(event.getChannel() instanceof TextChannel channel))
        {
            event.reply("I can only clear messages in a server text channel.").setEphemeral(true).queue();
            return;
        }
        String error = ModerationPolicy.check(event.getMember(), channel, ClearChat.getPermission(),
                Permission.VIEW_CHANNEL, Permission.MESSAGE_HISTORY, Permission.MESSAGE_MANAGE);
        long amount = event.getOption("amount", 1L, OptionMapping::getAsLong);
        if (error == null) error = ClearChat.checkDeleteAmount(amount);
        if (error != null)
        {
            event.reply(error).setEphemeral(true).queue();
            return;
        }

        event.deferReply().queue();
        ClearChat.Result result = ClearChat.delete((int) amount, event.getIdLong(), channel);
        event.getHook().editOriginal(result.summary()).setComponents(ActionRow.of(ClearChat.getDismissButton())).queue(message -> {
            Cache.getDatabaseSource().trackInteraction(message, event.getUser());
        });
    }
}
