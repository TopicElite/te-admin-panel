package de.topicelite.admin_panel.gameschema

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The profiles in `src/main/resources/game-schema/` ship with the public release, so each one must stand for a script
 * anybody can get (or be one of the panel's own examples). A profile of an unpublished script belongs in
 * `game-schema/private/` (the export drops that folder) or on the branch of the private script modules. A new public
 * profile is added here on purpose, with where the script comes from; this test runs in the export build as well.
 */
class PublicProfilesTest {
    private val origins = mapOf(
        "esx" to "ESX Legacy, github.com/esx-framework/esx_core",
        "esx_multicharacter" to "ESX Legacy, github.com/esx-framework/esx_core",
        "esx_vehicleshop" to "ESX Legacy, github.com/esx-framework/esx_vehicleshop",
        "qbcore" to "QBCore, github.com/qbcore-framework/qb-core",
        "qb_inventory" to "QBCore, github.com/qbcore-framework/qb-inventory",
        "qbox" to "Qbox, github.com/Qbox-project/qbx_core",
        "ox_inventory" to "Overextended, github.com/overextended/ox_inventory",
        "lb-phone" to "LB Scripts, sold publicly",
        "lbpicchat" to "LB Scripts (LB Picchat), sold publicly",
        "zsx_multicharacter" to "ZSX, sold publicly",
        "plt_drugselling" to "PLT, sold publicly",
        "immigration_table" to "example of the panel (docs/game-database.md)",
        "multijob_table" to "example of the panel (docs/game-database.md)",
    )

    @Test
    fun `every public profile names a script anybody can get`() {
        val shipped = File("src/main/resources/game-schema").listFiles { f -> f.isFile && f.extension == "yml" }.orEmpty()
            .map { SchemaYaml.read(it.readText()).key }.sorted()
        assertEquals(emptyList(), shipped.filterNot(origins::containsKey), "unknown profile: public script? add it here; private? game-schema/private/")
        assertEquals(emptyList(), origins.keys.filterNot(shipped::contains).sorted(), "listed but no longer shipped")
    }
}
