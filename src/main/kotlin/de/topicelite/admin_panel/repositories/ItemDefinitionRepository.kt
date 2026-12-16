package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.enums.PublishState
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository

@Repository
interface ItemDefinitionRepository : JpaRepository<ItemDefinition, Long> {
    fun findByName(name: String): ItemDefinition?
    fun findAllByPublishState(publishState: PublishState): List<ItemDefinition>
    fun existsByName(name: String): Boolean

    /** Alle Item-Namen (für Such-Dropdowns in Shops/Crafting). */
    @Query("select i.name from ItemDefinition i order by i.name")
    fun findAllNames(): List<String>

    /** Item-Key + Label (Such-Dropdowns zeigen so den lesbaren Namen, referenzieren aber den Key). */
    @Query("select i.name as name, i.label as label from ItemDefinition i order by i.name")
    fun findAllNameLabels(): List<ItemNameLabel>
}

/** Projektion für Item-Such-Dropdowns: Key + Anzeige-Label. */
interface ItemNameLabel {
    val name: String
    val label: String?
}
