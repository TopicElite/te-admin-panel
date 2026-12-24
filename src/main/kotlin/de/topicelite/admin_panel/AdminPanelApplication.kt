package de.topicelite.admin_panel

import de.topicelite.admin_panel.services.update.LiquibaseFailureRecorder
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableScheduling
import java.util.TimeZone

@SpringBootApplication
@EnableScheduling
class AdminPanelApplication

fun main(args: Array<String>) {
    // The panel computes and stores in UTC; the system time zone is a setting (docs/development.md#times).
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    runApplication<AdminPanelApplication>(*args) { addListeners(LiquibaseFailureRecorder()) }
}
