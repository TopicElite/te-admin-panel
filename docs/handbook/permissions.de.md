# Rechte-Referenz

Diese Seite listet alle Rechte vollständig auf: die **Panel-Rechte** (Tool-Berechtigungen) und die
**IC-Rechte** für das IC-Menü im Spiel. Sie richtet sich an alle, die Rechte vergeben oder Gruppen
pflegen.

## Wie Rechte zusammenkommen { #about }

| | Panel-Rechte | IC-Rechte |
|---|---|---|
| Steuern | was jemand im Panel im Browser sehen und tun darf | was jemand im [IC-Menü](ic-menu.md) im Spiel tun darf |
| Vergeben über | eigene Rechte des Teammitglieds **und** seine Tool-Gruppe | IC-Gruppe des Teammitglieds **und** seine eigenen IC-Rechte |
| Wirksam ist | jedes Recht, das in der Tool-Gruppe **oder** beim Mitglied gesetzt ist | jedes Recht, das in der IC-Gruppe **oder** beim Mitglied gesetzt ist |

Beide Systeme sind unabhängig voneinander. Eigene Rechte kommen zur Gruppe hinzu; was die Gruppe
gibt, lässt sich beim einzelnen Mitglied nicht wegnehmen.

- **Rechte hängen am einzelnen Mitglied:** Jedes Teammitglied hat höchstens eine Tool-Gruppe und eine IC-Gruppe,
  dazu Einzelrechte. Du setzt sie auf seiner Seite unter **Team** (Reiter **Berechtigungen** und **IC-Menü Rechte**,
  siehe [Team](team.md)); die Gruppen selbst pflegst du unter [Gruppen](groups.md).
- **Discord-Rollen geben keine Rechte:** Die Team-Rolle in Discord lässt jemanden nur ins Panel. Ein neues
  Mitglied hat keine Rechte, bis du ihm eine Gruppe oder Einzelrechte gibst. Eine Tool-Gruppe kommt nur über einen
  [Login-Anbieter](../login-providers.md) mit Gruppen-Zuordnung automatisch (Owner: **Einstellungen → Anmeldung**).
- **Protokoll:** Jede Rechte-Änderung (Gruppen anlegen, umbenennen, löschen, ihre Rechte; Gruppen und Einzelrechte
  eines Mitglieds, auch je Charakter; FiveM-Gruppen und ACEs) steht unter **Einstellungen → Protokoll**, Art
  **Rechte und Gruppen**, mit Bearbeiter, Zeit und den geänderten Rechten vorher und nachher.
- **Administratoren** haben automatisch alle Panel-Rechte und sehen jede Seite. Administrator ist
  kein Recht in den Listen unten, sondern ein eigenes Kennzeichen, das nur ein **Owner** vergibt;
  Owner sind immer Administrator (siehe [Administration](administration.md) und
  [Owner und Rechte](../owner-and-permissions.md)).
- **„Nur Admin vergibt“:** Manche Rechte kann nur ein Administrator vergeben oder entziehen, auch
  über Tool-Gruppen. Sie sind unten so markiert.
- **Abgeschaltete Module:** Rechte eines abgeschalteten Moduls stehen nicht mehr auf den Rechteseiten.
  Gehört ein Recht zu mehreren Modulen, bleibt es sichtbar, solange eines davon an ist. Gesetzte
  Werte bleiben gespeichert und gelten wieder, sobald das Modul an ist (siehe
  [Module](../modules.md)).

## Panel-Rechte { #panel-rights data-rights="canChangePermission admin" }

Gegliedert wie auf den Rechteseiten (Teammitglied → Panel-Rechte und Tool-Gruppen). Die Bezeichnung
ist der Text, den das Panel an der Checkbox zeigt.

