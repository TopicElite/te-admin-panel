# Contributing

Thanks for helping with the TE Admin Panel. This file says how to get a change in.

## Before you start

- **Bugs:** open an issue with the bug template. Search first; add to an existing issue rather than
  opening a second one.
- **Features and larger changes:** open an issue and describe the idea before you write code. That
  saves you work if it does not fit, or if someone else is already on it.
- **Security problems** never go into an issue: see [SECURITY](SECURITY.md).
- Be kind: the [code of conduct](CODE_OF_CONDUCT.md) applies everywhere in this project.

## License of contributions

The project is licensed under the [GNU Affero General Public License v3.0](LICENSE) or any later
version (`AGPL-3.0-or-later`). By opening a pull request you agree that your contribution is published under the
same license, and you confirm that you have the right to do so (it is your own work, or you may
contribute it under these terms). There is no separate contributor license agreement.

Do not copy code from projects with an incompatible license, and name the source and license when
you take code from a compatible one.

## Development setup

The panel is a Kotlin / Spring Boot application with Thymeleaf templates and no front-end build step.

**You know Java but not Kotlin?** That is enough to contribute. Kotlin runs on the same JVM with the
same libraries and annotations; [Kotlin for Java developers](docs/kotlin-for-java-developers.md) covers
the few things that differ, with examples from this code base. IntelliJ IDEA converts Java code to
Kotlin (paste Java into a `.kt` file), and reviewers help with the idiomatic details.

- JDK 25 (the Gradle wrapper fetches everything else): `./gradlew build` compiles and runs the tests,
  `./gradlew bootRun` starts the panel.
- Docker with Compose for the full environment (panel, panel databases, optional FiveM test server and
  Keycloak): see [development](docs/development.md).
- The tests start MariaDB, MySQL and PostgreSQL with Testcontainers, so Docker must be running.
- Logic in browser scripts that can run without a page has unit tests in `src/test/js/`:
  `node --test src/test/js/*.test.js` (Node 20 or newer, no packages).

## Making a change

