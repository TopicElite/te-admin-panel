package de.topicelite.admin_panel.handbook

import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.entities.IcPermissions
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.WebUserPermissions
import de.topicelite.admin_panel.modules.NavigationService
import de.topicelite.admin_panel.settings.DocsSettings
import de.topicelite.admin_panel.settings.SettingsService
import org.slf4j.LoggerFactory
import org.springframework.context.MessageSource
import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Service
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KProperty1
import kotlin.reflect.full.memberProperties

/**
 * The user guide inside the panel (`/docs`). The pages are the Markdown files of the website's "User guide" tab,
 * copied from `docs/handbook/` into the JAR at `handbook/` by the build, so the panel always shows the guide of its
 * own version, without internet. German readers get `<page>.de.md`, everyone else `<page>.md`; a missing German
 * page falls back to English. Docs: `docs/contributing.md#documentation`.
 */
@Service
class HandbookService(
    private val navigationService: NavigationService,
    private val settings: SettingsService,
    private val messages: MessageSource,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val files = ConcurrentHashMap<String, String>()

    /** One page entry of the page list: [title] from the page itself, [open] = the reader may open it. */
    data class PageLink(val page: HandbookPage, val path: String, val title: String, val description: String, val open: Boolean)

    /** Pages of one group of the page list; the overview has no group. */
    data class PageGroup(val group: HandbookGroup?, val pages: List<PageLink>)

    /** A rendered page with everything the template shows around it: [toc] = its visible `##` sections. */
    data class View(
        val page: HandbookPage,
        val title: String,
        val html: String,
        val toc: List<HandbookMarkdown.HeadingInfo>,
        val groups: List<PageGroup>,
        val websiteUrl: String,
        val websitePageUrl: String,
        val administrationUrl: String,
        val developmentUrl: String,
    )

    fun reader(user: WebUser, ic: IcPermissions): HandbookReader {
        val visible = navigationService.visibleHrefs(user)
        return object : HandbookReader {
            override val p: WebUserPermissions = user.permissions
            override val admin: Boolean = user.administrator
            override val anyIcRight: Boolean = IC_RIGHTS.values.any { it.get(ic) }
            override fun nav(vararg hrefs: String): Boolean = hrefs.any { it in visible }
        }
    }

    /** Renders [page] for the reader; `null` when the reader may not open it. */
    fun view(page: HandbookPage, reader: HandbookReader, ic: IcPermissions, locale: Locale): View? {
        if (!page.mayOpen(reader)) return null
        val german = locale.language == "de"
        val website = websiteUrl()
        val context = object : HandbookContext {
            override fun mayRead(token: String): Boolean = token.split('&').all { right(it, reader, ic) }
            override fun pageLink(page: String, anchor: String): String? =
                HandbookPage.find(page)?.takeIf { it.mayOpen(reader) }?.let { pathOf(it) + anchor }

            override fun websiteLink(page: String, anchor: String): String = websitePage(website, german, page, anchor)

            override fun admonitionTitle(type: String): String =
                messages.getMessage("docs.admonition.$type", null, type, locale) ?: type
        }
        val text = markdown(page, german)
        val rendered = HandbookMarkdown.render(text, context)
        val toc = HandbookMarkdown.headings(text).filter { heading ->
            heading.level == 2 && heading.anchor != null && (heading.rights.isEmpty() || heading.rights.any(context::mayRead))
        }
        val descriptions = descriptions(german)
        val groups = HandbookPage.entries.map { entry ->
            PageLink(entry, pathOf(entry), titleOf(markdown(entry, german)) ?: entry.slug, descriptions[entry.slug].orEmpty(), entry.mayOpen(reader))
        }.groupBy { it.page.group }.map { (group, links) -> PageGroup(group, links) }
        val section = if (german) "de/" else ""
        return View(
            page = page,
            title = rendered.title,
            html = rendered.html,
            toc = toc,
            groups = groups,
            websiteUrl = website + section,
            websitePageUrl = website + section + "handbook/" + (if (page == HandbookPage.INDEX) "" else "${page.slug}/"),
            administrationUrl = website + section,
            developmentUrl = website + section + "contributing/",
        )
    }

    /**
     * Address of a page of the documentation website in the language of [locale]; [target] = page with an optional
     * anchor (`integrations#plane`). For links from other panel pages, such as the settings help ([SettingKey.docs]).
     */
    fun websiteLink(target: String, locale: Locale): String =
        websitePage(websiteUrl(), locale.language == "de", target.substringBefore('#'),
            target.substringAfter('#', "").let { if (it.isEmpty()) "" else "#$it" })

    private fun websitePage(website: String, german: Boolean, page: String, anchor: String): String =
        website + (if (german) "de/" else "") + (if (page == "index") "" else "$page/") + anchor

    fun pathOf(page: HandbookPage): String = if (page == HandbookPage.INDEX) "/docs" else "/docs/${page.slug}"

    private fun websiteUrl(): String = settings.get(DocsSettings.WEBSITE_URL).trim().let { if (it.endsWith("/")) it else "$it/" }

    private fun markdown(page: HandbookPage, german: Boolean): String {
        val name = if (german) "${page.slug}.de.md" else "${page.slug}.md"
        return files.computeIfAbsent(name) { load(it) } .ifEmpty { if (german) markdown(page, false) else "" }
    }

    private fun load(name: String): String {
        val resource = ClassPathResource("handbook/$name")
        if (!resource.exists()) {
            log.warn("Page of the user guide missing in the build: handbook/{}", name)
            return ""
        }
        return resource.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /** The one-line descriptions of the pages, from the "areas" table of the overview page. */
    private fun descriptions(german: Boolean): Map<String, String> =
        AREA_ROW.findAll(markdown(HandbookPage.INDEX, german)).associate { it.groupValues[1] to it.groupValues[2].trim() }

    private fun titleOf(markdown: String): String? =
        markdown.lineSequence().firstOrNull { it.startsWith("# ") }?.removePrefix("# ")?.trim()

    private fun right(token: String, reader: HandbookReader, ic: IcPermissions): Boolean = when {
        token == "admin" -> reader.admin
        token.startsWith("ic:") -> IC_RIGHTS[token.removePrefix("ic:")]?.get(ic) ?: false
        else -> reader.p.has(token)
    }

    companion object {
        private val AREA_ROW = Regex("""(?m)^\|\s*\[[^\]]*]\(([a-z-]+)\.md\)\s*\|([^|]*)\|""")

        /**
         * Keys a `data-rights` token may name: every panel right, core column or right of a script module
         * (checked against the pages in `HandbookPagesTest`).
         */
        val PANEL_RIGHTS: Set<String> get() = ModuleRegistry.permissions.map { it.key }.toSet()
        val IC_RIGHTS: Map<String, KProperty1<IcPermissions, Boolean>> = booleans(IcPermissions::class.memberProperties)

        @Suppress("UNCHECKED_CAST")
        private fun <T> booleans(properties: Collection<KProperty1<T, *>>): Map<String, KProperty1<T, Boolean>> =
            properties.filter { it.returnType.classifier == Boolean::class && it.name.startsWith("can") }
                .associate { it.name to it as KProperty1<T, Boolean> }
    }
}