### Benutzer { #rights-users }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Akte | `canViewUser` | Benutzer anzeigen | Spielerliste und Nutzerakten einsehen, auch gespeicherte CheaterStats-Ergebnisse |
| Sanktionen | `canWarn` | Verwarnen | Verwarnung aussprechen |
| Sanktionen | `canTempBan` | Temporär bannen | befristeten Bann vergeben |
| Sanktionen | `canBan` | Permanent bannen | dauerhaften Bann vergeben |
| Sanktionen | `canRevokeWarn` | Verwarnung widerrufen | Verwarnung zurücknehmen |
| Sanktionen | `canRevokeTempBan` | Temp. Bann aufheben | befristeten Bann aufheben |
| Sanktionen | `canRevokeBan` | Perm. Bann aufheben | dauerhaften Bann aufheben |
| Sanktionen | `canMassRevokeBan` | Massen-Entbannung | Anti-Cheat-, Sicherheits- und txAdmin-Banns gesammelt aufheben; wirkt nur zusammen mit `canRevokeBan` |
| Import | `canImportData` | Daten importieren (txAdmin, Discord, Anti-Cheat, Dateien; nur Admin vergibt) | Spieler und Sanktionen aus anderen Quellen übernehmen und Importe rückgängig machen; nur Admin vergibt |
| Discord-Sanktionen | `canDiscordTimeout` | Discord-Timeout vergeben | Mitglied auf dem Discord-Server stummschalten |
| Discord-Sanktionen | `canRevokeDiscordTimeout` | Discord-Timeout aufheben | Timeout vorzeitig beenden |
| Discord-Sanktionen | `canDiscordBan` | Discord-Bann vergeben | vom Discord-Server bannen |
| Discord-Sanktionen | `canRevokeDiscordBan` | Discord entbannen | Discord-Bann aufheben |
| Notizen | `canCreateUserNotes` | Notizen erstellen | Notizen in der Nutzerakte anlegen |
| Notizen | `canEditUserNotes` | Notizen bearbeiten | vorhandene Notizen ändern |
| Notizen | `canDeleteUserNotes` | Notizen löschen | Notizen entfernen |
| Notizen | `canViewAndCreateAnalyzeNotes` | Analyse-Notizen anzeigen/erstellen | Analyse-Notizen sehen und anlegen |
| Notizen | `canEditAnalyzeNotes` | Analyse-Notizen bearbeiten | Analyse-Notizen ändern |
| Notizen | `canDeleteAnalyzeNotes` | Analyse-Notizen löschen | Analyse-Notizen entfernen |
| Beobachtung | `canChangeObservation` | Beobachtung setzen | Spieler unter Beobachtung stellen und wieder herausnehmen |
| Beobachtung | `canChangeObservationAnalyse` | Analyse-Beobachtung setzen | Analyse-Beobachtung setzen und entfernen |

### FiveM-Daten { #rights-fivem-data }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Charaktere | `canViewFiveMCharacterDetails` | Charakter-Details anzeigen | Charaktere und Fahrzeuge einsehen |
| Charaktere | `canChangeNameForFiveMCharacter` | Charaktername ändern | Vor- und Nachname eines Charakters ändern |
| Charaktere | `canChangeBirthdateForFiveMCharacter` | Geburtsdatum ändern | Geburtsdatum eines Charakters ändern |
| Charaktere | `canChangeLicenseForFiveMCharacter` | Lizenz ändern | Lizenzen eines Charakters ändern |
| Charaktere | `canChangeJobForFiveMCharacter` | Job / 2. Job ändern | Job und Anstellungen eines Charakters ändern |
| Charaktere | `canChangePhoneNumberForFiveMCharacter` | Telefonnummer ändern / Handy entfernen | Nummer eines Charakters ändern oder sein Handy samt aller zugehörigen Daten entfernen, mit Backup |
| Charaktere | `canRemoveItemForFiveMCharacter` | Items entfernen (Char & Fahrzeug) | Items aus dem Inventar eines Charakters oder Fahrzeugs entfernen |
| Charaktere | `canGiveBundleToFiveMCharacter` | Bundles an Charaktere vergeben (Erstattung) | Bundle mit Items als Erstattung vergeben, online sofort, offline ins gespeicherte Inventar; Grund ist Pflicht und wird protokolliert |
| Charaktere | `canManageCharSlots` | Charakter-Slots verwalten | Zahl der Charakter-Slots eines Spielers ändern |
| Charaktere | `canDeleteFiveMCharacter` | Charakter löschen | Charakter mit allen Daten löschen (mit Backup) und seine eingelagerten Fahrzeuge neu zuweisen |
| Charaktere | `canKickFiveMPlayer` | Spieler kicken | Spieler aus dem Panel vom FiveM-Server trennen |
| Charaktere | `canTriggerAnticheatMedia` | Anticheat Screenshot/Video | Screenshot oder Video über den Anti-Cheat auslösen |
| Fahrzeuge | `canStoreFiveMVehicle` | Fahrzeug einparken | Fahrzeug eines Spielers in die Garage stellen |
| Fahrzeuge | `canChangePlateForFiveMVehicle` | Kennzeichen ändern | Kennzeichen eines eingeparkten Fahrzeugs ändern, an allen Fundstellen in der Spieldatenbank (Vorschau, Backup) |
| Fahrzeuge | `canDeleteFiveMVehicle` | Fahrzeug löschen | Fahrzeug endgültig löschen, samt der Einträge am Kennzeichen (Vorschau, abwählbare Fundstellen, Backup) |
| Lager | `canViewFiveMStashes` | Lager einsehen (ox_inventory) | Lager suchen und ansehen, persönliche wie Fraktions- und Firmenlager; auch der Abschnitt „Lager“ beim Charakter |
| Lager | `canRemoveItemFromFiveMStash` | Items aus Lagern entfernen | Items aus einem Lager entfernen, live im Spiel, wenn es geladen ist, sonst in der Datenbank |
| Handy-Apps | `canViewFiveMPhoneApps` | Handy-Apps einsehen (LB-Phone) | Kontakte, Nachrichten, Social-Konten, Wallet und Fotos eines Charakters sehen; zeigt private Chats |
| Handy-Apps | `canEditFiveMPhoneApps` | Handy-Apps bearbeiten | dieselben Daten ändern, nur wenn der Charakter offline ist, jede Änderung mit Backup und Notiz in der Akte |
| Live-Map | `canViewLiveMap` | Live-Map anzeigen | Karte mit den Spielerpositionen ansehen |

