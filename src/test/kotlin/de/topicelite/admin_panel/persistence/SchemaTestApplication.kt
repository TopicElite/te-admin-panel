package de.topicelite.admin_panel.persistence

import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.AutoConfigurationPackage

/**
 * Konfiguration für die DB-Tests in diesem Paket. `@DataJpaTest` sucht die nächste
 * `@SpringBootConfiguration` nach oben und fände sonst `AdminPanelApplication`, deren Konstruktor
 * Dienste außerhalb des JPA-Slices braucht. Entities und Repositories kommen trotzdem aus dem
 * ganzen Panel-Paket.
 */
@SpringBootConfiguration
@AutoConfigurationPackage(basePackages = ["de.topicelite.admin_panel"])
class SchemaTestApplication
