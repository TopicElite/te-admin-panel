# Mitmachen

Dieser Teil ist für alle, die am TE Admin Panel selbst arbeiten wollen: einen Fehler beheben, eine Funktion
ergänzen, ein Skript gegen die Bridge oder die API schreiben. Wie man das Panel für eine Community betreibt,
steht unter [Administration](index.de.md), wie man damit arbeitet, im [Handbuch](handbook/index.de.md).

## Wie eine Änderung hineinkommt { #how-a-change-gets-in }

Die Regeln für Issues, Pull Requests, Commit-Nachrichten und die Lizenz von Beiträgen stehen in
[CONTRIBUTING.md](../CONTRIBUTING.md); der [Verhaltenskodex](../CODE_OF_CONDUCT.md) gilt überall.
Sicherheitsprobleme gehören nie in ein Issue: siehe [SECURITY.md](../SECURITY.md).

## Seiten in diesem Teil { #pages }

| Seite | Worum es geht |
|---|---|
| [Entwicklung](development.de.md) | die lokale Umgebung mit Docker: Panel, Panel-Datenbanken, FiveM-Testserver, Keycloak; Texte und Sprachen |
| [Kotlin für Java-Entwickler](kotlin-for-java-developers.de.md) | das Wenige, worin Kotlin sich von Java unterscheidet, mit Beispielen aus diesem Code |
| [Architektur](architecture.de.md) | Stack, Schichten und Pakete, Wege einer Anfrage, Anmeldung und Rechte, Datenbanken, Module, Discord, Oberfläche |
| [API](api.de.md) | die REST-API unter `/api/v1` mit persönlichen Tokens |
| [Bridge-Schnittstelle](bridge-api.de.md) | Exports von `te_bridge`, signierte Anfragen, Routen der Bridge |

## FiveM-Resources { #fivem-resources }

Lua in den `te_*`-Resources hört zu, statt abzufragen: Zustand kommt über Events oder State-Bags in einen
Zwischenspeicher, Abfragen auf Zeit sichern nur ein verpasstes Event ab, und in einer Schleife, die je Frame
läuft, wird kein Export aufgerufen. Die Regel und wohin welcher Zustand gehört:
[Zuhören statt abfragen](bridge-api.de.md#zuhoren-statt-abfragen).

## Doku { #documentation }

Die Doku liegt in `docs/` und wird mit MkDocs Material gebaut: jede Seite auf Englisch (`seite.md`) und
Deutsch (`seite.de.md`), beide im selben Commit. Das Handbuch in `docs/handbook/` wird zusätzlich mit dem
Panel ausgeliefert und dort unter **Handbuch** angezeigt. Es nutzt deshalb nur einfaches Markdown:
Überschriften mit festem `{ #anker }`, Listen, Tabellen, Links und die Hinweiskästen `note`, `tip`,
`warning` und `danger`, kein HTML. Eine Überschrift kann `data-rights="…"` tragen; dann sehen ihren Abschnitt
nur Teammitglieder mit einem der genannten Rechte.

Die Website lässt sich lokal mit `scripts/docs/mkdocs.sh serve` ansehen; der Build ist strikt, ein kaputter
Link oder Anker lässt ihn scheitern.