### FiveM-Konfiguration { #rights-fivem-config }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Items, Shops, Crafting | `canManageItems` | Items verwalten | Items über das Panel pflegen |
| Items, Shops, Crafting | `canManageShops` | Shops verwalten | Shops und Ankauf pflegen |
| Items, Shops, Crafting | `canManageCrafting` | Crafting verwalten | Kategorien, Rezepte und Werkbänke pflegen |
| Items, Shops, Crafting | `canEditItemRawLua` | Raw-Lua bearbeiten (Items, Shops, Ankauf, Skript-Module) | Raw-Lua sehen und ändern; läuft ungeprüft auf dem Server. Ohne das Recht bleibt ein vorhandener Wert beim Speichern erhalten |

### txAdmin { #rights-txadmin }

Jedes txAdmin-Recht gibt es je Art des Servers zweimal: `…Test` für Testserver, `…Live` für
Live-Server. Die Bezeichnung ist für beide gleich.

| Recht (Test · Live) | Bezeichnung | Erklärung |
|---|---|---|
| `canControlTxAdminTest` · `canControlTxAdminLive` | Server starten, stoppen, neu starten (Seite txAdmin) | Server auf der Seite txAdmin steuern (nicht der Neustart-Knopf der Inventar-Seiten, `canRestartTestServer`); Stopp und Neustart verlangen die Eingabe des Servernamens |
| `canManageTxAdminScheduleTest` · `canManageTxAdminScheduleLive` | Restart-Plan ändern | nächsten geplanten Restart überspringen, einmaligen Restart setzen |
| `canViewTxAdminResourcesTest` · `canViewTxAdminResourcesLive` | Resources ansehen | Resource-Liste mit Status |
| `canManageTxAdminResourcesTest` | Resources steuern | Resources starten, stoppen, neu starten; **nur Testserver**, schließt Ansehen ein |
| `canViewTxAdminConsoleTest` · `canViewTxAdminConsoleLive` | Live-Konsole mitlesen | Server-Konsole live mitlesen |
| `canUseTxAdminConsoleTest` · `canUseTxAdminConsoleLive` | Befehle in die Konsole eingeben | Befehle laufen ohne Rückfrage auf dem Server, jeder wird protokolliert; schließt Mitlesen ein |
| `canViewTxAdminLogsTest` · `canViewTxAdminLogsLive` | Logs & Panel-Protokoll ansehen | Server-Log, txAdmin-Aktionen, System-Log und Panel-Protokoll |
| `canManageTxAdminConfigsTest` · `canManageTxAdminConfigsLive` | Configs: alle Dateien, anlegen, Zugriff vergeben (nur Admin vergibt) | alle `.cfg` des Servers sehen und bearbeiten (auch Geheimnisse), neue anlegen, Zugriff je Datei vergeben; ohne das Recht nur die freigegebenen Dateien; nur Admin vergibt |
| `canUpdateResourcesTest` · `canUpdateResourcesLive` | te-Resources aktualisieren (nur Admin vergibt) · te-Resource-Updates auf Live übernehmen (nur Admin vergibt) | Seite **Updates**: eine te-Resource auf einem Testserver aus dem offiziellen Release aktualisieren, mit Backup und Rückweg, danach das getestete Update auf Live übernehmen; ein sofortiger Neustart der Resource braucht zusätzlich *Resources steuern*; nur Admin vergibt |
| `canManageMaintenance` | Wartungsmodus verwalten (Server dieses Panels) | Reiter Wartungsmodus beim Hauptserver: ein- und ausschalten, Texte, Freigaben; braucht kein weiteres txAdmin-Recht |

