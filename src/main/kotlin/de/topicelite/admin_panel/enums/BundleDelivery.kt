package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * How a bundle granted from the panel reached the character (`CharBundleGrant.delivery`).
 *
 * - [ONLINE]: the character was loaded, `te_staff` added the bundle via `ox_inventory:AddItem`.
 * - [OFFLINE]: the character was not loaded, the panel wrote it directly into `users.inventory`.
 *
 * [noteText] stays German: it is part of the user file note (stored data is not translated).
 */
enum class BundleDelivery(override val labelKey: String, val noteText: String) : Translatable {
    ONLINE("fivem.bundle.delivery.online", "online zugestellt"),
    OFFLINE("fivem.bundle.delivery.offline", "offline ins Inventar gelegt"),
}
