package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.User;
import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionary.Navigation;
import wtf.beatrice.hidekobot.commands.base.UrbanDictionary.PageView;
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
        User user = mock(User.class);
        when(user.getEffectiveName()).thenReturn("reader");
        UrbanDefinition entry = new UrbanDefinition("Meaning", "", "Unknown", "");
        Results results = new Results("Term", List.of(entry, entry));
        List<Button> first = UrbanDictionary.render(results, user, 0).buttons().getButtons();
        List<Button> last = UrbanDictionary.render(results, user, 1).buttons().getButtons();
        assertTrue(first.getFirst().isDisabled());
        assertFalse(first.get(1).isDisabled());
        assertFalse(last.getFirst().isDisabled());
        assertTrue(last.get(1).isDisabled());
        Navigation next = Navigation.parse(first.get(1).getCustomId());
        assertEquals(1, next.offset());
        assertTrue(next.matches(0));
        assertFalse(next.matches(1));
        Navigation back = Navigation.parse(last.getFirst().getCustomId());
        assertEquals(-1, back.offset());
        assertTrue(back.matches(1));
        assertFalse(back.matches(0));
        PageView single = UrbanDictionary.render(new Results("Term", List.of(entry)), user, 0);
        assertTrue(single.buttons().getButtons().getFirst().isDisabled());
        assertTrue(single.buttons().getButtons().get(1).isDisabled());
    }
}
