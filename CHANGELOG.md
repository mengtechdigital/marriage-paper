# Changelog

All notable changes to this project are documented here.

## [1.0.1] — 2026-04-29

### Fixed
- **Prefix is now visible on LuckPerms-driven servers.** On servers running a chat/tab plugin that reads `%luckperms_prefix%` (DeluxeChat, EssentialsX Chat, TAB, etc.), the chat plugin rebuilds the format from scratch at `EventPriority.HIGHEST` and overwrites our `AsyncPlayerChatEvent#setFormat`, so the marriage label silently disappeared. The plugin now soft-depends on **LuckPerms** and, when present, sets the marriage / bachelor label as a **transient `PrefixNode`** (weight 1000) on the player. Any plugin reading LP's prefix metadata — chat, tab, nameplate, scoreboard — picks it up automatically. The legacy `setFormat` path is retained as a fallback when LuckPerms is absent.

### Build
- Added `net.luckperms:api:5.4` (`provided`) and the `https://repo.lucko.me/` repository.

## [1.0.0] — 2026-04-29

Initial release. Comedic SMP marriage plugin — random Husband/Wife roles, chat prefixes, drama broadcasts, friendly-fire immunity between partners, and a separation-damage "ball and chain" mechanic.

### Added
- **Propose / accept / divorce flow.** `/marriage propose <player>`, `/m accept`, `/m deny`, `/m divorce`, `/m info`, `/m list`, `/m reload`. Aliased to `/m`. Tab-completed.
- **Pending-proposal store.** Proposals auto-expire after `proposal-timeout-seconds` (default 60). Sender is notified on expiry.
- **Random role assignment.** On accept, one partner is randomly tagged `Husband` and the other `Wife`. Roles are permanent for the marriage — the joke depends on people getting stuck.
- **Chat & tab prefixes.** Partners get `[Husband of <name>]` / `[Wife of <name>]` in chat and a colored tag in tab. `PrefixUpdater` keeps tab in sync on join, marriage, divorce, and partner-name changes.
- **Bachelor title.** Divorced players wear `[Bachelor]` for 24 hours (configurable). `BachelorExpiryTask` clears the tag when the timer runs out.
- **Friendly-fire immunity.** `FriendlyFireListener` cancels partner-vs-partner damage — melee, projectiles, splash potions, lingering potions, area-effect clouds.
- **Separation damage.** `SeparationDamageTask` applies periodic damage when partners drift past `max-distance` blocks in the same dimension. Configurable damage, period, max distance, cross-dimension toggle, and warning message. Default cross-dimension is `false` — Nether trips don't kill your spouse.
- **Drama broadcasts.** `DeathDramaListener` broadcasts partner-death messages with a per-player cooldown (`partner-death-cooldown-seconds`, default 10) so respawn loops and void-fall chains don't spam chat. Proposal / marriage / divorce broadcasts via `DramaBroadcaster`.
- **SQLite persistence.** `SqliteMarriageStore` (xerial sqlite-jdbc 3.46.1.0). Marriages, proposals, bachelor expiries, and a name cache all survive restarts. DB file is `marriage.db` in the plugin data folder (configurable).
- **Name cache.** `NameCache` keeps last-known names so messages about offline partners render correctly.
- **Reloadable config & messages.** `/marriage reload` re-reads `config.yml` and `messages.yml` without a restart.
- **Permissions.** `marriage.use` (default true), `marriage.reload` (default op).

### Build
- Java 21, Paper API 1.21.1, Maven.
- Shaded `org.xerial:sqlite-jdbc:3.46.1.0` is **not** relocated — the bundled native lib has hardcoded `Java_org_sqlite_*` JNI symbols. Each plugin classloader loads its own copy.
- `mvnw` wrapper bundled. `apache-maven-3.9.9` is gitignored — download per machine or use a system Maven.
