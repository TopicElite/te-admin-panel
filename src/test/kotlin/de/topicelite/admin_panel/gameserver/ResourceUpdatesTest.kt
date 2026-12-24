package de.topicelite.admin_panel.gameserver

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The fields `updates` and `resources[].bridgeMin/compatible` of te_bridge's health answer. */
class ResourceUpdatesTest {

    @Test
    fun `a bridge without the field reports nothing`() {
        assertNull(ResourceUpdates.fromHealth(null))
        assertNull(ResourceUpdates.fromHealth("broken"))
        assertEquals(emptyList(), ResourceUpdates.fromHealth(emptyList<Any>()))
    }

    @Test
    fun `updates are read with release link and minimum bridge`() {
        val list = ResourceUpdates.fromHealth(
            listOf(
                mapOf(
                    "name" to "te_jobs", "running" to "1.0.0", "latest" to "1.1.0",
                    "url" to "https://github.com/TopicElite/te-admin-panel/releases/tag/v1.1.0", "bridgeMin" to "1.1.0",
                ),
            ),
        )
        assertEquals(
            listOf(ResourceUpdate("te_jobs", "1.0.0", "1.1.0", "https://github.com/TopicElite/te-admin-panel/releases/tag/v1.1.0", "1.1.0")),
            list,
        )
        assertEquals(list, ResourceUpdates.read(ResourceUpdates.write(list)))
    }

    @Test
    fun `broken rows and foreign links are dropped`() {
        val list = ResourceUpdates.fromHealth(
            listOf(
                mapOf("name" to "bad name;", "running" to "1.0.0", "latest" to "1.1.0"),
                mapOf("name" to "te_world", "latest" to "1.1.0"),
                mapOf("name" to "te_staff", "running" to "1.0.0", "latest" to "1.1.0", "url" to "javascript:alert(1)"),
                mapOf("name" to "te_bridge", "running" to "1.0.0", "latest" to "1.1.0", "url" to "https://evil.example/github.com"),
                "not a row",
            ),
        )
        assertEquals(listOf("te_staff", "te_bridge"), list!!.map { it.name })
        assertEquals(listOf(null, null), list.map { it.url })
    }

    @Test
    fun `running resources keep their stored form without the new fields`() {
        val old = RunningResources.fromHealth(listOf(mapOf("name" to "te_jobs", "version" to "1.0.0")))
        assertEquals("""[{"name":"te_jobs","version":"1.0.0"}]""", RunningResources.write(old))

        val checked = RunningResources.fromHealth(
            listOf(mapOf("name" to "te_jobs", "version" to "1.0.0", "bridgeMin" to "1.1.0", "compatible" to false)),
        )
        assertEquals(RunningResource("te_jobs", "1.0.0", "1.1.0", false), checked!!.single())
        assertEquals(checked, RunningResources.read(RunningResources.write(checked)))
    }

    @Test
    fun `the folder of a resource is kept only as a plain relative path`() {
        val list = RunningResources.fromHealth(
            listOf(
                mapOf("name" to "te_garage", "folder" to "[te]/te_garage"),
                mapOf("name" to "evil", "folder" to "../../etc"),
                mapOf("name" to "abs", "folder" to "C:/x"),
                mapOf("name" to "old"),
            ),
        )!!.associate { it.name to it.folder }
        assertEquals(mapOf("te_garage" to "[te]/te_garage", "evil" to null, "abs" to null, "old" to null), list)
    }
}
