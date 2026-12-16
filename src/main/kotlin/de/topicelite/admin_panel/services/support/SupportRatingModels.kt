package de.topicelite.admin_panel.services.support

import de.topicelite.admin_panel.entities.SupportRating
import de.topicelite.admin_panel.enums.SupportRatingResolution
import de.topicelite.admin_panel.enums.SupportRatingSource
import de.topicelite.admin_panel.enums.SupportRatingTag
import java.time.LocalDateTime

/** Ø Sterne und Anzahl Bewertungen eines Teamlers in einem Zeitraum. */
data class RatingAverage(val average: Double, val count: Int)

/** Ein beteiligter Teamler in der Anzeige; `webUserId` ist `null`, wenn es keinen WebUser (mehr) gibt. */
data class RatingSupporterRef(val name: String, val webUserId: Long?)

/** Eine Bewertung, fertig für die Tabelle. */
data class SupportRatingRow(
    val rating: SupportRating,
    /** Gibt es zum Spieler eine Nutzerakte? Nur dann wird der Name verlinkt. */
    val playerKnown: Boolean,
    val supporters: List<RatingSupporterRef>,
    /** Stichworte aus dem Formular, gelesen aus `SupportRating.tags`. */
    val tags: List<SupportRatingTag> = emptyList(),
)

/** Ein Stichwort mit seiner Häufigkeit in der Auswertung. */
data class SupportRatingTagCount(val tag: SupportRatingTag, val count: Int)

/** Kopfzahlen der Bewertungsseite. */
data class SupportRatingOverview(
    val average: Double?,
    val count: Long,
    /** Anfragen im Zeitraum (bewertet, abgelehnt, abgelaufen, offen). */
    val requested: Long,
    /** Davon mit Sternen. */
    val answered: Long,
    /** Bewertungen (zum Filter), deren Formular abgeschickt wurde — Nenner für „Problem gelöst?". */
    val withDetails: Int = 0,
    /** „Problem gelöst?" — immer alle drei Schlüssel in Enum-Reihenfolge. */
    val resolutionCounts: Map<SupportRatingResolution, Int> = SupportRatingResolution.entries.associateWith { 0 },
    /** Gewählte Stichworte, häufigste zuerst; nie gewählte fehlen. */
    val tagCounts: List<SupportRatingTagCount> = emptyList(),
) {
    /** Anteil „Ja" an den abgeschickten Formularen in Prozent; `null` ohne Formular. */
    val resolvedPercent: Int?
        get() = if (withDetails == 0) null else (resolutionCounts[SupportRatingResolution.YES] ?: 0) * 100 / withDetails
}

/** Zusammenfassung für den Tab beim WebUser: über alle Zeit, nicht je Woche. */
data class SupporterRatingSummary(
    val average: Double?,
    val count: Int,
    /** Schlüssel 5 bis 1 (absteigend), Wert = Anzahl. Immer alle fünf Schlüssel. */
    val distribution: Map<Int, Int>,
)

/** Filter der Bewertungsseite. `null` = nicht eingeschränkt. */
data class SupportRatingFilter(
    val supporterDiscordIdLong: Long? = null,
    val stars: Int? = null,
    val from: LocalDateTime? = null,
    val to: LocalDateTime? = null,
    val withComment: Boolean = false,
    val source: SupportRatingSource? = null,
)
