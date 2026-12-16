package de.topicelite.admin_panel.repositories

import de.topicelite.admin_panel.entities.Template
import de.topicelite.admin_panel.enums.TemplateType
import org.springframework.data.repository.CrudRepository

interface TemplateRepository: CrudRepository<Template, Long> {

    fun findByType(type: TemplateType): MutableList<Template>

    fun findAllByOrderByOrderAsc(): MutableList<Template>

}