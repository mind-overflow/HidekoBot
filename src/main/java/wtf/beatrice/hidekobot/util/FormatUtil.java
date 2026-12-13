package wtf.beatrice.hidekobot.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalUnit;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class FormatUtil
{

    private FormatUtil()
    {
        throw new IllegalStateException("Utility class");
    }

    // cosmetic string to print on startup.
    private static final String LOGO = """
            \s
                 ██╗░░██╗██╗██████╗░███████╗██╗░░██╗░█████╗░
                 ██║░░██║██║██╔══██╗██╔════╝██║░██╔╝██╔══██╗
                 ███████║██║██║░░██║█████╗░░█████═╝░██║░░██║
                 ██╔══██║██║██║░░██║██╔══╝░░██╔═██╗░██║░░██║
                 ██║░░██║██║██████╔╝███████╗██║░╚██╗╚█████╔╝
                 ╚═╝░░╚═╝╚═╝╚═════╝░╚══════╝╚═╝░░╚═╝░╚════╝░
            \s""";


    /**
     * Returns ASCII art saying the bot name.
     *
     * @return a String containing the logo
     */
    public static String getLogo()
    {
        return LOGO;
    }

    /**
     * Generate a nicely formatted time-diff String that omits unnecessary data
     * (e.g. 0 days, 0 hours, 4 minutes, 32 seconds -> 4m 32s)
     *
     * @return the formatted String
     */
    public static String getNiceTimeDiff(LocalDateTime start)
    {
        LocalDateTime now = LocalDateTime.now();
        long uptimeSeconds = ChronoUnit.SECONDS.between(start, now);

        Duration uptime = Duration.ofSeconds(uptimeSeconds);

        return getNiceDuration(uptime);
    }

    /**
     * Generate a nicely formatted duration String that omits unnecessary data
     * (e.g. 0 days, 0 hours, 4 minutes, 32 seconds -> 4m 32s)
     *
     * @return the formatted String
     */
    public static String getNiceDuration(Duration duration)
    {
        long days = duration.toDays();
        long hours = duration.toHoursPart();
        long minutes = duration.toMinutesPart();
        long seconds = duration.toSecondsPart();

        StringBuilder sb = new StringBuilder();
        if (days > 0)
        {
            sb.append(days).append("d ");
            sb.append(hours).append("h ");
            sb.append(minutes).append("m ");
        } else if (hours > 0)
        {
            sb.append(hours).append("h ");
            sb.append(minutes).append("m ");
        } else if (minutes > 0)
        {
            sb.append(minutes).append("m ");
        }
        sb.append(seconds).append("s");

        return sb.toString();
    }

    /**
     * Method to parse a string into a duration.
     * Warning: this only supports up to days; months and longer timeframes are unsupported.
     *
     * @param duration the String to parse.
     * @return a Duration of the parsed timeframe, or null if parsing failed.
     */
    @Nullable
    public static Duration parseDuration(String duration)
    {
        if (duration == null || duration.isBlank() || duration.length() > 64) return null;
        String input = duration.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        Matcher parts = DURATION_PART.matcher(input);
        int offset = 0;
        Duration total = Duration.ZERO;
        while (parts.find())
        {
            if (parts.start() != offset) return null;
            TemporalUnit unit = parseTimeUnit(parts.group(2));
            if (unit == null) return null;
            total = total.plus(Long.parseLong(parts.group(1)), unit);
            offset = parts.end();
        }
        return offset != 0 && offset == input.length() ? total : null;
    }

    private static final Pattern DURATION_PART = Pattern.compile("\\G(\\d{1,10})([a-z]+)");

    @Nullable
    private static TemporalUnit parseTimeUnit(@NotNull String unitName)
    {
        TemporalUnit timeUnit;

        /*
        parsing table
        s, se, sec, second, seconds -> SECOND
        m, mi, min, minute, minutes -> MINUTE
        h, ho, hr, hour, hours -> HOUR
        d, day, days -> DAY

        (months and longer timeframes are unsupported due to Discord restrictions)
         */

        switch (unitName)
        {
            case "s", "se", "sec", "second", "seconds" -> timeUnit = ChronoUnit.SECONDS;
            case "m", "mi", "min", "minute", "minutes" -> timeUnit = ChronoUnit.MINUTES;
            case "h", "ho", "hr", "hour", "hours" -> timeUnit = ChronoUnit.HOURS;
            case "d", "day", "days" -> timeUnit = ChronoUnit.DAYS;
            default -> timeUnit = null;
        }

        return timeUnit;

    }
}
