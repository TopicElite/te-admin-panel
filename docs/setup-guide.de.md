# Einrichtungs-Führung

Nach dem ersten Start führt dich das Panel Schritt für Schritt durch alles, was es braucht. Du musst
vorher nicht wissen, wo eine Einstellung liegt: Jeder Schritt zeigt die Felder, die dazugehören, sagt,
wofür sie da sind und was ohne sie nicht geht, und verlinkt ins Handbuch.

Die Führung liegt unter **Einstellungen → Führung** (`/settings/guide`). Owner und Admins können sie
öffnen.

## Wann sie erscheint

- **Erster Login:** Ein Owner, der sich anmeldet, ohne eine bestimmte Seite aufgerufen zu haben, landet
  in der Führung, solange noch nichts eingerichtet ist (kein Schritt erledigt oder übersprungen). Sprache und
  Zeitzone aus `/setup` bleiben bei dieser Prüfung außen vor, obwohl der Schritt Erscheinungsbild sie schon als
  erledigt zeigt. Die Startadresse des Panels (`/` oder `/dashboard`) gilt dabei nicht
  als bestimmte Seite. Alle anderen landen auf dem Dashboard.
- **Dashboard:** Solange ein Schritt offen ist, sehen Owner und Admins eine schmale Karte
  „Einrichtung: x von y“ mit **Weiter**, das den nächsten offenen Schritt öffnet.
- **Ausblenden:** Die Übersicht hat **Führung ausblenden**. Die Karte verschwindet, und die Führung
  öffnet sich nach dem Login nicht mehr; unter Einstellungen bleibt sie erreichbar.

Die Führung verdeckt nie eine andere Seite.

## Schritte

| Schritt | Was du einstellst | Erledigt, wenn | Problem, wenn |
|---|---|---|---|
| Erscheinungsbild | Systemsprache und Zeitzone (beide auch in `/setup` gewählt), Name des Panels, Kurzname und Name der Community; Farben, Links, Logo und Bilder im Reiter Erscheinungsbild | die Systemzeitzone gewählt ist (gespeichert, auch als `UTC`, im Formular, in `/setup` oder über `PANEL_SETTING_GENERAL_TIME_ZONE`); der bloße Standard UTC zählt nicht, der Schritt bleibt dann offen und sagt das. Wer UTC ohne Speichern behalten will, überspringt ihn | — |
| Module wählen | Welche Module (Funktionen) das Panel anbietet; Integrationen, die du nutzen willst, hier einschalten, sonst erscheint der Schritt *Integrationen* nicht | irgendein Modul einmal geschaltet wurde | — |
| Discord-Bot | Bot-Token, Server-ID und „Diese Instanz sendet an Discord“ (aus bei einer zweiten Instanz mit demselben Bot); der Schritt erklärt das Developer Portal und die nötigen Intents und bietet einen Einladungslink mit den nötigen Berechtigungen an | der Bot verbunden ist | die Verbindung fehlgeschlagen ist (Grund wird angezeigt) |
| Rollen | Welche Discord-Rollen als Team, Whitelist usw. zählen | eine Team-Rolle gewählt ist | „Whitelist erforderlich“ an ist, sich aber nicht prüfen lässt |
| Kanäle | Wohin das Panel postet | mindestens ein Kanal gewählt ist | — |
| FiveM-Server | Server mit Dateizugriff, txAdmin, Spiel-Datenbank und Bridge; **Verbindung testen** je Server; die Aufgaben *Arbeitsserver* und *Standard-Ziel* (welcher Server generierte Dateien bekommt, welcher das Standard-Ziel für Deploys ist) | ein Server existiert, der Hauptserver eine Spiel-Datenbank hat und jede Aufgabe einen Server hat oder eindeutig ist (noch offen, solange es mehrere Server der passenden Art gibt und keiner gewählt ist) | ein SSH-Server keinen bestätigten Host-Key hat |
| Integrationen | Zugangsdaten der eingeschalteten Integrationen (Grafana, Twitch, Plane, CheaterStats); jede verlinkt auf ihre Seite unter **Integrationen** mit **Verbindung testen** | jede eingeschaltete Integration mindestens eine gespeicherte Einstellung hat (leere Felder werden als Hinweis aufgelistet) | — |
| Team und Admins | Admins und Teammitglieder | es einen Admin gibt oder ein aktives Teammitglied mit Team-Rolle, das kein Owner ist | — |
| Weitere Anmeldewege | Optionale weitere Login-Anbieter (OpenID Connect, OAuth2) neben Discord ([Login-Anbieter](login-providers.de.md)); überspring den Schritt, wenn dir Discord reicht | ein Anbieter bereit ist | ein eingeschalteter Anbieter nicht funktioniert (Grund wird angezeigt) |

