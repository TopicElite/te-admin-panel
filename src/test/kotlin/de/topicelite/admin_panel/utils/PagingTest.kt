package de.topicelite.admin_panel.utils

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class PagingTest {

    @Test
    fun `ordinary pages`() {
        assertEquals(0, Paging.offset(0, 50))
        assertEquals(150, Paging.offset(3, 50))
        assertEquals(20, Paging.end(10, 10, 25))
        assertEquals(25, Paging.end(20, 10, 25))
    }

    @Test
    fun `huge page numbers do not wrap around`() {
        assertEquals(Int.MAX_VALUE, Paging.offset(Int.MAX_VALUE, 50))
        assertEquals(Int.MAX_VALUE, Paging.offset(50_000_000, 50))
        assertEquals(25, Paging.end(Int.MAX_VALUE, Int.MAX_VALUE, 25))
    }

    @Test
    fun `negative values count as zero`() {
        assertEquals(0, Paging.offset(-1, 50))
        assertEquals(0, Paging.offset(Int.MIN_VALUE, 50))
        assertEquals(0, Paging.offset(3, -50))
        assertEquals(0, Paging.end(-5, -5, 25))
    }
}
