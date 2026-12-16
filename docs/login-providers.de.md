# Weitere Login-Anbieter (SSO)

Neben Discord kann sich das Team über deinen eigenen Login-Dienst anmelden: jeden **OpenID-Connect**-Anbieter
(Keycloak, Authentik, Authelia, Zitadel, Microsoft Entra, Google …) oder einen reinen
**OAuth2**-Anbieter (GitHub, Twitch, ein eigenes SSO ohne OIDC). Mehrere Anbieter können gleichzeitig
aktiv sein; die Login-Seite zeigt einen Knopf je Anbieter.

## Discord bleibt Pflicht

Das Panel lebt von Discord (Bot, Rollen, Tickets, Sanktionen), deshalb behält jedes Panel-Konto seine
Discord-ID. Owner (`panel.owners`), das Admin-Recht, die Teamzugehörigkeit und alle Rechte hängen an
dieser ID.

- **Erster Login über einen Anbieter:** Nachdem der Anbieter die Person bestätigt hat, fragt das Panel
  einmal nach einem Discord-Login (nur Scope `identify`: Discord-ID und Name) und verknüpft beide Konten.
- **Danach** reicht der Anbieter allein.
- Ein Discord-Konto lässt sich je Anbieter mit **einer** Identität verknüpfen. Eine zweite Identität
  desselben Anbieters kann es nicht übernehmen; eine alte Verknüpfung löst ein Owner auf der Seite des
  Anbieters unter *Verknüpfte Konten*.
- Die Verknüpfung muss innerhalb von 10 Minuten nach dem Anbieter-Login abgeschlossen sein.

