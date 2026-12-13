package wtf.beatrice.hidekobot.objects.fun;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TriviaSession
{
    private final Set<Long> responders = new HashSet<>();
    private final Map<Long, Integer> scores = new HashMap<>();
    private ActiveRound active;

    public synchronized void openRound(String messageId, TriviaRound round)
    {
        responders.clear();
        active = new ActiveRound(messageId, round);
    }

    public synchronized void closeRound()
    {
        active = null;
        responders.clear();
    }

    public synchronized Answer answer(String messageId, long userId, String choiceId)
    {
        if (active == null || !active.messageId().equals(messageId) || !active.round().contains(choiceId))
            return Answer.INACTIVE;
        if (!responders.add(userId)) return Answer.ALREADY_ANSWERED;
        boolean correct = active.round().isCorrect(choiceId);
        scores.merge(userId, correct ? 3 : -1, Integer::sum);
        return correct ? Answer.CORRECT : Answer.WRONG;
    }

    public synchronized List<TriviaScore> scoreboard()
    {
        return scores.entrySet().stream().map(entry -> new TriviaScore(entry.getKey(), entry.getValue())).toList();
    }

    private record ActiveRound(String messageId, TriviaRound round) { }

    public enum Answer { INACTIVE, ALREADY_ANSWERED, CORRECT, WRONG }
}
