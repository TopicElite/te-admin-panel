package de.topicelite.admin_panel.gameschema

import de.topicelite.admin_panel.i18n.TestMessages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The shipped profiles load, layer as documented, and the YAML format reads what it writes. */
class SchemaProfilesTest {
    private val profiles = SchemaProfiles()

    @Test
    fun `all shipped profiles load, three frameworks and the script profiles`() {
        assertEquals(setOf("esx", "qbcore", "qbox"), profiles.frameworks.map { it.key }.toSet())
        assertTrue(profiles.scripts.map { it.key }.containsAll(listOf("ox_inventory", "lb-phone", "esx_multicharacter", "zsx_multicharacter")))
        (profiles.frameworks + profiles.scripts).forEach { assertTrue(it.detect.isNotEmpty(), "${it.key} braucht detect") }
    }

    @Test
    fun `every framework maps the required character and vehicle fields`() {
        for (framework in profiles.frameworks) {
            val schema = GameSchema(listOf(framework))
            for (field in listOf(CharacterEntity.id, CharacterEntity.firstName, CharacterEntity.lastName, VehicleEntity.plate, VehicleEntity.owner)) {
                assertNotNull(schema.resolve(field), "${framework.key}: ${field.path}")
            }
        }
    }

    @Test
    fun `ESX reads the money from users accounts, QBCore the name from charinfo`() {
        val esx = GameSchema(listOf(profiles.framework("esx")!!))
        val bank = esx.resolve(CharacterEntity.bank)!!
        assertEquals("users", bank.table.name)
        assertEquals("accounts", bank.column.name)
        assertEquals("$.bank", bank.json!!.path)

        val qb = GameSchema(listOf(profiles.framework("qbcore")!!))
        val firstName = qb.resolve(CharacterEntity.firstName)!!
        assertEquals("players", firstName.table.name)
        assertEquals("$.firstname", firstName.json!!.path)
        assertNull(qb.resolve(JobEntity.label), "QBCore hat keine Job-Tabelle")
    }

    @Test
    fun `QBCore and Qbox map the phone number into charinfo and the rank label from the job JSON`() {
        for (key in listOf("qbcore", "qbox")) {
            val schema = GameSchema(listOf(profiles.framework(key)!!))
            val number = schema.resolve(PhoneEntity.number)!!
            assertEquals("players" to "charinfo", number.table.name to number.column.name, key)
            assertEquals("$.phone", number.json!!.path, key)
            assertEquals("citizenid", schema.resolve(PhoneEntity.owner)!!.column.name, key)
            assertEquals("$.grade.name", schema.resolve(CharacterEntity.jobGradeLabel)!!.json!!.path, key)
            assertEquals("$.label", schema.resolve(CharacterEntity.jobLabel)!!.json!!.path, key)
        }
        val withPhone = GameSchema(listOf(profiles.framework("qbcore")!!, profiles.script("lb-phone")!!))
        assertEquals("phone_phones", withPhone.resolve(PhoneEntity.number)!!.table.name, "a phone script with a table wins")
    }

    @Test
    fun `ESX reads the model hash from the props JSON, esx_vehicleshop names it, QBCore and Qbox keep the spawn name`() {
        val esx = GameSchema(listOf(profiles.framework("esx")!!))
        val model = esx.resolve(VehicleEntity.model)!!
        assertEquals("owned_vehicles" to "vehicle", model.table.name to model.column.name)
        assertEquals("$.model", model.json!!.path)
        assertNull(esx.table(VehicleModelEntity), "the vehicle list comes from esx_vehicleshop")

        val shop = GameSchema(listOf(profiles.framework("esx")!!, profiles.script("esx_vehicleshop")!!))
        assertEquals("vehicles", shop.table(VehicleModelEntity)!!.name)
        assertEquals("model", shop.resolve(VehicleModelEntity.model)!!.column.name)

        for (key in listOf("qbcore", "qbox")) {
            val qb = GameSchema(listOf(profiles.framework(key)!!)).resolve(VehicleEntity.model)!!
            assertEquals("player_vehicles" to "vehicle", qb.table.name to qb.column.name, key)
            assertNull(qb.json, key)
        }
    }