### Aktivitäten { #rights-activity }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| FiveM & Benutzer | `canViewFiveMPlayerActivity` | Spieler-Aktivitäten anzeigen | Verbindungen der Spieler mit dem FiveM-Server |
| FiveM & Benutzer | `canViewUserSanctionsActivity` | Sanktions-Aktivitäten anzeigen | alle Sanktionen im Zeitverlauf |
| Support | `canViewSupportActivity` | Support-Aktivität anzeigen | Wochen- und Monatsansicht der Support-Aktivität |
| Support | `canEditSupportActivity` | Support-Aktivität bearbeiten | Einträge der Support-Aktivität ändern |
| Support | `canViewSupportRatings` | Support-Bewertungen ansehen | Bewertungen ansehen, auch beim Teammitglied und als Durchschnitt in der Support-Aktivität |
| Support | `canDeleteSupportRatings` | Support-Bewertungen löschen | Bewertungen löschen; setzt das Ansehen voraus |
| Tickets & Einreise | `canViewTicketTranscripts` | Ticket-Übersicht & Transcripts anzeigen | Ticket-Liste und Verläufe geschlossener Tickets |
| Tickets & Einreise | `canViewTickets` | Ticket-Seite anzeigen (Formular, Plane) | Seite eines Tickets mit Formularantworten und Bearbeitern; nur Tickets aus Kategorien, deren Rolle man hat |
| Tickets & Einreise | `canViewIngameReports` | Reports aus dem Spiel ansehen (mit Screenshots) | Reports aus `/report` mit Spielerliste und Screenshots |
| Tickets & Einreise | `canBlockReports` | Report-Verbot vergeben | Report-Verbot eines Spielers setzen und aufheben |
| Tickets & Einreise | `canWhitelist` | Whitelist erteilen | Einreise-Seite: wartende Spieler einreisen lassen |
| Tickets & Einreise | `canRevokeWhitelist` | Whitelist entziehen | in der Spielerakte eine erteilte Whitelist mit Grund entziehen (siehe [Spieler](players.md#whitelist)) |

### Team { #rights-team }

| Recht | Bezeichnung | Erklärung |
|---|---|---|
| `canViewWebUser` | Team anzeigen | Teammitglieder und ihre Profile ansehen |
| `canEditWebUserProfile` | Teamprofil bearbeiten | Profil eines Mitglieds ändern (etwa Beitrittsdatum); nur Admin vergibt |
| `canBlockWebUser` | Team blockieren | Teammitglied sperren und entsperren |
| `canManageIcRights` | IC-Rechte verwalten | IC-Gruppe und eigene IC-Rechte eines Mitglieds setzen; nur Admin vergibt |
| `canChangePermission` | Berechtigungen & Gruppen verwalten | Panel-Rechte von Mitgliedern und Tool-Gruppen verwalten; nur Admin vergibt |
| `canManageGrafana` | Grafana-Zugänge verwalten (nur Admin vergibt) | Reiter „Grafana“ beim Mitglied (Zugang, Organisationen, sperren, löschen) und die Grafana-Gruppen; nur Admin vergibt |

### Fraktionen { #rights-factions }

| Recht | Bezeichnung | Erklärung |
|---|---|---|
| `canViewFactions` | Fraktionen einsehen | Fraktionen, Mitglieder, Warns, Bündnisse und Dokumentation ansehen |
| `canManageFactions` | Fraktionen verwalten | Fraktionen anlegen und ändern, Testphase, Auflösen, Warns, Bündnisse und Bekanntmachungen |

### Vorlagen & Embeds { #rights-templates }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Sanktions-Vorlagen | `canCreateAndEditTemplates` | Vorlagen erstellen/bearbeiten | Sanktionsvorlagen anlegen und ändern |
| Sanktions-Vorlagen | `canDeleteTemplates` | Vorlagen löschen | Sanktionsvorlagen löschen |
| Embeds | `canUseEmbedBuilder` | Embed-Builder nutzen | Nachrichten mit dem Embed-Builder bauen und in freigegebene Kanäle senden |
| Embeds | `canManageEmbedTemplates` | Embed-Vorlagen verwalten | Vorlagen für den Embed-Builder pflegen |
| Embeds | `canManageEmbedPermissions` | Embed Kanal-Berechtigungen verwalten | festlegen, wer in welche Kanäle senden darf |

### Twitch { #rights-twitch }

| Recht | Bezeichnung | Erklärung |
|---|---|---|
| `canManageTwitchStreamers` | Streamer verwalten | Streamer anlegen, pausieren und löschen, Notiz, Creator-Stufe und Discord-Verknüpfung |
| `canManageTwitchConfig` | Twitch-Konfiguration | Einstellungen der Live-Benachrichtigung (Kanal, Ping-Rolle, Text, Titel-Filter) |

### Deploy & Server { #rights-deploy }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Deploy | `canCreateDeployRequest` | Deploy-Anfragen erstellen | Deploy-Anfragen anlegen; Roadmap ansehen |
| Deploy | `canManageDeployRequests` | Deploy-Anfragen verwalten & Changelog senden | Anfragen bearbeiten und abschließen, Changelog-Zeilen pflegen und senden |
| Deploy | `canTransferDeployRequestsTest` · `canTransferDeployRequestsLive` | Deploy-Anfragen auf Testserver / Live-Server übertragen | Anfragen übertragen, zurückrollen und abhaken, je nach Art des Zielservers; braucht zusätzlich `canManageDeployRequests` |
| Deploy | `canUseApiTokens` | Persönliche API-Tokens erstellen (nur Admin vergibt) | eigene API-Tokens anlegen; ein Token kann nie mehr als sein Besitzer, Freigeben und alles auf Live-Servern geht nie per Token (siehe [API-Tokens](api-tokens.md)); nur Admin vergibt |
| Server | `canRestartTestServer` | Arbeitsserver neu starten (Knopf in Items, Shops, Ankauf, Crafting) | nur der Knopf zum Neustart des Arbeitsservers (oder einer Resource) auf den Seiten Items, Shops, Ankauf und Crafting; Starten, Stoppen und Neustarten auf der Seite txAdmin ist ein eigenes Recht (`canControlTxAdminTest`) |

### Security { #rights-security }

| Recht | Bezeichnung | Erklärung |
|---|---|---|
| `canViewSecurityConfig` | Security Konfiguration anzeigen | **Konfiguration → Security** und **CheaterStats** (mit Fehlern und Verbrauch) ansehen, ohne etwas zu ändern |
| `canEditSecurityConfig` | Security Konfiguration bearbeiten | diese Seiten auch ändern: Konfiguration speichern, Fehler quittieren, Verbrauch aktualisieren |
| `canViewSecurityWhitelist` | Security-Whitelist anzeigen | Security-Whitelist und CheaterStats-Übersicht ansehen |
| `canEditSecurityWhitelist` | Security-Whitelist bearbeiten | Einträge der Security-Whitelist ändern |
| `canRunCheaterStatsChecks` | CheaterStats-Prüfungen auslösen (kostet Tokens) | Prüfung in der Nutzerakte auslösen; jeder Abruf kostet Tokens. Ergebnisse sieht jeder mit `canViewUser` |

### Administration { #rights-administration }

| Recht | Bezeichnung | Erklärung |
|---|---|---|
| `canManageFivemRights` | FiveM-Rechte verwalten | FiveM-Gruppen, FiveM-Rechte und ACE-Vorlagen; nur Admin vergibt |
| `canManageICMenuRights` | IC-Menü-Gruppen verwalten | IC-Gruppen anlegen und ändern; nur Admin vergibt |
| `canManageTicketConfig` | Ticket-Konfiguration verwalten | Ticket-Kategorien und Formularfelder |
| `canManageQuickLinks` | Quick-Links verwalten | Links im Dashboard, global oder je Tool-Gruppe |
| `canManageDiscordCommunity` | Discord-Community verwalten (Begrüßung, Verifizierung, Rollenvergabe) | Begrüßung, Abschied, Auto-Rollen, Verifizierung und Rollenvergabe einrichten und diese Nachrichten senden |
| `canManageDiscordLogs` | Discord-Logs verwalten | Ereignisse, Log-Kanäle, Ausnahmen und Aufbewahrung; eigenes Recht, weil dort auch Inhalte gelöschter Nachrichten landen |

## IC-Rechte { #ic-rights data-rights="canManageICMenuRights canManageIcRights admin" }

Gegliedert wie in den IC-Rechte-Ansichten (IC-Gruppen und IC-Rechte eines Mitglieds). Was die
Aktionen im Spiel genau tun, steht im [IC-Menü](ic-menu.md).

!!! warning "Ohne Duty greift nichts"
    Ohne `canDuty` kann ein Mitglied nicht in den Dienst gehen. In einer IC-Gruppe mit Duty-Pflicht
    wirkt dann kein IC-Recht mehr. Die Rechteseiten grauen duty-pflichtige Häkchen deshalb aus und
    entfernen sie beim Speichern, sobald `canDuty` fehlt. Ohne Dienst nutzbar bleiben nur der Team
    Chat (`canHighTeamChat`, `canTeamChat`, `canGuideChat`) und Privatnachrichten (`canSendpm`).

IC-Rechte lassen sich außerdem für einen einzelnen Charakter eines Mitglieds vergeben; sie gelten nur,
solange dieser Charakter eingeloggt ist.

### Dienst { #ic-duty }

| Recht | Bezeichnung | Erklärung |
|---|---|---|
| `canDuty` | Duty (Dienst an-/abmelden) | Duty-Schalter im IC-Menü |
| `dutyExempt` | Duty-Ausnahme (Rechte auch außer Dienst) | hebt die Duty-Pflicht der Gruppe für dieses Mitglied auf; nur beim Mitglied, nicht in Gruppen |

### Spieler { #ic-players }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Hilfe | `canRevive` | Revive | Spieler wiederbeleben (auch dich selbst im Quick Menu) |
| Hilfe | `canHeal` | Heilen | Spieler heilen (auch dich selbst im Quick Menu) |
| Hilfe | `canArmor` | Rüstung geben | ausgewähltem Spieler eine volle Schutzweste geben |
| Hilfe | `canGastank` | Tank auffüllen | Tank des Fahrzeugs eines Spielers und des eigenen Fahrzeugs füllen |
| Bewegen & Beobachten | `canGoto` | Zu Spieler teleportieren | zum Spieler teleportieren |
| Bewegen & Beobachten | `canBring` | Spieler holen (Bring) | Spieler zu sich holen und zurückschicken |
| Bewegen & Beobachten | `canFreeze` | Freeze / Unfreeze | Spieler einfrieren und lösen |
| Bewegen & Beobachten | `canSpectate` | Spectate | Spieler unsichtbar beobachten |
| Bewegen & Beobachten | `canSetdimension` | Dimension setzen | Spieler in eine andere Dimension verschieben oder zurück auf 0; zeigt auch die aktuelle Dimension |
| Bewegen & Beobachten | `canKill` | Kill | Spieler töten |
| Troll | `canTrollvisual` | Visuell (Bildeffekte) | Bildeffekte, nur beim Ziel sichtbar |
| Troll | `canTrollphysical` | Physisch (Ohrfeige, Fahrzeug-Kick und mehr) | Ohrfeige, Stolpern, Fahrzeug-Kick und ähnliche Kräfte; auch der Eintrag „Troll“ im Quick Menu |
| Troll | `canTrollcontrol` | Steuerung (Bewegung, Lenkung, Waffe) | Bewegung, Lenkung und Waffe des Ziels stören |
| Sanktionen | `canKick` | Kick | Spieler vom Server kicken |
| Sanktionen | `canWarn` | Warn | Spieler verwarnen |
| Sanktionen | `canBan` | Ban | Spieler bannen |
| Kontakt | `canSendpm` | Privatnachricht senden | private Nachricht an einen Spieler; geht auch außer Dienst |
| Kontakt | `canMarkplayer` | Spieler markieren | Marker auf einen Spieler setzen |
| Inventar & Geld | `canOpeninventory` | Inventar anzeigen | Inventar eines Spielers öffnen oder im Panel ansehen |
| Inventar & Geld | `canClearinventory` | Inventar leeren | alle Items eines Spielers entfernen |
| Inventar & Geld | `canGiveitem` | Item geben | Items an Spieler oder sich selbst geben, auch der Bereich **Items** mit Mehrfach-Vergabe und Bundles |
| Inventar & Geld | `canDeleteitem` | Item löschen | Items aus dem Inventar eines Spielers entfernen |
| Inventar & Geld | `canChangemoney` | Geld ändern | Cash, Bank und Black Money eines Spielers ändern |
| Charakter | `canChangejob` | Job ändern (auch Fraksperre) | Job setzen, Fraktionssperre setzen und aufheben |
| Charakter | `canClothing` | Kleidung öffnen | dem Spieler sein Kleidungsmenü öffnen |
| Charakter | `canGiveped` | Ped setzen | Charaktermodell eines Spielers wechseln |

### Fahrzeuge { #ic-vehicles }

| Recht | Bezeichnung | Erklärung |
|---|---|---|
| `canGivevehicle` | Fahrzeug spawnen (temp.) | Vehicle Spawner, temporäres Fahrzeug für Spieler, Full Tunen und Farbe am eigenen Fahrzeug |
| `canGivevehicledb` | Fahrzeug dauerhaft (DB) | Fahrzeug dauerhaft in die Garage eines Spielers eintragen |
| `canDeletevehicle` | Fahrzeug löschen | Fahrzeug aus der Welt entfernen (Spawner, Quick Menu) |
| `canDeletevehicledb` | DB-Fahrzeug löschen | Knopf **Löschen** im Reiter **Fahrzeuge** des Spielers: Fahrzeug dauerhaft aus der Datenbank löschen |
| `canRepairvehicle` | Fahrzeug reparieren | Fahrzeug eines Spielers oder das eigene reparieren |
| `canStorevehicle` | Fahrzeug einparken | Fahrzeug eines Spielers in die Garage stellen |
| `canVehicleteleport` | Zu Fahrzeug teleportieren | im Reiter **Fahrzeuge** eines Spielers zu einem ausgeparkten Fahrzeug teleportieren |

### Eigener Spieler { #ic-self }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Spielmodus | `canNoclip` | Noclip | NoClip einschalten |
| Spielmodus | `canGodmode` | Godmode | unverwundbar werden |
| Spielmodus | `canInvisible` | Unsichtbar | unsichtbar werden |
| Spielmodus | `canSuperjump` | Supersprung | Supersprung einschalten |
| Quick Menu | `canTeleport` | Teleportieren (Wegpunkt/Koordinaten) | sich selbst zum Wegpunkt, zu Koordinaten oder zurück teleportieren |
| Quick Menu | `canPlayerids` | Spieler-IDs anzeigen | Namensschilder über den Köpfen einblenden |

### Server { #ic-server }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Massen-Tools | `canReviveall` | Alle reviven | alle bewusstlosen Spieler wiederbeleben, serverweit oder im Umkreis |
| Massen-Tools | `canHealall` | Alle healen | alle Spieler heilen, serverweit oder im Umkreis |
| Massen-Tools | `canArmorall` | Allen Rüstung geben | allen Spielern Schutzweste geben, serverweit oder im Umkreis |
| Massen-Tools | `canGastankall` | Alle Tanks füllen | Tank aller Fahrzeuge füllen |
| Massen-Tools | `canCleararea` | Bereich leeren | Objekte im Umkreis entfernen |
| Massen-Tools | `canClearvehicles` | Fahrzeuge entfernen | herrenlose Fahrzeuge im Umkreis entfernen |
| Massen-Tools | `canKickall` | Alle kicken | alle Spieler vom Server trennen |
| Ankündigungen | `canAnnouncement` | Ankündigung senden | Nachricht an alle Spieler oder an einen Job |

### Team Chat { #ic-team-chat }

| Recht | Bezeichnung | Erklärung |
|---|---|---|
| `canHighTeamChat` | High Team Chat | Reiter **High Team** im Team Chat |
| `canTeamChat` | Team Chat | Reiter **Team Chat** |
| `canGuideChat` | Guide Chat | Reiter **Guide Chat** |

### Dev Tools { #ic-dev-tools }

| Gruppe | Recht | Bezeichnung | Erklärung |
|---|---|---|---|
| Werkzeuge | `canShowcoords` | Koordinaten anzeigen | eigene Position dauerhaft im HUD |
| Werkzeuge | `canDevlaser` | Dev Laser | Dev Laser und Prop Editor |
| Werkzeuge | `canCopyvector` | Vector kopieren | Position als Vector3 oder Vector4 kopieren |
| Werkzeuge | `canCopyheading` | Heading kopieren | Blickrichtung kopieren |
| Editoren | `canEditjobs` | Jobscreator | **Jobs** in der unteren Leiste: der Job-Editor von `te_jobs` im Menü, für Jobs, Ränge, Einstellungen und Standorte im Spiel, sofort wirksam; löschen nur mit dessen ACE oder im Panel |
| Editoren | `canEditworld` | Welt: Blips, NPCs, Fahrstühle | **Welt** in der unteren Leiste: Editor für Blips, NPCs und Fahrstühle im Menü, sofort wirksam; löschen nur mit dem Server-Recht `command.world` oder im Panel |

## Welches Recht schaltet welche Seite frei? { #pages data-rights="admin canChangePermission" }

Die Menüpunkte erscheinen nur mit dem genannten Recht; Administratoren sehen alle. „oder“ heißt: eines
der Rechte genügt. Gehört eine Seite zu einem abgeschalteten Modul, fehlt sie für alle.

| Seite (Menüweg) | Pfad | Recht |
|---|---|---|
| **Dashboard** | `/dashboard` | alle Teammitglieder |
| **Handbuch**, **Changelog** | `/docs`, `/changelog` | alle Teammitglieder |
| **Benutzer** (Liste und Akte) | `/users`, `/user/…` | `canViewUser` |
| **Team** | `/webusers`, `/webuser/…` | `canViewWebUser` |
| **Massen-Entbannung** | `/bans/mass-unban` | `canMassRevokeBan` und `canRevokeBan` |
| **Fraktionen** | `/factions` | `canViewFactions` oder `canManageFactions` |
| **Vorlagen → Sanktions-Vorlagen** | `/templates/sanctions` | `canCreateAndEditTemplates` |
| **Vorlagen → ACE-Vorlagen** | `/templates/ace-permissions` | `canManageFivemRights` |
| **Vorlagen → Embed-Vorlagen** | `/templates/embed` | `canManageEmbedTemplates` |
| **FiveM-Daten → Charaktere** | `/fivem/characters` | `canViewFiveMCharacterDetails` |
| Handy-Apps eines Charakters | `/fivem/character/…/phone` | `canViewFiveMCharacterDetails` und `canViewFiveMPhoneApps` |
| **FiveM-Daten → Fahrzeuge** | `/fivem/vehicles` | `canViewFiveMCharacterDetails` |
| **FiveM-Daten → Lager** | `/fivem/stash` | `canViewFiveMStashes` |
| **FiveM-Konfiguration → Items** | `/fivem/items` | `canManageItems` |
| **FiveM-Konfiguration → Shops**, **Ankauf** | `/fivem/shops`, `/fivem/sellshops` | `canManageShops` |
| **FiveM-Konfiguration → Crafting** | `/fivem/crafting` | `canManageCrafting` |
| **txAdmin** | `/fivem/txadmin` | eines der txAdmin-Rechte (Test oder Live), `canManageMaintenance` oder eine Config-Datei, die für deine Tool-Gruppe oder Discord-Rolle freigegeben ist |
| **Aktivitäten → FiveM** | `/activity/fivem/player` | `canViewFiveMPlayerActivity` |
| **Aktivitäten → Benutzer** | `/activity/user` | `canViewUserSanctionsActivity` |
| **Aktivitäten → Support** | `/activity/support` | `canViewSupportActivity` |
| **Aktivitäten → Bewertungen** | `/activity/ratings` | `canViewSupportRatings` |
| **Aktivitäten → Tickets** | `/activity/tickets` | `canViewTicketTranscripts` |
| Seite eines Tickets | `/tickets/<nummer>` | `canViewTickets` und die Rolle der Ticket-Kategorie |
| **Aktivitäten → Reports** | `/activity/reports` | `canViewIngameReports` oder `canBlockReports` |
| **Aktivitäten → CheaterStats** | `/activity/cheaterstats` | `canViewSecurityWhitelist` |
| **Aktivitäten → Einreise** | `/immigration` | `canWhitelist` |
| **Deploy**, **Roadmap** | `/deploy`, `/roadmap` | `canCreateDeployRequest` oder `canManageDeployRequests` |
| **Live-Map** | `/livemap` | `canViewLiveMap` |
| **Embeds → Embed-Builder** | `/embed` | `canUseEmbedBuilder` oder `canManageEmbedPermissions` |
| **Embeds → Gesendete Embeds** | `/embed/sent` | `canUseEmbedBuilder`, `canManageEmbedPermissions` oder `canManageDeployRequests` |
| **Twitch** | `/twitch` | `canManageTwitchStreamers` oder `canManageTwitchConfig`; Skript-Module können ein eigenes Recht ergänzen (Creator Codes) |
| **Administration → Tool-Gruppen** | `/admin/tool-groups` | `canChangePermission` |
| **Administration → Warteschlangen-Prioritäten** | `/admin/queue-rankings` | Administrator |
| **Administration → Quick-Links** | `/admin/quicklinks` | `canManageQuickLinks` |
| **Administration → API-Tokens** | `/admin/api-tokens` | Administrator |
| **Administration → Grafana-Gruppen** | `/admin/grafana-groups` | `canManageGrafana` |
| **Administration → Security-Whitelist** | `/admin/security/whitelist` | `canViewSecurityWhitelist` |
| **Administration → IC-Menü-Gruppen** | `/admin/ic-groups` | `canManageICMenuRights` |
| **Administration → FiveM-Gruppen**, **FiveM-Rechte** | `/admin/fivem-groups`, `/admin/fivem-rights` | `canManageFivemRights` |
| **Administration → Ticket-Konfiguration** | `/admin/ticket-config` | `canManageTicketConfig` |
| **Administration → Discord-Community** | `/admin/discord/community/…` | `canManageDiscordCommunity` |
| **Administration → Discord-Logs** | `/admin/discord/logs` | `canManageDiscordLogs` |
| **Administration → Import** | `/import` | `canImportData` |
| **Konfiguration → Security**, **CheaterStats** | `/admin/config/security`, `/admin/config/cheaterstats` | `canViewSecurityConfig` oder `canEditSecurityConfig` (ändern: nur `canEditSecurityConfig`) |
| Reiter „Grafana“ beim Teammitglied | `/webuser/…/view` | `canManageGrafana` |
| Profil → **API-Tokens** | `/profile/api-tokens` | `canUseApiTokens` |
| **Einstellungen** (mit Modulen und Protokoll) | `/settings` | Administrator |
| Programmierschnittstelle | `/api/v1/…` | persönlicher API-Token, je Aufruf der passende Scope (siehe [API-Tokens](api-tokens.md)) |
