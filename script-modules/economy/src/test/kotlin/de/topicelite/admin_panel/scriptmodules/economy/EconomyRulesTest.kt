package de.topicelite.admin_panel.scriptmodules.economy

import de.topicelite.admin_panel.i18n.UiMessage
import java.math.BigDecimal
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Checks of a change, the effective price and the rollback targets, without a database. */
class EconomyRulesTest {
    private fun d(v: String) = BigDecimal(v)

    private fun problem(result: Result<*>): String = (result.exceptionOrNull() as EconomyRules.Refused).problem.key

    private val category = EconomyCategory("workshop", "workshop", d("1.000"), d("0.100"), d("5.000"), 1)

    @Test
    fun `a comment is required, trimmed and limited`() {
        assertEquals("economy.error.comment", problem(EconomyRules.comment(null)))
        assertEquals("economy.error.comment", problem(EconomyRules.comment("  ab ")))
        assertEquals("economy.error.comment-long", problem(EconomyRules.comment("x".repeat(256))))
        assertEquals("cheaper repairs", EconomyRules.comment("  cheaper \n repairs ").getOrThrow())
    }

    @Test
    fun `a value must be a number inside the range of its seed`() {
        assertEquals(d("1500"), EconomyRules.value("1500", d("0"), d("5000")).getOrThrow())
        assertEquals(d("12.5"), EconomyRules.value("12,50", null, null).getOrThrow())
        assertEquals("economy.error.range", problem(EconomyRules.value("5001", d("0"), d("5000"))))
        assertEquals("economy.error.below", problem(EconomyRules.value("-1", d("0"), null)))
        assertEquals("economy.error.above", problem(EconomyRules.value("11", null, d("10"))))
        assertEquals("economy.error.number", problem(EconomyRules.value("abc", null, null)))
        assertEquals("economy.error.number", problem(EconomyRules.value("1e5", null, null)))
        assertEquals("economy.error.decimals", problem(EconomyRules.value("1.234", null, null)))
        assertEquals("economy.error.too-large", problem(EconomyRules.value("9999999999999", null, null)))
    }

    @Test
    fun `a multiplier must stay inside the range of its category`() {
        assertEquals(d("1.25"), EconomyRules.multiplier("1.25", category).getOrThrow())
        assertEquals("economy.error.range", problem(EconomyRules.multiplier("6", category)))
        assertEquals("economy.error.range", problem(EconomyRules.multiplier("0", category)))
        assertEquals("economy.error.decimals", problem(EconomyRules.multiplier("1.2345", category)))
    }

    @Test
    fun `keys and categories follow te_economy`() {
        assertTrue(EconomyRules.validKey("workshop.repair.engine"))
        assertFalse(EconomyRules.validKey("workshop..engine"))
        assertFalse(EconomyRules.validKey("Workshop.repair"))
        assertFalse(EconomyRules.validKey("repair"))
        assertTrue(EconomyRules.validCategory("te_banking"))
        assertFalse(EconomyRules.validCategory("te-banking"))
    }

    @Test
    fun `the effective price scales money units, clamps and rounds like te_economy`() {
        assertEquals(d("1500"), EconomyMath.effective(d("1000"), "usd", d("1.5"), null, null))
        assertEquals(d("1200"), EconomyMath.effective(d("1000"), "usd", d("1.5"), null, d("1200")))
        assertEquals(d("2.47"), EconomyMath.effective(d("1.645"), "usd_km", d("1.5"), null, null))
        assertEquals(d("35"), EconomyMath.effective(d("35"), "pct", d("2"), null, null))
        assertEquals("1500", EconomyMath.plain(d("1500.00")))
        assertEquals("0.35", EconomyMath.plain(d("0.350")))
    }

