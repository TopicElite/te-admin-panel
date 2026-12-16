package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Wann ein CheaterStats-Endpunkt überhaupt aufgerufen werden darf.
 *
 * Die drei Stufen sind absichtlich **aufsteigend** definiert: [DISABLED] steht ganz unten und ist
 * der Default für alles Neue. Ein Endpunkt, den niemand bewusst freigeschaltet hat, verbraucht so
 * garantiert keine Tokens — und kann auch niemanden aussperren.
 *
 * Name und Erklärung auf der Konfigurationsseite: `cheaterstats.mode.<wert>` und `….description`.
 */
enum class CheaterStatsCheckMode : Translatable {
    /** Steht nirgends zur Verfügung — kein Button, kein Connect-Aufruf. */
    DISABLED,

    /** Nur über den Knopf in der Nutzerakte. Kostet nur, wenn jemand bewusst klickt. */
    MANUAL_ONLY,

    /**
     * Läuft **einmal** — beim allerersten Connect eines Spielers, danach nie wieder automatisch.
     *
     * Gedacht für Endpunkte, deren Aussage sich kaum ändert (wo jemand Kunde ist, bleibt er es),
     * und deren Kosten sich bei jedem Reconnect summieren würden. Ein Bestandsspieler wird in
     * dieser Stufe **nie** automatisch geprüft — auch nicht nachträglich; wer das will, klickt in
     * der Nutzerakte.
     */
    AUTO_ON_FIRST_CONNECT,

    /** Läuft bei **jedem** Spieler-Connect — die Stufe, die dauerhaft Tokens zieht. */
    AUTO_ON_CONNECT,
    ;

    override val labelKey: String get() = "cheaterstats.mode." + name.lowercase().replace('_', '-')
    val descriptionKey: String get() = "$labelKey.description"

    /** Darf dieser Modus im Connect-Pfad überhaupt auslösen? (Ob er es *diesmal* tut: [firstConnectOnly]) */
    val runsOnConnect: Boolean get() = this == AUTO_ON_CONNECT || this == AUTO_ON_FIRST_CONNECT

    /** Läuft nur beim allerersten Connect — die zusätzliche Bedingung prüft `CheaterStatsPolicyService`. */
    val firstConnectOnly: Boolean get() = this == AUTO_ON_FIRST_CONNECT

    val runsManually: Boolean get() = this != DISABLED
}
