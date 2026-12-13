package wtf.beatrice.hidekobot.commands;

import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.commands.completer.ProfileImageCommandCompleter;
import wtf.beatrice.hidekobot.commands.message.DiceRollCommand;
import wtf.beatrice.hidekobot.commands.slash.AvatarCommand;
import wtf.beatrice.hidekobot.commands.slash.PingCommand;
import wtf.beatrice.hidekobot.objects.commands.MessageCommand;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommandCatalogTest
{
    @Test
    void snapshotsCommandListsAndResolvesCaseInsensitivePrefixAliases()
    {
        DiceRollCommand dice = new DiceRollCommand();
        ArrayList<MessageCommand> prefix = new ArrayList<>(List.of(dice));
        CommandCatalog catalog = new CommandCatalog(List.of(), prefix, List.of());
        prefix.clear();

        assertSame(dice, catalog.prefixCommand("ROLL"));
        assertSame(dice, catalog.prefixCommand("droll"));
        assertSame(dice, catalog.prefixCommand("diceroll"));
        assertEquals(List.of(dice), catalog.prefixCommands());
        assertThrows(UnsupportedOperationException.class, () -> catalog.prefixCommands().clear());
    }

    @Test
    void rejectsDuplicateEntriesRatherThanSilentlyReplacingThem()
    {
        MessageCommand conflicting = mock(MessageCommand.class);
        when(conflicting.getCommandLabels()).thenReturn(new LinkedList<>(List.of("other", "RoLL")));
        AvatarCommand avatar = new AvatarCommand();
        ProfileImageCommandCompleter completion = new ProfileImageCommandCompleter(avatar);

        assertThrows(IllegalArgumentException.class,
                () -> new CommandCatalog(List.of(), List.of(new DiceRollCommand(), conflicting), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new CommandCatalog(List.of(new PingCommand(), new PingCommand()), List.of(), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new CommandCatalog(List.of(avatar), List.of(), List.of(completion, completion)));
        assertThrows(IllegalArgumentException.class,
                () -> new CommandCatalog(List.of(new AvatarCommand()), List.of(), List.of(completion)));
    }
}
