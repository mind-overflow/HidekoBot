package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.objects.fun.TriviaCategory;

import java.awt.Color;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InteractiveComponentsTest
{
    @Test
    void triviaCategoryMenuCanBeSentWithAnEmbedWithoutEnablingComponentsV2()
    {
        var response = Trivia.categoryScreen(List.of(new TriviaCategory("History", 23)), Color.PINK);
        try (var data = new MessageCreateBuilder().setEmbeds(response.embed())
                .setComponents(response.components()).build())
        {
            assertFalse(data.isUsingComponentsV2());
            assertEquals(1, data.getEmbeds().size());
            var menu = data.getComponents().getFirst().asActionRow().getComponents().getFirst().asStringSelectMenu();
            assertEquals("trivia_categories", menu.getCustomId());
            assertEquals("23", menu.getOptions().getFirst().getValue());
        }
    }
}
