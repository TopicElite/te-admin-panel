package de.topicelite.admin_panel.scriptmodules.economy

import de.topicelite.admin_panel.i18n.UiMessage
import java.math.BigDecimal

/**
 * Checks of every change, kept apart from SQL so that tests reach them without a database. The service calls them,
 * so a page and an API token are refused for the same reasons. Limits follow the columns of te_economy:
 * `base_value DECIMAL(14,2)`, `multiplier DECIMAL(6,3)`, `comment VARCHAR(255)`.
 */
object EconomyRules {
    const val COMMENT_MIN = 3
    const val COMMENT_MAX = 255
    private val VALUE_LIMIT = BigDecimal("999999999999.99")
    private val MULTIPLIER_LIMIT = BigDecimal("999.999")
    private val KEY = Regex("^[a-z0-9_]+\\.[a-z0-9_.]*[a-z0-9_]$")
    private val CATEGORY = Regex("^[a-z0-9_]{1,48}$")

    /** Same as `EconomyKeys.valid` in te_economy. */
    fun validKey(key: String?): Boolean = key != null && key.length <= 128 && KEY.matches(key) && ".." !in key

    fun validCategory(key: String?): Boolean = key != null && CATEGORY.matches(key)

    /** The trimmed comment, or the reason it is refused. */
    fun comment(text: String?): Result<String> {
        val trimmed = text?.trim().orEmpty().replace(Regex("\\s+"), " ")
        return when {
            trimmed.length < COMMENT_MIN -> fail(UiMessage("economy.error.comment", COMMENT_MIN))
            trimmed.length > COMMENT_MAX -> fail(UiMessage("economy.error.comment-long", COMMENT_MAX))
            else -> Result.success(trimmed)
        }
    }

    /** A base value from a form field (dot or comma), inside the range of its seed. */
    fun value(text: String?, min: BigDecimal?, max: BigDecimal?): Result<BigDecimal> {
        val value = number(text) ?: return fail(UiMessage("economy.error.number", text.orEmpty()))
        if (value.scale() > 2) return fail(UiMessage("economy.error.decimals", 2))
        if (value.abs() > VALUE_LIMIT) return fail(UiMessage("economy.error.too-large", EconomyMath.plain(VALUE_LIMIT)))
        outside(value, min, max)?.let { return fail(it) }
        return Result.success(value)
    }

    /** A multiplier inside the range of its category. */
    fun multiplier(text: String?, category: EconomyCategory): Result<BigDecimal> {
        val value = number(text) ?: return fail(UiMessage("economy.error.number", text.orEmpty()))
        if (value.scale() > 3) return fail(UiMessage("economy.error.decimals", 3))
        if (value.signum() <= 0 || value > MULTIPLIER_LIMIT) {
            return fail(UiMessage("economy.error.range", EconomyMath.plain(value), "0", EconomyMath.plain(MULTIPLIER_LIMIT)))
        }
        outside(value, category.minMultiplier, category.maxMultiplier)?.let { return fail(it) }
        return Result.success(value)
    }

    private fun number(text: String?): BigDecimal? {
        val cleaned = text?.trim()?.replace(',', '.')?.takeIf { it.matches(Regex("^-?\\d{1,15}(\\.\\d{1,6})?$")) } ?: return null
        return runCatching { BigDecimal(cleaned) }.getOrNull()?.let(EconomyMath::normal)
    }

    /**
     * Why [value] is outside [min]…[max], or `null`. A range open on one side gets its own text, so the message
     * never shows a placeholder for the missing bound.
     */
    fun outside(value: BigDecimal, min: BigDecimal?, max: BigDecimal?): UiMessage? {
        val v = EconomyMath.plain(value)
        return when {
            (min == null || value >= min) && (max == null || value <= max) -> null
            min != null && max != null -> UiMessage("economy.error.range", v, EconomyMath.plain(min), EconomyMath.plain(max))
            min != null -> UiMessage("economy.error.below", v, EconomyMath.plain(min))
            else -> UiMessage("economy.error.above", v, EconomyMath.plain(max))
        }
    }

    /**
     * A refused change: [problem] says why, in the language of the page. [stale] = the value changed since the user
     * loaded the page, so what they typed answered a state that is gone.
     */
    class Refused(val problem: UiMessage, val stale: Boolean = false) : IllegalArgumentException(problem.key)

    private fun <T> fail(message: UiMessage): Result<T> = Result.failure(Refused(message))
}