- **Die Reihenfolge folgt den Abhängigkeiten.** Rollen und Kanäle brauchen den verbundenen Bot. Bis
  dahin stehen sie mit einem Hinweis auf *wartet* und lassen sich überspringen.
- **Schritte abgeschalteter Module verschwinden.** Der Schritt Integrationen erscheint nur, solange eine
  Integration eingeschaltet ist; ab Werk sind alle aus. Roadmap und Website gehört zur
  Changelog-Funktion und ist nicht Teil dieses Schritts.
- **Schritte nur für Owner** (Team und Admins: nur Owner vergeben das Admin-Recht; Weitere Anmeldewege:
  nur Owner ändern den Login) sind gekennzeichnet. Admins sehen
  sie nur lesend und können sie nicht überspringen.

## Wie der Zustand berechnet wird

Der Zustand eines Schritts (offen, erledigt, übersprungen, Problem, wartet) wird bei jedem Laden der
Seite aus den echten Einstellungen berechnet. Abgehakt wird nichts: Was du in den Reitern der
Einstellungen konfigurierst, zählt genauso. Die Führung speichert nur zwei Dinge, als Einstellungen in
der Panel-Datenbank:

| Schlüssel | Bedeutung |
|---|---|
| `onboarding.skipped` | Schritte, die du übersprungen hast (Schlüssel, durch Kommas getrennt) |
| `onboarding.hidden` | die Führung ist auf dem Dashboard und nach dem Login ausgeblendet |

Verbindungstests werden nicht gespeichert; ihr Ergebnis steht im Schritt, nachdem du sie ausgeführt hast.

## Speichern

Die Schritte nutzen dieselben Formulare, dieselbe Prüfung und dasselbe Protokoll wie die Reiter der
Einstellungen. Geheimnisse werden nie an den Browser zurückgeschickt. Ein Schritt, der nur einige Felder
eines Reiters zeigt, speichert auch nur diese Felder. Nach dem Speichern kehrst du zum Schritt zurück;
ein Fehler wird dort angezeigt.

Jeder Schritt hat **Zurück**, **Überspringen** und **Weiter**. Einen übersprungenen Schritt kannst du
wieder aufnehmen.

## Einladungslink für den Bot

Der Einladungslink nutzt die Client-ID des Discord-Logins (**Einstellungen → Anmeldung**) und fragt
diese Berechtigungen an, nie *Administrator*: View Channels, Manage Channels, Manage Permissions, Manage
Roles, Manage Server (Einladungen verfolgen), View Audit Log, Ban Members, Timeout Members, Send
Messages, Send Messages in Threads, Create Public Threads, Create Private Threads, Manage Threads, Embed
Links, Attach Files, Read Message History, Manage Messages, Mention Everyone, Connect, Move Members.
Gehört der Bot zu einer anderen Discord-Application als der Login, wähl im URL-Generator dieser
Application dieselben Berechtigungen. Zum Bot selbst siehe [Discord](discord.de.md).

## Für Entwickler

Ein Schritt ist eine Spring-Bean, die `SetupGuideStep` implementiert (Paket `onboarding`). Ein Modul
fügt einen eigenen Schritt hinzu, indem es einen mit `module` auf seinen Schlüssel, einer `order` und
bei Bedarf `requires` deklariert. Der Schritt berechnet seinen Zustand in `status()` und rendert ein
Thymeleaf-Fragment, dessen Formulare mit dem versteckten Feld `guide=<step key>` an die vorhandenen
Endpunkte posten.
