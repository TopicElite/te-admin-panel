# Contributing

This part is for people who want to work on the TE Admin Panel itself: fix a bug, add a feature, write a
script against the bridge or the API. How to run the panel for a community is in
[Administration](index.md), how to work with it in the [user guide](handbook/index.md).

## How a change gets in { #how-a-change-gets-in }

The rules for issues, pull requests, commit messages and the license of contributions are in
[CONTRIBUTING.md](../CONTRIBUTING.md); the [code of conduct](../CODE_OF_CONDUCT.md) applies everywhere.
Security problems never go into an issue: see [SECURITY.md](../SECURITY.md).

## Pages in this part { #pages }

| Page | What it covers |
|---|---|
| [Development](development.md) | the local environment with Docker: panel, panel databases, FiveM test server, Keycloak; texts and languages |
| [Kotlin for Java developers](kotlin-for-java-developers.md) | the few things in Kotlin that differ from Java, with examples from this code base |
| [Architecture](architecture.md) | stack, layers and packages, request paths, login and permissions, databases, modules, Discord, frontend |
| [API](api.md) | the REST API under `/api/v1` with personal tokens |
| [Bridge interface](bridge-api.md) | exports of `te_bridge`, signed requests, routes of the bridge |

## FiveM resources { #fivem-resources }

Lua in the `te_*` resources listens instead of polling: state comes from events or state bags into a cache,
reading on a timer only backs up a missed event, and no export is called in a loop that runs every frame. The
rule and where each kind of state belongs: [Listen, do not poll](bridge-api.md#listen-do-not-poll).

## Documentation { #documentation }

The documentation lives in `docs/` and is built with MkDocs Material: every page in English (`page.md`)
and German (`page.de.md`), both in the same commit. The user guide in `docs/handbook/` is also shipped in
the panel and shown under **User guide**, so it uses only plain Markdown: headings with a fixed
`{ #anchor }`, lists, tables, links and the admonitions `note`, `tip`, `warning` and `danger`, no HTML. A
heading may carry `data-rights="…"` to hide its section from people without one of the listed permissions.

Preview the website locally with `scripts/docs/mkdocs.sh serve`; the build is strict, so a broken link or
anchor fails it.
