package de.topicelite.admin_panel.services.faction

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.Faction
import de.topicelite.admin_panel.entities.FactionWarn
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.enums.FactionStatus
import de.topicelite.admin_panel.repositories.FactionAnnouncementRepository
import de.topicelite.admin_panel.repositories.FactionWarnRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Fraktions-Warns.
 *
 * Zwei Dinge, die man beim Lesen im Kopf haben muss:
 *
 * **1. Warns werden nie gelöscht.** Weder abgelaufene noch aufgehobene. Es gibt keinen
 * Cleanup-Job und kein persistiertes „abgelaufen"-Flag — maßgeblich ist [FactionWarn.expiresAt]
 * gegen `now`, ausgewertet in [getWarns]. Genau darauf stützt sich „das ist ihr 3. Warn".
 *
 * **2. Die laufende Nummer wird berechnet, nicht gespeichert.** Sie ist die Position in der nach
 * `issuedAt` sortierten Historie. Aufgehobene Warns zählen nicht mit und bekommen keine Nummer;
 * dadurch heilt sich die Zählung nach einem Revoke selbst (aus „3." wird korrekt „2."). Ein
 * persistierter Zähler bräche, sobald jemand einen alten Warn nachträgt.
 */
@Service
@Transactional
class FactionWarnService(
    private val factionWarnRepository: FactionWarnRepository,
    private val factionAnnouncementRepository: FactionAnnouncementRepository,
    private val rules: FactionRules,
) {

    /** Neueste zuerst — die Nummerierung entsteht trotzdem aufsteigend über die Historie. */
    @Transactional(readOnly = true)
    fun getWarns(faction: Faction): List<FactionWarnDto> {
        val now = utcNow()
        val announcedWarnIds = factionAnnouncementRepository.findAnnouncedWarnIds().toSet()

        var counter = 0
        return factionWarnRepository.findByFactionOrderByIssuedAtAsc(faction)
            .map { w ->
                val ordinal = if (w.revoked) null else ++counter
                toDto(w, ordinal, now, w.id in announcedWarnIds)
            }
            .asReversed()
    }

    @Transactional(readOnly = true)
    fun getEntity(warnId: Long): FactionWarn =
        factionWarnRepository.findById(warnId).orElseThrow { FactionException(UiMessage("faction.error.warn-not-found")) }

    /** Nummer eines einzelnen Warns — für die Vorbelegung des Bekanntmachungs-Textes. */
    @Transactional(readOnly = true)
    fun getOrdinal(warn: FactionWarn): Int? {
        val faction = warn.faction ?: return null
        var counter = 0
        factionWarnRepository.findByFactionOrderByIssuedAtAsc(faction).forEach { w ->
            if (w.revoked) return@forEach
            counter++
            if (w.id == warn.id) return counter
        }
        return null
    }

    fun issueWarn(
        faction: Faction,
        reason: String,
        durationDays: Long,
        issuedAt: LocalDateTime?,
        webUser: WebUser,
    ): FactionWarn {
        rules.requireWarns()
        val trimmed = reason.trim()
        if (trimmed.isBlank()) throw FactionException(UiMessage("faction.error.warn-reason"))
        if (durationDays !in 1..365) throw FactionException(UiMessage("faction.error.warn-days"))
        if (faction.status == FactionStatus.DISSOLVED) throw FactionException(UiMessage("faction.error.warn-dissolved"))

        // Nachträge mit älterem Datum sind ausdrücklich erlaubt (Discord-Historie) — expiresAt
        // rechnet deshalb ab issuedAt, nicht ab jetzt.
        val issued = issuedAt ?: utcNow()
        return factionWarnRepository.save(
            FactionWarn(
                faction = faction,
                reason = trimmed,
                durationDays = durationDays.toInt(),
                issuedAt = issued,
                expiresAt = issued.plusDays(durationDays),
                issuedBy = webUser,
            )
        )
    }

    /** Hebt einen Warn auf. Löscht nichts — der Datensatz bleibt als Historie stehen. */
    fun revokeWarn(warnId: Long, reason: String, webUser: WebUser) {
        rules.requireWarns()
        val trimmed = reason.trim()
        if (trimmed.isBlank()) throw FactionException(UiMessage("faction.error.revoke-reason"))
        val warn = getEntity(warnId)
        if (warn.revoked) throw FactionException(UiMessage("faction.error.already-revoked"))

        warn.revoked = true
        warn.revokedAt = utcNow()
        warn.revokedBy = webUser
        warn.revokedReason = trimmed
        factionWarnRepository.save(warn)
    }

    private fun toDto(w: FactionWarn, ordinal: Int?, now: LocalDateTime, hasAnnouncement: Boolean) =
        FactionWarnDto(
            id = w.id ?: 0L,
            ordinal = ordinal,
            reason = w.reason,
            durationDays = w.durationDays,
            issuedAt = w.issuedAt,
            expiresAt = w.expiresAt,
            expired = !w.revoked && !w.expiresAt.isAfter(now),
            remainingDays = ChronoUnit.DAYS.between(now, w.expiresAt).coerceAtLeast(0),
            revoked = w.revoked,
            revokedAt = w.revokedAt,
            revokedReason = w.revokedReason,
            issuedByName = w.issuedBy?.user?.username,
            revokedByName = w.revokedBy?.user?.username,
            hasAnnouncement = hasAnnouncement,
        )
}
