package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.ConsumeType
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import de.topicelite.admin_panel.enums.SmokeCategory
import de.topicelite.admin_panel.inventory.extensions.ItemEditorSection
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ItemDefinitionService(
    private val itemDefinitionRepository: ItemDefinitionRepository,
    private val pendingRemovalService: PendingRemovalService,
) {
    fun getAll(): List<ItemDefinition> = itemDefinitionRepository.findAll().sortedBy { it.name }

    /** Items im Status TESTING (auf Dev, werden beim Veröffentlichen gezogen). */
    fun testingItems(): List<ItemDefinition> =
        itemDefinitionRepository.findAllByPublishState(PublishState.TESTING).sortedBy { it.name }

    /** Gelöschte Items, deren Löschung auf Dev steht — zählen beim Veröffentlichen mit. */
    fun testingRemovals() = pendingRemovalService.testing(RemovalScope.ITEM)

    fun getById(id: Long): ItemDefinition? = itemDefinitionRepository.findById(id).orElse(null)

    /** Item-Kern (name normalisiert: lowercase, keine Leerzeichen). */
    private fun normalizeName(name: String): String =
        name.trim().lowercase().replace(Regex("\\s+"), "_")

    @Transactional
    fun create(form: ItemForm, actor: WebUser, canEditRawLua: Boolean): ItemDefinition {
        val name = normalizeName(form.name)
        require(name.isNotBlank()) { "Item-Name darf nicht leer sein." }
        requireValidName(name)
        require(!itemDefinitionRepository.existsByName(name)) { "Item '$name' existiert bereits." }

        val item = ItemDefinition(name = name, createdBy = actor)
        applyForm(item, form, canEditRawLua)
        pendingRemovalService.forget(RemovalScope.ITEM, name)
        item.createdAt = utcNow()
        item.updatedAt = item.createdAt
        item.updatedBy = actor
        val saved = itemDefinitionRepository.save(item)
        return saved
    }

    @Transactional
    fun update(id: Long, form: ItemForm, actor: WebUser, canEditRawLua: Boolean): ItemDefinition {
        val item = itemDefinitionRepository.findById(id).orElseThrow {
            IllegalArgumentException("Item nicht gefunden.")
        }
        val newName = normalizeName(form.name)
        if (newName != item.name) {
            // Nur bei einer Umbenennung: ein Altname außerhalb der Regel soll andere Felder weiter speichern
            // können. (`petrolCan` hilft das nicht — normalizeName macht daraus ohnehin eine Umbenennung.)
            requireValidName(newName)
            require(!itemDefinitionRepository.existsByName(newName)) { "Item '$newName' existiert bereits." }
            item.name = newName
        }
        applyForm(item, form, canEditRawLua)
        // Jede Änderung setzt das Item zurück auf DRAFT (muss neu veröffentlicht werden).
        item.publishState = PublishState.DRAFT
        item.updatedAt = utcNow()
        item.updatedBy = actor
        val saved = itemDefinitionRepository.save(item)
        return saved
    }

    @Transactional
    fun delete(id: Long) {
        itemDefinitionRepository.findById(id).ifPresent { item ->
            itemDefinitionRepository.delete(item)
            // Ohne Platzhalter stünde danach nichts auf TESTING → „Veröffentlichen" bliebe gesperrt.
            pendingRemovalService.record(RemovalScope.ITEM, item.name)
        }
    }

    @Transactional
    fun setImage(id: Long, fileName: String) {
        val item = itemDefinitionRepository.findById(id).orElseThrow {
            IllegalArgumentException("Item nicht gefunden.")
        }
        item.image = fileName
        item.publishState = PublishState.DRAFT
        item.updatedAt = utcNow()
        itemDefinitionRepository.save(item)
    }

    /**
     * Change type of the deploy request for the items on the work server: "New" when every one of them is handed over
     * for the first time and nothing is removed, "Removed" when only removals go out, otherwise "Changed". Ask before
     * [publishTesting], which marks them.
     */
    fun testingChangeType(): DeployChangeType {
        val testing = testingItems()
        val removals = testingRemovals()
        return when {
            testing.isEmpty() && removals.isNotEmpty() -> DeployChangeType.REMOVED
            testing.isNotEmpty() && testing.none { it.publishedOnce } && removals.isEmpty() -> DeployChangeType.NEW
            else -> DeployChangeType.CHANGED
        }
    }

    @Transactional
    fun markPublishedOnce(item: ItemDefinition) {
        item.publishedOnce = true
        itemDefinitionRepository.save(item)
    }

    /**
     * Veröffentlichen: nur was auf TESTING steht (also wirklich auf Dev) → REVIEW. Gelöschte Items,
     * deren Löschung auf Dev steht ([PendingRemovalService]), zählen mit.
     */
    @Transactional
    fun publishTesting(): Int {
        val testing = itemDefinitionRepository.findAllByPublishState(PublishState.TESTING)
        testing.forEach { it.publishState = PublishState.REVIEW; it.publishedOnce = true }
        itemDefinitionRepository.saveAll(testing)
        return testing.size + pendingRemovalService.publish(RemovalScope.ITEM)
    }

    /**
     * Der Name ist Schlüssel in ox_inventory **und** Dateiname des Bilds (`<name>.png` unter
     * `<panel.data-dir>/items`, siehe `ItemManagementController.uploadImage`). `/` oder `..` darin
     * schrieb den Upload als root an eine beliebige Stelle im Dateisystem.
     */
    private fun requireValidName(name: String) {
        require(name.matches(ITEM_NAME)) {
            "Item-Name '$name' ist ungültig: nur Kleinbuchstaben, Ziffern, '_' und '-' " +
                "(Schlüssel in ox_inventory und Dateiname des Bilds)."
        }
    }

    /**
     * Prüft eingebettetes Roh-Lua auf ausgeglichene Klammern und Anführungszeichen.
     *
     * ⚠️ Diese Felder gehen **1:1** in die generierte Lua-Datei (`LuaGeneratorService` via
     * `indentRaw`; die drei Daten-Blöcke prüft zusätzlich `LuaGeneratorService.requireLuaData`,
     * `rawLua` gar nicht). Ein einziger abgeschnittener Wert macht damit die
     * komplette Config unlesbar — nicht nur das eine Item
     */
    private fun requireBalancedLua(field: String, value: String?) {
        val text = value?.takeIf { it.isNotBlank() } ?: return
        var depth = 0
        var quote: Char? = null
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quote != null -> when {
                    c == '\\' -> i++ // Escape im Lua-String überspringen
                    c == quote -> quote = null
                }
                c == '\'' || c == '"' -> quote = c
                c == '-' && i + 1 < text.length && text[i + 1] == '-' -> {
                    val nl = text.indexOf('\n', i)
                    i = if (nl < 0) text.length else nl
                }
                c == '{' -> depth++
                c == '}' -> {
                    depth--
                    require(depth >= 0) { "$field: eine schliessende Klammer } zu viel." }
                }
            }
            i++
        }
        require(quote == null) { "$field: ein Anfuehrungszeichen ist nicht geschlossen." }
        require(depth == 0) {
            "$field: $depth Klammer(n) { nicht geschlossen. Das wuerde die generierte Lua-Datei " +
                "unbrauchbar machen und ALLE Items dieser Config lahmlegen."
        }
    }

    /**
     * [canEditRawLua] = `canEditItemRawLua` oder Administrator. Ohne das Recht wird `rawLua` aus dem
     * Formular ignoriert und der gespeicherte Wert bleibt stehen — das Feld fehlt dann im Formular,
     * und ein blindes Übernehmen würde vorhandenes Raw-Lua beim Speichern löschen.
     */
    private fun applyForm(item: ItemDefinition, form: ItemForm, canEditRawLua: Boolean) {
        // Nur Abschnitte, die der Editor gezeigt hat: Werte abgeschalteter Erweiterungen bleiben stehen
        // (inventory/extensions, docs/items.md). null = alle (API, Import).
        fun shown(section: ItemEditorSection) = form.sections == null || section in form.sections
        if (canEditRawLua) requireValidRawLua(form.rawLua)
        if (shown(ItemEditorSection.CONSUME_ANIM)) requireBalancedLua("Animations-Override (esx_basicneeds)", form.consumeAnimOverride)
        if (shown(ItemEditorSection.ALCOHOL)) requireBalancedLua("Prop/Anim-Lua (devcore_needs)", form.devcorePropAnimLua)
        if (shown(ItemEditorSection.SMOKE)) requireBalancedLua("Positionen, Partikel & Animationen (devcore_smoke)", form.smokeLua)
        // Diese drei Blöcke brauchen nur canManageItems — deshalb nur Daten, kein Code (nur was
        // auch gespeichert wird; ausgeblendete Felder verwirft applyForm ohnehin).
        if (shown(ItemEditorSection.CONSUME_ANIM) && form.consumable) LuaGeneratorService.requireLuaData("Animations-Override (esx_basicneeds)", form.consumeAnimOverride)
        if (shown(ItemEditorSection.ALCOHOL) && form.devcoreEnabled) LuaGeneratorService.requireLuaData("Prop/Anim-Lua (devcore_needs)", form.devcorePropAnimLua)
        if (shown(ItemEditorSection.SMOKE) && form.smokeCategory != null) LuaGeneratorService.requireLuaData("Positionen, Partikel & Animationen (devcore_smoke)", form.smokeLua)
        if (shown(ItemEditorSection.SMOKE)) requireSmokeReferences(form, item.name)

        item.label = form.label.trim()
        item.weight = form.weight
        item.stackable = form.stackable
        item.closeOnUse = form.closeOnUse
        item.description = form.description?.takeIf { it.isNotBlank() }
        item.degradeMinutes = form.degradeMinutes
        if (canEditRawLua) item.rawLua = form.rawLua?.takeIf { it.isNotBlank() }
        if (shown(ItemEditorSection.CONSUME)) {
            item.consumable = form.consumable
            item.consumeType = if (form.consumable) form.consumeType else null
            item.consumeStatus = if (form.consumable) form.consumeStatus else null
            item.consumeProp = if (form.consumable) form.consumeProp?.takeIf { it.isNotBlank() } else null
            item.consumeRemove = form.consumeRemove
        }
        if (shown(ItemEditorSection.CONSUME_ANIM) && shown(ItemEditorSection.CONSUME)) {
            item.consumeAnimOverride = if (form.consumable) form.consumeAnimOverride?.takeIf { it.isNotBlank() } else null
        }
        // devcore_needs
        if (shown(ItemEditorSection.ALCOHOL)) {
            val dc = form.devcoreEnabled
            item.devcoreEnabled = dc
            item.devcoreType = if (dc) form.devcoreType?.takeIf { it.isNotBlank() } else null
            item.devcoreSize = if (dc) form.devcoreSize else null
            item.devcoreStatus = if (dc) form.devcoreStatus else null
            item.devcoreAlcohol = if (dc) form.devcoreAlcohol else null
            item.devcoreStress = if (dc) form.devcoreStress else null
            item.devcoreBiteMin = if (dc) form.devcoreBiteMin else null
            item.devcoreBiteMax = if (dc) form.devcoreBiteMax else null
            item.devcorePropAnimLua = if (dc) form.devcorePropAnimLua?.takeIf { it.isNotBlank() } else null
        }
        if (shown(ItemEditorSection.SMOKE)) applySmoke(item, form)
    }

    /**
     * Raw-Lua muss gültiges Lua sein ([LuaSyntax], ohne es auszuführen) — Code wie Daten. Ob Code auch rausgeht,
     * entscheidet der Server beim Generieren („Raw-Lua mit Code erlauben“, docs/items.md); hier nur die Syntax,
     * sonst legte ein Tippfehler die ganze Item-Datei lahm (früher nur Klammerzählung).
     */
    private fun requireValidRawLua(rawLua: String?) {
        val text = rawLua?.takeIf { it.isNotBlank() } ?: return
        LuaSyntax.problem(text)?.let { throw IllegalArgumentException("Raw-Lua ist kein gültiges Lua: ${it.message}") }
    }

    /**
     * devcore_smoke: übernimmt nur, was zur Kategorie (und bei Rauchware zur Art) gehört — alles
     * andere wird geleert. Das Formular schickt ausgeblendete Felder trotzdem mit; ohne diese
     * Filterung bliebe z. B. nach einem Wechsel Bong → Zigarette die alte Befüllliste stehen.
     */
    private fun applySmoke(item: ItemDefinition, form: ItemForm) {
        val cat = form.smokeCategory
        val smoking = cat == SmokeCategory.SMOKING_ITEM
        val type = if (smoking) form.smokeType?.takeIf { it in SMOKE_TYPES } ?: "NEED_LIGHTER" else null
        val lighter = type == "NEED_LIGHTER"
        fun <T> on(cond: Boolean, v: T?): T? = if (cond) v else null

        item.smokeCategory = cat
        item.smokeType = type
        item.smokeProp = on(cat != null, form.smokeProp)
        item.smokePropAlt = on(lighter || cat == SmokeCategory.ROLLING_PAPER, form.smokePropAlt)
        item.smokeSize = on(smoking, form.smokeSize)
        item.smokeBurnAmount = on(lighter, form.smokeBurnAmount)
        item.smokeBurnSeconds = on(lighter, form.smokeBurnSeconds)
        item.smokeExhaleMin = on(smoking, form.smokeExhaleMin)
        item.smokeExhaleMax = on(smoking, form.smokeExhaleMax)
        item.smokeExhaleAmount = on(smoking, form.smokeExhaleAmount)
        item.smokeScreenEffect = smoking && form.smokeScreenEffect
        item.smokeScreenIntensity = on(smoking, form.smokeScreenIntensity)
        item.smokeScreenFx = on(smoking, form.smokeScreenFx)
        item.smokeShakeCam = smoking && form.smokeShakeCam
        item.smokeCoughChance = on(smoking, form.smokeCoughChance?.takeIf { it > 0 })
        item.smokeStress = on(smoking, form.smokeStress)
        item.smokeArmor = on(smoking, form.smokeArmor)
        item.smokeHigh = on(smoking, form.smokeHigh)
        item.smokeAllowedItems = on(type == "BONG" || type == "VAPE", form.smokeAllowedItems)
        item.smokeQuantity = on(cat == SmokeCategory.CIGARETTE_PACK || cat == SmokeCategory.ROLLING_PAPER, form.smokeQuantity)
        item.smokeItemInPack = on(cat == SmokeCategory.CIGARETTE_PACK, form.smokeItemInPack)
        item.smokeDurabilityMin = on(cat == SmokeCategory.LIGHTER, form.smokeDurabilityMin)
        item.smokeDurabilityMax = on(cat == SmokeCategory.LIGHTER, form.smokeDurabilityMax)
        item.smokeRollingItems = on(cat == SmokeCategory.ROLLING_PAPER, form.smokeRollingItems)
        item.smokeLua = on(cat != null, form.smokeLua)
    }

    /**
     * Jeder Item-Verweis in den Rauch-Feldern muss auf ein bestehendes Item zeigen. Der Generator
     * würfe tote Verweise zwar still heraus — dann fehlt ingame aber genau die Knospe oder das
     * Liquid, das man eben eingetragen hat, ohne dass es jemand merkt.
     */
    private fun requireSmokeReferences(form: ItemForm, selfName: String) {
        val cat = form.smokeCategory ?: return
        val refs = mutableListOf<Pair<String, String>>()   // Feld → Item-Name
        if (cat == SmokeCategory.CIGARETTE_PACK) {
            val inPack = form.smokeItemInPack
            require(!inPack.isNullOrBlank()) { "Zigarettenschachtel: „Inhalt“ (Item in der Schachtel) fehlt." }
            refs += "Inhalt der Schachtel" to inPack
        }
        val type = form.smokeType
        if (cat == SmokeCategory.SMOKING_ITEM && (type == "BONG" || type == "VAPE")) {
            smokeRows(form.smokeAllowedItems).forEach { refs += "Befüllbar mit" to it[0] }
        }
        if (cat == SmokeCategory.ROLLING_PAPER) {
            smokeRows(form.smokeRollingItems).forEach { row ->
                refs += "Knospe" to row[0]
                require(row.getOrNull(1)?.isNotBlank() == true) { "Blättchen: zu „${row[0]}“ fehlt der Joint." }
                refs += "Joint" to row[1]
            }
        }
        val missing = refs.filter { (_, name) -> name != selfName && !itemDefinitionRepository.existsByName(name) }
        require(missing.isEmpty()) {
            "Diese Items gibt es nicht: " + missing.joinToString(", ") { (field, name) -> "„$name“ ($field)" }
        }
    }

    private fun smokeRows(text: String?): List<List<String>> =
        text?.lineSequence()?.map { it.trim() }?.filter { it.isNotBlank() && !it.startsWith("#") }
            ?.map { line -> line.split("|").map { it.trim() } }?.filter { it[0].isNotBlank() }?.toList()
            ?: emptyList()

    companion object {
        /** `Type` in `Config.SmokingItems` — die vier Arten, die devcore_smoke kennt. */
        val SMOKE_TYPES = listOf("NEED_LIGHTER", "BONG", "VAPE", "VAPE-PUFF")

        /** Erlaubte Item-Namen (Import: alle `[a-z0-9_]`, Munition à la ox mit `-`). */
        val ITEM_NAME = Regex("[a-z0-9_-]+")
    }
}