Ohne funktionierenden Discord-Login bleibt das Panel im Einrichtungsmodus ([Ersteinrichtung](owner-and-permissions.de.md#erster-start-einrichtung-mit-einmal-code)):
Ein Anbieter kann ihn nicht ersetzen.

## Einen Anbieter einrichten

*Einstellungen → Anmeldung → Anbieter anlegen* — nur für Owner; Admins sehen die Anbieter nur lesend.
Jede Änderung landet im Protokoll, das Client-Secret nur als „geändert".

1. Gib einen **Namen** ein. Er steht auf dem Login-Knopf und gibt dem Anbieter seine feste Kennung
   (`Company SSO` → `company-sso`).
2. Registriere das Panel bei deinem Anbieter als Client mit der **Redirect-URI**, die die Seite anzeigt:
   `<panel.base-url>/login/oauth2/code/<id>`. Sie wird aus `panel.base-url` gebaut, setz diese Property
   also auf die Adresse, die deine Nutzer aufrufen.
3. Trag **Client-ID** und **Client-Secret** ein (leer bei einem öffentlichen Client; dann wird immer
   PKCE verwendet).
4. **OpenID Connect:** Die **Issuer-URL** genügt, alles andere liest das Panel aus
   `<issuer>/.well-known/openid-configuration`. Das Dokument muss genau diesen Issuer nennen.
   Erreicht das Panel den Anbieter unter einer anderen Adresse als der Browser (zum Beispiel innerhalb
   eines Docker-Netzes), trag diese Adresse als **Discovery-Adresse** ein.
   **OAuth2:** Trag die Adressen zum Anmelden, für den Token und für die Nutzerdaten ein sowie das
   **Feld mit der ID** aus der Nutzerdaten-Antwort — einen Wert, der sich nie ändert, nicht den
   Anmeldenamen. Verschachtelte Felder schreibst du mit Punkten (`data.0.id`); OAuth2-Clients schicken
   ihr Secret im Request-Body (`client_secret_post`).
5. Optionale Felder: **Name**, **E-Mail** und **Gruppen**. Name und E-Mail zeigt nur die Seite zum
   Verknüpfen; Rechte hängen nie daran.

| Anbieter | Art | Hinweise |
|---|---|---|
| Keycloak | OIDC | Issuer `https://<host>/realms/<realm>`; Gruppen brauchen einen *Group Membership*-Mapper mit Claim `groups` (*Full group path* ausschalten oder `/group` verwenden) |
| Authentik, Authelia, Zitadel | OIDC | den Gruppen-Scope des Anbieters unter *Scopes* ergänzen, wenn Gruppen gewünscht sind |
| Microsoft Entra | OIDC | Issuer `https://login.microsoftonline.com/<tenant>/v2.0`; Gruppen kommen als Objekt-IDs |
| Google | OIDC | Issuer `https://accounts.google.com`; keine Gruppen |
| GitHub | OAuth2 | `https://github.com/login/oauth/authorize`, `https://github.com/login/oauth/access_token`, `https://api.github.com/user`, ID-Feld `id`, Namensfeld `login`, Scope `read:user` |
| Twitch | OAuth2 | `https://id.twitch.tv/oauth2/authorize`, `https://id.twitch.tv/oauth2/token`, `https://api.twitch.tv/helix/users`, ID-Feld `data.0.id` (Twitch verlangt für Helix zusätzlich einen `Client-Id`-Header, den das Panel nicht schickt — nimm lieber den OIDC-Issuer von Twitch `https://id.twitch.tv/oauth2`) |

Die Seite des Anbieters zeigt, ob er bereit ist; *Erneut prüfen* liest das Discovery-Dokument neu ein.
Ein eingeschalteter Anbieter, der nicht bereit ist, bekommt keinen Knopf auf der Login-Seite. Ein
Fehlschlag wird eine Minute gemerkt. Wer den Login trotzdem über ihn beginnt (offene Login-Seite,
Lesezeichen), landet wieder auf der Login-Seite mit *Dieser Anmeldeweg ist gerade nicht erreichbar*; im
Log steht eine Warnung `Login start through <id> refused`. Ein unbekannter oder abgeschalteter Anbieter
ergibt stattdessen *Dieser Anmeldeweg ist nicht (mehr) eingerichtet*.

## Team und Tool-Gruppen vom Anbieter

Je Anbieter wählst du, woher die **Teamzugehörigkeit** kommt:

- **Discord-Rolle** (Standard): wie bei einem Discord-Login.
- **Gruppe beim Anbieter:** Wer beim Login über diesen Anbieter in der eingestellten *Team-Gruppe* ist,
  gehört zum Team — auch ohne verbundenen Discord-Bot und ohne auf dem Discord-Server zu sein. Wer
  außerhalb der Gruppe ist, kommt über diesen Anbieter nur als Owner oder Admin herein. Gruppen erfährt
  das Panel nur beim Login: Wer aus der Gruppe entfernt wird, verliert den Zugang beim nächsten Login
  über den Anbieter; sperr das Konto im Panel, um sofort zu handeln.

**Gruppen → Tool-Gruppen** (optional): eine Zeile je Zuordnung, `Gruppe = Tool-Gruppe`. Bei jedem Login
über den Anbieter setzt die erste passende Zeile die Tool-Gruppe des Kontos. Passt keine Zeile, wird
eine Tool-Gruppe entzogen, die aus dieser Liste kam; eine, die ein Admin von Hand gewählt hat, bleibt.

## Sicherheit

- State, Nonce (OIDC) und PKCE übernimmt Spring Security; ID-Tokens werden gegen die Schlüssel, den
  Issuer, die Audience und die Nonce des Anbieters geprüft.
- Kennt das Panel die Anmeldung nicht mehr, wenn der Anbieter zurückleitet (Panel neu gestartet,
  Session abgelaufen, in einem alten Tab bestätigt), lehnt es sie mit dem festen Hinweis *abgelaufen
  oder in einem anderen Fenster begonnen* ab; im Log steht `authorization_request_not_found`. Eine neue
  Anmeldung klappt. Aus der Rückleitung wird nichts auf der Seite angezeigt.
- Angenommen werden nur Anbieter, die existieren und eingeschaltet sind; die Redirect-URI kommt aus
  `panel.base-url` (auch bei Discord), nie aus der Anfrage, sobald diese Property gesetzt ist
  ([Sicherheit](security.de.md#login-weiterleitung)).
- Das Client-Secret wird mit `panel.secret-key` verschlüsselt gespeichert und nie wieder angezeigt.
- Zeigt ein Anbieter auf einen anderen Issuer (oder bei OAuth2 auf eine andere Nutzerdaten-Adresse oder
  ein anderes ID-Feld), werden alle seine Verknüpfungen gelöscht: IDs sind nur je Quelle eindeutig.
  Änderst du die Adresse, an die das Secret geht, ohne ein neues Secret einzutragen, wird das
  gespeicherte Secret gelöscht.
- Wer einen Anbieter löscht, löscht seine Gruppen-Zuordnungen und Verknüpfungen; die Konten und ihre
  Rechte bleiben.

## Lokal ausprobieren

`docker/dev/compose.yml` enthält im Profil `sso` ein Keycloak mit fertigem Realm
([Entwicklung](development.de.md#single-sign-on-mit-keycloak)).
