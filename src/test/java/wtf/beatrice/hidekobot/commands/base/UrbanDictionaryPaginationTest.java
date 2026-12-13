package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.entities.User;
import org.junit.jupiter.api.Test;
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
        var single = UrbanDictionary.render(new Results("Term", List.of(entry)), user, 0);
        assertTrue(single.buttons().getButtons().getFirst().isDisabled());
        assertTrue(single.buttons().getButtons().get(1).isDisabled());
    }
}
