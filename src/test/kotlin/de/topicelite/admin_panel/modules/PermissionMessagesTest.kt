package de.topicelite.admin_panel.modules

import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.i18n.PanelMessageSource
import de.topicelite.admin_panel.models.IcPermissionCatalog
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Every core right, section and group of the rights pages has its name in both languages
 * (`i18n/team.properties`, `team_de.properties`). A script module brings the names of its rights in its own
 * files (`i18n/<module>*.properties`); once it names one right, every right, section and group of it needs a
 * name in every language. Modules without any name yet fall back to their German labels.
 */
class PermissionMessagesTest {

    private val source = PanelMessageSource()

    @Test
    fun `core rights, sections and groups have names in every language`() {
        val keys = buildList {
            PanelPermissions.core.forEach { add(it.labelKey) }
            PanelPermissions.sections(PanelPermissions.core).forEach { section ->
                add(section.titleMessage.key)
                section.groups.mapNotNull { it.titleMessage }.forEach { add(it.key) }
            }
            IcPermissionCatalog.sections.forEach { section ->
                add(section.titleKey)
                section.groups.forEach { group -> group.titleKey?.let(::add); group.items.forEach { add(it.labelKey) } }
            }
        }
        val missing = PanelLanguage.entries.flatMap { language ->
            keys.filter { source.getMessage(it, null, null, language.locale) == null }.map { "${language.tag}: $it" }
        }
        assertEquals(emptyList(), missing)
    }

    @Test
    fun `script modules that name their rights name all of them, with sections and groups`() {
        val named = ModuleRegistry.scriptModules.filter { module ->
            module.permissions.any { source.getMessage(it.labelKey, null, null, PanelLanguage.ENGLISH.locale) != null }
        }
        val keys = named.flatMap { module ->
            buildList {
                module.permissions.forEach { add(it.labelKey) }
                PanelPermissions.sections(module.permissions).forEach { section ->
                    add(section.titleMessage.key)
                    section.groups.mapNotNull { it.titleMessage }.forEach { add(it.key) }
                }
            }
        }
        val missing = PanelLanguage.entries.flatMap { language ->
            keys.filter { source.getMessage(it, null, null, language.locale) == null }.map { "${language.tag}: $it" }
        }
        assertEquals(emptyList(), missing.distinct())
    }

    @Test
    fun `slugs are plain`() {
        assertEquals("fivem-daten", PanelPermissions.slug("FiveM Daten"))
        assertEquals("items-shops-crafting", PanelPermissions.slug("Items, Shops, Crafting"))
        assertEquals("aktivitaeten", PanelPermissions.slug("Aktivitäten"))
    }
}
