package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.requests.restaction.interactions.ReplyCallbackAction;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.commands.base.OpenTriviaClient;
import wtf.beatrice.hidekobot.commands.base.Trivia;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.objects.commands.SlashCommand;
import wtf.beatrice.hidekobot.objects.commands.SlashCommandImpl;

import java.awt.Color;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HelpCommandTest
{
    @Test
    void listsCurrentSlashDefinitionsInSlashOnlyMode()
    {
        Trivia trivia = new Trivia(new OpenTriviaClient(), mock(ScheduledExecutorService.class), mock(DatabaseSource.class),
                id -> { }, Color.PINK);
        CommandCatalog catalog = CommandCatalog.forBot(trivia, false);
        SlashCommandInteractionEvent event = mock(SlashCommandInteractionEvent.class);
        ReplyCallbackAction reply = mock(ReplyCallbackAction.class);
        when(event.replyEmbeds(any(MessageEmbed.class))).thenReturn(reply);

        catalog.slashCommand("help").runSlashCommand(event);

        ArgumentCaptor<MessageEmbed> embed = ArgumentCaptor.forClass(MessageEmbed.class);
        verify(event).replyEmbeds(embed.capture());
        verify(reply).queue();
        String description = embed.getValue().getDescription();
        for (SlashCommand command : catalog.slashCommands())
        {
            SlashCommandData data = (SlashCommandData) command.getSlashCommandData();
            String line = "`/" + data.getName() + "` — " + data.getDescription();
            assertTrue(description.lines().anyMatch(line::equals), line);
        }
        assertFalse(description.contains("`/alias`"));
    }

    @Test
    void boundsHelpAtAWholeCommandLine()
    {
        List<SlashCommand> many = IntStream.range(0, 100).<SlashCommand>mapToObj(index -> new SlashCommandImpl() {
            @Override
            public CommandData getSlashCommandData()
            {
                return Commands.slash("command" + index, "x".repeat(100));
            }
        }).toList();

        String description = HelpCommand.describe(many);

        assertDoesNotThrow(() -> new EmbedBuilder().setDescription(description).build());
        assertTrue(description.endsWith("\n…"));
        assertTrue(description.lines().filter(line -> line.startsWith("`/"))
                .allMatch(line -> line.endsWith("x".repeat(100))));
    }
}