    @Test
    fun `qb-inventory maps the stash entity to inventories without owner, ESX maps the item labels`() {
        val qb = GameSchema(listOf(profiles.framework("qbcore")!!, profiles.script("qb_inventory")!!))
        assertEquals("inventories", qb.table(StashEntity)!!.name)
        assertEquals("identifier", qb.resolve(StashEntity.name)!!.column.name)
        assertEquals("items", qb.resolve(StashEntity.data)!!.column.name)
        assertNull(qb.resolve(StashEntity.owner))
        assertNull(qb.table(ItemEntity), "QBCore keeps its items in Lua")
        val esx = GameSchema(listOf(profiles.framework("esx")!!))
        assertEquals("items", esx.table(ItemEntity)!!.name)
        assertEquals("label", esx.resolve(ItemEntity.label)!!.column.name)
    }

    @Test
    fun `default slots come from the multicharacter profile, an own value wins, YAML keeps it`() {
        val esx = profiles.framework("esx")!!
        assertNull(GameSchema(listOf(esx)).defaultSlots, "without a multicharacter profile the default is unknown")
        val multi = GameSchema(listOf(esx, profiles.script("esx_multicharacter")!!))
        assertEquals(4, multi.defaultSlots)
        assertEquals("esx_multicharacter", multi.defaultSlotsSource)
        val own = SchemaLayer("srv", "Eigene", LayerKind.OVERRIDE, defaultSlots = 2)
        assertEquals(2, GameSchema(listOf(esx, profiles.script("esx_multicharacter")!!, own)).defaultSlots)
        assertEquals(2, SchemaYaml.read(SchemaYaml.write(own)).defaultSlots)
        val tooMany = assertFailsWith<SchemaYamlException> { SchemaYaml.read("key: srv\nkind: override\ndefaultSlots: 99") }
        assertEquals("game-schema.yaml.default-slots", tooMany.problems.single().key)
    }

    @Test
    fun `a script profile and an override layer on top win field by field`() {
        val override = SchemaLayer(
            "srv", "Eigene", LayerKind.OVERRIDE,
            entities = mapOf("character" to EntityMapping(fields = mapOf("firstName" to FieldMapping.Column(SqlIdentifier.of("vorname"))))),
            removedReferences = setOf("PLATE:ox_inventory.data"),
        )
        val schema = GameSchema(listOf(profiles.framework("esx")!!, TestProfiles.garage, profiles.script("ox_inventory")!!, override))
        assertEquals("vorname", schema.resolve(CharacterEntity.firstName)!!.column.name)
        assertEquals("srv", schema.resolve(CharacterEntity.firstName)!!.source)
        assertEquals("garage_id", schema.resolve(VehicleEntity.garage)!!.column.name)
        assertEquals("model_name", schema.resolve(VehicleEntity.model)!!.column.name)
        assertEquals("trunk", schema.resolve(VehicleEntity.trunk)!!.column.name)
        val plates = schema.references(ReferenceKind.PLATE).map { it.label }
        assertTrue("vehicle_parking.tuning" in plates)
        assertFalse("ox_inventory.data" in plates)
    }

    /**
     * The lists that stood in the code before phase 6.5 come out of the profiles unchanged. Only the public script
     * profiles: the private ones (`game-schema/private/`) are not in the exported build.
     */
    @Test
    fun `ESX with its scripts yields the former fixed plate and phone lists`() {
        val all = listOf("esx_multicharacter", "lb-phone", "lbpicchat", "ox_inventory", "plt_drugselling", "zsx_multicharacter")
        val schema = GameSchema(listOf(profiles.framework("esx")!!) + all.map { profiles.script(it)!! } + TestProfiles.garage)
        val plates = schema.references(ReferenceKind.PLATE)
        assertEquals(
            setOf("owned_vehicles.vehicle", "ox_inventory.data", "vehicle_parking.tuning"),
            plates.filter { it.match == ReferenceMatch.EMBEDDED }.map { it.label }.toSet(),
        )
        assertEquals(
            setOf("owned_vehicles.plate", "owned_vehicles.vehicle", "vehicle_parking.tuning"),
            plates.filter { it.role == ReferenceRole.RECORD }.map { it.label }.toSet(),
        )
        val phones = schema.references(ReferenceKind.PHONE_NUMBER)
        assertEquals(15, phones.count { it.role != ReferenceRole.IGNORED })
        assertEquals(
            setOf("phone_phone_contacts.contact_phone_number", "phone_phone_blocked_numbers.blocked_number"),
            phones.filter { it.role == ReferenceRole.FOREIGN }.map { it.label }.toSet(),
        )
        assertEquals(
            setOf("users.phone_number", "plt_drug_selling_customers.phone_number"),
            phones.filter { it.role == ReferenceRole.IGNORED }.map { it.label }.toSet(),
        )
    }

