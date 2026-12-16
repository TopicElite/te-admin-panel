package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.ChangelogPost
import org.springframework.data.jpa.repository.JpaRepository

interface ChangelogPostRepository : JpaRepository<ChangelogPost, Long>
