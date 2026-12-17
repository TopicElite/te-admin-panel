package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDateTime

/*
 * `ox_inventory.owner` is empty for shared stashes (`''` or `NULL`) and holds the character key for personal
 * ones. Anything else (e.g. the text `true`) is only shown as the raw value. The controller resolves the
 * owner's license via `CharacterIds`, never from the text here.
 */

/** A row of the stash search, deliberately **without** `data`: that column is up to 35 kB per stash. */
data class StashListItem(
    val name: String,
    /** Raw value from the DB, empty = shared stash. */
    val owner: String,
    val ownerName: String?,
    /** Used slots per `JSON_LENGTH(data)`; `null` if the stash is empty or was never saved. */
    val itemCount: Int?,
    val lastUpdated: LocalDateTime?,
) {
    /** The owner's file, only if found as a character (otherwise the field holds e.g. `true`). */
    val ownerPath: String? get() = ownerName?.let { CharacterLinks.view(owner) }
    val hasOwner: Boolean get() = owner.isNotBlank()
}

/** A stash with contents: the **last saved** state, not the live state in game. */
data class StashDetail(
    val name: String,
    val owner: String,
    val ownerName: String?,
    val items: List<InventoryItem>,
    val lastUpdated: LocalDateTime?,
) {
    /** The owner's file, only if found as a character (otherwise the field holds e.g. `true`). */
    val ownerPath: String? get() = ownerName?.let { CharacterLinks.view(owner) }
    val hasOwner: Boolean get() = owner.isNotBlank()
}

/**
 * Which rows exist for a stash name in `ox_inventory`; used for the link from the job location.
 *
 * ox_inventory only creates the row on the first save. A shared stash has at most one row without
 * `owner`, a personal one has one per character that used it.
 */
data class StashPresence(
    /** A row with empty `owner` (`''` or `NULL`) exists. */
    val sharedRow: Boolean,
    /** Rows with an `owner` set. */
    val ownerRows: Int,
) {
    val exists: Boolean get() = sharedRow || ownerRows > 0
    val total: Int get() = ownerRows + if (sharedRow) 1 else 0
}

/**
 * Result of "remove item from stash".
 *
 * @param itemName removed item, `null` if nothing changed
 * @param count amount actually removed
 * @param live `true` = removed in the running game, `false` = directly in the database
 */
data class StashRemoveResult(
    val success: Boolean,
    /** Translated by the controller for the flash attribute. */
    val message: de.topicelite.admin_panel.i18n.UiMessage,
    val itemName: String? = null,
    val count: Int = 0,
    val live: Boolean = false,
)
