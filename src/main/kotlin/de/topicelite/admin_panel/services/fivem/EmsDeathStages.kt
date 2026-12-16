package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.gameschema.GameSchemaService
import de.topicelite.admin_panel.models.fiveMDatabase.EmsDeathStage
import org.springframework.stereotype.Component

/**
 * "On the ground" stage of characters read through the schema mapping: the open `ems_deaths` row (ina_bl_ambulance)
 * where the server has that table, else the status document of the mapping (`character.metadata`, QBCore/Qbox
 * `isdead`/`inlaststand`, [metadataDeathStage]). A follow-up query instead of a subquery in the character select:
 * servers without either read on.
 */
@Component
class EmsDeathStages(
    private val fiveMMySQLService: FiveMMySQLService,
    private val gameSchemas: GameSchemaService,
    private val characters: GameCharacterRepository,
) {
    /** Stage per character key; characters standing (or without a source) are missing. */
    fun of(identifiers: Collection<String>): Map<String, String> {
        val keys = identifiers.distinct()
        if (keys.isEmpty()) return emptyMap()
        if (!gameSchemas.primaryHasTable(EmsDeathStage.TABLE)) return fromMetadata(keys)
        return fiveMMySQLService.onQueryPrepared(EmsDeathStage.openStagesSql(keys.size), *keys.toTypedArray()) { rs ->
            buildMap { while (rs.next()) putIfAbsent(rs.getString(1), rs.getString(2)) }
        }.orEmpty()
    }

    /** Stage from the status document; empty where the mapping has no `character.metadata`. */
    private fun fromMetadata(keys: List<String>): Map<String, String> =
        characters.metadata(keys.map(::CharacterId)).orEmpty()
            .mapNotNull { (key, json) -> metadataDeathStage(json)?.let { key to it } }.toMap()
}
