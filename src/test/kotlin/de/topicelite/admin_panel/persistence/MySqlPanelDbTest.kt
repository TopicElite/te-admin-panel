package de.topicelite.admin_panel.persistence

import org.testcontainers.mysql.MySQLContainer
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

class MySqlPanelDbTest : PanelDbTestBase() {
    companion object {
        // Oldest supported release (utf8mb4 is the default from MySQL 8 on).
        private val db = MySQLContainer("mysql:8.0")

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) = register(registry, db)
    }
}
