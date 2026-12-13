package wtf.beatrice.hidekobot.commands.slash;

import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.requests.restaction.interactions.ReplyCallbackAction;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.commands.base.HelpOverview;
import wtf.beatrice.hidekobot.commands.base.OpenTriviaClient;
import wtf.beatrice.hidekobot.commands.base.Trivia;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.objects.commands.CommandCategory;

import java.awt.Color;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HelpCommandTest
{
    @Test
    void slashOnlyHelpUsesThePrefixLayoutAndListsSlashCommandsByCategory()
    {
        CommandCatalog slashOnly = catalog(false);
        MessageEmbed slash = slashHelp(slashOnly);
        MessageEmbed prefix = prefixHelp(catalog(true));

        assertEquals("Bot Help", slash.getTitle());
        assertEquals(prefix.getTitle(), slash.getTitle());
        List<MessageEmbed.Field> slashFields = slash.getFields();
        List<MessageEmbed.Field> prefixFields = prefix.getFields();
        assertEquals(prefixFields.stream().map(MessageEmbed.Field::getName).toList(),
                slashFields.stream().map(MessageEmbed.Field::getName).toList());
        assertTrue(prefixFields.getFirst().getValue().contains("help [command]"));
        assertFalse(slashFields.getFirst().getValue().contains("help [command]"));
        assertEquals("`/ban`, `/clear`, `/die`, `/invite`, `/kick`, `/timeout`", slashFields.get(1).getValue());
        assertEquals("`/8ball`, `/coinflip`, `/diceroll`, `/lovecalc`, `/trivia`, `/urban`", slashFields.get(2).getValue());
        assertEquals("`/avatar`, `/banner`, `/botinfo`, `/help`, `/ping`, `/say`", slashFields.get(3).getValue());
        assertEquals("`ban`, `clear`, `invite`, `kick`, `timeout`", prefixFields.get(1).getValue());
        assertEquals("`8ball`, `coinflip`, `diceroll`, `hi`, `lovecalc`, `trivia`, `urban`", prefixFields.get(2).getValue());
        assertEquals("`alias`, `avatar`, `banner`, `botinfo`, `help`, `say`", prefixFields.get(3).getValue());
    }

    @Test
    void prefixHelpStillExplainsAnIndividualCommandByAlias()
    {
        MessageEmbed detail = prefixHelp(catalog(true), "flip");
        assertTrue(detail.getTitle().contains("Coinflip"));
        assertEquals(List.of("Description", "Usage", "Aliases", "Permissions"),
                detail.getFields().stream().map(MessageEmbed.Field::getName).toList());
        assertTrue(detail.getFields().get(1).getValue().contains("hideko coinflip"));
    }

    @Test
    void longCategoriesSplitWithoutDroppingOrBreakingCommandNames()
    {
        List<String> names = IntStream.range(0, 100).mapToObj(index -> "/command" + index + "x".repeat(20)).toList();
        List<HelpOverview.Entry> entries = names.stream().map(name -> new HelpOverview.Entry(CommandCategory.TOOLS, name)).toList();
        MessageEmbed overview = HelpOverview.render("Type `/` to find commands.", entries);
        List<MessageEmbed.Field> categoryFields = overview.getFields().subList(1, overview.getFields().size());
        assertTrue(categoryFields.size() > 1);
        assertEquals(names.stream().map(name -> "`" + name + "`").toList(), categoryFields.stream()
                .flatMap(field -> Arrays.stream(field.getValue().split(", "))).toList());
    }

    private static CommandCatalog catalog(boolean prefixEnabled)
    {
        Trivia trivia = new Trivia(new OpenTriviaClient(), mock(ScheduledExecutorService.class), mock(DatabaseSource.class),
                id -> { }, Color.PINK);
        return CommandCatalog.forBot(trivia, prefixEnabled);
    }

    private static MessageEmbed slashHelp(CommandCatalog catalog)
    {
        SlashCommandInteractionEvent event = mock(SlashCommandInteractionEvent.class);
        ReplyCallbackAction reply = mock(ReplyCallbackAction.class);
        when(event.replyEmbeds(any(MessageEmbed.class))).thenReturn(reply);
        catalog.slashCommand("help").runSlashCommand(event);
        ArgumentCaptor<MessageEmbed> embed = ArgumentCaptor.forClass(MessageEmbed.class);
        verify(event).replyEmbeds(embed.capture());
        verify(reply).queue();
        return embed.getValue();
    }

    private static MessageEmbed prefixHelp(CommandCatalog catalog, String... args)
    {
        MessageReceivedEvent event = mock(MessageReceivedEvent.class);
        Message message = mock(Message.class);
        MessageCreateAction reply = mock(MessageCreateAction.class);
        when(event.getMessage()).thenReturn(message);
        when(message.replyEmbeds(any(MessageEmbed.class))).thenReturn(reply);
        catalog.prefixCommand("help").runCommand(event, "help", args);
        ArgumentCaptor<MessageEmbed> embed = ArgumentCaptor.forClass(MessageEmbed.class);
        verify(message).replyEmbeds(embed.capture());
        verify(reply).queue();
        return embed.getValue();
    }
}
