package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.interactions.InteractionHook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.objects.MessageResponse;
import wtf.beatrice.hidekobot.objects.comparators.TriviaCategoryComparator;
import wtf.beatrice.hidekobot.objects.fun.TriviaCategory;
import wtf.beatrice.hidekobot.objects.fun.TriviaQuestion;
import wtf.beatrice.hidekobot.objects.fun.TriviaSession;
import wtf.beatrice.hidekobot.runnables.TriviaTask;

import java.awt.Color;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class Trivia
{
    private static final Logger LOGGER = LoggerFactory.getLogger(Trivia.class);
    private final OpenTriviaClient client;
    private final ScheduledExecutorService timer;
    private final DatabaseSource messages;
    private final Consumer<String> expireButtons;
    private final Color color;
    private final ConcurrentMap<String, TriviaSession> sessions = new ConcurrentHashMap<>();

    public Trivia(OpenTriviaClient client, ScheduledExecutorService timer, DatabaseSource messages,
                  Consumer<String> expireButtons, Color color)
    {
        this.client = Objects.requireNonNull(client);
        this.timer = Objects.requireNonNull(timer);
        this.messages = Objects.requireNonNull(messages);
        this.expireButtons = Objects.requireNonNull(expireButtons);
        this.color = Objects.requireNonNull(color);
    }

    public boolean isRunning(String channelId)
    {
        return sessions.containsKey(channelId);
    }

    private void endSession(String channelId, TriviaSession session)
    {
        session.closeRound();
        sessions.remove(channelId, session);
    }

    public void trackMessage(Message message, User author)
    {
        messages.trackInteraction(message, author);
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

    public MessageResponse generateMainScreen()
    {
        List<TriviaCategory> categories;
        try
        {
            categories = client.categories();
        } catch (OpenTriviaClient.Failure e)
        {
            LOGGER.warn("Could not load trivia categories ({})", e.reason());
            return new MessageResponse("Couldn't load trivia categories. Please try again later.", null);
        }
        return categoryScreen(categories, color);
    }

    static MessageResponse categoryScreen(List<TriviaCategory> categories, Color color)
    {
        if (categories.isEmpty()) return new MessageResponse("No trivia categories are available right now.", null);

        EmbedBuilder embedBuilder = new EmbedBuilder();
        embedBuilder.setColor(color);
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

    public void handleAnswer(ButtonInteractionEvent event, AnswerType answerType)
    {
        var user = event.getUser();
        String channelId = event.getChannelId();
        TriviaSession session = channelId == null ? null : sessions.get(channelId);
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

    public void handleMenuSelection(StringSelectInteractionEvent event, InteractionHook hook)
    {
        User author = event.getUser();
        switch (messages.checkInteractionAccess(author.getId(), event.getMessageId()))
        {
            case NOT_OWNER -> {
                hook.sendMessage("❌ You did not run this command!").setEphemeral(true).queue();
                return;
            }
            case EXPIRED -> {
                hook.sendMessage("This trivia menu has expired. Run the command again.").setEphemeral(true).queue();
                return;
            }
            case ALLOWED -> { }
        }

        List<SelectOption> selected = event.getSelectedOptions();
        if (selected.isEmpty())
        {
            hook.sendMessage("Choose a trivia category first.").setEphemeral(true).queue();
            return;
        }
        SelectOption option = selected.getFirst();
        TriviaCategory category;
        try
        {
            category = new TriviaCategory(option.getLabel(), Integer.parseInt(option.getValue()));
        } catch (NumberFormatException e)
        {
            hook.sendMessage("That trivia category is no longer available.").setEphemeral(true).queue();
            return;
        }
        if (!(event.getChannel() instanceof TextChannel channel) || channel.isDetached() || channel.isObfuscated())
        {
            hook.sendMessage(getChannelAccessError()).setEphemeral(true).queue();
            return;
        }
        String channelId = channel.getId();
        TriviaSession session = new TriviaSession();
        if (sessions.putIfAbsent(channelId, session) != null)
        {
            hook.sendMessage(getTriviaAlreadyRunningError()).setEphemeral(true).queue();
            return;
        }

        try
        {
            Message announcement = hook.sendMessage("Starting new Trivia session!").timeout(10, TimeUnit.SECONDS).complete();
            List<TriviaQuestion> questions;
            try
            {
                questions = client.questions(category.categoryId()).stream()
                        .filter(question -> question.question().length() <= MessageEmbed.VALUE_MAX_LENGTH)
                        .toList();
            } catch (OpenTriviaClient.Failure e)
            {
                endSession(channelId, session);
                String error = switch (e.reason())
                {
                    case RATE_LIMITED -> "Trivia is receiving too many requests. Try again in a moment.";
                    case NO_QUESTIONS -> "There aren't enough questions in this category. Try another one.";
                    case UNAVAILABLE -> "Couldn't start trivia. Please try again later.";
                };
                hook.editMessageById(announcement.getId(), error).queue();
                return;
            }
            if (questions.isEmpty())
            {
                endSession(channelId, session);
                hook.editMessageById(announcement.getId(), "No questions fit in Discord for this category. Try another one.").queue();
                return;
            }
            expireButtons.accept(event.getMessageId());
            new TriviaTask(channel, category, questions, session, timer, color,
                    message -> trackMessage(message, author), expireButtons, () -> endSession(channelId, session)).scheduleNext(0);
        } catch (RuntimeException e)
        {
            endSession(channelId, session);
            throw e;
        }
    }

    public enum AnswerType
    {
        CORRECT, WRONG
    }

}
