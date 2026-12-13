package wtf.beatrice.hidekobot.objects.fun;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public final class TriviaRound
{
    public static final String CHOICE_PREFIX = "trivia_choice:";
    private final List<Choice> choices;
    private final String correctId;

    public TriviaRound(TriviaQuestion question)
    {
        Choice correct = choice(question.correctAnswer());
        ArrayList<Choice> options = new ArrayList<>();
        options.add(correct);
        question.wrongAnswers().forEach(text -> options.add(choice(text)));
        Collections.shuffle(options);
        choices = List.copyOf(options);
        correctId = correct.id();
    }

    public List<Choice> choices()
    {
        return choices;
    }

    boolean contains(String id)
    {
        return choices.stream().anyMatch(choice -> choice.id().equals(id));
    }

    boolean isCorrect(String id)
    {
        return correctId.equals(id);
    }

    private static Choice choice(String text)
    {
        return new Choice(CHOICE_PREFIX + UUID.randomUUID(), text);
    }

    public record Choice(String id, String text) { }
}
