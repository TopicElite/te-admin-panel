package de.topicelite.admin_panel.services.support

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.discord.repositories.VoiceSupportParticipantRepository
import de.topicelite.admin_panel.entities.FiveMUser
import de.topicelite.admin_panel.entities.FiveMUserEvent
import de.topicelite.admin_panel.entities.SupportMove
import de.topicelite.admin_panel.entities.SupportWeeklyRecord
import de.topicelite.admin_panel.entities.TicketMessageDailyCount
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.FiveMUserEventType
import de.topicelite.admin_panel.repositories.FiveMUserEventRepository
import de.topicelite.admin_panel.repositories.SupportDayAvailabilityRepository
import de.topicelite.admin_panel.repositories.SupportMoveRepository
import de.topicelite.admin_panel.repositories.SupportWeeklyRecordRepository
import de.topicelite.admin_panel.repositories.TicketMessageDailyCountRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** Ticket-Zahl plus die Info, ob sie exakt ist oder aus Wochenwerten genähert wurde. */
data class TicketCount(val value: Int, val exact: Boolean)

/**
 * Support-Aktivität je Woche und Zeitraum. ⚠️ Die Kennzahlen eines Zeitraums `[from, to)` kommen aus
 * den Rohdaten, je Kennzahl **eine** Sammel-Query für den ganzen Team-Bestand — nie eine Query je
 * Teamler (`docs/handbook/team.md#metrics`).
 */
