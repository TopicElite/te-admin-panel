package de.topicelite.admin_panel.configs

import org.springframework.beans.factory.BeanCreationException
import org.springframework.boot.diagnostics.FailureAnalysis
import org.springframework.boot.diagnostics.FailureAnalyzer
import org.springframework.core.env.Environment

/**
 * Turns a start without `spring.datasource.url` into a readable error instead of a stack trace about
 * driver classes. Spring Boot's own analysis would talk about embedded databases, which the panel
 * does not support. Registered in `META-INF/spring.factories`; the environment is passed in by Spring.
 */
class MissingDatasourceUrlFailureAnalyzer(private val environment: Environment) : FailureAnalyzer {

    override fun analyze(failure: Throwable): FailureAnalysis? {
        if (!environment.getProperty(PROPERTY).isNullOrBlank()) return null
        if (generateSequence(failure) { it.cause }.none { it is BeanCreationException }) return null
        return FailureAnalysis(
            "$PROPERTY is not set. The panel keeps everything in its own database and does not start without it.",
            "Set the environment variable SPRING_DATASOURCE_URL (or the property $PROPERTY) to one of:\n\n" +
                "    jdbc:mariadb://<host>:3306/<database>\n" +
                "    jdbc:mysql://<host>:3306/<database>\n" +
                "    jdbc:postgresql://<host>:5432/<database>\n\n" +
                "together with SPRING_DATASOURCE_USERNAME and SPRING_DATASOURCE_PASSWORD (docs/database.md).",
            failure,
        )
    }

    companion object {
        const val PROPERTY = "spring.datasource.url"
    }
}
