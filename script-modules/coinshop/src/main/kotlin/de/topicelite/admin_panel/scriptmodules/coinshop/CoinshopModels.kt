package de.topicelite.admin_panel.scriptmodules.coinshop

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.time.SystemTime
import de.topicelite.admin_panel.gameschema.CharacterLinks
import java.time.LocalDateTime

/** Result of a change; [message] is translated by the controller in the language of the request. */
data class CoinshopResult(val success: Boolean, val message: UiMessage)

data class CoinshopTables(val present: Set<String>) {
    val catalog: Boolean get() = CATEGORIES in present && ITEMS in present
    val settings: Boolean get() = SETTINGS in present
    val packages: Boolean get() = PACKAGES in present
    val codes: Boolean get() = CODES in present && REDEEMED in present
    val accounts: Boolean get() = ACCOUNTS in present && LEDGER in present && ACTIONS in present
    val any: Boolean get() = present.isNotEmpty()

    companion object {
        const val CATEGORIES = "te_coinshop_categories"
        const val ITEMS = "te_coinshop_items"
        const val SETTINGS = "te_coinshop_settings"
        const val PACKAGES = "te_coinshop_packages"
        const val CODES = "te_coinshop_codes"
        const val REDEEMED = "te_coinshop_redeemed"
        const val ACCOUNTS = "te_coinshop_accounts"
        const val LEDGER = "te_coinshop_ledger"
        const val ACTIONS = "te_coinshop_actions"
        const val META = "te_coinshop_meta"
        val ALL = listOf(CATEGORIES, ITEMS, SETTINGS, PACKAGES, CODES, REDEEMED, ACCOUNTS, LEDGER, ACTIONS, META)
    }
}

/** UTC value as `datetime-local` input in the system time zone. */
private fun inputTime(t: LocalDateTime?): String =
    t?.let(SystemTime::toLocal)?.let { "%04d-%02d-%02dT%02d:%02d".format(it.year, it.monthValue, it.dayOfMonth, it.hour, it.minute) }.orEmpty()

data class CoinCategory(
    val id: Int,
    val label: String,
    val sort: Int,
    val enabled: Boolean,
    val publishAt: LocalDateTime?,
    val publishIn: Long?,
    val itemCount: Int,
) {
    val scheduled: Boolean get() = publishIn != null && publishIn > 0
    val publishInput: String get() = inputTime(publishAt)
    val visible: Boolean get() = enabled && !scheduled
}

data class CoinItem(
    val id: Int,
    val categoryId: Int,
    val model: String,
    val label: String,
    val vtype: String,
    val price: Int,
    val discount: Int,
    val discountUntil: LocalDateTime?,
    val discountEnded: Boolean,
    val stock: Int,
    val image: String?,
    val storage: Int,
    val testdrive: Boolean,
    val enabled: Boolean,
    val publishAt: LocalDateTime?,
    val publishIn: Long?,
    val sort: Int,
) {
    val scheduled: Boolean get() = publishIn != null && publishIn > 0
    val discountActive: Boolean get() = discount in 1..100 && !discountEnded
    val finalPrice: Int get() = if (discountActive) price - (price * discount / 100) else price
    val embeddable: Boolean get() = image != null && image.startsWith("https://")
    val publishInput: String get() = inputTime(publishAt)
    val discountUntilInput: String get() = inputTime(discountUntil)

}

data class CoinDrop(
    val kind: String,
    val id: Int,
    val label: String,
    /** Category with its vehicle count, or model and category of a vehicle. */
    val context: UiMessage,
    val publishAt: LocalDateTime,
    val publishIn: Long,
    val enabled: Boolean,
)

data class CoinSettings(
    val shopOpen: Boolean,
    val garage: String,
    val storeUrl: String,
    val testdriveEnabled: Boolean,
    val testdriveSeconds: Int,
)

/** [missing] = the configured garage is not in the garage list (shown with a hint). */
data class CoinGarageOption(val key: String, val label: String, val missing: Boolean = false)

data class CoinPackage(val id: Long, val label: String, val coins: Int, val enabled: Boolean)

data class CoinCode(
    val code: String,
    val coins: Int,
    val uses: Int,
    val note: String?,
    val createdBy: String?,
    val expiresAt: LocalDateTime?,
    val expired: Boolean,
    val createdAt: LocalDateTime?,
    val redeemed: Int,
)

data class CoinRedemption(
    val id: Int,
    val code: String,
    val identifier: String,
    val name: String?,
    val coins: Int,
    val source: String,
    val createdAt: LocalDateTime?,
)

data class CoinAccount(
    val identifier: String,
    val name: String?,
    val coins: Int,
    val updatedAt: LocalDateTime?,
    val lastSeen: LocalDateTime? = null,
) {
    val label: String get() = name?.takeIf { it.isNotBlank() } ?: identifier
    /** Character file page (`CharacterLinks`); `null` without a valid key. */
    val characterPath: String? get() = CharacterLinks.view(identifier)
}

data class CoinPurchase(
    val id: Int,
    val identifier: String,
    val name: String?,
    val model: String,
    val label: String?,
    val plate: String?,
    val coins: Int,
    val balance: Int,
    val createdAt: LocalDateTime?,
)

data class CoinLedgerEntry(
    val id: Int,
    val delta: Int,
    val balance: Int,
    val reason: String,
    val ref: String?,
    val actor: String?,
    val createdAt: LocalDateTime?,
) {
    /** Message key of the reason; `null` for a value the panel does not know (shown as stored). */
    val reasonKey: String? get() = when (reason) {
        "tebex" -> "coinshop.reason.tebex"
        "code" -> "coinshop.reason.code"
        "purchase" -> "coinshop.reason.purchase"
        "refund" -> "coinshop.reason.refund"
        "admin" -> "coinshop.reason.admin"
        "golive" -> "coinshop.reason.golive"
        "export" -> "coinshop.reason.export"
        else -> null
    }
}

data class CoinAction(
    val id: Int,
    val action: String,
    val identifier: String?,
    val name: String?,
    val amount: Int?,
    val note: String?,
    val actor: String,
    val status: String,
    val result: String?,
    val createdAt: LocalDateTime?,
    val doneAt: LocalDateTime?,
) {
    /** Message key of the order; `null` for a value the panel does not know (shown as stored). */
    val actionKey: String? get() = when (action) {
        "give" -> "coinshop.order.give"
        "remove" -> "coinshop.order.remove"
        "set" -> "coinshop.order.set"
        "reload" -> "coinshop.order.reload"
        else -> null
    }
    val pending: Boolean get() = status == "pending"
}