    @Test
    fun `the immigration example translates its status values, an own translation round-trips through YAML`() {
        val esx = profiles.framework("esx")!!
        val example = GameSchema(listOf(esx, profiles.script("immigration_table")!!)).resolve(ImmigrationEntity.status)!!
        assertEquals(ImmigrationEntity.ADMITTED, example.valueMap.logicalOf(" Approved "))
        assertEquals(ImmigrationEntity.WAITING, example.valueMap.logicalOf("pending"))
        assertNull(example.valueMap.logicalOf("1"), "a value no entry names is unknown")
        assertEquals(FieldType.CODE, ImmigrationEntity.status.type)

        val layer = SchemaYaml.read(
            """
            key: srv
            kind: override
            entities:
              immigration:
                table: users
                fields:
                  character: identifier
                  status: { column: immigrated, values: { admitted: [1, "true"], waiting: 0 } }
            """.trimIndent(),
            LayerKind.OVERRIDE,
        )
        val own = GameSchema(listOf(esx, layer)).resolve(ImmigrationEntity.status)!!
        assertEquals(listOf("0"), own.valueMap.storedOf(ImmigrationEntity.WAITING))
        assertEquals(ImmigrationEntity.ADMITTED, own.valueMap.logicalOf("TRUE"))
        assertEquals(emptyList(), own.valueMap.storedOf(ImmigrationEntity.DENIED))
        assertEquals(layer.entities, SchemaYaml.read(SchemaYaml.write(layer), LayerKind.OVERRIDE).entities)
        assertEquals(ImmigrationEntity.ADMITTED, ValueMap.defaultsOf(ImmigrationEntity.status).logicalOf("1"), "defaults without translation")
    }

    @Test
    fun `yes, no, on and off in a value translation stay text and survive the round trip`() {
        val layer = SchemaYaml.read(
            """
            key: srv
            kind: override
            entities:
              immigration:
                table: users
                fields:
                  character: identifier
                  status: { column: immigrated, values: { admitted: [yes, on, true], waiting: no } }
            """.trimIndent(),
            LayerKind.OVERRIDE,
        )
        val status = GameSchema(listOf(profiles.framework("esx")!!, layer)).resolve(ImmigrationEntity.status)!!
        assertEquals(listOf("yes", "on", "true"), status.valueMap.storedOf(ImmigrationEntity.ADMITTED))
        assertEquals(listOf("no"), status.valueMap.storedOf(ImmigrationEntity.WAITING))
        assertEquals(layer.entities, SchemaYaml.read(SchemaYaml.write(layer), LayerKind.OVERRIDE).entities)
    }

    @Test
    fun `value translations only on fields with fixed values and only with their logical values`() {
        fun problems(fields: String) = assertFailsWith<SchemaYamlException> {
            SchemaYaml.read("key: srv\nkind: override\nentities:\n  immigration:\n    table: t\n    fields:\n$fields", LayerKind.OVERRIDE)
        }.problems.map(TestMessages::german)
        assertTrue(problems("      status: { column: s, values: { yes: [1] } }").any { "yes" in it })
        assertTrue(problems("      officer: { column: s, values: { admitted: [1] } }").any { "festen Werten" in it })
        assertTrue(problems("      status: { column: s, values: { admitted: [1], waiting: [1] } }").any { "doppelt" in it })
        assertFailsWith<IllegalArgumentException> { ValueMap.parse(ImmigrationEntity.status, "admitted") }
        assertFailsWith<IllegalArgumentException> { ValueMap.parse(ImmigrationEntity.status, "admitted=1'--") }
        assertEquals("admitted=1,true; waiting=0", ValueMap.parse(ImmigrationEntity.status, "admitted=1, true; waiting=0").toString())
    }

