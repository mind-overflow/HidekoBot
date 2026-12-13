package wtf.beatrice.hidekobot;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.OnlineStatus;
import net.dv8tion.jda.api.exceptions.InvalidTokenException;
import net.dv8tion.jda.api.requests.GatewayIntent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.commands.CommandCatalog;
import wtf.beatrice.hidekobot.commands.base.OpenTriviaClient;
import wtf.beatrice.hidekobot.commands.base.Trivia;
import wtf.beatrice.hidekobot.datasources.ConfigurationSource;
import wtf.beatrice.hidekobot.datasources.DatabaseSource;
import wtf.beatrice.hidekobot.datasources.PropertiesSource;
import wtf.beatrice.hidekobot.integrations.RandomOrgClient;
import wtf.beatrice.hidekobot.listeners.*;
import wtf.beatrice.hidekobot.runnables.ExpiredMessageTask;
import wtf.beatrice.hidekobot.runnables.HeartBeatTask;
import wtf.beatrice.hidekobot.runnables.RandomOrgSeedTask;
import wtf.beatrice.hidekobot.runnables.StatusUpdateTask;
import wtf.beatrice.hidekobot.util.CommandExecutor;
import wtf.beatrice.hidekobot.util.CommandUtil;
import wtf.beatrice.hidekobot.util.FormatUtil;
import wtf.beatrice.hidekobot.util.RandomUtil;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class HidekoBot
{
    private static final Logger LOGGER = LoggerFactory.getLogger(HidekoBot.class);
    private static final CommandExecutor COMMANDS = new CommandExecutor(32);
    private static final ScheduledExecutorService INTEGRATIONS = Executors.newScheduledThreadPool(2,
            Thread.ofPlatform().daemon().name("hideko-integration-", 0).factory());
    private static volatile JDA jda;
    private static DatabaseSource database;
    private static boolean closed;

    public static void main(String[] args)
    {
        Runtime.getRuntime().addShutdownHook(new Thread(HidekoBot::closeResources, "hideko-shutdown"));
        int exitCode = 0;
        try
        {
            run(args);
        } catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
        } catch (IOException e)
        {
            LOGGER.error("Cannot start HidekoBot: {}", e.getMessage());
            exitCode = 1;
        } catch (RuntimeException e)
        {
            LOGGER.error("HidekoBot failed", e);
            exitCode = 1;
        } finally
        {
            closeResources();
        }
        if (exitCode != 0) System.exit(exitCode);
    }

    private static void run(String[] args) throws IOException, InterruptedException
    {
        Path directory = Path.of(Cache.getExecPath());
        Path configPath = directory.resolve("config.yml");
        ConfigurationSource configuration = new ConfigurationSource(configPath);
        if (configuration.initConfig())
        {
            LOGGER.info("Created {}. Set bot-token and start the bot again.", configPath);
            return;
        }
        Cache.setConfigurationSource(configuration);
        String token = Cache.getBotToken().strip();
        if (token.isEmpty()) throw new IOException("Set bot-token in " + configPath);

        PropertiesSource properties = new PropertiesSource();
        properties.load();
        Cache.setPropertiesSourceInstance(properties);
        Cache.setStartupTime(LocalDateTime.now());

        boolean prefixCommandsEnabled = configuration.prefixCommandsEnabled();
        startDatabase(directory.resolve("db.sqlite"));
        startDiscord(token, prefixCommandsEnabled);
        jda.awaitReady();
        String botUserId = jda.getSelfUser().getId();
        Cache.setBotApplicationId(botUserId);
        Cache.setVerbose(Arrays.asList(args).contains("verbose"));
        DiscordRuntime discord = registerListeners(jda, database, prefixCommandsEnabled);
        CommandUtil.updateSlashCommands(jda, discord.catalog(), Arrays.asList(args).contains("refresh"));
        String helpHint = prefixCommandsEnabled ? Cache.getBotPrefix() + " help" : "/help";
        startTasks(discord.expiry(), new StatusUpdateTask(jda, helpHint));

        jda.getPresence().setStatus(OnlineStatus.ONLINE);
        LOGGER.info("\n\n{}\nv{} - bot is ready!\n", FormatUtil.getLogo(), Cache.getBotVersion());
        LOGGER.info("Bot User ID: {}", botUserId);
        LOGGER.info("Invite Link: {}", Cache.getInviteUrl());
        jda.awaitShutdown();
    }

    private static synchronized void startDatabase(Path dbPath) throws IOException
    {
        if (closed) throw new IOException("Shutdown in progress");
        database = new DatabaseSource(dbPath.toString());
        if (!database.connect() || !database.initDb())
            throw new IOException("Cannot initialize SQLite database at " + dbPath);
        Cache.setDatabaseSourceInstance(database);
    }

    private static void startDiscord(String token, boolean prefixCommandsEnabled) throws IOException
    {
        JDA api;
        try
        {
            api = JDABuilder.createDefault(token, gatewayIntents(prefixCommandsEnabled))
                    .setEnableShutdownHook(false)
                    .build();
        } catch (InvalidTokenException e)
        {
            throw new IOException("Discord rejected bot-token; check config.yml");
        }
        synchronized (HidekoBot.class)
        {
            if (closed)
            {
                api.shutdownNow();
                throw new IOException("Shutdown in progress");
            }
            jda = api;
        }
    }

    static EnumSet<GatewayIntent> gatewayIntents(boolean prefixCommandsEnabled)
    {
        EnumSet<GatewayIntent> intents = GatewayIntent.getIntents(GatewayIntent.DEFAULT);
        intents.add(GatewayIntent.GUILD_MESSAGES);
        intents.add(GatewayIntent.DIRECT_MESSAGES);
        if (prefixCommandsEnabled) intents.add(GatewayIntent.MESSAGE_CONTENT);
        else intents.remove(GatewayIntent.MESSAGE_CONTENT);
        return intents;
    }

    static DiscordRuntime registerListeners(JDA api, DatabaseSource messages, boolean prefixCommandsEnabled)
    {
        ExpiredMessageTask expiry = new ExpiredMessageTask(messages, api);
        Trivia trivia = new Trivia(new OpenTriviaClient(), Cache.getTaskScheduler(), messages,
                expiry::expireNow, Cache.getBotColor());
        CommandCatalog catalog = CommandCatalog.forBot(trivia, prefixCommandsEnabled);
        if (!catalog.prefixCommands().isEmpty()) api.addEventListener(new MessageCommandListener(catalog, COMMANDS));
        api.addEventListener(new SlashCommandListener(catalog, COMMANDS),
                new SlashCommandCompletionListener(catalog), new ButtonInteractionListener(COMMANDS, trivia, messages),
                new SelectMenuInteractionListener(COMMANDS, trivia));
        return new DiscordRuntime(catalog, expiry);
    }

    record DiscordRuntime(CommandCatalog catalog, ExpiredMessageTask expiry) { }

    private static void startTasks(ExpiredMessageTask expiry, StatusUpdateTask presence)
    {
        ScheduledExecutorService scheduler = Cache.getTaskScheduler();
        schedule(scheduler, "message expiration", expiry, 5, 5);
        schedule(scheduler, "presence", presence, 0, 300);
        schedule(INTEGRATIONS, "heartbeat", new HeartBeatTask(), 10, 30);
        String randomOrgKey = Cache.getRandomOrgApiKey();
        if (RandomUtil.isRandomOrgConfigured(randomOrgKey))
        {
            RandomUtil.awaitRandomOrgSeed();
            schedule(INTEGRATIONS, "Random.org seed", new RandomOrgSeedTask(new RandomOrgClient(randomOrgKey.strip())), 0, 900);
        }
    }

    private static void schedule(ScheduledExecutorService scheduler, String name, Runnable task,
                                 long initialDelay, long delay)
    {
        scheduler.scheduleWithFixedDelay(() -> {
            try
            {
                task.run();
            } catch (RuntimeException e)
            {
                LOGGER.error("Scheduled task {} failed", name, e);
            }
        }, initialDelay, delay, TimeUnit.SECONDS);
    }

    public static JDA getAPI()
    {
        return jda;
    }

    public static void shutdown()
    {
        if (jda != null) jda.shutdown();
    }

    private static synchronized void closeResources()
    {
        if (closed) return;
        closed = true;
        boolean interrupted = Thread.interrupted();
        COMMANDS.stop();
        ScheduledExecutorService scheduler = Cache.getTaskScheduler();
        scheduler.shutdownNow();
        INTEGRATIONS.shutdownNow();
        try
        {
            if (jda != null)
            {
                jda.shutdown();
                if (!jda.awaitShutdown(5, TimeUnit.SECONDS)) jda.shutdownNow();
            }
            boolean commandsStopped = COMMANDS.awaitStop(2, TimeUnit.SECONDS);
            boolean tasksStopped = scheduler.awaitTermination(2, TimeUnit.SECONDS);
            boolean integrationsStopped = INTEGRATIONS.awaitTermination(2, TimeUnit.SECONDS);
            if (!(commandsStopped && tasksStopped && integrationsStopped))
                LOGGER.warn("Some background tasks did not stop in time");
        } catch (InterruptedException e)
        {
            interrupted = true;
            if (jda != null) jda.shutdownNow();
        } finally
        {
            if (database != null) database.close();
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

}
