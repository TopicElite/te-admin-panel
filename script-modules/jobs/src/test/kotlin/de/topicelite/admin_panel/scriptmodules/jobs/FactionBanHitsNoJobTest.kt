package de.topicelite.admin_panel.scriptmodules.jobs

import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FactionBanHitsNoJobTest {
    private val on = JobRules()

    @Test
    fun `ban on and every job legal - the ban keeps nobody out`() {
        assertTrue(factionBanHitsNoJob(on, listOf(JobType.LEGAL, JobType.LEGAL)))
    }

    @Test
    fun `one job of a banned type - no hint`() {
        assertFalse(factionBanHitsNoJob(on, listOf(JobType.LEGAL, JobType.STATE)))
        assertFalse(factionBanHitsNoJob(on.copy(factionBanTypes = setOf(JobType.CRIME)), listOf(JobType.CRIME)))
    }

    @Test
    fun `ban off, no types or no jobs - no hint`() {
        assertFalse(factionBanHitsNoJob(on.copy(factionBanEnabled = false), listOf(JobType.LEGAL)))
        assertFalse(factionBanHitsNoJob(on.copy(factionBanTypes = emptySet()), listOf(JobType.LEGAL)))
        assertFalse(factionBanHitsNoJob(on, emptyList()))
    }

    @Test
    fun `only the configured types count`() {
        assertTrue(factionBanHitsNoJob(on.copy(factionBanTypes = setOf(JobType.CRIME)), listOf(JobType.STATE, JobType.LEGAL)))
    }
}
