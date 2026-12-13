package wtf.beatrice.hidekobot.listeners;

import wtf.beatrice.hidekobot.Cache;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PrefixCommandParser
{
    private static final Pattern PREFIX = Pattern.compile("^(?:" + Pattern.quote(Cache.getBotPrefix())
            + "|hde)(?=\\s|$)\\s*", Pattern.CASE_INSENSITIVE);
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private PrefixCommandParser() { }

    static Invocation parse(String message)
    {
        Matcher prefix = PREFIX.matcher(message);
        if (!prefix.find()) return null;
        String command = message.substring(prefix.end());
        String[] parts = WHITESPACE.split(command, 2);
        return new Invocation(parts[0].toLowerCase(Locale.ROOT), parts.length == 2 ? parts[1] : "");
    }

    record Invocation(String label, String rawArguments)
    {
        String[] arguments(boolean passRaw)
        {
            if (passRaw) return new String[]{rawArguments};
            if (rawArguments.isEmpty()) return new String[0];
            return WHITESPACE.split(rawArguments);
        }
    }
}
