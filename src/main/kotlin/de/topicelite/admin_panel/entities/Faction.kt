package de.topicelite.admin_panel.entities

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.enums.FactionStatus
import de.topicelite.admin_panel.enums.FactionType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDate
import java.time.LocalDateTime
import jakarta.persistence.GenerationType
import org.hibernate.Length

/**
 * Eine Fraktion (legal wie illegal). Zentraler Datensatz der Fraktionsverwaltung.
 *
 * **Mitglieder stehen NICHT hier.** Sie kommen aus zwei Quellen, die
 * `FactionMemberService.getMembers()` zusammenführt:
 *  - über [jobName] live aus der FiveM-Game-DB (`users.job`, exakter Match)
 *  - manuell verknüpft über [FactionMember] (für illegale Fraktionen ohne Job)
 *
 * **Testphase und Aufbauschutz sind Felder, keine eigene Entity** — beides gehört zur Gründung
 * und ist keine wiederkehrende Historie. Gespeichert wird jeweils das *absolute Enddatum*
 * (Muster [UserTempBan.endTimeStamp]); ob es abgelaufen ist, wird beim DTO-Mapping berechnet.
 * Es gibt **keinen Scheduler**, der [status] automatisch weiterdreht.
 */
@Entity
data class Faction(
    var name: String = "",
    /** Kürzel für kompakte Anzeigen ("IVMC", "CSO"). */
    var shortName: String? = null,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var type: FactionType = FactionType.LEGAL,
    @JdbcTypeCode(SqlTypes.VARCHAR)
    var status: FactionStatus = FactionStatus.DRAFT,
    /**
     * FiveM `jobs.name` — **exakt**, nicht als Suchmuster. `null` = keine Job-Bindung
     * (typisch für illegale Fraktionen).
     */
    var jobName: String? = null,
    /** Farbpunkt in der Fraktionsliste. */
    var color: String = "#818cf8",
    @Column(length = Length.LONG32)
    var description: String? = null,
    /** Führung / Ansprechpartner als Freitext — bewusst kein FK, das wechselt zu oft. */
    @Column(length = Length.LONG32)
    var leadership: String? = null,
    /**
     * Routen der Fraktion als Freitext (Geldwäsche, Drogen, …) — nur für [FactionType.ILLEGAL]
     * relevant und nur dort in der UI sichtbar.
     *
     * Beim Wechsel auf einen anderen Typ wird der Wert **nicht** gelöscht, nur ausgeblendet:
     * Fraktionen wechseln den Typ selten, und stillschweigend Daten wegzuwerfen ist schlimmer
     * als ein verstecktes Feld. Wird wieder auf ILLEGAL gestellt, steht der alte Stand da.
     */
    @Column(length = Length.LONG32)
    var routes: String? = null,
    /**
     * Standort der Fraktion — in der Praxis die PLZ des Grundstücks („9288"), bewusst Freitext:
     * ein paar Fraktionen haben (noch) keinen, andere beschreiben ihn statt ihn zu nummerieren.
     *
     * Gilt für **jeden** Fraktionstyp, anders als [routes] und [extraSlots].
     */
    var location: String? = null,
    /**
     * Zugekaufte Mitgliederplätze **zusätzlich** zu den Grundplätzen
     * (Einstellung `factions.base-slots`), maximal `factions.max-extra-slots`.
     *
     * Nur bei [FactionType.ILLEGAL] fachlich sinnvoll — dort kaufen die Spieler Plätze dazu
     * („Zusatzplatz: +2"). Wie [routes] wird der Wert beim Typwechsel **nicht** zurückgesetzt,
     * nur ausgeblendet.
     *
     * Gespeichert wird nur der **Zukauf**, nicht die Gesamtzahl: die Grundplätze sind eine
     * serverweite Regel. Stünde die Summe in der Spalte, müsste eine Regeländerung jede Zeile
     * anfassen — und Fraktionen, die nie etwas gekauft haben, sähen aus, als hätten sie 15
     * individuell zugeteilte Plätze.
     */
    @Column(nullable = false)
    var extraSlots: Int = 0,
    /**
     * **Verwaist seit v1.48.0.** War fachlich dasselbe wie [officialSince] und ist aus UI und
     * Service entfernt; die Spalte bleibt stehen, weil `ddl-auto=update` nie löscht.
     */
    @Deprecated("Fachlich identisch mit officialSince — nicht mehr verwenden.")
    var foundedAt: LocalDate? = null,
    /** „X sind hiermit offiziell" — Datum der offiziellen Anerkennung. */
    var officialSince: LocalDate? = null,
    var trialStartAt: LocalDate? = null,
    /** Absolutes Ende der Testphase. Ablauf wird on-the-fly geprüft, nie persistiert. */
    var trialEndAt: LocalDate? = null,
    /** Absolutes Ende des Aufbauschutzes („7 tägiger Aufbauschutz"). */
    var buildProtectionEndAt: LocalDate? = null,
    var dissolvedAt: LocalDateTime? = null,
    @Column(length = Length.LONG32)
    var dissolvedReason: String? = null,
    @ManyToOne
    var dissolvedBy: WebUser? = null,
    @ManyToOne
    var createdBy: WebUser? = null,
    var createdAt: LocalDateTime = utcNow(),
    var updatedAt: LocalDateTime = utcNow(),
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null
) {
    // Kotlins generiertes equals/hashCode liefe alle Properties ab — inklusive der @ManyToOne-
    // Proxies (LazyInitializationException bei open-in-view=false) und mit instabilem Hash
    // vor/nach dem Flush. Faction landet zudem im MutableSet der ManyToMany von FactionDocEntry,
    // wo ein instabiler Hash den Eintrag unauffindbar macht. Daher nur auf id.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Faction) return false
        if (id == null) return false
        return id == other.id
    }

    override fun hashCode(): Int = id?.hashCode() ?: 0

    override fun toString(): String = "Faction(id=$id, name=$name, status=$status)"
}