1. Fork the repository and create a branch from `main`.
2. Keep the change focused: one topic per pull request. Refactorings go in their own pull request.
3. Follow the existing structure: `controllers → services → repositories → entities`, one feature per
   package. New pages, routes, scheduled jobs and Discord listeners belong to a module
   ([modules](docs/modules.md#for-developers)); a test fails otherwise.
4. **Database:** the schema is managed by Liquibase only. A change to an entity needs a new changeset
   in `src/main/resources/db/changelog/` that works on MariaDB, MySQL and PostgreSQL
   ([databases](docs/database.md)). Never edit a changeset that has been released.
5. **Settings instead of properties:** anything an operator may want to change at runtime is a setting,
   not a property ([configuration](docs/configuration.md)).
6. **Tests:** add or adjust tests for what you change. `./gradlew build` must pass.
7. **Documentation:** update the matching page in `docs/` in the same pull request — a new setting,
   right, module, route or behaviour that is not documented is not done. The pages are also the
   documentation website (MkDocs Material, built by the `Docs` workflow): a new page needs an entry in
   `nav` in `mkdocs.yml`, otherwise the strict build fails. Preview it with
   `scripts/docs/mkdocs.sh serve` (Docker) and open `http://localhost:8000/te-admin-panel/`.
8. **Both languages:** the documentation exists in English (`docs/<page>.md`) and German
   (`docs/<page>.de.md`). Whoever changes a page changes both languages in the same pull request,
   and a new page comes as a pair; the `Docs` workflow fails when one of the two files is missing.
   Links in a German page point to the German pages (`servers.de.md`) and their German anchors. You
   do not write German? Make the change in the English page, copy it into the German page in English,
   and say so in the pull request ("German translation missing"); a maintainer translates it before
   the merge.
9. **Texts:** everything a user reads is a message in `messages.properties` (English) and
   `messages_de.properties` (German), never a literal in a template, script or controller. If you do not
   speak German, add the English text to both files and say so in the pull request; a maintainer
   translates it ([texts and languages](docs/development.md#texts-and-languages)).

10. **FiveM resources: listen, don't poll.** A `te_` resource should cost less than 0.05 ms per frame
    while idle. State that has an event or a state bag (character, job, needs, money, duty, vehicle and
    seat, settings in `GlobalState`) goes into a cache when it changes; getters read the cache. Polling
    is only a rare check against a missed event (seconds to minutes, never per frame), with a comment
    naming the event it backs up. A `Wait(0)` loop runs only while something really has to be drawn or
    read every frame (a marker or prompt in reach); points are looked up by grid cell and the wait grows
    with the distance. Never call an export of another resource inside a `Wait(0)` loop
    (`src/test/js/lua-hot-loops.test.js`; it also allows the own character only through the cached
    `TE.getJob()`/`TE.getCharacterId()`/`TE.isLoaded()`), and never fetch a framework's core object per call. Details:
    [performance rules](docs/bridge-api.md#performance-rules-for-scripts).

### Code style

- English for code, identifiers, comments and commit messages; documentation in English and German
  (point 8 above).
- Kotlin: the official Kotlin coding conventions, four spaces, no wildcard imports.
- Compiler warnings fail the build (`allWarningsAsErrors`). Fix the cause; only where no alternative exists,
  use `@Suppress("…")` on the smallest element with a one-line reason.
- Clear names over comments.
- **Comments in English only, and only where they explain why.** A comment states a pitfall, a reason or a
  contract; it does not retell the code or the history of a change (that is what commit messages are for).
  Language files (`messages_de.properties`, `locales/de.lua` …) are the only place for German. The CI checks it
  (`node scripts/ci/check-comment-language.mjs`); German test data goes in `scripts/ci/check-comment-language.allow`.
  The same script warns (without failing) about comments that read like history: dates (`15.12.`, `2026-12-15`),
  version numbers (`1.2.3`), "previously", "formerly", "used to", "until <date>", "was a bug", "we fixed",
  "incident", "run #", "hotfix", "regression of". Rewrite such a comment to the reason that holds now.
- No new dependency without a reason in the pull request.
- FiveM resources (Lua): listen, do not poll. State comes from events or state bags into a cache, a timer only
  backs up a missed event, no export call in a loop that runs every frame, and the framework core object is
  fetched only by te_bridge ([Listen, do not poll](docs/bridge-api.md#listen-do-not-poll); checked by
  `src/test/js/framework-object.test.js`).
- Never commit secrets, real player data or IDs of a real community, not even in tests. Use obvious
  placeholders.

### Logging in the FiveM resources

`warn` and `error` sent to the te_bridge export `log` always reach the server console and, with the built-in
`discord` provider, the Discord log channel. So a line is `warn` or `error` only when an administrator has to act
on it:

- `error`: data loss or a state nothing repairs by itself (a part that could not go back into storage, a refund
  that failed).
- `warn`: configuration problems, missing dependencies, database failures, the final failure after all retries,
  and client input that cannot happen in normal play (forged values, budget exceeded, impossible timing).
- `info`: at most one start line per resource (for example "ready – 3 workshops"), actions of management or
  admins, money movements worth reading later, one-time migrations.
- `debug`: everything else. A retry that succeeds, routine work (registered, loaded N rows, cleaned up), what
  players do, and refusals players run into in normal play (not enough money, out of range, cooldown, lost a
  minigame).

When the level depends on the reason, decide by the reason rather than logging every refusal as a warning.

### Commit messages

[Conventional Commits](https://www.conventionalcommits.org/), in English:

```
feat(tickets): close tickets after a configurable idle time
fix(txadmin): keep the restart schedule when the server is renamed
docs: explain the SSH host key check
```

Types: `feat`, `fix`, `docs`, `refactor`, `perf`, `test`, `build`, `ci`, `chore`. The scope is the
module or area. A breaking change gets a `!` after the type and a `BREAKING CHANGE:` footer.

## Pull requests

- Fill in the pull request template.
- The CI (build, tests, CodeQL, secret scan) must be green.
- A maintainer reviews the change. Expect questions; small follow-up commits are fine, they are
  squashed when merging.
- Accepted changes are released with the next version; your authorship is kept.

## Releases

Every version brings its release notes along: `src/main/resources/release-notes/<version>.md` (English,
required, for example `1.0.1.md`) and optionally a translation `<version>.<language>.md` (`1.0.1.de.md`).
The first line `# Title` is the title, the rest a short list of points (`- `) written for the team that
uses the panel, not for developers. No other headings.

- The note is committed **before** the tag. Publishing a release `vX.Y.Z` without
  `release-notes/X.Y.Z.md` stops the release workflow; its text becomes the body of the GitHub release
  (nothing generated is added, only a last line linking to the comparison with the previous release).
  A pre-release (`vX.Y.Z-rc.1`) uses the note of `X.Y.Z` when it exists.
- Only the English file is required for the release. Add the translation whenever you can: after an update
  the panel adds the note of every new version to its changelog (**Changelog** in the panel) with all its
  languages and shows it once to every team member in their own language, falling back to English.

The panel, te_bridge, te_staff, te_jobs and te_world each have their own version (Semantic Versioning). A resource
gets a new version only when something in it changed since its last release; the tag `vX.Y.Z` is the version of the
panel. The committed versions are the released ones: the workflow never changes a file. Between two releases
`master` carries the next version of each with `-SNAPSHOT` (`1.2.1-SNAPSHOT`), so a build from the sources never
claims to be a release (it imports no release notes). Versions are ordered after Semantic Versioning,
`1.2.0-SNAPSHOT` before `1.2.0`: the update notices offer the release of its number. Against a `te_bridge_min` a
te_bridge `1.2.0-SNAPSHOT` counts as `1.2.0`, so the resources of the same state do not warn. Releasing `vX.Y.Z`:

1. Set `X.Y.Z` (for a pre-release the full `X.Y.Z-rc.1`) as the fallback version in `build.gradle.kts`. Give every
   resource that changed since the last release a new version in the `version` line of its `fxmanifest.lua`, and
   set every unchanged one back to the version it was released with; commit.
   `scripts/ci/resource-versions.sh panel` lists what changed and what each version says, `--check` fails like the
   release workflow does: a changed resource without a new version (or still `-SNAPSHOT`) stops the release, a new
   version without a change is a warning. Leave `te_bridge_min` alone: it names the oldest te_bridge whose exports a
   resource needs, not the current one; it must not be newer than the te_bridge being released.
2. Commit the release note, then publish the GitHub release with the tag `vX.Y.Z`.
3. The release workflow builds and tests that version and attaches the JAR, SBOM, the ZIPs of the resources with a
   new version (`<resource>-<its version>.zip`) with checksums and build attestations and `versions.json` (newest
   version of each resource, the release that carries its ZIP and its `te_bridge_min`, read by te_bridge for its
   update notice), and pushes the signed and attested image
   ([verifying a release](docs/installation.md#verifying-a-release)).
4. Set the next version of each with `-SNAPSHOT` (`X.Y.Z` becomes `X.Y.(Z+1)-SNAPSHOT`) and commit.

Every resource that uses te_bridge (a `te_bridge` dependency, a file loaded from `@te_bridge/`, or a call through
`exports.te_bridge`) carries `te_bridge_min 'X.Y.Z'` in its manifest. `scripts/ci/check-bridge-min.sh` checks it
on every push and in the release workflow; a missing or malformed entry fails both.

## Reporting bugs well

Include the version (shown on the login page), how you run the panel (JAR or Docker, panel database),
what you did, what you expected and what happened, and the relevant log lines. Remove tokens,
passwords, IP addresses and player data from logs before you post them.