    @Test
    fun `an override layer survives the round trip through YAML`() {
        val layer = SchemaLayer(
            "live", "Eigene Anpassungen", LayerKind.OVERRIDE,
            entities = mapOf(
                "character" to EntityMapping(
                    SqlIdentifier.of("characters"),
                    mapOf(
                        "firstName" to FieldMapping.Column(SqlIdentifier.of("info"), JsonPath.of("$.first")),
                        "license" to FieldMapping.Absent,
                        "dateOfBirth" to FieldMapping.Column(SqlIdentifier.of("info"), JsonPath.of("$.dob"), DateFormat.of("dd.MM.yyyy")),
                        "lastName" to FieldMapping.Column(SqlIdentifier.of("nachname")),
                    ),
                ),
            ),
            references = listOf(ReferenceEntry(ReferenceKind.PHONE_NUMBER, SqlIdentifier.of("my_phone"), SqlIdentifier.of("nr"), role = ReferenceRole.FOREIGN, note = "Fremd")),
            removedReferences = setOf("PLATE:ox_inventory.data"),
        )
        val back = SchemaYaml.read(SchemaYaml.write(layer), LayerKind.OVERRIDE)
        assertEquals(layer.entities, back.entities)
        assertEquals(layer.references, back.references)
        assertEquals(layer.removedReferences, back.removedReferences)
    }

    @Test
    fun `date formats are only day, month and year, and only on date fields`() {
        listOf("dd/MM/yyyy", "yyyy-MM-dd", "d.M.yy", "MM dd yyyy").forEach { assertTrue(DateFormat.isValid(it), it) }
        listOf("", "dd/MM", "dd/dd/yyyy", "dd/MM/yyyy HH:mm", "'x'dd/MM/yyyy", "ddd/MM/yyyy", "dd/MM/yyy").forEach {
            assertFalse(DateFormat.isValid(it), it)
        }
        val esx = DateFormat.of("dd/MM/yyyy")
        assertEquals(java.time.LocalDate.of(1990, 2, 1), esx.parse("01/02/1990"))
        assertEquals("01/02/1990", esx.format(java.time.LocalDate.of(1990, 2, 1)))
        assertNull(esx.parse("1990-02-01"))
        assertEquals(java.time.LocalDate.of(1990, 2, 1), DateFormat.read("1990-02-01", null), "without a format the usual ones are tried")
        assertEquals("dd/MM/yyyy", GameSchema(listOf(profiles.framework("esx")!!)).resolve(CharacterEntity.dateOfBirth)!!.format!!.pattern)
        assertEquals("yyyy-MM-dd", GameSchema(listOf(profiles.framework("qbcore")!!)).resolve(CharacterEntity.dateOfBirth)!!.format!!.pattern)
        val e = assertFailsWith<SchemaYamlException> {
            SchemaYaml.read("key: x\nkind: override\nentities:\n  character:\n    fields:\n      firstName: { column: a, format: dd/MM/yyyy }\n      dateOfBirth: { column: b, format: HH }")
        }
        assertEquals(2, e.problems.size, e.problems.toString())
    }

    @Test
    fun `a missing required field switches its features off and names the field`() {
        for (framework in listOf("esx", "qbcore", "qbox")) {
            val schema = GameSchema(listOf(profiles.framework(framework)!!))
            GameFeature.entries.filter { it != GameFeature.IMMIGRATION && it != GameFeature.MULTIJOB }
                .forEach { assertNull(GameFeatures.gapIn(schema, it, "live"), "$framework: $it") }
            // immigration comes from a script, never from the framework: off until a script profile maps it
            assertEquals(listOf("character", "status"), GameFeatures.gapIn(schema, GameFeature.IMMIGRATION, "live")!!.missing.map { it.key })
            // multijob as well, except Qbox: qbx_core keeps every job of a character in player_groups
            val multijob = GameFeatures.gapIn(schema, GameFeature.MULTIJOB, "live")
            if (framework == "qbox") assertNull(multijob, "qbox maps player_groups")
            else assertEquals(listOf("character", "job", "grade"), multijob!!.missing.map { it.key })
        }
        assertNull(GameFeatures.gapIn(GameSchema(listOf(profiles.framework("esx")!!, profiles.script("immigration_table")!!)), GameFeature.IMMIGRATION, "live"))
        assertNull(GameFeatures.gapIn(GameSchema(listOf(profiles.framework("esx")!!, profiles.script("multijob_table")!!)), GameFeature.MULTIJOB, "live"))
        val override = SchemaLayer(
            "live", "Eigene", LayerKind.OVERRIDE,
            entities = mapOf("character" to EntityMapping(fields = mapOf("firstName" to FieldMapping.Absent, "dateOfBirth" to FieldMapping.Absent))),
        )
        val schema = GameSchema(listOf(profiles.framework("esx")!!, override))
        val gap = assertNotNull(GameFeatures.gapIn(schema, GameFeature.CHARACTERS, "live"))
        assertEquals(listOf(CharacterEntity.firstName), gap.missing)
        assertEquals("/settings/servers/live/database", gap.databasePath)
        assertTrue("character.firstName" in gap.message)
        assertNotNull(GameFeatures.gapIn(schema, GameFeature.CHANGE_BIRTHDATE, "live"))
        assertNull(GameFeatures.gapIn(schema, GameFeature.VEHICLES, "live"))
        assertEquals(GameFeature.entries.toSet(), GameFeature.entries.filter { GameFeatures.gapIn(GameSchema.EMPTY, it, "x") != null }.toSet())

        val esx = GameSchema(listOf(profiles.framework("esx")!!))
        val catalog = GameDatabaseCatalog(listOf("identifier", "firstname").map { CatalogColumn("users", it, "varchar", 60) })
        assertEquals(listOf(CharacterEntity.lastName), GameFeatures.gapIn(esx, GameFeature.CHARACTERS, "live", catalog)!!.missing, "mapped, but the column is not there")
    }

