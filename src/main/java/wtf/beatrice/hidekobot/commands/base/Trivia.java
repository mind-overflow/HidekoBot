package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import org.apache.commons.text.StringEscapeUtils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.objects.MessageResponse;
import wtf.beatrice.hidekobot.objects.comparators.TriviaCategoryComparator;
import wtf.beatrice.hidekobot.objects.fun.TriviaCategory;
import wtf.beatrice.hidekobot.objects.fun.TriviaQuestion;
import wtf.beatrice.hidekobot.objects.fun.TriviaSession;
import wtf.beatrice.hidekobot.runnables.TriviaTask;
import wtf.beatrice.hidekobot.util.CommandUtil;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.stream.Collectors;

public class Trivia
{

    private Trivia()
    {
        throw new IllegalStateException("Utility class");
    }

    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger(Trivia.class);
    private static final String TRIVIA_API_LINK = "https://opentdb.com/api.php?amount=10&type=multiple&category=";
    private static final String TRIVIA_API_CATEGORIES_LINK = "https://opentdb.com/api_category.php";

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
            categories = parseCategories(fetchJson(TRIVIA_API_CATEGORIES_LINK));
        } catch (IOException | JSONException e)
        {
            LOGGER.warn("Could not load trivia categories ({})", e.getClass().getSimpleName());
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

    private static JSONObject fetchJson(String link) throws IOException
    {
        var connection = URI.create(link).toURL().openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        try (var reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8)))
        {
            JSONObject payload = new JSONObject(reader.lines().collect(Collectors.joining("\n")));
            if (payload.optInt("response_code", 0) != 0) throw new IOException("Trivia provider rejected the request");
            return payload;
        } catch (java.io.UncheckedIOException e)
        {
            throw e.getCause();
        }
    }

    public static List<TriviaQuestion> parseQuestions(JSONObject jsonObject)
    {
        List<TriviaQuestion> questions = new ArrayList<>();

        JSONArray results = jsonObject.getJSONArray("results");

        for (Object currentQuestionGeneric : results)
        {
            JSONObject questionJson = (JSONObject) currentQuestionGeneric;
            String question = StringEscapeUtils.unescapeHtml4(questionJson.getString("question"));
            String correctAnswer = StringEscapeUtils.unescapeHtml4(questionJson.getString("correct_answer"));

            List<String> incorrectAnswersList = new ArrayList<>();

            JSONArray incorrectAnswers = questionJson.getJSONArray("incorrect_answers");
            for (Object incorrectAnswerGeneric : incorrectAnswers)
            {
                String incorrectAnswer = (String) incorrectAnswerGeneric;
                incorrectAnswersList.add(StringEscapeUtils.unescapeHtml4(incorrectAnswer));
            }

            TriviaQuestion triviaQuestion = new TriviaQuestion(question, correctAnswer, incorrectAnswersList);
            questions.add(triviaQuestion);
        }

        return questions;
    }

    public static List<TriviaCategory> parseCategories(JSONObject jsonObject)
    {
        List<TriviaCategory> categories = new ArrayList<>();
        JSONArray categoriesArray = jsonObject.getJSONArray("trivia_categories");
        for (Object categoryObject : categoriesArray)
        {
            JSONObject categoryJson = (JSONObject) categoryObject;

            String name = categoryJson.getString("name");
            int id = categoryJson.getInt("id");

            categories.add(new TriviaCategory(name, id));
        }

        return categories;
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
        TriviaCategory category = new TriviaCategory(option.getLabel(), Integer.parseInt(option.getValue()));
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
            CommandUtil.disableExpired(event.getMessageId());
            List<TriviaQuestion> questions = parseQuestions(fetchJson(TRIVIA_API_LINK + category.categoryId()));
            if (questions.isEmpty()) throw new IOException("No trivia questions returned");
            new TriviaTask(event.getUser(), channel, category, questions, session).scheduleNext(0);
        } catch (IOException | RuntimeException e)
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
