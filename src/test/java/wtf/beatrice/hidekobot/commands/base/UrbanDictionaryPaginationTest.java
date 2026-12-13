package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.entities.User;
import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionary.Navigation;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionarySearch.Results;
import wtf.beatrice.hidekobot.objects.fun.UrbanDefinition;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UrbanDictionaryPaginationTest
{
    @Test
    void rendersTheCorrectButtonsAtBothEndsAndForASinglePage()
    {
        var user = mock(User.class);
        when(user.getEffectiveName()).thenReturn("reader");
        var entry = new UrbanDefinition("Meaning", "", "Unknown", "");
        var results = new Results("Term", List.of(entry, entry));
        var first = UrbanDictionary.render(results, user, 0).buttons().getButtons();
        var last = UrbanDictionary.render(results, user, 1).buttons().getButtons();
        assertTrue(first.getFirst().isDisabled());
        assertFalse(first.get(1).isDisabled());
        assertFalse(last.getFirst().isDisabled());
        assertTrue(last.get(1).isDisabled());
        var next = Navigation.parse(first.get(1).getCustomId());
        assertEquals(1, next.offset());
        assertTrue(next.matches(0));
        assertFalse(next.matches(1));
        var back = Navigation.parse(last.getFirst().getCustomId());
        assertEquals(-1, back.offset());
        assertTrue(back.matches(1));
        assertFalse(back.matches(0));
        var single = UrbanDictionary.render(new Results("Term", List.of(entry)), user, 0);
        assertTrue(single.buttons().getButtons().getFirst().isDisabled());
        assertTrue(single.buttons().getButtons().get(1).isDisabled());
    }
}
