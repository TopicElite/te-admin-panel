package de.topicelite.admin_panel.discord.services

import de.topicelite.admin_panel.discord.entities.TicketCategory
import de.topicelite.admin_panel.discord.entities.TicketModalField
import de.topicelite.admin_panel.discord.repositories.TicketCategoryRepository
import de.topicelite.admin_panel.discord.repositories.TicketModalFieldRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class TicketCategoryService(
    private val ticketCategoryRepository: TicketCategoryRepository,
    private val ticketModalFieldRepository: TicketModalFieldRepository,
) {

    fun getAllSorted(): List<TicketCategory> = ticketCategoryRepository.findAllByOrderBySortOrderAsc()

    fun getById(id: Long): TicketCategory = ticketCategoryRepository.findById(id)
        .orElseThrow { NoSuchElementException("TicketCategory $id not found") }

    @Transactional
    fun save(category: TicketCategory): TicketCategory = ticketCategoryRepository.save(category)

    @Transactional
    fun delete(id: Long) = ticketCategoryRepository.deleteById(id)

    /**
     * Creates a form field. [input] must already be [TicketModalForm.normalize]d and
     * [TicketModalForm.validate]d (the controller does that so the message lands in the panel).
     */
    @Transactional
    fun addModalField(categoryId: Long, input: TicketModalFieldInput) {
        val category = ticketCategoryRepository.findById(categoryId)
            .orElseThrow { NoSuchElementException("TicketCategory $categoryId not found") }
        val field = TicketModalField(category = category, label = input.label)
        applyInput(field, input)
        category.modalFields.add(field)
        ticketCategoryRepository.save(category)
    }

    fun getModalField(fieldId: Long): TicketModalField = ticketModalFieldRepository.findById(fieldId)
        .orElseThrow { NoSuchElementException("TicketModalField $fieldId not found") }

    @Transactional
    fun deleteModalField(fieldId: Long): Long {
        val field = ticketModalFieldRepository.findById(fieldId)
            .orElseThrow { NoSuchElementException("TicketModalField $fieldId not found") }
        val categoryId = field.category.id!!
        val category = ticketCategoryRepository.findById(categoryId).orElseThrow()
        category.modalFields.removeIf { it.id == fieldId }
        ticketCategoryRepository.save(category)
        return categoryId
    }

    /** Like [addModalField]: [input] is already normalized and validated. Returns the category ID. */
    @Transactional
    fun updateModalField(fieldId: Long, input: TicketModalFieldInput): Long {
        val field = ticketModalFieldRepository.findById(fieldId)
            .orElseThrow { NoSuchElementException("TicketModalField $fieldId not found") }
        applyInput(field, input)
        ticketModalFieldRepository.save(field)
        return field.category.id!!
    }

    private fun applyInput(field: TicketModalField, input: TicketModalFieldInput) {
        field.label = input.label
        field.placeholder = input.placeholder
        field.required = input.required
        field.style = input.style
        field.sortOrder = input.sortOrder
        field.description = input.description
        field.options = input.options
        field.minValues = input.minValues
        field.maxValues = input.maxValues
        field.fileTypes = input.fileTypes
    }
}
