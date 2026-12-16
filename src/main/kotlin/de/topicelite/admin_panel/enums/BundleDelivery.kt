package de.topicelite.admin_panel.enums

import de.topicelite.admin_panel.i18n.Translatable

/**
 * Wie ein aus dem Panel vergebenes Bundle beim Charakter angekommen ist (`CharBundleGrant.delivery`).
 *
 * - [ONLINE]: der Charakter war geladen, `te_staff` hat das Bundle per `ox_inventory:AddItem` abgelegt.
 * - [OFFLINE]: der Charakter war nicht geladen, das Panel hat es direkt in `users.inventory` geschrieben.
 *
 * [noteText] bleibt deutsch: er steht in der Notiz der Nutzerakte (gespeicherte Daten werden nicht übersetzt).
 */
enum class BundleDelivery(override val labelKey: String, val noteText: String) : Translatable {
    ONLINE("fivem.bundle.delivery.online", "online zugestellt"),
    OFFLINE("fivem.bundle.delivery.offline", "offline ins Inventar gelegt"),
}
