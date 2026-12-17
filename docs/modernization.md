# HidekoBot modernization assessment

Baseline: `91c610b` (`0.6.3-SNAPSHOT`). The assessment below records the starting point; the implementation status tracks changes since then. The [contributor guide](../AGENTS.md) holds the ongoing working conventions.

## Implemented since the baseline

- SQLite-backed buttons and the Trivia menu defer the interaction before admitting work to a bounded executor. Storage errors, expired controls, and ownership failures no longer share the same response. The per-message lease still covers Discord edits and state updates.
- Trivia skips questions that exceed the embed field limit. It continues with valid questions or releases the channel reservation and explains the issue if none fit. Answer buttons now carry opaque choice IDs, and the active round validates the message and choice before awarding points. Old buttons report the round as inactive after restart.
- Updated SQLite JDBC, SnakeYAML, jsoup, JSON-java, SLF4J, JUnit, and the Maven resources, compiler, Surefire, and assembly plugins. The build remains on Java 21 and JDA 6.8.0. Sonar, OWASP, and the Tink-related overrides remain unchanged pending CI and transitive review.
- One immutable command catalog supplies listeners, slash and prefix help, alias lookups, `/botinfo`, autocomplete, and slash sync. `/help` and `hideko help` share the same categorized overview, with each listing only its own command interface. `Cache` no longer owns listener registries. The versioned command snapshot is unchanged. Set `prefix-commands-enabled: false` to omit both prefix commands and the privileged content intent; existing installations remain enabled by default.
- Urban pagination restores the saved page if SQLite rejects an update after Discord accepted it. If that restore fails, a click on the out-of-sync controls reloads the saved page without applying the requested navigation. Older controls still work, and the database schema is unchanged.
- JDA is on 6.8.0, JSON is handled with the Jackson version JDA brings at runtime (JSON-java is gone), and the nullability annotations used in sources are declared directly. Each slash command declares its own category, `bot-color` accepts `#RRGGBB`, is resolved once when loading and falls back to pink on an unknown value, Urban Dictionary terms keep non-ASCII letters, coin flip delivery failures are reported, and incomplete slash commands fail to compile.
- The updated offline suite and packaged JAR have been verified with JDK 21 on Linux x86-64. The JAR includes the SQLite ARM64 native library; local verification did not execute on ARM64 or connect to live Discord.

## What the bot does at the baseline

| Area | Behavior at the baseline |
| --- | --- |
| Entry points | 18 global slash commands and 18 prefix command definitions (plus aliases). Prefixes are `hideko` and `hde`, case-insensitive. `alias` and `hi` are prefix-only; `/ping` and owner-only `/die` are slash-only. The [command snapshot](../src/test/resources/contracts/commands.json) lists the exact contract. |
| Server tools | `ban`, `kick`, `timeout`, `clear`, and `say`. They check the caller and the bot's permissions; user moderation also checks role hierarchy. `clear` paginates history, reports partial failure, and skips messages too old for bulk deletion. `say` suppresses mentions. |
| Profiles and bot info | `avatar` and `banner` offer slash size autocomplete and use the Discord CDN to verify available sizes. `help`, `botinfo`, and `invite` expose command discovery, runtime information, and a least-privilege invite. |
| Fun | `8ball`, `coinflip` (with a reflip button), `diceroll`, and `lovecalc` (a short-lived score per unordered user pair). Local randomness works without Random.org; when configured, Random.org only supplements the local seed. |
| Interactive lookups and games | `urban` scrapes Urban Dictionary and paginates results with buttons. `trivia` loads categories and questions from Open Trivia DB; the command author starts one session per text channel, then players answer timed rounds and get a scoreboard. |
| Operations | Updates Discord presence, optionally pings a heartbeat URL, and expires interactive controls. `verbose` enables diagnostic message-ID logging, not message content; `refresh` forces a global slash-command sync. |

## Architecture at the baseline

