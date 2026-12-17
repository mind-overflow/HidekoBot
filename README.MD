# HidekoBot    
[![Reliability Rating](https://sonar.beatrice.wtf/api/project_badges/measure?project=HidekoBot&metric=reliability_rating&token=0a63c149148555d6d2ee40665af1afae8f67cc3f)](https://sonar.beatrice.wtf/dashboard?id=HidekoBot)
[![Maintainability Rating](https://sonar.beatrice.wtf/api/project_badges/measure?project=HidekoBot&metric=sqale_rating&token=0a63c149148555d6d2ee40665af1afae8f67cc3f)](https://sonar.beatrice.wtf/dashboard?id=HidekoBot) 
[![Security Rating](https://sonar.beatrice.wtf/api/project_badges/measure?project=HidekoBot&metric=security_rating&token=0a63c149148555d6d2ee40665af1afae8f67cc3f)](https://sonar.beatrice.wtf/dashboard?id=HidekoBot)
[![Build Status](https://drone.beatrice.wtf/api/badges/bea/HidekoBot/status.svg)](https://drone.beatrice.wtf/bea/HidekoBot)
[![Lines of Code](https://sonar.beatrice.wtf/api/project_badges/measure?project=HidekoBot&metric=ncloc&token=0a63c149148555d6d2ee40665af1afae8f67cc3f)](https://sonar.beatrice.wtf/dashboard?id=HidekoBot)
  
Hideko is a general-purpose Discord bot.  
  
## Download  
The latest stable version is always uploaded automatically to the [Maven repository](https://nexus.beatrice.wtf/#browse/browse:maven-releases:wtf%2Fbeatrice%2Fhidekobot%2FHidekoBot).  
You can download the JAR directly by clicking [here](https://nexus.beatrice.wtf/service/rest/v1/search/assets/download?sort=version&repository=maven-releases&maven.groupId=wtf.beatrice.hidekobot&maven.artifactId=HidekoBot&maven.extension=jar).    
  
## Startup
Download a prebuilt JAR file or build it from source, then run it with:
```bash
java -jar HidekoBot.jar [additional parameters]
```
Where `HidekoBot.jar` is the executable archive and `[additional parameters]` are arguments that you can add to
make the bot change its behavior.
  
Additionally available parameters are:
  - **verbose**: log server message IDs and additional diagnostic information. It does not log DM events, message bodies, or attachment URLs.
  - **refresh**: force a global slash-command sync. Normally all command definitions are compared with Discord at startup.

*Java 21 or later is required. Hideko uses JDA 6.8.0 and automatically upgrades older SQLite schemas at startup; no manual migration is required.*
  
## Initial setup  
  
The first run creates `config.yml` in the current directory and exits successfully. Set `bot-token` and run the bot again. `bot-color` takes `#RRGGBB`; color names from older configuration files still work, and an unknown value falls back to pink. Set `bot-owner-id` only if you want to enable owner-only `/die`; `heartbeat-link` and `random-org-api-key` are optional. Missing keys take defaults without rewriting an existing file. Invalid configuration or an unusable SQLite database causes a nonzero exit. Never commit your token or live config.

When ready, the bot prints an invite link that requests only the permissions it uses, not Administrator. If an existing installation was granted Administrator, remove it manually from the bot's role.

Slash commands and the `hideko`/`hde` prefixes are enabled by default. Use `/help` to browse slash commands by category or `hideko help` to browse prefix commands. To use the prefixes, enable the privileged **Message Content Intent** in the Discord Developer Portal. For a slash-only deployment, set `prefix-commands-enabled: false` in `config.yml` and restart the bot; it will no longer request that intent.

Moderation commands and `say` are server-only. `clear` deletes up to 1,000 recent messages before the command and skips messages that are too old for Discord's bulk deletion (14 days).

SQLite (`db.sqlite`) is initialized before connecting to Discord. Back up this file before changing deployments.

# Development

With JDK 21, run `./mvnw clean verify` (`mvnw.cmd clean verify` on Windows). This runs the offline regression tests and creates the executable `target/HidekoBot-*-jar-with-dependencies.jar`. The wrapper downloads the pinned Maven distribution on the first run; no Discord token is needed for tests.

See [AGENTS.md](AGENTS.md) for contributor conventions and [the modernization assessment](docs/modernization.md) for the architecture and upgrade plan.

## Versioning
This project uses the `x.y.z-releaseType` schema for releases.  
Development builds are tagged as `x.y.z-SNAPSHOT` and sometimes pushed to the snapshots Maven repository.  
Stable builds are tagged as `x.y.z` and always pushed to the releases Maven repository, by promoting the build on
[Drone](https://drone.beatrice.wtf/). Currently, promoting stable builds is a manual process.
