package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.entities.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import wtf.beatrice.hidekobot.objects.MessageResponse;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DiceRollTest
{
    @Test
    void preservesTheDocumentedSyntaxAndDefaultsToOneSixSidedDie()
    {
        User user = mock(User.class);
        when(user.getEffectiveName()).thenReturn("Player display name");
        ArrayList<Integer> sizes = new ArrayList<>();
        MessageResponse result = DiceRoll.buildResponse(user, new String[]{"d8", "2", "d12", "d5", "3"}, sides -> {
            sizes.add(sides);
            return sides;
        });
        assertEquals(List.of(8, 8, 12, 5, 5, 5), sizes);
        assertEquals("6 rolls: 43", result.embed().getFields().getLast().getValue());
        assertEquals("Player display name", result.embed().getAuthor().getName());
        MessageResponse standard = DiceRoll.buildResponse(user, new String[0], sides -> sides);
        assertEquals("1 roll: 6", standard.embed().getFields().getLast().getValue());
    }

    @Test
    void capsTheTotalEvenWhenTheLastGroupHasAnImplicitSingleRoll()
    {
        User user = mock(User.class);
        when(user.getEffectiveName()).thenReturn("player");
        MessageResponse accepted = DiceRoll.buildResponse(user, new String[]{"d1", "100", "100"}, sides -> 1);
        assertEquals("200 rolls: 200", accepted.embed().getFields().getLast().getValue());
        for (String last : List.of("1", "d2"))
        {
            MessageResponse rejected = DiceRoll.buildResponse(user, new String[]{"d1", "100", "100", last},
                    sides -> fail("Rolls should not begin when the total exceeds 200"));
            assertEquals("Too many total rolls!", rejected.content());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "d0", "101", "d10001", "9999999999999999999999", "d9999999999999999999999"})
    void reportsInvalidNumbersWithoutRolling(String argument)
    {
        MessageResponse reply = DiceRoll.buildResponse(mock(User.class), new String[]{argument},
                sides -> fail("Invalid arguments must be rejected before rolling"));
        assertNotNull(reply.content());
        assertNull(reply.embed());
    }
}
