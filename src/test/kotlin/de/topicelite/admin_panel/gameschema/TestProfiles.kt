package de.topicelite.admin_panel.gameschema

import java.io.File

/**
 * Profiles only the tests use. [garage]: a copy of the garage script profile of the script module garages under the key
 * `test_garage` (`src/test/resources/gameschema/test-garage.yml`), so the core tests of the mapping run without that
 * module (public export).
 */
object TestProfiles {
    val garage: SchemaLayer by lazy {
        val text = TestProfiles::class.java.classLoader.getResource("gameschema/test-garage.yml")!!.readText()
        SchemaYaml.read(text, LayerKind.SCRIPT)
    }

    /** Keys of the profiles the core ships (`src/main/resources/game-schema/`), without those of script modules. */
    val coreKeys: Set<String> by lazy {
        File("src/main/resources/game-schema").listFiles { f -> f.extension == "yml" }.orEmpty()
            .map { SchemaYaml.read(it.readText()).key }.toSet()
    }
}
