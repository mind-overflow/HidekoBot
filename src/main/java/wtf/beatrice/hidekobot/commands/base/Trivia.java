package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.objects.MessageResponse;
import wtf.beatrice.hidekobot.objects.comparators.TriviaCategoryComparator;
import wtf.beatrice.hidekobot.objects.fun.TriviaCategory;
import wtf.beatrice.hidekobot.objects.fun.TriviaQuestion;
import wtf.beatrice.hidekobot.objects.fun.TriviaSession;
import wtf.beatrice.hidekobot.runnables.TriviaTask;
import wtf.beatrice.hidekobot.util.CommandUtil;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class Trivia
{

    private Trivia()
    {
        throw new IllegalStateException("Utility class");
    }

    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger(Trivia.class);
    private static final OpenTriviaClient CLIENT = new OpenTriviaClient();

    private static final ConcurrentMap<String, TriviaSession> SESSIONS = new ConcurrentHashMap<>();

    public static boolean isRunning(String channelId)
    {
        return SESSIONS.containsKey(channelId);
    }

    public static void endSession(String channelId, TriviaSession session)
    {
        session.closeRound();
        SESSIONS.remove(channelId, session);
    }

    public static String getNoDMsError()
    {
        return "\uD83D\uDE22 Sorry! Trivia doesn't work in DMs.";
    }

    public static String getChannelAccessError()
    {
        return "I need access to this text channel to post trivia questions.";
    }

    public static String getTriviaAlreadyRunningError()
    {
        // todo nicer looking
        return "Trivia is already running here!";
    }

    public static MessageResponse generateMainScreen()
    {
        List<TriviaCategory> categories;
        try
        {
            categories = CLIENT.categories();
        } catch (OpenTriviaClient.Failure e)
        {
            LOGGER.warn("Could not load trivia categories ({})", e.reason());
            return new MessageResponse("Couldn't load trivia categories. Please try again later.", null);
        }
        return categoryScreen(categories);
    }

    static MessageResponse categoryScreen(List<TriviaCategory> categories)
    {
        if (categories.isEmpty()) return new MessageResponse("No trivia categories are available right now.", null);

        EmbedBuilder embedBuilder = new EmbedBuilder();
        embedBuilder.setColor(Cache.getBotColor());
        embedBuilder.setTitle("\uD83C\uDFB2 Trivia");
        embedBuilder.addField("\uD83D\uDCD6 Begin here",
                "Select a category from the dropdown menu to start a match!",
                false);
        embedBuilder.addField("❓ How to play",
                "A new question gets posted every few seconds." +
                        "\nIf you get it right, you earn points!" +
                        "\nIf you choose a wrong answer, you lose points." +
                        "\nIf you are unsure, you can wait without answering and your score won't change!",
                false);

        StringSelectMenu.Builder menuBuilder = StringSelectMenu.create("trivia_categories");

        for (TriviaCategory category : categories.stream().sorted(new TriviaCategoryComparator()).limit(25).toList())
        {
            String name = category.categoryName();
            int id = category.categoryId();
            menuBuilder.addOption(name, String.valueOf(id));
        }

        return new MessageResponse(null, embedBuilder.build(), ActionRow.of(menuBuilder.build()));
    }

    public static void handleAnswer(ButtonInteractionEvent event, AnswerType answerType)
    {
        var user = event.getUser();
        String channelId = event.getChannelId();
        TriviaSession session = channelId == null ? null : SESSIONS.get(channelId);
        TriviaSession.Answer answer = session == null ? TriviaSession.Answer.INACTIVE
                : session.answer(event.getMessageId(), user, answerType == AnswerType.CORRECT);
        switch (answer)
        {
            case CORRECT -> event.reply(user.getAsMention() + " got it right! 🥳 (**+3**)").queue();
            case WRONG -> event.reply("❌ " + user.getAsMention() + ", that's not the right answer! (**-1**)").queue();
            case INACTIVE -> event.reply("That trivia question is no longer active.").setEphemeral(true).queue();
            case ALREADY_ANSWERED -> event.reply("You already answered this question!").setEphemeral(true).queue();
        }
    }

    public static void handleMenuSelection(StringSelectInteractionEvent event)
    {
        // check if the user interacting is the same one who ran the command
        if (!(Cache.getDatabaseSource().isUserTrackedFor(event.getUser().getId(), event.getMessageId())))
        {
            event.reply("❌ You did not run this command!").setEphemeral(true).queue();
            return;
        }

        List<SelectOption> selected = event.getSelectedOptions();
        if (selected.isEmpty())
        {
            event.reply("Choose a trivia category first.").setEphemeral(true).queue();
            return;
        }
        SelectOption option = selected.getFirst();
        TriviaCategory category;
        try
        {
            category = new TriviaCategory(option.getLabel(), Integer.parseInt(option.getValue()));
        } catch (NumberFormatException e)
        {
            event.reply("That trivia category is no longer available.").setEphemeral(true).queue();
            return;
        }
        if (!(event.getChannel() instanceof TextChannel channel) || channel.isDetached() || channel.isObfuscated())
        {
            event.reply(getChannelAccessError()).setEphemeral(true).queue();
            return;
        }
        String channelId = channel.getId();
        TriviaSession session = new TriviaSession();
        if (SESSIONS.putIfAbsent(channelId, session) != null)
        {
            event.reply(getTriviaAlreadyRunningError()).setEphemeral(true).queue();
            return;
        }

        try
        {
            event.reply("Starting new Trivia session!").queue();
            List<TriviaQuestion> questions = CLIENT.questions(category.categoryId());
            CommandUtil.disableExpired(event.getMessageId());
            new TriviaTask(event.getUser(), channel, category, questions, session).scheduleNext(0);
        } catch (OpenTriviaClient.Failure e)
        {
            endSession(channelId, session);
            String error = switch (e.reason())
            {
                case RATE_LIMITED -> "Trivia is receiving too many requests. Try again in a moment.";
                case NO_QUESTIONS -> "There aren't enough questions in this category. Try another one.";
                case UNAVAILABLE -> "Couldn't start trivia. Please try again later.";
            };
            event.getHook().editOriginal(error).queue();
        } catch (RuntimeException e)
        {
            endSession(channelId, session);
            LOGGER.warn("Could not start trivia in channel {} ({})", channelId, e.getClass().getSimpleName());
            event.getHook().editOriginal("Couldn't start trivia. Please try again later.").queue();
        }
    }

    public enum AnswerType
    {
        CORRECT, WRONG
    }

}
