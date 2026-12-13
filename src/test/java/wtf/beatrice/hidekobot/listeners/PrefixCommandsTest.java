package wtf.beatrice.hidekobot.listeners;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import wtf.beatrice.hidekobot.listeners.PrefixCommandParser.Invocation;

import static org.junit.jupiter.api.Assertions.*;

class PrefixCommandsTest
{
    @Test
    void parsesCaseInsensitivelyAndPreservesRawText()
    {
        Invocation invocation = PrefixCommandParser.parse("HdE\tSaY  first  line\nSecond line!");
        assertEquals("say", invocation.label());
        assertArrayEquals(new String[]{"first  line\nSecond line!"}, invocation.arguments(true));
        assertArrayEquals(new String[]{"first", "line", "Second", "line!"}, invocation.arguments(false));
    }

    @Test
    void barePrefixIsRecognizedAndDoesNotHaveArguments()
    {
        Invocation invocation = PrefixCommandParser.parse("Hideko  ");
        assertEquals("", invocation.label());
        assertArrayEquals(new String[0], invocation.arguments(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"hidekobot help", "hideko-help", "hey hideko help", "hde_roll"})
    void ignoresMessagesWithoutAStandaloneLeadingPrefix(String message)
    {
        assertNull(PrefixCommandParser.parse(message));
    }
}
