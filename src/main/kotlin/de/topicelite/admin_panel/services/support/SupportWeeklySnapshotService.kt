package de.topicelite.admin_panel.services.support

import de.topicelite.admin_panel.modules.BelongsToModule
import de.topicelite.admin_panel.entities.SupportWeeklyRecord
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.repositories.SupportDayAvailabilityRepository
import de.topicelite.admin_panel.repositories.SupportWeeklyRecordRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.database.ImmigrationService
import de.topicelite.admin_panel.services.database.StaffDutyService
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalDateTime

/** Wochenwechsel montags 00:00 (Systemzeitzone): alte Woche abschließen, neue anlegen, offene Dienste schließen. */
@BelongsToModule("support-activity")
@Service
@Transactional
class SupportWeeklySnapshotService(
    private val webUserRepository: WebUserRepository,
    private val supportActivityService: SupportActivityService,
    private val supportWeeklyRecordRepository: SupportWeeklyRecordRepository,
    private val supportDayAvailabilityRepository: SupportDayAvailabilityRepository,
    private val immigrationService: ImmigrationService,
    private val staffDutyService: StaffDutyService,
) {
    private val logger = LoggerFactory.getLogger(SupportWeeklySnapshotService::class.java)

    @Scheduled(cron = "0 0 0 * * MON")
    fun weeklyRollover() {
        logger.info("Starting weekly support activity rollover...")
        val monday = supportActivityService.currentWeekMonday()
        val newWeekStart = SupportWeeks.start(monday)
        val prevWeekStart = SupportWeeks.start(monday.minusDays(SupportWeeks.DAYS))

        // ⚠️ Beide Wochen einmal laden, nie je WebUser nachschlagen (N+1 über den ganzen Team-Bestand).
        val prevByWebUserId = supportWeeklyRecordRepository.findByWeekStart(prevWeekStart).associateBy { it.webUser.id }
        val newByWebUserId = supportWeeklyRecordRepository.findByWeekStart(newWeekStart).associateBy { it.webUser.id }

        var count = 0
        webUserRepository.findAll().forEach { webUser ->
            val fiveMUser = webUser.user.fiveMUser ?: return@forEach
            try {
                rollOver(webUser, fiveMUser.playTime, monday, prevWeekStart, prevByWebUserId[webUser.id], newByWebUserId[webUser.id])
                count++
            } catch (e: Exception) {
                logger.error("Rollover failed for webUser={}: {}", webUser.id, e.message, e)
            }
        }

        logger.info("Weekly rollover finished for $count web users")
        immigrationService.closeAllOpenSessions(newWeekStart)
        staffDutyService.closeAllOpenSessions(newWeekStart)
    }

    private fun rollOver(webUser: WebUser, playTime: Long, monday: LocalDate, prevWeekStart: LocalDateTime, prevRecord: SupportWeeklyRecord?, newRecord: SupportWeeklyRecord?) {
        if (prevRecord != null) {
            prevRecord.playTimeEnd = playTime
            supportActivityService.refreshLastGameServerConnection(prevRecord, webUser)
            supportWeeklyRecordRepository.save(prevRecord)
        } else {
            logger.warn("No previous record for webUser={} (weekStart={})", webUser.id, prevWeekStart)
        }

        if (newRecord != null) {
            logger.warn("New record for webUser={} already exists, skipping creation", webUser.id)
            return
        }
        val record = supportWeeklyRecordRepository.save(
            SupportWeeklyRecord(webUser = webUser, weekStart = SupportWeeks.start(monday), weekEnd = SupportWeeks.end(monday), playTimeStart = playTime, playTimeEnd = playTime)
        )
        supportDayAvailabilityRepository.saveAll(SupportWeeks.availableDays(record, monday))
    }
}
