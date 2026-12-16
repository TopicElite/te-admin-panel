package de.topicelite.admin_panel.discord.services

import kotlin.test.Test
import kotlin.test.assertEquals

class TicketUploadPlanTest {

    @Test
    fun `takes what fits each limit and the remaining budget, in order`() {
        val split = TicketUploadPlan.withinBudget(listOf(5L, 20L, 4L, 3L), { it }, maxEach = 10, budget = 10)
        assertEquals(listOf(5L, 4L), split.fitting)
        assertEquals(listOf(20L, 3L), split.rejected)
        assertEquals(1L, split.remaining)
    }

    @Test
    fun `chunks by file count and by total size`() {
        val chunks = TicketUploadPlan.chunk(listOf(4L, 4L, 4L, 1L, 1L, 1L), { it }, maxFiles = 2, maxBytes = 8)
        assertEquals(listOf(listOf(4L, 4L), listOf(4L, 1L), listOf(1L, 1L)), chunks)
    }

    @Test
    fun `nothing to chunk gives no messages`() {
        assertEquals(emptyList(), TicketUploadPlan.chunk(emptyList<Long>(), { it }, maxFiles = 10, maxBytes = 8))
    }

    @Test
    fun `numbers parts only when there are several`() {
        assertEquals("", TicketUploadPlan.partSuffix(0, 1))
        assertEquals(" (2/3)", TicketUploadPlan.partSuffix(1, 3))
    }
}
