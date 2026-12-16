package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.gameserver.GameFramework
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.stereotype.Component

/**
 * The shipped profiles from `src/main/resources/game-schema/`: one file per framework (`esx.yml`, `qbcore.yml`,
 * `qbox.yml`) and one per script (`ox_inventory.yml`, `lb-phone.yml` …). Profiles in `game-schema/private/` are
 * loaded the same way but never published (scripts that are not public). Read once at start; a broken file stops
 * the start, because it is part of the build and a test reads all of them.
 */
@Component
class SchemaProfiles {
    private val all: List<SchemaLayer> = load()
    val frameworks: List<SchemaLayer> = all.filter { it.kind == LayerKind.FRAMEWORK }
    val scripts: List<SchemaLayer> = all.filter { it.kind == LayerKind.SCRIPT }

    fun framework(key: String?): SchemaLayer? = frameworks.firstOrNull { it.key == key }

    fun framework(framework: GameFramework): SchemaLayer? = framework(keyOf(framework))

    fun script(key: String): SchemaLayer? = scripts.firstOrNull { it.key == key }

    companion object {
        /** The published profiles of the core and of the script modules on the classpath. */
        const val PUBLIC = "classpath*:game-schema/*.yml"
        val LOCATIONS = listOf(PUBLIC, "classpath*:game-schema/private/*.yml")

        fun keyOf(framework: GameFramework): String = framework.name.lowercase()

        fun load(locations: List<String> = LOCATIONS): List<SchemaLayer> {
            val resolver = PathMatchingResourcePatternResolver()
            val resources = locations.flatMap { resolver.getResources(it).toList() }
            val layers = resources.sortedBy { it.filename }.map { resource ->
                val text = resource.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                try {
                    withTextKeys(SchemaYaml.read(text))
                } catch (e: SchemaYamlException) {
                    throw IllegalStateException("Profil ${resource.filename}: ${e.message}", e)
                }
            }
            check(layers.none { it.kind == LayerKind.OVERRIDE }) { "Ein mitgeliefertes Profil darf nicht „override“ sein." }
            val duplicates = layers.groupBy { it.key }.filterValues { it.size > 1 }.keys
            check(duplicates.isEmpty()) { "Profile doppelt: $duplicates" }
            return layers
        }

        /**
         * Shipped profiles carry message keys for their notes ([SchemaLayer.noteKey]); the bundles translate them,
         * the English text in the YAML stays the fallback. Imported overrides never get one.
         */
        private fun withTextKeys(layer: SchemaLayer): SchemaLayer = layer.copy(
            references = layer.references.map { entry -> if (entry.note == null) entry else entry.copy(noteKey = SchemaLayer.noteKey(layer.key, entry)) },
        )
    }
}
