package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.ChangelogReleaseImport
import org.springframework.data.repository.CrudRepository

interface ChangelogReleaseImportRepository : CrudRepository<ChangelogReleaseImport, String>
