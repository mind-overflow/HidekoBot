package wtf.beatrice.hidekobot.util;

import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.commands.base.ModerationPolicy;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CommandUtilTest
{
    @Test
    void commandCollectionOrderingDoesNotTriggerUpdates()
    {
        assertFalse(CommandUtil.needsCommandSync(List.of(Commands.slash("a", "A"), Commands.slash("b", "B")),
                List.of(Commands.slash("b", "B"), Commands.slash("a", "A"))));
    }

    @Test
    void detectsChangesBeyondCommandNames()
    {
        SlashCommandData original = Commands.slash("ban", "Ban a user.").addOption(OptionType.MENTIONABLE, "target", "Target", true);
        SlashCommandData userOnly = Commands.slash("ban", "Ban a user.").addOption(OptionType.USER, "target", "Target", true);
        SlashCommandData restricted = ModerationPolicy.restrict(Commands.slash("ban", "Ban a user.")
                .addOption(OptionType.USER, "target", "Target", true), Permission.BAN_MEMBERS);
        assertTrue(CommandUtil.needsCommandSync(List.of(userOnly), List.of(original)));
        assertTrue(CommandUtil.needsCommandSync(List.of(restricted), List.of(userOnly)));
        assertEquals(InteractionContextType.GUILD, restricted.getContexts().iterator().next());
        assertEquals(Permission.BAN_MEMBERS.getRawValue(), restricted.getDefaultPermissions().getPermissionsRaw());
        assertTrue(CommandUtil.needsCommandSync(List.of(Commands.slash("ban", "New description")), List.of(original)));
        assertTrue(CommandUtil.needsCommandSync(List.of(original), List.of()));
    }
}