    @Test
    fun `a rollback restores the value each key had at the target revision`() {
        val after = listOf(
            EconomyRecordedChange(4, EconomyChange.price("workshop.repair", d("100"), d("150"))),
            EconomyRecordedChange(5, EconomyChange.multiplier("workshop", d("1"), d("2"))),
            EconomyRecordedChange(6, EconomyChange.price("workshop.repair", d("150"), d("200"))),
            EconomyRecordedChange(6, EconomyChange.price("fee.impound", null, d("500"))),
        )
        val targets = EconomyRevisions.targets(3, 6, setOf(4, 5, 6), after)!!
        assertEquals(
            listOf(
                EconomyTarget(EconomyChange.Kind.PRICE, "workshop.repair", d("100")),
                EconomyTarget(EconomyChange.Kind.MULTIPLIER, "workshop", d("1")),
                EconomyTarget(EconomyChange.Kind.PRICE, "fee.impound", null),
            ),
            targets,
        )
    }

    @Test
    fun `a rollback is refused across a gap in the history or to the current revision`() {
        assertNull(EconomyRevisions.targets(3, 6, setOf(4, 6), emptyList()))
        assertNull(EconomyRevisions.targets(6, 6, setOf(6), emptyList()))
        assertNull(EconomyRevisions.targets(-1, 6, (0..6).toSet(), emptyList()))
        assertEquals(emptyList(), EconomyRevisions.targets(5, 6, setOf(6), emptyList()))
    }

    @Test
    fun `an open range is named by the bound it has, never with a placeholder`() {
        val below = EconomyRules.outside(d("-1"), d("0"), null)!!
        assertEquals("economy.error.below", below.key)
        assertEquals(listOf("-1", "0"), below.args)
        assertNull(EconomyRules.outside(d("5"), null, null))
        assertEquals(UiMessage("economy.range.from", "0"), EconomyNumbers.range(d("0"), null, "count", Locale.ENGLISH))
        assertEquals(UiMessage("economy.range.up-to", "10"), EconomyNumbers.range(null, d("10"), "pct", Locale.ENGLISH))
        assertEquals(UiMessage("economy.range.none"), EconomyNumbers.range(null, null, "usd", Locale.ENGLISH))
        assertEquals(UiMessage("economy.range.between", "0.00", "5,000.00"), EconomyNumbers.range(d("0"), d("5000"), "usd", Locale.ENGLISH))
    }

    @Test
    fun `money shows two decimals with grouping in the reader's language, other numbers without needless zeros`() {
        assertEquals("1,250.50", EconomyNumbers.format(d("1250.5"), "usd", Locale.ENGLISH))
        assertEquals("1.250,50", EconomyNumbers.format(d("1250.5"), "usd_km", Locale.GERMAN))
        assertEquals("0,35", EconomyNumbers.format(d("0.350"), "ratio", Locale.GERMAN))
        assertEquals("1,500", EconomyNumbers.format(d("1500"), "count", Locale.ENGLISH))
        assertEquals("1.25", EconomyNumbers.format(d("1.250"), null, Locale.ENGLISH))
    }

    @Test
    fun `a rollback target past the current revision does not exist, the current one is no target`() {
        assertEquals("economy.error.no-revision", EconomyRevisions.unreachable(99, 6)?.key)
        assertEquals("economy.error.no-revision", EconomyRevisions.unreachable(-1, 6)?.key)
        assertEquals("economy.error.already-current", EconomyRevisions.unreachable(6, 6)?.key)
        assertNull(EconomyRevisions.unreachable(0, 6))
        assertNull(EconomyRevisions.unreachable(5, 6))
    }

    @Test
    fun `the filter combines category, resource, text and own price`() {
        val seed = EconomySeed("workshop.repair", "workshop", "Repair", d("100"), "usd", d("0"), null, "te_mechanic", null)
        val own = EconomyEntry("workshop.repair", null, seed, category)
        assertTrue(EconomyFilter.of("workshop", "te_mechanic", "repa", "seed").matches(own))
        assertFalse(EconomyFilter.of(null, null, null, "own").matches(own))
        assertFalse(EconomyFilter.of("fee", null, null, null).matches(own))
        assertEquals("all", EconomyFilter.of(null, null, null, "bogus").show)
    }
}
