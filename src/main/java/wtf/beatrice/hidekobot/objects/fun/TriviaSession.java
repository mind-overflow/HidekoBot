package wtf.beatrice.hidekobot.objects.fun;

import net.dv8tion.jda.api.entities.User;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TriviaSession
{
    private final Set<Long> responders = new HashSet<>();
    private final Map<Long, TriviaScore> scores = new HashMap<>();
    private String activeMessageId;

    public synchronized void openRound(String messageId)
    {
        responders.clear();
        activeMessageId = messageId;
    }

    public synchronized void closeRound()
    {
        activeMessageId = null;
        responders.clear();
    }

    public synchronized Answer answer(String messageId, User user, boolean correct)
    {
        if (activeMessageId == null || !activeMessageId.equals(messageId)) return Answer.INACTIVE;
        long userId = user.getIdLong();
        if (!responders.add(userId)) return Answer.ALREADY_ANSWERED;
        scores.computeIfAbsent(userId, ignored -> new TriviaScore(user)).changeScore(correct ? 3 : -1);
        return correct ? Answer.CORRECT : Answer.WRONG;
    }

    public synchronized List<TriviaScore> scoreboard()
    {
        return new ArrayList<>(scores.values());
    }

    public enum Answer { INACTIVE, ALREADY_ANSWERED, CORRECT, WRONG }
}
