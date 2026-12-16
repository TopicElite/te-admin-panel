package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.time.utcNow
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** Saved field mappings of the file import; shared as JSON (export/import on the overview). */
@Service
@Transactional
class ImportMappingService(private val repository: ImportMappingRepository) {

    private val logger = LoggerFactory.getLogger(ImportMappingService::class.java)

    data class SavedMapping(val id: Long, val name: String, val kind: ImportKind?, val sourceName: String?, val updatedBy: String?, val updatedAt: LocalDateTime)

    @Transactional(readOnly = true)
    fun all(): List<SavedMapping> = repository.findAllByOrderByNameAsc().map { entity ->
        val mapping = runCatching { FieldMapping.fromJson(entity.definition) }.getOrNull()
        SavedMapping(entity.id!!, entity.name, mapping?.kind, mapping?.sourceName, entity.updatedBy, entity.updatedAt)
    }

    @Transactional(readOnly = true)
    fun find(id: Long): Pair<String, FieldMapping>? =
        repository.findById(id).orElse(null)?.let { it.name to FieldMapping.fromJson(it.definition) }

    /** Creates or replaces the mapping called [name]. */
    fun save(name: String, mapping: FieldMapping, actor: String) {
        require(name.length in 1..MAX_NAME) { "Name der Zuordnung: 1–$MAX_NAME Zeichen." }
        val problems = mapping.problems()
        require(problems.isEmpty()) { problems.joinToString(" ") }
        val entity = repository.findByName(name) ?: ImportMapping(name = name)
        entity.definition = mapping.toJson()
        entity.updatedBy = actor
        entity.updatedAt = utcNow()
        repository.save(entity)
        logger.info("Import mapping '{}' saved by {}", name, actor)
    }

    fun delete(id: Long, actor: String) {
        repository.findById(id).ifPresent {
            repository.delete(it)
            logger.info("Import mapping '{}' deleted by {}", it.name, actor)
        }
    }

    private companion object {
        const val MAX_NAME = 60
    }
}
