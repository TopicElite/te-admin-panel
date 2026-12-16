package de.topicelite.admin_panel.utils

/**
 * Row offsets for page numbers from the request. `page * size` in `Int` wraps around for large page numbers
 * (a negative offset makes the SQL fail, a wrapped one shows the wrong rows); here the product is computed
 * in `Long` and capped.
 */
object Paging {

    /** First row of [page] (0-based) with [size] rows per page; negative values count as 0, at most `Int.MAX_VALUE`. */
    fun offset(page: Int, size: Int): Int {
        val rows = Math.multiplyExact(page.coerceAtLeast(0).toLong(), size.coerceAtLeast(0).toLong())
        return rows.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    /** End of a page in a list of [total] elements: `min(start + size, total)` without wrapping. */
    fun end(start: Int, size: Int, total: Int): Int =
        Math.addExact(start.coerceAtLeast(0).toLong(), size.coerceAtLeast(0).toLong()).coerceAtMost(total.toLong()).toInt()
}
