# Security policy

## Reporting a vulnerability

**Do not open a public issue, discussion or pull request for a security problem.**

Report it privately through GitHub:
**Security → Advisories → [Report a vulnerability](https://github.com/TopicElite/te-admin-panel/security/advisories/new)**.

Please include:

- the version (`vX.Y.Z` on the login page, or the image tag) and how you run it (JAR or Docker);
- what an attacker can do, and what they need for it (no login, a team member's login, a specific
  right, access to the game server …);
- steps to reproduce, ideally against a fresh installation;
- whether the problem is already public or being exploited.

Never send real secrets, player data or database dumps. If a proof needs data, use test values.

## What happens next

| When | What |
|---|---|
| within 7 days | We confirm that we received the report |
| within 30 days | We assess it and tell you whether and how we fix it |
| with the fix | A release, a GitHub security advisory and, if you want, credit by name |

We ask you to keep the problem confidential until the fix is released, or for at most 90 days after
your report, whichever comes first. If a fix needs longer, we agree on a date with you.

## Supported versions

Only the latest minor release gets security fixes. Before 1.0 every release may change things;
update to the latest one before you report.

| Version | Supported |
|---|---|
| latest `x.y` | yes |
| older | no |

## Scope

In scope: the panel itself (this repository), the container image `ghcr.io/topicelite/te-admin-panel`
and the game server resources shipped with it.

Out of scope: problems that need an owner or admin account to harm the same installation (they
already control it), missing hardening of a host or reverse proxy you run, third-party services the
panel talks to (Discord, txAdmin, Grafana …), and findings of automated scanners without a way to
exploit them.

## Running the panel securely

What the panel does to protect itself (headers, Content Security Policy, rate limits) and how to run
it safely is described in [security](docs/security.md); reverse proxy, TLS, secret key, SSH keys and
the systemd hardening in [installation](docs/installation.md#hardening).