/** DTO für Create/Update aus dem Formular. */
data class ItemForm(
    val name: String,
    val label: String,
    val weight: Int,
    val stackable: Boolean,
    val closeOnUse: Boolean,
    val description: String?,
    val degradeMinutes: Int?,
    val rawLua: String?,
    val consumable: Boolean,
    val consumeType: ConsumeType?,
    val consumeStatus: Int?,
    val consumeProp: String?,
    val consumeRemove: Boolean,
    val consumeAnimOverride: String?,
    val devcoreEnabled: Boolean = false,
    val devcoreType: String? = null,
    val devcoreSize: Int? = null,
    val devcoreStatus: Int? = null,
    val devcoreAlcohol: Double? = null,
    val devcoreStress: Int? = null,
    val devcoreBiteMin: Int? = null,
    val devcoreBiteMax: Int? = null,
    val devcorePropAnimLua: String? = null,
    val smokeCategory: SmokeCategory? = null,
    val smokeType: String? = null,
    val smokeProp: String? = null,
    val smokePropAlt: String? = null,
    val smokeSize: Double? = null,
    val smokeBurnAmount: Double? = null,
    val smokeBurnSeconds: Int? = null,
    val smokeExhaleMin: Int? = null,
    val smokeExhaleMax: Int? = null,
    val smokeExhaleAmount: Double? = null,
    val smokeScreenEffect: Boolean = false,
    val smokeScreenIntensity: Int? = null,
    val smokeScreenFx: String? = null,
    val smokeShakeCam: Boolean = false,
    val smokeCoughChance: Int? = null,
    val smokeStress: Int? = null,
    val smokeArmor: Int? = null,
    val smokeHigh: Int? = null,
    val smokeAllowedItems: String? = null,
    val smokeQuantity: Int? = null,
    val smokeItemInPack: String? = null,
    val smokeDurabilityMin: Int? = null,
    val smokeDurabilityMax: Int? = null,
    val smokeRollingItems: String? = null,
    val smokeLua: String? = null,
    /** Abschnitte, die der Editor gezeigt hat; `null` = alle (API, Import). */
    val sections: Set<ItemEditorSection>? = null,
)
