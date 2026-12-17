package de.topicelite.admin_panel.persistence

import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.AutoConfigurationPackage

/**
 * Configuration for the database tests in this package. `@DataJpaTest` searches upwards for the
 * nearest `@SpringBootConfiguration` and would otherwise find `AdminPanelApplication`, whose
 * constructor needs services outside the JPA slice. Entities and repositories still come from the
 * whole panel package.
 */
@SpringBootConfiguration
@AutoConfigurationPackage(basePackages = ["de.topicelite.admin_panel"])
class SchemaTestApplication
