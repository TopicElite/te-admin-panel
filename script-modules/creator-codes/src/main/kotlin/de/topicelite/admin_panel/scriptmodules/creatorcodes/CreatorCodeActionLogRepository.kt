package de.topicelite.admin_panel.scriptmodules.creatorcodes

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface CreatorCodeActionLogRepository : JpaRepository<CreatorCodeActionLog, Long> {
    fun findAllByOrderByCreatedAtDescIdDesc(pageable: Pageable): Page<CreatorCodeActionLog>
}
