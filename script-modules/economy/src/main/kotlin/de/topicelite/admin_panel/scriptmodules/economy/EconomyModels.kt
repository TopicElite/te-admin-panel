package de.topicelite.admin_panel.scriptmodules.economy

import de.topicelite.admin_panel.i18n.Translatable
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.context.i18n.LocaleContextHolder
import java.io.Serializable
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.NumberFormat
import java.time.LocalDateTime
import java.util.Locale

/**
 * Unit of a catalogue entry, the same list as `UNITS` in `te_economy/server/catalog.lua`: money units scale with the
 * category multiplier and are rounded to [decimals], the others are taken as they are.
 */
enum class EconomyUnit(val code: String, val scaled: Boolean, val decimals: Int?) : Translatable {
    USD("usd", true, 0),
    USD_KM("usd_km", true, 2),
    USD_H("usd_h", true, 2),
    PCT("pct", false, null),
    RATIO("ratio", false, null),
    COUNT("count", false, null);

    override val labelKey: String get() = "economy.unit." + code.replace('_', '-')

    companion object {
        fun of(code: String?): EconomyUnit? = entries.firstOrNull { it.code == code }
    }
}

/** A row of `te_economy_category`. */
data class EconomyCategory(
    val key: String,
    val label: String,
    val multiplier: BigDecimal,
    val minMultiplier: BigDecimal,
    val maxMultiplier: BigDecimal,
    val revision: Int,
) {
    /** te_economy keeps a stored multiplier inside its range before it uses it. */
    val effectiveMultiplier: BigDecimal get() = multiplier.max(minMultiplier).min(maxMultiplier)
}

/** The start value a script reported (`te_economy_seed`). */
data class EconomySeed(
    val key: String,
    val category: String,
    val label: String,
    val value: BigDecimal,
    val unit: String,
    val min: BigDecimal?,
    val max: BigDecimal?,
    val resource: String,
    val seenAt: LocalDateTime?,
)

/** An own price of the operator (`te_economy_item`). */
data class EconomyPrice(
    val key: String,
    val category: String,
    val label: String,
    val value: BigDecimal,
    val unit: String,
    val min: BigDecimal?,
    val max: BigDecimal?,
    val resource: String,
    val revision: Int,
)

/**
 * One key of the catalogue as the page shows it: the own price when there is one, else the seed. [seed] `null` = a
 * price without a start value (written by hand or by a script that no longer reports it).
 */
data class EconomyEntry(val key: String, val price: EconomyPrice?, val seed: EconomySeed?, val category: EconomyCategory?) {
    val categoryKey: String get() = price?.category ?: seed!!.category
    val label: String get() = price?.label ?: seed!!.label
    val unit: String get() = price?.unit ?: seed!!.unit
    val resource: String get() = price?.resource ?: seed!!.resource
    val base: BigDecimal get() = price?.value ?: seed!!.value

    /** Range of the value: the seed's when the script still reports it, the stored one of the price otherwise. */
    val min: BigDecimal? get() = seed?.min ?: price?.min
    val max: BigDecimal? get() = seed?.max ?: price?.max

    val ownPrice: Boolean get() = price != null

    /** What te_economy answers for `Price(key)`: it clamps to the row it uses, the own price or else the seed. */
    val effective: BigDecimal get() = EconomyMath.effective(
        base, unit, category?.effectiveMultiplier, if (price != null) price.min else seed?.min, if (price != null) price.max else seed?.max,
    )
}

/** One revision of the catalogue, as te_economy and the panel share it. */
data class EconomyRevision(
    val revision: Int,
    val at: LocalDateTime?,
    val author: String?,
    val comment: String?,
    /** The revision this one rolled back to, `null` for an ordinary change. */
    val rollbackOf: Int? = null,
)

/** Everything the page reads from one game database. */
data class EconomyCatalog(
    val revision: EconomyRevision,
    val categories: List<EconomyCategory>,
    val entries: List<EconomyEntry>,
)

/** Outcome of a change; [message] is shown on the page in its language. [stale]: see [EconomyRules.Refused]. */
data class EconomyResult(val ok: Boolean, val message: UiMessage, val revision: Int? = null, val stale: Boolean = false)