- **Startup:** [`HidekoBot`](../src/main/java/wtf/beatrice/hidekobot/HidekoBot.java) creates `config.yml` and exits on first run. On later runs it checks config, initializes SQLite, starts JDA and waits for readiness, wires listeners and commands, then starts the scheduled work. It compares local slash definitions with Discord at startup and replaces the global list if it differs. Shutdown stops the executors, JDA, and SQLite.
- **Dispatch:** [`listeners`](../src/main/java/wtf/beatrice/hidekobot/listeners) route slash, prefix, autocomplete, and component events. `commands/slash` and `commands/message` adapt each interface; `commands/base` contains shared behavior but also embeds, JDA objects, and several external clients. `objects/commands` defines command interfaces; `objects/fun` contains game and definition models. A virtual-thread executor caps admitted command work without queueing unacknowledged commands. The button path does not currently use that executor.
- **State:** [`Cache`](../src/main/java/wtf/beatrice/hidekobot/Cache.java) is also a global service locator: it exposes config, the database, listener registries, metadata, and a scheduler. `Trivia` already takes dependencies through its constructor and keeps sessions in memory. [`DatabaseSource`](../src/main/java/wtf/beatrice/hidekobot/datasources/DatabaseSource.java) uses one synchronized SQLite connection for component ownership, expiration, and Urban Dictionary pages. Schema v1 automatically migrates and retires the legacy interaction tables. The per-message lease coordinates edits and cleanup in one process. Expiration and retry deadlines are stored separately; live game sessions do not survive restart.
- **Background work:** A single scheduler handles presence, interaction cleanup and trivia timers, among other short tasks; periodic HTTP integrations use a separate pool. Cleanup submits Discord REST actions asynchronously. Trivia combines timers and async Discord sends; its provider calls are separate from the round timer.
- **Delivery:** `pom.xml` targets Java 21 and uses JDA 6.7.0. Maven builds a standalone JAR with dependencies. Drone builds on Linux ARM64 with Java 21, runs dependency and code analysis, and deploys to Nexus on promotion.

## Findings and priorities at the baseline

