package wtf.beatrice.hidekobot.runnables;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.commands.base.Trivia;
import wtf.beatrice.hidekobot.objects.comparators.TriviaScoreComparator;
import wtf.beatrice.hidekobot.objects.fun.TriviaCategory;
import wtf.beatrice.hidekobot.objects.fun.TriviaQuestion;
import wtf.beatrice.hidekobot.objects.fun.TriviaScore;
import wtf.beatrice.hidekobot.objects.fun.TriviaSession;
import wtf.beatrice.hidekobot.util.CommandUtil;

import java.util.*;
import java.util.concurrent.TimeUnit;

public class TriviaTask implements Runnable
{
    private static final Logger LOGGER = LoggerFactory.getLogger(TriviaTask.class);
    private final User author;
    private final MessageChannel channel;

    private Message previousMessage = null;

    private final List<TriviaQuestion> questions;
    private final TriviaCategory category;
    private final TriviaSession session;
    private int iteration;

    public TriviaTask(User author, MessageChannel channel, TriviaCategory category,
                      List<TriviaQuestion> questions, TriviaSession session)
    {
        this.author = author;
        this.channel = channel;
        this.category = category;
        this.questions = List.copyOf(questions);
        this.session = session;
    }

    public void scheduleNext(long seconds)
    {
        Cache.getTaskScheduler().schedule(this, seconds, TimeUnit.SECONDS);
    }

    @Override
    public void run()
    {
        try
        {
            advance();
        } catch (RuntimeException e)
        {
            Trivia.endSession(channel.getId(), session);
            LOGGER.warn("Trivia stopped in channel {} ({})", channel.getId(), e.getClass().getSimpleName());
        }
    }

    private void advance()
    {
        if (previousMessage != null)
        {
            session.closeRound();
            CommandUtil.disableExpired(previousMessage.getId());
            String previousCorrectAnswer = questions.get(iteration - 1).correctAnswer();
            previousMessage.reply("The correct answer was: **" + previousCorrectAnswer + "**!")
                    .setAllowedMentions(List.of()).complete();
        }

        if (iteration >= questions.size())
        {

            String scoreboardText = "\uD83D\uDC23 Trivia session is over!";

            List<String> winners = new ArrayList<>();
            int topScore = 0;
            StringBuilder othersBuilder = new StringBuilder();

            List<TriviaScore> triviaScores = session.scoreboard().stream()
                    .sorted(new TriviaScoreComparator().thenComparingLong(score -> score.getUser().getIdLong()))
                    .limit(10).toList();
            int pos = 0;
            Integer previousScore = null;
            for (TriviaScore triviaScore : triviaScores)
            {
                String user = triviaScore.getUser().getAsMention();
                int score = triviaScore.getScore();
                if (previousScore == null) topScore = score;
                if (previousScore == null || score != previousScore) pos++;
                previousScore = score;

                if (pos == 1) winners.add(user);
                else
                {
                    othersBuilder.append("\n").append(pos)
                            .append(" | ").append(user)
                            .append(": ").append(score).append(" points");
                }
            }

            StringBuilder winnersBuilder = new StringBuilder();
            for (int i = 0; i < winners.size(); i++)
            {
                String winner = winners.get(i);
                winnersBuilder.append(winner);
                if (i + 1 != winners.size())
                {
                    winnersBuilder.append(", "); // separate with comma except on last run
                } else
                {
                    winnersBuilder.append(": ").append(topScore).append(" points \uD83C\uDF89");
                }
            }

            String winnersTitle = "\uD83D\uDCAB ";
            winnersTitle += winners.size() == 1 ? "Winner" : "Winners";

            String winnersString = winnersBuilder.toString();
            String othersString = othersBuilder.toString();

            EmbedBuilder scoreboardBuilder = new EmbedBuilder();
            scoreboardBuilder.setColor(Cache.getBotColor());
            scoreboardBuilder.setTitle("\uD83C\uDF1F Trivia Scoreboard");
            if (!winnersString.isEmpty()) scoreboardBuilder.addField(winnersTitle, winnersString, false);
            else scoreboardBuilder.addField("\uD83D\uDE22 Sad Trivia",
                    "No one played \uD83D\uDE2D", false);
            if (!othersString.isEmpty()) scoreboardBuilder.addField("☁️ Others", othersString, false);

            channel.sendMessage(scoreboardText).addEmbeds(scoreboardBuilder.build()).queue();

            Trivia.endSession(channel.getId(), session);
            return;
        }

        TriviaQuestion currentTriviaQuestion = questions.get(iteration);

        List<Button> answerButtons = new ArrayList<>();

        Button correctAnswerButton = Button.primary("trivia_correct", buttonLabel(currentTriviaQuestion.correctAnswer()));
        answerButtons.add(correctAnswerButton);

        int i = 0; // we need to add a number because buttons can't have the same id
        for (String wrongAnswer : currentTriviaQuestion.wrongAnswers())
        {
            i++;
            Button wrongAnswerButton = Button.primary("trivia_wrong_" + i, buttonLabel(wrongAnswer));
            answerButtons.add(wrongAnswerButton);
        }

        Collections.shuffle(answerButtons);

        List<String> buttonEmojis = Arrays.asList("\uD83D\uDD34", "\uD83D\uDD35",
                "\uD83D\uDFE2", "\uD83D\uDFE1", "\uD83D\uDFE4", "\uD83D\uDFE3", "\uD83D\uDFE0");

        // add emojis to buttons
        for (int emojiPos = 0; emojiPos < buttonEmojis.size(); emojiPos++)
        {
            if (emojiPos == answerButtons.size()) break;

            String emoji = buttonEmojis.get(emojiPos);
            Button button = answerButtons.get(emojiPos);

            answerButtons.set(emojiPos, button.withEmoji(Emoji.fromUnicode(emoji)));
        }

        EmbedBuilder embedBuilder = new EmbedBuilder();

        embedBuilder.setColor(Cache.getBotColor());
        embedBuilder.setTitle("\uD83C\uDFB2 Trivia - " + category.categoryName() +
                " (" + (iteration + 1) + "/" + questions.size() + ")");

        embedBuilder.addField("❓ Question", currentTriviaQuestion.question(), false);

        previousMessage = channel
                .sendMessageEmbeds(embedBuilder.build())
                .setComponents(ActionRow.of(answerButtons))
                .complete();


        session.openRound(previousMessage.getId());
        Cache.getDatabaseSource().trackRanCommandReply(previousMessage, author);
        Cache.getDatabaseSource().queueDisabling(previousMessage);
        iteration++;
        scheduleNext(15);
    }

    private static String buttonLabel(String answer)
    {
        if (answer.isBlank()) return "(blank)";
        if (answer.length() <= 80) return answer;
        return answer.substring(0, Character.isHighSurrogate(answer.charAt(78)) ? 78 : 79) + "…";
    }
}
