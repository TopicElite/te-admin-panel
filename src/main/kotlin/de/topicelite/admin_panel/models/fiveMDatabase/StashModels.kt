package de.topicelite.admin_panel.models.fiveMDatabase

import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDateTime

/*
 * `ox_inventory.owner` ist bei geteilten Lagern leer (`''` oder `NULL`), bei persönlichen Lagern steht die
 * Charakter-Kennung drin. Alles andere (z. B. der Text `true`) wird nur als Rohwert gezeigt. Die Lizenz des
 * Besitzers ermittelt der Controller über `CharacterIds`, nie aus dem Text hier.
 */

/** Eine Zeile der Lager-Suche — bewusst **ohne** `data`, die Spalte ist je Lager bis zu 35 kB groß. */
data class StashListItem(
    val name: String,
    /** Rohwert aus der DB, leer = geteiltes Lager. */
    val owner: String,
    val ownerName: String?,
    /** Belegte Slots laut `JSON_LENGTH(data)`; `null`, wenn das Lager leer oder nie gespeichert ist. */
    val itemCount: Int?,
    val lastUpdated: LocalDateTime?,
) {
    /** Akte des Besitzers, nur wenn er als Charakter gefunden wurde (sonst steht im Feld z. B. `true`). */
    val ownerPath: String? get() = ownerName?.let { CharacterLinks.view(owner) }
    val hasOwner: Boolean get() = owner.isNotBlank()
}

/** Ein Lager mit Inhalt — der **zuletzt gespeicherte** Stand, nicht der Live-Stand im Spiel. */
data class StashDetail(
    val name: String,
    val owner: String,
    val ownerName: String?,
    val items: List<InventoryItem>,
    val lastUpdated: LocalDateTime?,
) {
    /** Akte des Besitzers, nur wenn er als Charakter gefunden wurde (sonst steht im Feld z. B. `true`). */
    val ownerPath: String? get() = ownerName?.let { CharacterLinks.view(owner) }
    val hasOwner: Boolean get() = owner.isNotBlank()
}

/**
 * Welche Zeilen es zu einem Lagernamen in `ox_inventory` gibt — für den Link vom Job-Standort.
 *
 * ox_inventory legt die Zeile erst beim ersten Speichern an. Ein geteiltes Lager hat höchstens
 * eine Zeile ohne `owner`, ein persönliches eine je Charakter, der es benutzt hat.
 */
data class StashPresence(
    /** Zeile mit leerem `owner` (`''` oder `NULL`) vorhanden. */
    val sharedRow: Boolean,
    /** Zeilen mit gesetztem `owner`. */
    val ownerRows: Int,
) {
    val exists: Boolean get() = sharedRow || ownerRows > 0
    val total: Int get() = ownerRows + if (sharedRow) 1 else 0
}

/**
 * Ergebnis von „Item aus Lager entfernen". `message` ist anzeigefertig (Flash-Attribut).
 *
 * @param itemName entferntes Item, `null` wenn nichts geändert wurde
 * @param count tatsächlich entfernte Menge
 * @param live `true` = im laufenden Spiel entfernt, `false` = direkt in der Datenbank
 */
data class StashRemoveResult(
    val success: Boolean,
    /** Übersetzt der Controller für das Flash-Attribut. */
    val message: de.topicelite.admin_panel.i18n.UiMessage,
    val itemName: String? = null,
    val count: Int = 0,
    val live: Boolean = false,
)
