package wtf.beatrice.hidekobot.listeners;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import wtf.beatrice.hidekobot.commands.message.DiceRollCommand;
import wtf.beatrice.hidekobot.util.CommandExecutor;

import static org.junit.jupiter.api.Assertions.*;

class PrefixCommandsTest
{
    @Test
    void parsesCaseInsensitivelyAndPreservesRawText()
    {
        var invocation = PrefixCommandParser.parse("HdE\tSaY  first  line\nSecond line!");
        assertEquals("say", invocation.label());
        assertArrayEquals(new String[]{"first  line\nSecond line!"}, invocation.arguments(true));
        assertArrayEquals(new String[]{"first", "line", "Second", "line!"}, invocation.arguments(false));
    }

    @Test
    void barePrefixIsRecognizedAndDoesNotHaveArguments()
    {
        var invocation = PrefixCommandParser.parse("Hideko  ");
        assertEquals("", invocation.label());
        assertArrayEquals(new String[0], invocation.arguments(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"hidekobot help", "hideko-help", "hey hideko help", "hde_roll"})
    void ignoresMessagesWithoutAStandaloneLeadingPrefix(String message)
    {
        assertNull(PrefixCommandParser.parse(message));
    }

    @Test
    void resolvesRealAliasesToOneCommand()
    {
        CommandExecutor executor = new CommandExecutor(1);
        try
        {
            var registry = new MessageCommandListener(executor);
            var dice = new DiceRollCommand();
            registry.registerCommand(dice);
            assertSame(dice, registry.getRegisteredCommand("ROLL"));
            assertSame(dice, registry.getRegisteredCommand("droll"));
            assertSame(dice, registry.getRegisteredCommand("diceroll"));
            assertEquals(1, registry.getRegisteredCommands().size());
        } finally
        {
            executor.stop();
        }
    }
}
