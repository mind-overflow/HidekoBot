package wtf.beatrice.hidekobot.datasources;

public enum ConfigurationEntry
{

    BOT_TOKEN("bot-token", ""),
    BOT_OWNER_ID("bot-owner-id", 0L),
    BOT_COLOR("bot-color", "#FFAFAF"),
    PREFIX_COMMANDS_ENABLED("prefix-commands-enabled", true),
    HEARTBEAT_LINK("heartbeat-link", ""),
    RANDOM_ORG_API_KEY("random-org-api-key", "00000000-0000-0000-0000-000000000000"),

    ;


    private String path;
    private Object defaultValue;

    ConfigurationEntry(String path, Object defaultValue)
    {
        this.path = path;
        this.defaultValue = defaultValue;
    }

    public String getPath()
    {
        return path;
    }

    public Object getDefaultValue()
    {
        return defaultValue;
    }
}
