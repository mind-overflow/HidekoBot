package wtf.beatrice.hidekobot.objects.fun;

import org.junit.jupiter.api.Test;
import wtf.beatrice.hidekobot.objects.fun.TriviaSession.Answer;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;
import static wtf.beatrice.hidekobot.objects.fun.TriviaSession.Answer.*;

class TriviaSessionTest
{
    private static final long PLAYER = 42L;
    private static final TriviaQuestion QUESTION = new TriviaQuestion("Question?", "Right", List.of("Wrong", "A", "B"));
    private final TriviaSession session = new TriviaSession();

    @Test
    void staleAndUnknownChoicesCannotScoreOrConsumeATurn()
    {
        TriviaRound first = new TriviaRound(QUESTION);
        TriviaRound second = new TriviaRound(QUESTION);
        String firstCorrect = choice(first, "Right");
        String secondWrong = choice(second, "Wrong");
        session.openRound("q1", first);
        assertEquals(INACTIVE, session.answer("q1", PLAYER, "trivia_correct"));
        assertEquals(CORRECT, session.answer("q1", PLAYER, firstCorrect));
        assertEquals(ALREADY_ANSWERED, session.answer("q1", PLAYER, choice(first, "Wrong")));
        session.closeRound();
        assertEquals(INACTIVE, session.answer("q1", PLAYER, firstCorrect));
        session.openRound("q2", second);
        assertEquals(INACTIVE, session.answer("q1", PLAYER, secondWrong));
        assertEquals(INACTIVE, session.answer("q2", PLAYER, firstCorrect));
        assertEquals(WRONG, session.answer("q2", PLAYER, secondWrong));
        assertEquals(List.of(new TriviaScore(PLAYER, 2)), session.scoreboard());
    }

    @Test
    void concurrentClicksFromTheSamePlayerOnlyScoreOnce() throws Exception
    {
        TriviaRound round = new TriviaRound(QUESTION);
        session.openRound("q1", round);
        String choiceId = choice(round, "Right");
        Callable<TriviaSession.Answer> click = () -> session.answer("q1", PLAYER, choiceId);
        int accepted = 0;
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor())
        {
            for (Future<Answer> completed : executor.invokeAll(Collections.nCopies(20, click)))
                if (completed.get() == CORRECT) accepted++;
        }
        assertEquals(1, accepted);
        assertEquals(List.of(new TriviaScore(PLAYER, 3)), session.scoreboard());
    }

    private static String choice(TriviaRound round, String text)
    {
        return round.choices().stream().filter(choice -> choice.text().equals(text)).findFirst().orElseThrow().id();
    }
}
