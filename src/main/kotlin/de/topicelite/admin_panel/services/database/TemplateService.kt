package de.topicelite.admin_panel.services.database

import de.topicelite.admin_panel.entities.Template
import de.topicelite.admin_panel.enums.TemplateType
import de.topicelite.admin_panel.exceptions.TemplateNotFoundException
import de.topicelite.admin_panel.repositories.TemplateRepository
import org.springframework.stereotype.Service

@Service
class TemplateService(
    private val templateRepository: TemplateRepository,
) {

    fun save(template: Template): Template {
        return templateRepository.save(template)
    }

    fun getAll(): Iterable<Template> {
        return templateRepository.findAll()
    }

    fun getAllByOrderByOrderAsc(): MutableList<Template> {
        return templateRepository.findAllByOrderByOrderAsc()
    }

    fun deleteById(id: Long) {
        templateRepository.deleteById(id)
    }

    fun getById(id: Long): Template {
        return templateRepository.findById(id).orElseThrow { TemplateNotFoundException() }
    }

    fun getByType(type: TemplateType): MutableList<Template> {
        return templateRepository.findByType(type)
    }

    fun getWarnTemplates(): MutableList<Template> {
        val templates = mutableListOf<Template>()
        templates.addAll(getByType(TemplateType.WARN))
        templates.addAll(getByType(TemplateType.EVERYWHERE))
        templates.sortBy { it.order }
        return templates
    }

    fun getTempBanTemplates(): MutableList<Template> {
        val templates = mutableListOf<Template>()
        templates.addAll(getByType(TemplateType.TEMPBAN))
        templates.addAll(getByType(TemplateType.EVERYWHERE))
        templates.sortBy { it.order }
        return templates
    }

    fun getBanTemplates(): MutableList<Template> {
        val templates = mutableListOf<Template>()
        templates.addAll(getByType(TemplateType.BAN))
        templates.addAll(getByType(TemplateType.EVERYWHERE))
        templates.sortBy { it.order }
        return templates
    }

    fun getNoteTemplates(): MutableList<Template> {
        val templates = mutableListOf<Template>()
        templates.addAll(getByType(TemplateType.NOTES))
        templates.addAll(getByType(TemplateType.EVERYWHERE))
        templates.sortBy { it.order }
        return templates
    }
}