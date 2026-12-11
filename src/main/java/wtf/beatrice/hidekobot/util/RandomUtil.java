package wtf.beatrice.hidekobot.util;

import wtf.beatrice.hidekobot.datasources.ConfigurationEntry;

import java.security.SecureRandom;

public final class RandomUtil
{
    private static final SecureRandom RANDOM = new SecureRandom();
    private static volatile RandomOrgStatus status = RandomOrgStatus.DISABLED;

    private RandomUtil() { }

    /** Returns a random integer between the supplied endpoints, inclusive, in either order. */
    public static int getRandomNumber(int first, int second)
    {
        return (int) RANDOM.nextLong(Math.min(first, second), (long) Math.max(first, second) + 1);
    }

    public static boolean isRandomOrgConfigured(String apiKey)
    {
        return apiKey != null && !apiKey.isBlank()
                && !apiKey.strip().equals(ConfigurationEntry.RANDOM_ORG_API_KEY.getDefaultValue());
    }

    public static void awaitRandomOrgSeed()
    {
        status = RandomOrgStatus.WAITING;
    }

    public static void addRandomOrgSeed(byte[] bytes)
    {
        // Force normal self-seeding before supplementing it with external bytes, even on first refresh.
        RANDOM.nextInt();
        RANDOM.setSeed(bytes);
        status = RandomOrgStatus.SEEDED;
    }

    public static void randomOrgRefreshFailed()
    {
        status = RandomOrgStatus.REFRESH_FAILED;
    }

    public static RandomOrgStatus randomOrgStatus()
    {
        return status;
    }

    public enum RandomOrgStatus { DISABLED, WAITING, SEEDED, REFRESH_FAILED }
}