/**
 * What a refused form contained, for the page after the redirect: [form] and [id] name the form (`price`, `reset`,
 * `category`, `rollback`; key, category or revision). [base] = the revision it was loaded with; `null` when the
 * refusal showed the newer value, then saving again goes against the current state.
 */
data class EconomyTyped(val form: String, val id: String, val value: String?, val comment: String?, val base: Int?) : Serializable {
    fun matches(form: String, id: Any?): Boolean = this.form == form && this.id == id?.toString()
}

/** The effective price the same way `Effective` in `te_economy/server/catalog.lua` computes it. */
object EconomyMath {
    fun effective(base: BigDecimal, unitCode: String, multiplier: BigDecimal?, min: BigDecimal?, max: BigDecimal?): BigDecimal {
        val unit = EconomyUnit.of(unitCode)
        var value = if (unit?.scaled == true) base.multiply(multiplier ?: BigDecimal.ONE) else base
        if (min != null && value < min) value = min
        if (max != null && value > max) value = max
        val decimals = unit?.decimals ?: return normal(value)
        return normal(value.setScale(decimals, RoundingMode.HALF_UP))
    }

    /** Without trailing zeros but never in exponent form, so that equal amounts compare equal (`1500`, not `1.5E+3`). */
    fun normal(value: BigDecimal): BigDecimal = value.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }

    /** A number without needless zeros, for pages and the audit log (`1500`, `0.35`). */
    fun plain(value: BigDecimal?): String = value?.stripTrailingZeros()?.toPlainString().orEmpty()
}

/**
 * Numbers as the page shows them, in the language of the reader: money with grouping and always two decimals
 * (`1,250.50` / `1.250,50`), everything else without needless zeros. Form fields keep [EconomyMath.plain], because
 * [EconomyRules] reads a grouped number as no number.
 */
object EconomyNumbers {
    fun money(unitCode: String?): Boolean = EconomyUnit.of(unitCode)?.scaled == true

    fun format(value: BigDecimal, unitCode: String?, locale: Locale): String {
        val format = NumberFormat.getNumberInstance(locale) as DecimalFormat
        format.isGroupingUsed = true
        format.roundingMode = RoundingMode.HALF_UP
        if (money(unitCode)) {
            format.minimumFractionDigits = 2
            format.maximumFractionDigits = 2
        } else {
            format.minimumFractionDigits = 0
            format.maximumFractionDigits = 6
        }
        return format.format(value)
    }

    /** The range as a text: both bounds, only one (`from 0`, `up to 10`) or none at all. */
    fun range(min: BigDecimal?, max: BigDecimal?, unitCode: String?, locale: Locale): UiMessage = when {
        min != null && max != null -> UiMessage("economy.range.between", format(min, unitCode, locale), format(max, unitCode, locale))
        min != null -> UiMessage("economy.range.from", format(min, unitCode, locale))
        max != null -> UiMessage("economy.range.up-to", format(max, unitCode, locale))
        else -> UiMessage("economy.range.none")
    }
}

/** Numbers for the templates (`${@economyFormat.amount(x, unit)}`): Thymeleaf 3.1 does not let `T(…)` reach own classes. */
@org.springframework.stereotype.Component("economyFormat")
class EconomyFormat(private val messages: PanelMessages) {
    /** For form fields: plain, the way [EconomyRules] reads it back. */
    fun num(value: BigDecimal?): String = value?.let(EconomyMath::plain) ?: "–"

    /** For reading: an amount in [unitCode], money with two decimals, in the reader's language. */
    fun amount(value: BigDecimal?, unitCode: String?): String =
        value?.let { EconomyNumbers.format(it, unitCode, LocaleContextHolder.getLocale()) } ?: "–"

    /** A multiplier or another number without a unit, in the reader's language. */
    fun number(value: BigDecimal?): String = amount(value, null)

    fun range(min: BigDecimal?, max: BigDecimal?, unitCode: String?): String =
        messages.get(EconomyNumbers.range(min, max, unitCode, LocaleContextHolder.getLocale()))
}