    @Test
    fun `character key columns are the scan plus references, minus what the mapping leaves alone`() {
        fun ref(table: String, column: String, role: ReferenceRole = ReferenceRole.OWN, match: ReferenceMatch = ReferenceMatch.EXACT) =
            ReferenceEntry(ReferenceKind.CHARACTER_ID, SqlIdentifier.of(table), SqlIdentifier.of(column), match, role)
        val scanned = listOf("users" to "identifier", "contacts" to "owner", "backup" to "identifier", "logs" to "data")
        val refs = listOf(
            ref("users", "identifier", ReferenceRole.RECORD),
            ref("json_owned", "owner"),
            ref("contacts", "owner", ReferenceRole.FOREIGN),
            ref("backup", "identifier", ReferenceRole.IGNORED),
            ref("logs", "data", match = ReferenceMatch.EMBEDDED),
            ReferenceEntry(ReferenceKind.PLATE, SqlIdentifier.of("users"), SqlIdentifier.of("identifier"), role = ReferenceRole.IGNORED),
        )
        assertEquals(listOf("users" to "identifier", "json_owned" to "owner"), CharacterKeyColumns.forDelete(scanned, refs))
        assertEquals(listOf("users" to "identifier", "contacts" to "owner", "json_owned" to "owner"), CharacterKeyColumns.forRename(scanned, refs))
        assertEquals(scanned, CharacterKeyColumns.forRename(scanned, emptyList()), "without references the scan stays as it was")
        val esx = GameSchema(listOf(profiles.framework("esx")!!) + profiles.scripts)
        assertTrue("ox_inventory" to "owner" in CharacterKeyColumns.forDelete(emptyList(), esx.references(ReferenceKind.CHARACTER_ID)))
    }

    @Test
    fun `column suggestions take text columns with a telling name that are not listed yet`() {
        val catalog = GameDatabaseCatalog(
            listOf(
                CatalogColumn("users", "identifier", "varchar", 60),
                CatalogColumn("garage_log", "Plate", "varchar", 12),
                CatalogColumn("garage_log", "plate_count", "int", null),
                CatalogColumn("old_plates", "plate", "varchar", 12),
                CatalogColumn("bad name", "plate", "varchar", 12),
                CatalogColumn("phone_calls", "caller_number", "varchar", 15),
            )
        )
        assertEquals(listOf("garage_log.Plate"), GameReferenceSuggest.candidates(ReferenceKind.PLATE, catalog, setOf("old_plates.plate")).map { "${it.table}.${it.column}" })
        assertEquals(listOf("phone_calls.caller_number"), GameReferenceSuggest.candidates(ReferenceKind.PHONE_NUMBER, catalog, emptySet()).map { "${it.table}.${it.column}" })
        assertEquals(listOf("users.identifier"), GameReferenceSuggest.candidates(ReferenceKind.CHARACTER_ID, catalog, emptySet()).map { "${it.table}.${it.column}" })
    }

