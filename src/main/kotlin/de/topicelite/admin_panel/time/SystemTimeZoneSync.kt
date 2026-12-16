package de.topicelite.admin_panel.time

import de.topicelite.admin_panel.settings.SettingChangedEvent
import de.topicelite.admin_panel.settings.SettingsService
import de.topicelite.admin_panel.settings.TimeZoneSettings
import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.time.ZoneId

/**
 * Keeps [SystemTime.zone] equal to the setting `general.time-zone`: on start (before the scheduler plans its
 * first runs) and on every change, which also reschedules the cron jobs ([SystemZoneTaskScheduler]).
 */
@Component
class SystemTimeZoneSync(
    private val settings: SettingsService,
    private val scheduler: ObjectProvider<SystemZoneTaskScheduler>,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @PostConstruct
    fun load() = apply()

    @EventListener
    fun onSettingChanged(event: SettingChangedEvent) {
        if (event.key != TimeZoneSettings.TIME_ZONE.key) return
        apply()
        scheduler.ifAvailable { it.rescheduleCronJobs() }
    }

    private fun apply() {
        val zone = runCatching { ZoneId.of(settings.get(TimeZoneSettings.TIME_ZONE)) }.getOrElse { SystemTime.UTC }
        if (zone != SystemTime.zone()) log.info("System time zone: {}", zone.id)
        SystemTime.use(zone)
    }
}
