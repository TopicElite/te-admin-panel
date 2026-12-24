package de.topicelite.admin_panel.scriptmodules.coinshop

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository

@Repository
interface CoinshopActionLogRepository : JpaRepository<CoinshopActionLog, Long> {
    fun findAllByOrderByCreatedAtDescIdDesc(pageable: Pageable): Page<CoinshopActionLog>
}
