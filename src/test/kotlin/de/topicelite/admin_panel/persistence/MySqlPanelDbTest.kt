package de.topicelite.admin_panel.persistence

import org.testcontainers.mysql.MySQLContainer
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

class MySqlPanelDbTest : PanelDbTestBase() {
    companion object {
        // Ältestes unterstütztes Release (utf8mb4 ist ab MySQL 8 Standard).
        private val db = MySQLContainer("mysql:8.0")

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) = register(registry, db)
    }
}