    @Test
    fun `column suggestions skip snapshot tables and keep the best hits, not the first names`() {
        val columns = (1..80).map { CatalogColumn("t%03d".format(it), "plate", "varchar", 12) } +
            listOf(CatalogColumn("vehicles_backup", "plate", "varchar", 12), CatalogColumn("garage_20260812", "plate", "varchar", 12))
        val candidates = GameReferenceSuggest.candidates(ReferenceKind.PLATE, GameDatabaseCatalog(columns), emptySet())
        assertEquals(80, candidates.size, "not capped before counting, snapshots left out")

        val hits = candidates.associateWith { if (it.table == "t080") 3 else 0 }
        val ranked = GameReferenceSuggest.ranked(ReferenceKind.PLATE, candidates, hits)
        assertEquals(GameReferenceSuggest.MAX_SUGGESTIONS, ranked.size)
        assertEquals("t080.plate", ranked.first().label, "the last table by name, but the only one with hits")
    }

    @Test
    fun `broken files name every problem and change nothing`() {
        val e = assertFailsWith<SchemaYamlException> {
            SchemaYaml.read(
                """
                key: x
                kind: override
                entities:
                  character:
                    table: "users; DROP TABLE users"
                    fields:
                      firstName: { column: name, json: "$.a') OR 1=1" }
                      nonsense: x
                  spaceship: { table: t }
                references:
                  - { kind: PLATE, table: t }
                """.trimIndent()
            )
        }
        assertEquals(5, e.problems.size, e.problems.toString())
        assertFailsWith<SchemaYamlException> { SchemaYaml.read("kind: framework\nkey: a", LayerKind.OVERRIDE) }
        assertFailsWith<SchemaYamlException> { SchemaYaml.read("- just a list") }
    }

    @Test
    fun `identifiers allow only plain names`() {
        listOf("users", "owned_vehicles", "phone_phones", "x\$y", "A1", "zerio-bossmenu-transactions", "#", "col#2").forEach { assertTrue(SqlIdentifier.isValid(it), it) }
        listOf("", "123", "a b", "a`b", "a.b", "a;b", "a'b", "a\"b", "a/*b", "a\nb", "a\\b", "x".repeat(65), "ä").forEach { assertFalse(SqlIdentifier.isValid(it), it) }
        assertEquals("`users`", SqlIdentifier.of("users").quoted)
        listOf("$.a", "$.grade.level", "$[0]", "$.a[2].b").forEach { assertTrue(JsonPath.isValid(it), it) }
        listOf("$", "a", "$.a b", "$.'a'", "$..a", "$.a)").forEach { assertFalse(JsonPath.isValid(it), it) }
    }

    @Test
    fun `CharacterId keeps every form as text`() {
        assertEquals("char2:abc123", CharacterId("char2:abc123").value)
        assertEquals("ABC12345", CharacterId.parse(" ABC12345 ")?.value)
        assertNull(CharacterId.parse("  "))
        assertNull(CharacterId.parse("x".repeat(65)))
        assertFailsWith<IllegalArgumentException> { CharacterId("") }
    }

    @Test
    fun `character URL tokens keep plain keys readable and encode the rest`() {
        listOf("char1:abc123", "ABC12345", "license:ff00", "steam:110000112345678").forEach {
            assertEquals(it, CharacterId(it).urlToken)
            assertEquals(CharacterId(it), CharacterId.fromUrlToken(it))
        }
        listOf("a b", "../x", "a/b", "x?y=1", "ä", "a.b").forEach { raw ->
            val token = CharacterId(raw).urlToken
            assertTrue(token.startsWith("~"), raw)
            assertTrue(token.all { it.isLetterOrDigit() || it in "~_-" }, token)
            assertEquals(raw, CharacterId.fromUrlToken(token)?.value)
        }
        listOf("", "a b", "a/b", "~", "~***", "~" + "A".repeat(101)).forEach { assertNull(CharacterId.fromUrlToken(it), it) }
        assertEquals("/fivem/character/char2:abc/view", CharacterLinks.view(CharacterId("char2:abc")))
        assertNull(CharacterLinks.view(" "))
    }

    @Test
    fun `suggestions find similar column names`() {
        val catalog = GameDatabaseCatalog(
            listOf("firstname", "lastname", "first_name_old", "job", "identifier").map { CatalogColumn("users", it, "varchar", 50) }
        )
        assertEquals("firstname", GameSchemaCheck.suggest("firstName", catalog, "users").first())
        assertTrue(GameSchemaCheck.suggest("identifer", catalog, "users").contains("identifier"))
    }
}