| Priority | Finding | Proposed change |
| --- | --- | --- |
| High | **Button handlers can miss Discord's acknowledgement deadline.** Coinflip, dismissal, and Urban pagination read synchronized SQLite state on the JDA event thread before acknowledging. A local exclusive SQLite lock reproduced a roughly three-second wait and `SQLITE_BUSY`; the store returned `false`, indistinguishable from an authorization miss. Discord requires an initial response within [three seconds](https://docs.discord.com/developers/interactions/receiving-and-responding). | Defer before storage work and dispatch it off the event thread with bounded concurrency. Return distinct outcomes for unauthorized, expired, and storage unavailable; test slow SQLite, contention, and exactly one acknowledgement. |
| High | **A long Trivia question can abort a session.** `OpenTriviaClient` accepts a nonblank question of any length within the response budget; `TriviaTask` puts it directly in an embed field. A local probe with the packaged JDA confirmed that 1,024 characters fit and 1,025 throw. `TriviaTask` then aborts instead of continuing. | Bound or reject oversized provider entries before sending, test the exact boundary, and keep a bad question from discarding the remaining valid rounds. |
| Medium | **The Trivia component metadata identifies the correct answer.** `TriviaTask` uses different IDs for correct and incorrect choices and `Trivia` scores from that classification. Shuffling visible choices does not hide it. | Use opaque choice IDs and resolve correctness against the active round on the server. Keep one answer per player and test that stale buttons cannot score. |
| Medium | **Slash-only operation is not configurable.** Startup always requests `MESSAGE_CONTENT`, even if the operator only intends to use slash commands. Discord can reject the gateway connection when the [privileged intent](https://docs.discord.com/developers/gateway/you-might-not-need-a-privileged-intent) is not enabled or approved. | If both interfaces are kept, tie the privileged intent and prefix listener to a setting; preserve the current default for existing installs. Also test help and diagnostics with prefixes disabled. |
| Medium | **Discord edits and SQLite state do not commit together.** Urban pagination renders the new page first and then persists it. If the Discord edit succeeds and the write fails, the visible page and DB can disagree. Separately, Urban parsing depends on the provider's HTML, and normalization discards punctuation and non-ASCII letters. | Define recovery after a failed state write. Add fixture coverage for actual terms and page shapes before changing normalization or the provider. Keep not-found distinct from an upstream failure. |
| Measure first | **I/O limits and contention are uneven.** Image size probes cache successes but concurrent misses for the same image can repeat HTTP calls. Moderation and batched `clear` use synchronous JDA actions on command workers, sharing capacity with slower features. Cleanup and round timers also share a scheduler. | Measure acknowledgement latency, executor saturation, SQLite latency, and cleanup backlog; compare those with provider timings. Add deadlines, coalescing, or workload separation only where measurements or a reproduced failure justify them. |

JDA 6.7.0 changed channel behavior for interactions with [channel obfuscation](https://github.com/discord-jda/JDA/releases/tag/v6.7.0). Existing checks are worth keeping: verify separately in Discord staging with normal and restricted channels, threads, DMs, missing permissions, and ordinary members. Offline tests alone cannot establish production compatibility.

## Dependency review at the baseline

[Maven Central](https://repo.maven.apache.org/maven2/) metadata and the [JDA releases](https://github.com/discord-jda/JDA/releases/) show JDA 6.7.0 already at the latest stable release checked for this assessment. The runtime and build versions in `pom.xml` remain authoritative. Stable update candidates found include:

| Group | Candidates (current → available at review) |
| --- | --- |
| Runtime and parsing | SLF4J API and simple 2.0.19 → 2.0.20; SQLite JDBC 3.51.2.0 → 3.55.0.0; SnakeYAML 2.6 → 2.7; jsoup 1.22.1 → 1.24.1; JSON-java 20250517 → 20260814. |
| Tests and build | JUnit 6.0.3 → 6.1.3; Maven resources, compiler, Surefire and assembly plugins have newer stable lines. Review Sonar and OWASP separately against the actual CI configuration. |
| Transitive overrides | Gson and Protobuf are resolved through JDA's Tink dependency. Reassess the existing overrides against JDA's published dependencies before bumping them independently. |

Availability does not imply compatibility or security impact. Review release notes and CI advisories, update in small groups on JDK 21, and exercise the packaged JAR for SQLite and packaging changes. No vulnerability scan or dependency upgrade was run as part of this assessment.

## Recommended sequence

1. **Keep the baseline and fix failures.** Preserve `CommandContractTest` and the migration fixtures; add regression tests for SQLite contention and Trivia input limits. Fix those locally before moving packages or rewriting the dispatcher.
2. **Update dependencies independently.** Verify on JDK 21 and CI's ARM64 environment. Keep Java 21 as the supported baseline unless there is a deployment reason to change it. Validate the JAR in a staging instance with a fresh database and a copy of the previous schema.
3. **Extract the application wiring and a single command catalog.** Own JDA, executors, and storage in an explicit lifecycle. Build an immutable catalog for dispatch, help, aliases, autocomplete, and sync; reject duplicate registrations. Replace `Cache` references incrementally with constructor dependencies without changing command definitions.
4. **Separate features one at a time.** Keep one Maven module. Group related behavior by feature, put JDA at the edge, and use typed config and persistence APIs. Trivia is a useful first slice because its service already has explicit dependencies; follow with interaction persistence and Urban pagination. Move external clients out of `commands/base` with their tests. Remove unused legacy code as each slice is replaced.
5. **Use measurements and staging to guide the remaining work.** Measure before optimizing cache or SQL usage. In staging, check startup and slash sync, permissions and hierarchy, both command interfaces, component expiry after restart, and upstream errors. Do not combine feature removals with structural refactoring.

Recommended product default: keep the current features and both interfaces, then make prefix support optional for installations that only want slash commands. Removing prefixes, Urban Dictionary, or optional integrations should be a separate decision, not an incidental effect of the upgrade.

## Verification at the baseline

- `./mvnw -o clean verify` passed: 108 tests, no failures or skips, and the standalone JAR built. The local runtime was JDK 25; compilation targeted Java 21. JDK 21 execution, ARM64 packaging, and live Discord and provider checks were not run.
- The packaged JAR created a config and exited successfully in a temporary directory. A second run with the untouched template exited with code 1 without creating a database or contacting Discord.
- Local probes reproduced the SQLite lock wait and the JDA embed-field limit described above. No production config, credentials, or database were used.
