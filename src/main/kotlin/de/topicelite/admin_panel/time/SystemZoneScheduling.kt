package de.topicelite.admin_panel.time

import org.slf4j.LoggerFactory
import org.springframework.scheduling.Trigger
import org.springframework.scheduling.TriggerContext
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler
import org.springframework.scheduling.support.CronExpression
import org.springframework.scheduling.support.CronTrigger
import java.time.Instant
import java.time.ZonedDateTime
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ScheduledFuture

/**
 * Cron trigger in the **system time zone**, read anew for every next run ([SystemTime.zone]).
 * `@Scheduled(cron = "0 0 4 * * *")` therefore means 04:00 of the time zone in the settings.
 */
class SystemZoneCronTrigger(val expression: String) : Trigger {
    private val cron: CronExpression = CronExpression.parse(expression)

    override fun nextExecution(triggerContext: TriggerContext): Instant? {
        var from = triggerContext.lastCompletion()
        if (from != null) {
            val scheduled = triggerContext.lastScheduledExecution()
            if (scheduled != null && from.isBefore(scheduled)) from = scheduled
        } else {
            from = triggerContext.clock.instant()
        }
        return cron.next(ZonedDateTime.ofInstant(from, SystemTime.zone()))?.toInstant()
    }

    override fun toString(): String = "$expression (system time zone)"
}

/**
 * Scheduler of every `@Scheduled` job. A cron job comes in as Spring's [CronTrigger] (in the JVM zone, UTC)
 * and is run with a [SystemZoneCronTrigger] instead. A change of the time zone reschedules every cron job
 * ([rescheduleCronJobs]), so the next run follows the new zone at once. `@Scheduled` never names a `zone`
 * (`NoFixedTimeZoneTest`). Fixed rates and delays have no zone and stay as they are.
 */
open class SystemZoneTaskScheduler : ThreadPoolTaskScheduler() {
    private class CronJob(val task: Runnable, val expression: String, @Volatile var future: ScheduledFuture<*>?)

    private val log = LoggerFactory.getLogger(javaClass)
    private val cronJobs = CopyOnWriteArrayList<CronJob>()

    override fun schedule(task: Runnable, trigger: Trigger): ScheduledFuture<*>? {
        if (trigger !is CronTrigger) return super.schedule(task, trigger)
        val job = CronJob(task, trigger.expression, null)
        job.future = super.schedule(task, SystemZoneCronTrigger(job.expression))
        cronJobs += job
        return job.future
    }

    /** Called after a change of `general.time-zone`: every cron job computes its next run in the new zone. */
    fun rescheduleCronJobs() {
        cronJobs.forEach { job ->
            job.future?.cancel(false)
            job.future = super.schedule(job.task, SystemZoneCronTrigger(job.expression))
        }
        if (cronJobs.isNotEmpty()) log.info("{} cron jobs rescheduled for time zone {}", cronJobs.size, SystemTime.zone())
    }
}
