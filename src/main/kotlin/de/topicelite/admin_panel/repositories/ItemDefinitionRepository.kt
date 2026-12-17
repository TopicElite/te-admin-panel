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

    /** All item names (search dropdowns in shops/crafting). */
    @Query("select i.name from ItemDefinition i order by i.name")
    fun findAllNames(): List<String>

    /** Item key + label (search dropdowns show the readable name but reference the key). */
    @Query("select i.name as name, i.label as label from ItemDefinition i order by i.name")
    fun findAllNameLabels(): List<ItemNameLabel>
}

/** Projection for item search dropdowns: key + display label. */
interface ItemNameLabel {
    val name: String
    val label: String?
}
