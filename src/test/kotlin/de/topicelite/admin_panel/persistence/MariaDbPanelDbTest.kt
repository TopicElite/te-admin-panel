package de.topicelite.admin_panel.persistence

import org.testcontainers.mariadb.MariaDBContainer
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

class MariaDbPanelDbTest : PanelDbTestBase() {
    companion object {
        // Ältestes unterstütztes Release; das Image startet ohne utf8mb4, die Doku verlangt es beim Anlegen.
        private val db = MariaDBContainer("mariadb:10.6")
            .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_unicode_ci")

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) = register(registry, db)
    }
}