@Service
@Transactional
class SupportActivityService(
    private val supportWeeklyRecordRepository: SupportWeeklyRecordRepository,
    private val supportDayAvailabilityRepository: SupportDayAvailabilityRepository,
    private val supportMoveRepository: SupportMoveRepository,
    private val fiveMUserEventRepository: FiveMUserEventRepository,
    private val voiceSupportParticipantRepository: VoiceSupportParticipantRepository,
    private val ticketMessageDailyCountRepository: TicketMessageDailyCountRepository,
) {
    private val logger = LoggerFactory.getLogger(SupportActivityService::class.java)

    private companion object {
        /** Vorlauf, damit eine bei `from` schon laufende Session anteilig zählt; längere sind unrealistisch. */
        const val SESSION_LOOKBACK_HOURS = 48L
        const val SECONDS_PER_HOUR = 3600.0
    }

    /** Monday of the current week in the system time zone. */
    fun currentWeekMonday(): LocalDate = SystemTime.today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Monday 00:00 of the current week in the system time zone, as stored UTC value. */
    fun currentWeekStart(): LocalDateTime = SupportWeeks.start(currentWeekMonday())

    /** End of the week starting at [weekStart] (UTC value): next Monday 00:00 in the system time zone, DST-safe. */
    fun weekEndOf(weekStart: LocalDateTime): LocalDateTime = SupportWeeks.end(SystemTime.dateOf(weekStart))

    fun getOrCreateCurrentWeekRecord(webUser: WebUser): SupportWeeklyRecord {
        val now = utcNow()
        val existing = supportWeeklyRecordRepository.findByWebUserAndWeekStartLessThanEqualAndWeekEndGreaterThan(webUser, now, now)
        if (existing.isNotEmpty()) return existing.first()

        val monday = currentWeekMonday()
        val weekStart = SupportWeeks.start(monday)
        val playTimeStart = webUser.user.fiveMUser?.playTime ?: 0L
        val record = supportWeeklyRecordRepository.save(
            SupportWeeklyRecord(webUser = webUser, weekStart = weekStart, weekEnd = SupportWeeks.end(monday), playTimeStart = playTimeStart, playTimeEnd = playTimeStart)
        )
        supportDayAvailabilityRepository.saveAll(SupportWeeks.availableDays(record, monday))

        logger.info("Created new SupportWeeklyRecord for webUser={}, weekStart={}", webUser.id, weekStart)
        return record
    }

    fun getWeekRecords(webUser: WebUser): List<SupportWeeklyRecord> =
        supportWeeklyRecordRepository.findByWebUserOrderByWeekStartDesc(webUser)

    fun getRecordById(recordId: Long): SupportWeeklyRecord =
        supportWeeklyRecordRepository.findById(recordId).orElseThrow { NoSuchElementException("SupportWeeklyRecord $recordId nicht gefunden") }

    fun getMoves(webUser: WebUser, record: SupportWeeklyRecord): List<SupportMove> =
        supportMoveRepository.findByWebUserAndTimestampBetweenOrderByTimestampDesc(webUser, record.weekStart, record.weekEnd)

    fun saveRemark(recordId: Long, remark: String) {
        val record = getRecordById(recordId)
        record.remark = remark
        supportWeeklyRecordRepository.save(record)
    }

    fun getAvailabilityMap(record: SupportWeeklyRecord): Map<LocalDate, Boolean> =
        supportDayAvailabilityRepository.findByWeeklyRecord(record).associate { it.date to it.available }

    /** Die FiveM-Konten des Teams und zu jedem die WebUser-ID. */
    private class TeamFiveMUsers(val fiveMUsers: List<FiveMUser>, val webUserIdByFiveMUserId: Map<Long, Long>)

    private fun teamFiveMUsers(webUsers: List<WebUser>): TeamFiveMUsers {
        val webUserIdByFiveMUserId = HashMap<Long, Long>()
        val fiveMUsers = ArrayList<FiveMUser>()
        for (webUser in webUsers) {
            val fiveMUser = webUser.user.fiveMUser ?: continue
            val fiveMUserId = fiveMUser.id ?: continue
            val webUserId = webUser.id ?: continue
            webUserIdByFiveMUserId[fiveMUserId] = webUserId
            fiveMUsers.add(fiveMUser)
        }
        return TeamFiveMUsers(fiveMUsers, webUserIdByFiveMUserId)
    }

    /** IC-Stunden je WebUser aus den JOIN/LEAVE-Events, Sessions auf `[from, to)` beschnitten. */
    fun calculateIcHoursGrouped(webUsers: List<WebUser>, from: LocalDateTime, to: LocalDateTime): Map<Long, Double> {
        val team = teamFiveMUsers(webUsers)
        if (team.fiveMUsers.isEmpty()) return emptyMap()

        // Billiger als je Teamler eine „letztes Event davor“-Query.
        val events = fiveMUserEventRepository.findByFiveMUserInAndTimestampBetweenOrderByTimestampAsc(
            team.fiveMUsers, from.minusHours(SESSION_LOOKBACK_HOURS), to,
        )
        val result = HashMap<Long, Double>()
        events.groupBy { it.fiveMUser.id }.forEach { (fiveMUserId, userEvents) ->
            val webUserId = team.webUserIdByFiveMUserId[fiveMUserId ?: return@forEach] ?: return@forEach
            result[webUserId] = sumSessionSeconds(userEvents, from, to) / SECONDS_PER_HOUR
        }
        return result
    }

    /** Voice-Support-Sessions je WebUser (eine Zeile je Supporter je Channel). */
    fun countVoiceSupportGrouped(webUsers: List<WebUser>, from: LocalDateTime, to: LocalDateTime): Map<Long, Int> {
        val webUserIdByDiscordId = webUserIdsByDiscordId(webUsers)
        return voiceSupportParticipantRepository.findByIsSupporterTrueAndJoinedAtBetween(from, to)
            .mapNotNull { webUserIdByDiscordId[it.discordIdLong] }
            .groupingBy { it }
            .eachCount()
    }

    /**
     * Ticket-Nachrichten je WebUser. Exakt, sobald der Zeitraum ganz **ab** dem ersten erfassten Tag
     * liegt; davor anteilig aus den Wochenzählern genähert (`exact = false`, die UI zeigt `~`).
     */
    fun getTicketMessageCountsGrouped(webUsers: List<WebUser>, from: LocalDateTime, to: LocalDateTime): Map<Long, TicketCount> {
        val cutover = ticketMessageDailyCountRepository.findCutover()
        // Daily counters hold days of the system time zone; [from, to) are UTC values of day boundaries.
        val exact = cutover != null && !SystemTime.dateOf(from).isBefore(cutover)
        val counts = if (exact) exactTicketCounts(from, to) else approximateTicketCounts(from, to).mapValues { Math.round(it.value).toInt() }
        return webUsers.mapNotNull { wu -> wu.id?.let { it to TicketCount(counts[it] ?: 0, exact) } }.toMap()
    }

    private fun exactTicketCounts(from: LocalDateTime, to: LocalDateTime): Map<Long, Int> =
        ticketMessageDailyCountRepository
            .sumGroupedByWebUser(SystemTime.dateOf(from), SystemTime.dateOf(to))
            .associate { (it[0] as Number).toLong() to (it[1] as Number).toInt() }

    private fun approximateTicketCounts(from: LocalDateTime, to: LocalDateTime): Map<Long, Double> {
        val approx = HashMap<Long, Double>()
        for (record in supportWeeklyRecordRepository.findByWeekStartLessThanAndWeekEndGreaterThan(to, from)) {
            val webUserId = record.webUser.id ?: continue
            approx[webUserId] = (approx[webUserId] ?: 0.0) + record.ticketMessageCount * overlapFraction(record, from, to)
        }
        return approx
    }

    /** Wochen-Records, die `[from, to)` schneiden — je WebUser (für die Bemerkungen). */
    fun getRecordsGroupedByWebUser(from: LocalDateTime, to: LocalDateTime): Map<Long, List<SupportWeeklyRecord>> =
        supportWeeklyRecordRepository.findByWeekStartLessThanAndWeekEndGreaterThan(to, from)
            .groupBy { it.webUser.id ?: -1L }

    /** Monate, für die überhaupt Daten existieren — abgeleitet aus den vorhandenen Wochen. */
    fun getAvailableMonths(): List<YearMonth> =
        getAvailableWeekStarts()
            .flatMap { weekStart ->
                val start = SystemTime.dateOf(weekStart)
                (0 until SupportWeeks.DAYS).map { YearMonth.from(start.plusDays(it)) }
            }
            .distinct()
            .sortedDescending()

    /** Summiert die Session-Dauern (Sekunden), beschnitten auf `[from, to)`. */
    private fun sumSessionSeconds(events: List<FiveMUserEvent>, from: LocalDateTime, to: LocalDateTime): Long {
        val now = utcNow()
        val hardEnd = if (to.isAfter(now)) now else to
        var total = 0L
        var openJoin: LocalDateTime? = null

        for (event in events) {
            when (event.eventType) {
                // Zwei JOINs ohne LEAVE dazwischen (verpasstes LEAVE): das jüngere gewinnt.
                FiveMUserEventType.JOIN -> openJoin = event.timestamp
                FiveMUserEventType.LEAVE -> {
                    openJoin?.let { total += overlapSeconds(it, event.timestamp, from, hardEnd) }
                    openJoin = null
                }
            }
        }
        // Noch offene Session (Spieler ist online) bis jetzt bzw. Zeitraumende.
        openJoin?.let { total += overlapSeconds(it, hardEnd, from, hardEnd) }
        return total
    }

    private fun overlapSeconds(start: LocalDateTime, end: LocalDateTime, from: LocalDateTime, to: LocalDateTime): Long {
        val effectiveStart = maxOf(start, from)
        val effectiveEnd = minOf(end, to)
        return if (effectiveEnd.isAfter(effectiveStart)) Duration.between(effectiveStart, effectiveEnd).seconds else 0L
    }

    /** Anteil einer Woche, der in `[from, to)` liegt — nur für die Ticket-Näherung vor dem Cutover. */
    private fun overlapFraction(record: SupportWeeklyRecord, from: LocalDateTime, to: LocalDateTime): Double {
        val weekSeconds = Duration.between(record.weekStart, record.weekEnd).seconds
        if (weekSeconds <= 0) return 0.0
        return overlapSeconds(record.weekStart, record.weekEnd, from, to).toDouble() / weekSeconds
    }

    /** Live-Wert ohne Speichern, für die laufende Woche. */
    fun getLiveLastGameServerConnection(webUser: WebUser): LocalDateTime? {
        val fiveMUser = webUser.user.fiveMUser ?: return null
        return fiveMUserEventRepository
            .findTopByFiveMUserAndEventTypeOrderByTimestampDesc(fiveMUser, FiveMUserEventType.JOIN)
            .orElse(null)?.timestamp
    }

    fun getLastGameServerConnection(record: SupportWeeklyRecord, webUser: WebUser): LocalDateTime? =
        if (utcNow().isBefore(record.weekEnd)) getLiveLastGameServerConnection(webUser) else record.lastGameServerConnection

    /**
     * Letzter JOIN vor [before], wie [refreshLastGameServerConnection], aber nicht an eine Woche
     * gebunden. Liegt [before] in der Zukunft (laufender Zeitraum), zählt der Live-Wert.
     */
    fun getLastGameServerConnectionBefore(webUser: WebUser, before: LocalDateTime): LocalDateTime? {
        if (utcNow().isBefore(before)) return getLiveLastGameServerConnection(webUser)
        val fiveMUser = webUser.user.fiveMUser ?: return null
        return fiveMUserEventRepository
            .findTopByFiveMUserAndEventTypeAndTimestampBeforeOrderByTimestampDesc(fiveMUser, FiveMUserEventType.JOIN, before)
            .orElse(null)?.timestamp
    }

    fun refreshLastGameServerConnection(record: SupportWeeklyRecord, webUser: WebUser) {
        val fiveMUser = webUser.user.fiveMUser ?: return
        val lastJoin = fiveMUserEventRepository.findTopByFiveMUserAndEventTypeAndTimestampBeforeOrderByTimestampDesc(
            fiveMUser, FiveMUserEventType.JOIN, record.weekEnd
        )
        record.lastGameServerConnection = lastJoin.orElse(null)?.timestamp
        supportWeeklyRecordRepository.save(record)
    }

    fun getAvailableWeekStarts(): List<LocalDateTime> =
        supportWeeklyRecordRepository.findDistinctWeekStarts()
            .map { SystemTime.startOfDayUtc(SystemTime.dateOf(it)) }
            .distinct()
            .sortedDescending()

    /** Wochenzähler (Fallback vor dem Cutover) **und** Tageszähler (Quelle der exakten Auswertung). */
    fun incrementTicketMessageCount(webUser: WebUser) {
        val record = getOrCreateCurrentWeekRecord(webUser)
        record.ticketMessageCount++
        supportWeeklyRecordRepository.save(record)

        val today = SystemTime.today()
        val daily = ticketMessageDailyCountRepository.findByWebUserAndDate(webUser, today)
            .orElseGet { TicketMessageDailyCount(webUser = webUser, date = today) }
        daily.messageCount++
        ticketMessageDailyCountRepository.save(daily)
    }

    fun incrementVoiceSupportCount(webUser: WebUser) {
        val record = getOrCreateCurrentWeekRecord(webUser)
        record.voiceSupportCount++
        supportWeeklyRecordRepository.save(record)
    }
}
