package wtf.beatrice.hidekobot;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.OnlineStatus;
import net.dv8tion.jda.api.exceptions.InvalidTokenException;
import net.dv8tion.jda.api.requests.GatewayIntent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.beatrice.hidekobot.commands.base.OpenTriviaClient;
import wtf.beatrice.hidekobot.commands.base.Trivia;
import wtf.beatrice.hidekobot.commands.completer.ProfileImageCommandCompleter;
import wtf.beatrice.hidekobot.commands.message.HelloCommand;
import wtf.beatrice.hidekobot.commands.slash.*;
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

        startDatabase(directory.resolve("db.sqlite"));
        startDiscord(token);
        jda.awaitReady();
        String botUserId = jda.getSelfUser().getId();
        Cache.setBotApplicationId(botUserId);
        Cache.setVerbose(Arrays.asList(args).contains("verbose"));
        var expiry = registerListeners(jda, database);
        CommandUtil.updateSlashCommands(Arrays.asList(args).contains("refresh"));
        startTasks(expiry);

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

    private static void startDiscord(String token) throws IOException
    {
        JDA api;
        try
        {
            api = JDABuilder.createDefault(token)
                    .setEnableShutdownHook(false)
                    .enableIntents(GatewayIntent.MESSAGE_CONTENT, GatewayIntent.DIRECT_MESSAGES, GatewayIntent.GUILD_MESSAGES)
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

    static ExpiredMessageTask registerListeners(JDA api, DatabaseSource messages)
    {
        var expiry = new ExpiredMessageTask(messages, api);
        Trivia trivia = new Trivia(new OpenTriviaClient(), Cache.getTaskScheduler(), messages,
                expiry::expireNow, Cache.getBotColor());
        SlashCommandListener slashCommandListener = new SlashCommandListener(COMMANDS);
        SlashCommandCompletionListener slashCommandCompletionListener = new SlashCommandCompletionListener();
        AvatarCommand avatarCommand = new AvatarCommand();
        ProfileImageCommandCompleter avatarCommandCompleter = new ProfileImageCommandCompleter(avatarCommand);
        slashCommandListener.registerCommand(avatarCommand);
        slashCommandCompletionListener.registerCommandCompleter(avatarCommandCompleter);
        slashCommandListener.registerCommand(new BanCommand());
        BannerCommand bannerCommand = new BannerCommand();
        ProfileImageCommandCompleter bannerCommandCompleter = new ProfileImageCommandCompleter(bannerCommand);
        slashCommandListener.registerCommand(bannerCommand);
        slashCommandCompletionListener.registerCommandCompleter(bannerCommandCompleter);
        slashCommandListener.registerCommand(new BotInfoCommand());
        slashCommandListener.registerCommand(new ClearCommand());
        slashCommandListener.registerCommand(new CoinFlipCommand());
        slashCommandListener.registerCommand(new DiceRollCommand());
        slashCommandListener.registerCommand(new DieCommand());
        slashCommandListener.registerCommand(new HelpCommand());
        slashCommandListener.registerCommand(new InviteCommand());
        slashCommandListener.registerCommand(new KickCommand());
        slashCommandListener.registerCommand(new LoveCalculatorCommand());
        slashCommandListener.registerCommand(new MagicBallCommand());
        slashCommandListener.registerCommand(new PingCommand());
        slashCommandListener.registerCommand(new SayCommand());
        slashCommandListener.registerCommand(new TimeoutCommand());
        slashCommandListener.registerCommand(new TriviaCommand(trivia));
        slashCommandListener.registerCommand(new UrbanDictionaryCommand());

        // register message commands
        MessageCommandListener messageCommandListener = new MessageCommandListener(COMMANDS);
        messageCommandListener.registerCommand(new HelloCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.AliasCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.AvatarCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.BanCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.BannerCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.BotInfoCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.CoinFlipCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.ClearCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.DiceRollCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.HelpCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.InviteCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.KickCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.LoveCalculatorCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.MagicBallCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.SayCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.TimeoutCommand());
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.TriviaCommand(trivia));
        messageCommandListener.registerCommand(new wtf.beatrice.hidekobot.commands.message.UrbanDictionaryCommand());

        // register listeners
        Cache.setSlashCommandListener(slashCommandListener);
        Cache.setSlashCommandCompletionListener(slashCommandCompletionListener);
        Cache.setMessageCommandListener(messageCommandListener);
        api.addEventListener(messageCommandListener, slashCommandListener, slashCommandCompletionListener,
                new ButtonInteractionListener(COMMANDS, trivia, messages), new SelectMenuInteractionListener(COMMANDS, trivia));
        return expiry;
    }

    private static void startTasks(ExpiredMessageTask expiry)
    {
        ScheduledExecutorService scheduler = Cache.getTaskScheduler();
        schedule(scheduler, "message expiration", expiry, 5, 5);
        schedule(scheduler, "presence", new StatusUpdateTask(), 0, 300);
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
