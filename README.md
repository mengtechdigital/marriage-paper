# marriage-paper

A PaperMC plugin that turns marriage into an SMP comedy bit — random **Husband / Wife** roles, chat prefixes, drama broadcasts, friendly-fire immunity between partners, and a "ball-and-chain" separation-damage mechanic.

> Built for **Paper 1.21.x**, requires **Java 21+**.

---

## Highlights

- **Propose / accept / divorce** — `/marriage propose <player>`, `/m accept`, `/m deny`, `/m divorce`, `/m info`, `/m list`. Aliased to `/m`.
- **Random role assignment** — when a proposal is accepted, one partner is randomly tagged **Husband** and the other **Wife**. Roles are permanent for the duration of the marriage; the joke depends on people getting stuck.
- **Chat & tab prefixes** — partners get `[Husband of <name>]` / `[Wife of <name>]` in chat and a colored tag in tab. Configurable formats.
- **Bachelor title after divorce** — divorced players wear a `[Bachelor]` tag for 24 hours (configurable). Auto-expires via a scheduled task.
- **Friendly-fire immunity** — partners cannot damage each other (melee, projectiles, splash potions, etc). They literally can't divorce by axe.
- **Separation damage ("ball and chain")** — when partners drift past `max-distance` blocks in the same dimension, the offender takes periodic damage with a configurable warning message. Cross-dimension is off by default — being in the Nether shouldn't kill your spouse.
- **Drama broadcasts** — server-wide messages on proposal, marriage, divorce, and partner death. Per-player cooldown stops respawn loops or void-fall chains spamming chat.
- **SQLite-backed persistence** — marriages, proposals, and bachelor expiries survive restarts. DB file lives in the plugin data folder.
- **Name cache** — last-known names are cached so offline-partner messages don't render as `null`.
- **Reloadable config & messages** — `/marriage reload` re-reads `config.yml` and `messages.yml` without a restart.

---

## Install

1. Drop `Marriage.jar` into your server's `plugins/` folder.
2. Restart. It generates `plugins/Marriage/config.yml`, `messages.yml`, and `marriage.db`.
3. Tweak to taste, then run `/marriage reload`.

---

## Commands & permissions

| Command | Permission | Description |
|---|---|---|
| `/marriage` (or `/m`) | `marriage.use` (true) | Show usage / help |
| `/m propose <player>` | `marriage.use` | Send a marriage proposal |
| `/m accept` | `marriage.use` | Accept the pending proposal |
| `/m deny` | `marriage.use` | Deny the pending proposal |
| `/m divorce` | `marriage.use` | End your current marriage |
| `/m info` | `marriage.use` | Show your marriage status |
| `/m list` | `marriage.use` | List active marriages on the server |
| `/m reload` | `marriage.reload` (op) | Reload `config.yml` and `messages.yml` |

---

## Configuration

See [config.yml](marriage/src/main/resources/config.yml) and [messages.yml](marriage/src/main/resources/messages.yml) for the annotated defaults. Highlights:

- `proposal-timeout-seconds` (default 60) — how long a pending proposal stays open.
- `roles.primary` / `roles.secondary` (default `Husband` / `Wife`) — labels used in prefixes.
- `bachelor-title-hours` (default 24) — how long the post-divorce `[Bachelor]` tag sticks.
- `friendly-fire.enabled` (default true) — partners cannot damage each other.
- `separation.enabled` (default true) — distance-based damage ticks.
- `separation.max-distance` (default 64) — blocks before damage starts.
- `separation.damage-per-tick` (default 1.0) — half-hearts per tick.
- `separation.tick-period-seconds` (default 5) — seconds between ticks.
- `separation.cross-dimension` (default false) — also apply across dimensions.
- `partner-death-cooldown-seconds` (default 10) — minimum seconds between partner-death broadcasts for the same player.

---

## Build

```bash
cd marriage
./mvnw -DskipTests package
```

Produces `marriage/target/Marriage.jar`.

The repo bundles `apache-maven-3.9.9/` so `mvnw` works without a system Maven install (not committed — download separately or use your own Maven).
