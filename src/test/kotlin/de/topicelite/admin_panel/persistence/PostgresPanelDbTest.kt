package de.topicelite.admin_panel.persistence

import org.testcontainers.postgresql.PostgreSQLContainer
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource

class PostgresPanelDbTest : PanelDbTestBase() {
    companion object {
        // Ältestes unterstütztes Release.
        private val db = PostgreSQLContainer("postgres:14-alpine")

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) = register(registry, db)
    }
}
