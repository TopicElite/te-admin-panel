package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.gameserver.PrimaryServer
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Component

/**
 * A panel function that reads the game database and the fields it cannot do without. When one of them is not
 * mapped on the main server, the function is switched off with a message instead of answering empty
 * ([GameFeatures.gap]).
 */
enum class GameFeature(val required: List<GameField>) : Translatable {
    CHARACTERS(listOf(CharacterEntity.id, CharacterEntity.firstName, CharacterEntity.lastName)),
    CHANGE_BIRTHDATE(listOf(CharacterEntity.id, CharacterEntity.dateOfBirth)),
    VEHICLES(listOf(VehicleEntity.plate, VehicleEntity.owner)),
    /** Waiting list from the database and the status in the character lists; the live list of te_bridge works without. */
    IMMIGRATION(listOf(ImmigrationEntity.character, ImmigrationEntity.status)),
    /** Jobs of a character and second jobs in the factions; changes go through te_bridge and need the list to show. */
    MULTIJOB(listOf(EmploymentEntity.character, EmploymentEntity.job, EmploymentEntity.grade));

    override val labelKey: String get() = "game-schema.feature.${name.lowercase().replace('_', '-')}"
}

/**
 * Why a [feature] is off on [serverKey]: the [missing] fields; the page links to the database page of that server.
 * [message] is [problem] in the language of the request when the gap comes from [GameFeatures.gap], else its key
 * form (`GameFeatures.gapIn` outside a request).
 */
data class GameFeatureGap(
    val feature: GameFeature,
    val missing: List<GameField>,
    val serverKey: String,
    val message: String = problemOf(feature, missing).toString(),
) {
    /** "First name (character.firstName), …" as part of the message. */
    val problem: UiMessage get() = problemOf(feature, missing)

    val databasePath: String get() = "/settings/servers/$serverKey/database"

    private companion object {
        fun problemOf(feature: GameFeature, missing: List<GameField>) = UiMessage(
            "game-schema.gap.message",
            UiMessage(feature.labelKey),
            missing.map { UiMessage("game-schema.gap.field", UiMessage(it.labelKey), it.path) },
        )
    }
}

/**
 * Which [GameFeature]s the main server's mapping cannot serve: a required field not mapped or pointing at a table
 * or column the database does not have. Only answers for a reachable game database: an unreachable one is its
 * own message, not a gap in the mapping.
 */
@Component
class GameFeatures(private val primary: PrimaryServer, private val schemas: GameSchemaService, private val messages: PanelMessages) {
    /**
     * Why vehicles on a page show no model name, or `null` when [unnamed] is empty: the model fields are not mapped,
     * or the stored hashes have no name ([VehicleModelHint]). [unnamed] are the vehicles without a name, each with
     * its stored hash or `null`.
     */
    fun vehicleModelHint(unnamed: Collection<Long?>): VehicleModelHint? {
        if (unnamed.isEmpty()) return null
        val server = primary.get() ?: return null
        return VehicleModelHint.of(schemas.schemaOf(server), server.key, unnamed)
    }

    /** The gap of [feature] on the main server, its [GameFeatureGap.message] in the language of the request. */
    fun gap(feature: GameFeature): GameFeatureGap? {
        val server = primary.get() ?: return null
        val catalog = schemas.catalogOf(server) ?: return null
        return gapIn(schemas.schemaOf(server), feature, server.key, catalog)?.let { it.copy(message = messages.get(it.problem)) }
    }

    companion object {
        /** A required field is missing when it is not mapped, or (with [catalog]) its table or column is not there. */
        fun gapIn(schema: GameSchema, feature: GameFeature, serverKey: String, catalog: GameDatabaseCatalog? = null): GameFeatureGap? =
            feature.required.filterNot { field ->
                val resolved = schema.resolve(field) ?: return@filterNot false
                catalog == null || catalog.column(resolved.table.name, resolved.column.name) != null
            }.takeIf { it.isNotEmpty() }?.let { GameFeatureGap(feature, it, serverKey) }
    }
}

/**
 * Hint above a vehicle list or file whose model shows no name, with the link to the database page of [serverKey].
 * [UNMAPPED]: neither `vehicle.model` nor `vehicle.modelFallback` is mapped. [HASHES]: the server stores hashes and
 * no `vehicleModel` list names them (ESX without esx_vehicleshop, or added models not in that list).
 */
data class VehicleModelHint(val kind: Kind, val serverKey: String) {
    enum class Kind { UNMAPPED, HASHES }

    val messageKey: String get() = "game-schema.vehicle-model.hint.${kind.name.lowercase()}"

    val databasePath: String get() = "/settings/servers/$serverKey/database"

    companion object {
        fun of(schema: GameSchema, serverKey: String, unnamed: Collection<Long?>): VehicleModelHint? = when {
            unnamed.isEmpty() -> null
            !schema.has(VehicleEntity.model) && !schema.has(VehicleEntity.modelFallback) -> VehicleModelHint(Kind.UNMAPPED, serverKey)
            unnamed.any { it != null } -> VehicleModelHint(Kind.HASHES, serverKey)
            else -> null
        }
    }
}
