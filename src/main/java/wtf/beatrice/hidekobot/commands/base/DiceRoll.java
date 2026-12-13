package wtf.beatrice.hidekobot.commands.base;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import wtf.beatrice.hidekobot.Cache;
import wtf.beatrice.hidekobot.objects.MessageResponse;
import wtf.beatrice.hidekobot.util.RandomUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DiceRoll
{
    private static final int DEFAULT_SIDES = 6;
    private static final int MAX_SIDES = 10000;
    private static final int MAX_ROLLS_PER_GROUP = 100;
    private static final int MAX_TOTAL_ROLLS = 200;
    private static final String TOO_MANY_TOTAL = "Too many total rolls!";
    private static final Pattern DIE = Pattern.compile("d(\\d+)");
    private static final Pattern COUNT = Pattern.compile("\\d+");

    private DiceRoll() { }

    public static MessageResponse buildResponse(User author, String[] args)
    {
        return buildResponse(author, args, sides -> RandomUtil.getRandomNumber(1, sides));
    }

    static MessageResponse buildResponse(User author, String[] args, IntUnaryOperator roller)
    {
        List<Group> groups;
        try
        {
            groups = parse(args);
        } catch (IllegalArgumentException e)
        {
            return new MessageResponse(e.getMessage(), null);
        }

        boolean randomOrgSeeded = RandomUtil.randomOrgStatus() == RandomUtil.RandomOrgStatus.SEEDED;
        StringBuilder values = new StringBuilder();
        int totalRolls = 0;
        int total = 0;
        int prevSides = 0;
        for (Group group : groups)
        {
            for (int i = 0; i < group.count(); i++)
            {
                int value = roller.applyAsInt(group.sides());
                if (prevSides != group.sides()) values.append("\nd").append(group.sides()).append(": ");
                else values.append(", ");
                values.append('`').append(value).append('`');
                if (values.length() > MessageEmbed.VALUE_MAX_LENGTH)
                    return new MessageResponse("Too many rolls!", null);
                prevSides = group.sides();
                total += value;
                totalRolls++;
            }
        }

        EmbedBuilder embed = new EmbedBuilder()
                .setColor(Cache.getBotColor()).setAuthor(author.getEffectiveName(), null, author.getEffectiveAvatarUrl())
                .setTitle("Dice Roll");
        if (randomOrgSeeded) embed.setFooter("Entropy supplemented by Random.org");
        String rolls = totalRolls == 1 ? "roll" : "rolls";
        embed.addField("🎲 Rolls", values.toString(), false);
        embed.addField("✨ Total", totalRolls + " " + rolls + ": " + total, false);
        return new MessageResponse(null, embed.build());
    }

    private static List<Group> parse(String[] args)
    {
        List<Group> groups = new ArrayList<>();
        int sides = DEFAULT_SIDES;
        int total = 0;
        boolean pending = false;
        for (String token : args)
        {
            Matcher die = DIE.matcher(token);
            if (die.matches())
            {
                if (pending) total = add(groups, sides, 1, total);
                sides = boundedNumber(die.group(1), MAX_SIDES, "sides");
                pending = true;
            } else if (COUNT.matcher(token).matches())
            {
                total = add(groups, sides, boundedNumber(token, MAX_ROLLS_PER_GROUP, "rolls"), total);
                pending = false;
            }
        }
        if (pending) add(groups, sides, 1, total);
        return groups.isEmpty() ? List.of(new Group(DEFAULT_SIDES, 1)) : groups;
    }

    private static int boundedNumber(String digits, int max, String unit)
    {
        int value = 0;
        for (int i = 0; i < digits.length(); i++)
        {
            // Fail as soon as the bound is crossed, before another digit could overflow an int.
            value = value * 10 + (digits.charAt(i) - '0');
            if (value > max) throw new IllegalArgumentException("Too many " + unit + " (maximum " + max + ")!");
        }
        if (value == 0) throw new IllegalArgumentException("The number of " + unit + " must be at least 1!");
        return value;
    }

    private static int add(List<Group> groups, int sides, int count, int total)
    {
        if (count > MAX_TOTAL_ROLLS - total) throw new IllegalArgumentException(TOO_MANY_TOTAL);
        groups.add(new Group(sides, count));
        return total + count;
    }

    private record Group(int sides, int count) { }
}
