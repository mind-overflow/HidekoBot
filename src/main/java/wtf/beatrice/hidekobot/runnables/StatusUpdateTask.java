package wtf.beatrice.hidekobot.runnables;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Activity;
import wtf.beatrice.hidekobot.util.RandomUtil;

import java.util.List;

public class StatusUpdateTask implements Runnable
{
    private static final List<String> STATUSES = List.of(
            "Hatsune Miku: Project DIVA",
            "Wii Sports",
            "Excel",
            "Mii Channel",
            "Wii Speak",
            "Minetest",
            "Mario Kart Wii"
    );

    private final JDA api;
    private final String helpHint;

    public StatusUpdateTask(JDA api, String helpHint)
    {
        this.api = api;
        this.helpHint = helpHint;
    }

    @Override
    public void run()
    {
        int randomPos = RandomUtil.getRandomNumber(0, STATUSES.size() - 1);
        String status = STATUSES.get(randomPos) + " | " + helpHint;
        api.getPresence().setActivity(Activity.playing(status));
    }
}
