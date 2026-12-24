package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.time.utcNow
import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.ConsumeType
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import de.topicelite.admin_panel.enums.SmokeCategory
import de.topicelite.admin_panel.i18n.InvalidInputException
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.i18n.requireInput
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

    /** Items in TESTING (on the dev server, taken along when publishing). */
    fun testingItems(): List<ItemDefinition> =
        itemDefinitionRepository.findAllByPublishState(PublishState.TESTING).sortedBy { it.name }

    /** Deleted items whose deletion is on the dev server; they count when publishing. */
    fun testingRemovals() = pendingRemovalService.testing(RemovalScope.ITEM)

    fun getById(id: Long): ItemDefinition? = itemDefinitionRepository.findById(id).orElse(null)

    /** Item core (name normalized: lowercase, no spaces). */
    private fun normalizeName(name: String): String =
        name.trim().lowercase().replace(Regex("\\s+"), "_")

    @Transactional
    fun create(form: ItemForm, actor: WebUser, canEditRawLua: Boolean): ItemDefinition {
        val name = normalizeName(form.name)
        requireInput(name.isNotBlank()) { UiMessage("inventory.check.empty", UiMessage("inventory.check.field.item-name")) }
        requireValidName(name)
        requireInput(!itemDefinitionRepository.existsByName(name)) { UiMessage("inventory.check.item-exists", name) }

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
            InvalidInputException(UiMessage("inventory.items.error.not-found"))
        }
        val newName = normalizeName(form.name)
        if (newName != item.name) {
            // Only on a rename: a legacy name outside the rule must not block saving the other fields
            // (`petrolCan` gains nothing, normalizeName turns it into a rename anyway).
            requireValidName(newName)
            requireInput(!itemDefinitionRepository.existsByName(newName)) { UiMessage("inventory.check.item-exists", newName) }
            item.name = newName
        }
        applyForm(item, form, canEditRawLua)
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
            // Without a placeholder nothing would be in TESTING and "Publish" would stay locked.
            pendingRemovalService.record(RemovalScope.ITEM, item.name)
        }
    }

    @Transactional
    fun setImage(id: Long, fileName: String) {
        val item = itemDefinitionRepository.findById(id).orElseThrow {
            InvalidInputException(UiMessage("inventory.items.error.not-found"))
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
     * Publish: only what is in TESTING (really on the dev server) → REVIEW. Deleted items whose deletion is on the
     * dev server ([PendingRemovalService]) count as well.
     */
    @Transactional
    fun publishTesting(): Int {
        val testing = itemDefinitionRepository.findAllByPublishState(PublishState.TESTING)
        testing.forEach { it.publishState = PublishState.REVIEW; it.publishedOnce = true }
        itemDefinitionRepository.saveAll(testing)
        return testing.size + pendingRemovalService.publish(RemovalScope.ITEM)
    }

    /**
     * The name is the key in ox_inventory **and** the image file name (`<name>.png` under `<panel.data-dir>/items`,
     * see `ItemManagementController.uploadImage`). A `/` or `..` in it would let an upload write anywhere in the file
     * system.
     */
    private fun requireValidName(name: String) {
        requireInput(name.matches(ITEM_NAME)) { UiMessage("inventory.check.item-name-invalid", name) }
    }

    /**
     * Checks embedded raw Lua for balanced brackets and quotes.
     *
     * ⚠️ These fields go **verbatim** into the generated Lua file (`LuaGeneratorService` via `indentRaw`; the three
     * data blocks are also checked by `LuaGeneratorService.requireLuaData`, `rawLua` is not). A single truncated value
     * makes the whole config unreadable, not just the one item.
     */
    private fun requireBalancedLua(field: UiMessage, value: String?) {
        val text = value?.takeIf { it.isNotBlank() } ?: return
        var depth = 0
        var quote: Char? = null
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quote != null -> when {
                    c == '\\' -> i++ // skip the escaped character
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
                    requireInput(depth >= 0) { UiMessage("inventory.check.lua.extra-bracket", field) }
                }
            }
            i++
        }
        requireInput(quote == null) { UiMessage("inventory.check.lua.open-quote", field) }
        requireInput(depth == 0) { UiMessage("inventory.check.lua.open-brackets", field, depth) }
    }

    /**
     * [canEditRawLua] = `canEditItemRawLua` or administrator. Without the right, `rawLua` from the form is ignored and
     * the stored value stays: the field is missing from the form then, and taking it blindly would delete existing
     * raw Lua on save.
     */
    private fun applyForm(item: ItemDefinition, form: ItemForm, canEditRawLua: Boolean) {
        // Only sections the editor showed: values of disabled extensions stay. null = all (API, import).
        fun shown(section: ItemEditorSection) = form.sections == null || section in form.sections
        if (canEditRawLua) requireValidRawLua(form.rawLua)
        if (shown(ItemEditorSection.CONSUME_ANIM)) requireBalancedLua(UiMessage("inventory.check.field.anim-override"), form.consumeAnimOverride)
        if (shown(ItemEditorSection.ALCOHOL)) requireBalancedLua(UiMessage("inventory.check.field.prop-anim"), form.devcorePropAnimLua)
        if (shown(ItemEditorSection.SMOKE)) requireBalancedLua(UiMessage("inventory.check.field.smoke"), form.smokeLua)
        // These three blocks only need canManageItems, so data only, no code (only what is stored; applyForm drops
        // hidden fields anyway).
        if (shown(ItemEditorSection.CONSUME_ANIM) && form.consumable) LuaGeneratorService.requireLuaData(UiMessage("inventory.check.field.anim-override"), form.consumeAnimOverride)
        if (shown(ItemEditorSection.ALCOHOL) && form.devcoreEnabled) LuaGeneratorService.requireLuaData(UiMessage("inventory.check.field.prop-anim"), form.devcorePropAnimLua)
        if (shown(ItemEditorSection.SMOKE) && form.smokeCategory != null) LuaGeneratorService.requireLuaData(UiMessage("inventory.check.field.smoke"), form.smokeLua)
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
     * Raw Lua must be valid Lua ([LuaSyntax], without running it), code as well as data. Whether code goes out is
     * decided per server when generating ("Allow raw Lua with code"); here only the syntax, otherwise one typo would
     * break the whole item file.
     */
    private fun requireValidRawLua(rawLua: String?) {
        val text = rawLua?.takeIf { it.isNotBlank() } ?: return
        LuaSyntax.problem(text)?.let { throw InvalidInputException(UiMessage("inventory.check.raw-lua", it.message)) }
    }

    /**
     * devcore_smoke: keeps only what belongs to the category (and for smokables the kind); everything else is
     * cleared. The form sends hidden fields anyway; without this filter, switching bong → cigarette would keep the
     * old fill list.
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
     * Every item reference in the smoke fields must point to an existing item. The generator would silently drop dead
     * references, but then the bud or liquid just entered would be missing in game without anyone noticing.
     */
    private fun requireSmokeReferences(form: ItemForm, selfName: String) {
        val cat = form.smokeCategory ?: return
        val refs = mutableListOf<Pair<UiMessage, String>>()   // field → item name
        if (cat == SmokeCategory.CIGARETTE_PACK) {
            val inPack = form.smokeItemInPack
            if (inPack.isNullOrBlank()) throw InvalidInputException(UiMessage("inventory.check.smoke.pack-empty"))
            refs += UiMessage("inventory.check.smoke.field.pack") to inPack
        }
        val type = form.smokeType
        if (cat == SmokeCategory.SMOKING_ITEM && (type == "BONG" || type == "VAPE")) {
            smokeRows(form.smokeAllowedItems).forEach { refs += UiMessage("inventory.check.smoke.field.fill") to it[0] }
        }
        if (cat == SmokeCategory.ROLLING_PAPER) {
            smokeRows(form.smokeRollingItems).forEach { row ->
                refs += UiMessage("inventory.check.smoke.field.bud") to row[0]
                requireInput(row.getOrNull(1)?.isNotBlank() == true) { UiMessage("inventory.check.smoke.joint-missing", row[0]) }
                refs += UiMessage("inventory.check.smoke.field.joint") to row[1]
            }
        }
        val missing = refs.filter { (_, name) -> name != selfName && !itemDefinitionRepository.existsByName(name) }
        requireInput(missing.isEmpty()) {
            UiMessage("inventory.check.items-missing", missing.map { (field, name) -> UiMessage("inventory.check.items-missing.entry", name, field) })
        }
    }

    private fun smokeRows(text: String?): List<List<String>> =
        text?.lineSequence()?.map { it.trim() }?.filter { it.isNotBlank() && !it.startsWith("#") }
            ?.map { line -> line.split("|").map { it.trim() } }?.filter { it[0].isNotBlank() }?.toList()
            ?: emptyList()

    companion object {
        /** `Type` in `Config.SmokingItems`: the four kinds devcore_smoke knows. */
        val SMOKE_TYPES = listOf("NEED_LIGHTER", "BONG", "VAPE", "VAPE-PUFF")

        /** Allowed item names (import: all `[a-z0-9_]`, ammo like ox with `-`). */
        val ITEM_NAME = Regex("[a-z0-9_-]+")
    }
}

/** DTO for create/update from the form. */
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
    /** Sections the editor showed; `null` = all (API, import). */
    val sections: Set<ItemEditorSection>? = null,
)
