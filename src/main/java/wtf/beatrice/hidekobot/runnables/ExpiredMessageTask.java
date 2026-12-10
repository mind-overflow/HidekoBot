package wtf.beatrice.hidekobot.runnables;

import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.util.CommandUtil;

import java.time.LocalDateTime;

public class ExpiredMessageTask implements Runnable
{
    private static final int BATCH_SIZE = 100;

    @Override
    public void run()
    {
        var database = Cache.getDatabaseSource();
        if (database == null) return;

        LocalDateTime cutoff = LocalDateTime.now();
        for (String id : database.getDueMessageIds(cutoff, BATCH_SIZE))
            CommandUtil.disableDueMessage(id, cutoff);
    }
}
