# HidekoBot contributor guide

## Build and verification

- Use the Maven Wrapper and JDK 21, the minimum runtime and the CI baseline.
  Keep `maven.compiler.release` and the CI runtime aligned. See [README.MD](README.MD) for build, startup, and release commands.
- Start with `./mvnw -Dtest=TestClass test`, then run `./mvnw clean verify` before handing off executable changes. Use `-o` only when dependencies are already cached.
- Keep automated tests independent of Discord and external services. Use JUnit and Mockito, local HTTP fixtures, temporary SQLite databases, and injected clocks or schedulers rather than sleeps. Exercise the packaged JAR for startup or packaging changes.
- For Discord-facing changes that mocks cannot verify, use a separate staging bot, server, and database. Do not sync commands against production to test a change.

## Java style

- Declare local variable types explicitly in production code and tests. Do not use Java's `var`, including in enhanced `for` loops and try-with-resources.

## Architecture and compatibility

- Treat `HidekoBot` as the composition root. Pass configuration, clocks, executors, clients, and stores explicitly. Do not add new state or service lookups to the legacy `Cache`.
- Keep slash and prefix handlers as JDA adapters: parse arguments, acknowledge, and present results. Share feature rules where the two interfaces really behave alike. Avoid adding JDA types to new business rules or persistence APIs unless the abstraction is specifically about Discord.
- Use the versioned [command contract](src/test/resources/contracts/commands.json) to preserve names, aliases, arguments, autocomplete, and declared permissions and contexts. Preserve component IDs that are still live, or handle their transition explicitly.
- Change public behavior deliberately. If a command contract change is intentional, run `./mvnw -Dtest=CommandContractTest -Dhideko.updateCommandContracts=true test`, review the diff, and rerun the test without the update flag. Do not regenerate the fixture to hide a regression.
- Keep existing `config.yml` keys and `db.sqlite` upgrades working unless a breaking change is agreed. Version schema changes, migrate transactionally, and test fresh and legacy files. Document backup and rollback when changing on-disk state.

## Discord, concurrency, and I/O

- Keep blocking network and SQLite calls off JDA's event thread. Acknowledge an interaction exactly once within Discord's deadline; defer before slow work and report results or failures through the hook. Bound in-flight work, network timeouts, retries, and retained state.
- Check permissions and hierarchy for the caller and the bot. Keep moderation and `say` server-only, distinguish the caller's permissions from the bot's on obfuscated channel snapshots, and do not request Administrator for the invite. Suppress unwanted mentions when echoing untrusted text.
- Enforce component ownership and expiration independently of whether buttons appear enabled. Preserve per-message serialization across edits and cleanup; release the lease on failure and distinguish missing state from a storage error in new code.
- Validate external responses against Discord's length and component limits before rendering. Keep secrets, live configuration, database files, message bodies, and attachment URLs out of logs, fixtures, and commits.
- Update dependencies separately from behavior changes. Review upstream release notes and the resolved dependency tree, justify transitive overrides, and verify on JDK 21 before changing the supported baseline. Measure suspected bottlenecks before adopting a new framework, cache, storage engine, or threading model.

See [the modernization assessment](docs/modernization.md) for the current design and proposed order of work.
