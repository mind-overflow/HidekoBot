package wtf.beatrice.hidekobot.objects.fun;

import net.dv8tion.jda.api.entities.User;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static wtf.beatrice.hidekobot.objects.fun.TriviaSession.Answer.*;

class TriviaSessionTest
{
    private final TriviaSession session = new TriviaSession();
    private final User player = mock(User.class);

    @Test
    void lateAnswersCannotChangeScoreOrConsumeTurnForTheNextQuestion()
    {
        when(player.getIdLong()).thenReturn(42L);
        session.openRound("q1");
        assertEquals(CORRECT, session.answer("q1", player, true));
        assertEquals(ALREADY_ANSWERED, session.answer("q1", player, false));
        session.closeRound();
        assertEquals(INACTIVE, session.answer("q1", player, true));
        session.openRound("q2");
        assertEquals(INACTIVE, session.answer("q1", player, true));
        assertEquals(WRONG, session.answer("q2", player, false));
        assertEquals(2, session.scoreboard().getFirst().getScore());
    }

    @Test
    void concurrentClicksFromTheSamePlayerOnlyScoreOnce() throws Exception
    {
        when(player.getIdLong()).thenReturn(42L);
        session.openRound("q1");
        Callable<TriviaSession.Answer> click = () -> session.answer("q1", player, true);
        int accepted = 0;
        try (var executor = Executors.newVirtualThreadPerTaskExecutor())
        {
            for (var completed : executor.invokeAll(Collections.nCopies(20, click)))
                if (completed.get() == CORRECT) accepted++;
        }
        assertEquals(1, accepted);
        assertEquals(3, session.scoreboard().getFirst().getScore());
    }
}
