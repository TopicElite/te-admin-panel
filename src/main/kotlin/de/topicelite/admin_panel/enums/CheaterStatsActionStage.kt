package de.topicelite.admin_panel.enums

/**
 * Was bei einem Treffer passieren soll — die drei Folgen sind **getrennt konfigurierbar** und
 * haben jede ihre eigenen Schwellen.
 *
 * ## Warum eigene Schwellen je Stufe und nicht ein Häkchen auf einer gemeinsamen
 * Vorher teilten „blockiert Connect" und „Auto-Ban" **denselben** Schwellensatz; beides war nur
 * ein Ja/Nein darauf. Damit ließ sich die naheliegendste Fahrweise überhaupt nicht abbilden:
 * *ab einem Server-Eintrag abweisen, ab zweien bannen*. Wer abweisen wollte, ohne zu bannen,
 * musste die Schwelle für beides gleich setzen — und wer bannen wollte, bannte ab derselben
 * Zahl, ab der er nur hatte abweisen wollen.
 *
 * Die Reihenfolge ist aufsteigend nach Härte. Eine Stufe **setzt die vorherige nicht voraus**:
 * Bannen ohne Abweisen wäre unsinnig, wird aber technisch nicht verhindert — der Ban wirft den
 * Spieler ohnehin heraus.
 */
enum class CheaterStatsActionStage(
    val displayName: String,
    /** Kurzform für Badges in der Nutzerakte. */
    val shortLabel: String,
) : de.topicelite.admin_panel.i18n.Translatable {
    /**
     * Nur melden: Der Spieler kommt durch, das Team bekommt eine Discord-Nachricht.
     *
     * Der Beobachtungsmodus mit Ton — bisher hieß „beobachten", dass ein Treffer stillschweigend
     * in der Datenbank landete und niemand ihn sah, solange niemand die Nutzerakte öffnete.
     */
    WARN(
        "Nur melden",
        "Meldung",
    ),

    /** Der Connect wird abgelehnt, der Spieler bleibt aber unbestraft und kann sich melden. */
    BLOCK_CONNECT(
        "Beitritt verweigern",
        "Abweisung",
    ),

    /** Security-Ban (dauerhaft) inklusive Anticheat-Weiterleitung. */
    BAN(
        "Sicherheitsbann",
        "Bann",
    ),
    ;

    /**
     * Name auf umgestellten Seiten (`user.cs.stage.*`, Nutzerakte). [displayName] bleibt deutsch,
     * weil er in Discord-Meldungen und Protokollen steht.
     */
    override val labelKey: String get() = "user.cs.stage." + name.lowercase().replace('_', '-')

    /** Erklärung auf der Konfigurationsseite (`cheaterstats.stage.*.description`). */
    val descriptionKey: String get() = "cheaterstats.stage." + name.lowercase().replace('_', '-') + ".description"

    companion object {
        /** Härteste zuerst — so wird bei mehreren zutreffenden Stufen die schärfste gewählt. */
        val bySeverityDesc: List<CheaterStatsActionStage> get() = listOf(BAN, BLOCK_CONNECT, WARN)
    }
}
