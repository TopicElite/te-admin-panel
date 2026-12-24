package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.setup.SetupService
import org.springframework.boot.context.event.ApplicationFailedEvent
import org.springframework.context.ApplicationListener
import org.springframework.core.env.Environment
import java.nio.file.Path
import java.sql.DriverManager

/**
 * After a failed start of an updated JAR: tells the start script whether the database is still as the old JAR left
 * it. Only then may the script go back by itself; once Liquibase applied a changeset, the old JAR would start against
 * a schema it does not know. Plain JDBC, because the failed context may have no data source at all.
 *
 * Registered in `main`, not as a bean: a context that fails early never creates beans.
 */
class LiquibaseFailureRecorder(
    private val changesets: (Environment) -> Int? = ::countChangesets,
) : ApplicationListener<ApplicationFailedEvent> {

    override fun onApplicationEvent(event: ApplicationFailedEvent) {
        val environment = event.applicationContext?.environment ?: return
        record(environment, event.exception)
    }

    fun record(environment: Environment, failure: Throwable?) {
        if (environment.getProperty("panel.launcher") != PanelLauncher.VERSION) return
        val files = PanelUpdateFiles(Path.of(environment.getProperty(SetupService.DATA_DIR_PROPERTY, "data")).toAbsolutePath().normalize().resolve("update"))
        val pending = files.read(files.pending)
        if (pending["target"] != environment.getProperty("panel.launcher-jar")) return
        val before = pending["changesets"]?.toIntOrNull()
        val now = runCatching { changesets(environment) }.getOrNull()
        // Unknown counts as changed: the script then tries once more and stops instead of guessing.
        val applied = if (before != null && now != null) (now - before).coerceAtLeast(0).toString() else UNKNOWN
        val reason = generateSequence(failure) { it.cause }.lastOrNull()?.let { "${it.javaClass.simpleName}: ${it.message.orEmpty()}" }.orEmpty()
        runCatching { files.write(files.failed, linkedMapOf("changesets" to applied, "reason" to reason)) }
    }

    companion object {
        const val UNKNOWN = "unknown"

        private fun countChangesets(environment: Environment): Int? {
            val url = environment.getProperty("spring.datasource.url")?.takeIf { it.isNotBlank() } ?: return null
            return DriverManager.getConnection(url, environment.getProperty("spring.datasource.username"), environment.getProperty("spring.datasource.password"))
                .use { PanelDatabaseBackup.countChangesets(it) }
        }
    }
}
