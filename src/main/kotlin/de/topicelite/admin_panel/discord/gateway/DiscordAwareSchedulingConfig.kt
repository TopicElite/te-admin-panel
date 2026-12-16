package de.topicelite.admin_panel.discord.gateway

import de.topicelite.admin_panel.time.SystemZoneTaskScheduler
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.support.TaskUtils
import org.springframework.util.ErrorHandler
import java.util.concurrent.ConcurrentHashMap

/**
 * Scheduler for every `@Scheduled` job (replaces Spring Boot's default, same single thread). Cron jobs run in
 * the system time zone ([SystemZoneTaskScheduler], `docs/development.md#times`).
 * A job that reaches for Discord while the bot is not connected throws [DiscordUnavailableException];
 * that is logged **once per job** instead of as a stack trace every run. Everything else goes to
 * Spring's usual error logging.
 */
@Configuration
class DiscordAwareSchedulingConfig {

    @Bean
    fun taskScheduler(): SystemZoneTaskScheduler = SystemZoneTaskScheduler().apply {
        poolSize = 1
        setThreadNamePrefix("scheduling-")
        setErrorHandler(DiscordSkippingErrorHandler())
    }
}

/** Logs a skipped job once per origin (first frame of the panel's own code). */
class DiscordSkippingErrorHandler(
    private val fallback: ErrorHandler = TaskUtils.LOG_AND_SUPPRESS_ERROR_HANDLER,
) : ErrorHandler {
    private val log = LoggerFactory.getLogger(DiscordSkippingErrorHandler::class.java)
    private val reported = ConcurrentHashMap.newKeySet<String>()

    override fun handleError(t: Throwable) {
        val unavailable = generateSequence(t) { it.cause }.filterIsInstance<DiscordUnavailableException>().firstOrNull()
        if (unavailable == null) {
            fallback.handleError(t)
            return
        }
        val origin = t.stackTrace.firstOrNull {
            it.className.startsWith("de.topicelite.") && !it.className.contains(".discord.gateway.")
        }?.let { "${it.className.substringAfterLast('.')}.${it.methodName}" } ?: "unbekannt"
        if (reported.add(origin)) log.info("Skipped scheduled task {}: {}", origin, unavailable.message)
    }
}
