package de.topicelite.admin_panel.handbook

import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.Heading
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.AttributeProvider
import org.commonmark.renderer.html.HtmlRenderer
import org.springframework.web.util.HtmlUtils
import java.util.IdentityHashMap

/**
 * Renders a page of the user guide (the Markdown files in `docs/handbook/`) to HTML for the panel. The same files build the
 * documentation website with MkDocs Material, so this understands exactly the subset the guide uses
 * (`docs/contributing.md` → "Documentation"):
 *
 * - CommonMark with GFM tables. Raw HTML is escaped, link targets are sanitized: nothing in a page can
 *   bring markup or a script into the panel.
 * - Headings with attributes in the attr_list form `## Title { #anchor data-rights="canA canB" }`. The
 *   anchor becomes the `id`; `data-rights` hides the section (up to the next heading of the same or a
 *   higher level) from people who hold none of the rights ([HandbookContext.mayRead]).
 * - Admonitions `!!! warning "Title"` with an indented body, as `<div class="admonition warning">`.
 * - Links: `page.md#anchor` to another page of the guide, `../page.md` to the website, `#anchor` within the
 *   page, `http(s)://` outside. [HandbookContext.pageLink] and [HandbookContext.websiteLink] decide where they
 *   point; a link they refuse keeps only its text.
 *
 * Pure: no Spring, no I/O. Tested in `HandbookMarkdownTest`.
 */
object HandbookMarkdown {

    private val extensions = listOf(TablesExtension.create())
    private val parser: Parser = Parser.builder().extensions(extensions).build()

    private val HEADING = Regex("""^(#{1,6})\s+(.*?)\s*$""")
    private val ATTRIBUTES = Regex("""\s*\{\s*([^{}]*)\}\s*$""")
    private val ANCHOR = Regex("""(?:^|\s)#([A-Za-z0-9_-]+)""")
    private val RIGHTS = Regex("""data-rights\s*=\s*"([^"]*)"""")
    private val FENCE = Regex("""^\s*(```|~~~)""")
    private val ADMONITION = Regex("""^!!!\s+([a-z]+)(?:\s+"([^"]*)")?\s*$""")
    private val ADMONITION_TYPES = setOf("note", "tip", "warning", "danger")

    /** Title (`# …`) and the rendered body of one page. */
    data class Page(val title: String, val html: String)

    /** A heading of a page, as the panel's table of contents needs it. */
    data class HeadingInfo(val level: Int, val text: String, val anchor: String?, val rights: List<String>)

    fun render(markdown: String, context: HandbookContext): Page {
        val lines = markdown.replace("\r\n", "\n").lines()
        val titleIndex = lines.indexOfFirst { it.startsWith("# ") }
        val title = if (titleIndex >= 0) lines[titleIndex].removePrefix("# ").trim() else ""
        val body = lines.filterIndexed { index, _ -> index != titleIndex }

        val anchors = ArrayDeque<String?>()
        val visible = filterSections(body, context, anchors)
        val html = StringBuilder()
        for (segment in segments(visible)) {
            when (segment) {
                is Segment.Text -> html.append(renderBlock(segment.markdown, context, anchors))
                is Segment.Admonition -> {
                    val type = segment.type.takeIf { it in ADMONITION_TYPES } ?: "note"
                    val heading = segment.title ?: context.admonitionTitle(type)
                    html.append("<div class=\"admonition ").append(type).append("\">")
                    if (heading.isNotBlank()) {
                        html.append("<p class=\"admonition-title\">").append(HtmlUtils.htmlEscape(heading)).append("</p>")
                    }
                    html.append(renderBlock(segment.markdown, context, null))
                    html.append("</div>\n")
                }
            }
        }
        return Page(title, html.toString())
    }

    /** All headings below the title with anchor and rights, in order. */
    fun headings(markdown: String): List<HeadingInfo> {
        val result = mutableListOf<HeadingInfo>()
        var inFence = false
        for (line in markdown.replace("\r\n", "\n").lines()) {
            if (FENCE.containsMatchIn(line)) inFence = !inFence
            if (inFence) continue
            val match = HEADING.matchEntire(line) ?: continue
            val level = match.groupValues[1].length
            if (level == 1) continue
            val (text, anchor, rights) = splitAttributes(match.groupValues[2])
            result += HeadingInfo(level, text, anchor, rights)
        }
        return result
    }

    /** Link targets of a page as written, for the checks in the tests. */
    fun links(markdown: String): List<String> {
        val document = parser.parse(markdown.replace(ADMONITION_LINE_PREFIX, ""))
        val result = mutableListOf<String>()
        document.accept(object : AbstractVisitor() {
            override fun visit(link: Link) {
                result += link.destination
                visitChildren(link)
            }
        })
        return result
    }

    private val ADMONITION_LINE_PREFIX = Regex("""(?m)^ {4}""")

    // ── Sections and rights ────────────────────────────────────────────────────────────────────

    /**
     * Drops the sections the reader may not see and strips the attributes from the headings that stay.
     * Their anchors go into [anchors] in order, for the renderer of the top-level text.
     */
    private fun filterSections(lines: List<String>, context: HandbookContext, anchors: ArrayDeque<String?>): List<String> {
        val result = mutableListOf<String>()
        var hiddenBelow = Int.MAX_VALUE // a hidden section lasts until a heading of this level or higher
        var inFence = false
        for (line in lines) {
            if (FENCE.containsMatchIn(line)) inFence = !inFence
            val match = if (inFence) null else HEADING.matchEntire(line)
            if (match != null) {
                val level = match.groupValues[1].length
                if (level <= hiddenBelow) hiddenBelow = Int.MAX_VALUE
                if (hiddenBelow != Int.MAX_VALUE) continue
                val (text, anchor, rights) = splitAttributes(match.groupValues[2])
                if (rights.isNotEmpty() && rights.none(context::mayRead)) {
                    hiddenBelow = level
                    continue
                }
                anchors.addLast(anchor)
                result += "${match.groupValues[1]} $text"
                continue
            }
            if (hiddenBelow == Int.MAX_VALUE) result += line
        }
        return result
    }

    private fun splitAttributes(heading: String): Triple<String, String?, List<String>> {
        val match = ATTRIBUTES.find(heading) ?: return Triple(heading, null, emptyList())
        val attributes = match.groupValues[1]
        val anchor = ANCHOR.find(attributes)?.groupValues?.get(1)
        val rights = RIGHTS.find(attributes)?.groupValues?.get(1)?.split(' ')?.filter { it.isNotBlank() } ?: emptyList()
        return Triple(heading.substring(0, match.range.first).trimEnd(), anchor, rights)
    }

    // ── Admonitions ────────────────────────────────────────────────────────────────────────────

    private sealed interface Segment {
        data class Text(val markdown: String) : Segment
        data class Admonition(val type: String, val title: String?, val markdown: String) : Segment
    }

    private fun segments(lines: List<String>): List<Segment> {
        val result = mutableListOf<Segment>()
        val text = mutableListOf<String>()
        var index = 0
        var inFence = false
        while (index < lines.size) {
            val line = lines[index]
            if (FENCE.containsMatchIn(line)) inFence = !inFence
            val start = if (inFence) null else ADMONITION.matchEntire(line)
            if (start == null) {
                text += line
                index++
                continue
            }
            if (text.isNotEmpty()) result += Segment.Text(text.joinToString("\n")).also { text.clear() }
            val body = mutableListOf<String>()
            index++
            while (index < lines.size && (lines[index].isBlank() || lines[index].startsWith("    "))) {
                body += lines[index].removePrefix("    ")
                index++
            }
            result += Segment.Admonition(start.groupValues[1], start.groupValues[2].ifEmpty { null }, body.joinToString("\n"))
        }
        if (text.isNotEmpty()) result += Segment.Text(text.joinToString("\n"))
        return result
    }

    // ── CommonMark ─────────────────────────────────────────────────────────────────────────────

    private fun renderBlock(markdown: String, context: HandbookContext, anchors: ArrayDeque<String?>?): String {
        val document = parser.parse(markdown)
        rewriteLinks(document, context)

        val ids = IdentityHashMap<Node, String>()
        if (anchors != null) {
            document.accept(object : AbstractVisitor() {
                override fun visit(heading: Heading) {
                    anchors.removeFirstOrNull()?.let { ids[heading] = it }
                }
            })
        }
        val renderer = HtmlRenderer.builder()
            .extensions(extensions)
            .escapeHtml(true)
            .sanitizeUrls(true)
            .attributeProviderFactory {
                AttributeProvider { node, _, attributes ->
                    ids[node]?.let { attributes["id"] = it }
                    if (node is TableBlock) attributes["class"] = "handbook-table"
                    if (node is Link && node.destination.startsWith("http")) {
                        attributes["rel"] = "noopener noreferrer"
                        attributes["target"] = "_blank"
                    }
                }
            }
            .build()
        return renderer.render(document)
    }

    private fun rewriteLinks(document: Node, context: HandbookContext) {
        val links = mutableListOf<Link>()
        document.accept(object : AbstractVisitor() {
            override fun visit(link: Link) {
                links += link
                visitChildren(link)
            }
        })
        for (link in links) {
            val target = resolve(link.destination, context)
            if (target != null) {
                link.destination = target
            } else {
                unwrap(link)
            }
        }
    }

    private fun resolve(destination: String, context: HandbookContext): String? {
        val hash = destination.indexOf('#')
        val path = if (hash >= 0) destination.substring(0, hash) else destination
        val anchor = if (hash >= 0) destination.substring(hash) else ""
        return when {
            path.isEmpty() -> anchor.takeIf { it.length > 1 }
            destination.startsWith("https://") || destination.startsWith("http://") -> destination
            path.startsWith("../") -> context.websiteLink(pageName(path.removePrefix("../")) ?: return null, anchor)
            '/' in path || ':' in path -> null
            else -> context.pageLink(pageName(path) ?: return null, anchor)
        }
    }

    /** `players.de.md` → `players`; anything that is not a Markdown page → `null`. */
    private fun pageName(path: String): String? {
        if (!path.endsWith(".md") || '/' in path) return null
        return path.removeSuffix(".md").removeSuffix(".de")
    }

    private fun unwrap(link: Link) {
        var child = link.firstChild
        while (child != null) {
            val next = child.next
            link.insertBefore(child)
            child = next
        }
        link.unlink()
    }
}

/** What the renderer asks about the reader and the panel. */
interface HandbookContext {
    /** One token of `data-rights`: a panel right, `admin`, `ic:<right>`, or several joined by `&`. */
    fun mayRead(token: String): Boolean

    /** Address of another page of the guide in the panel, or `null` when the reader may not open it. */
    fun pageLink(page: String, anchor: String): String?

    /** Address of a page of the documentation website (`index`, `servers`, …). */
    fun websiteLink(page: String, anchor: String): String?

    /** Heading of an admonition without its own title. */
    fun admonitionTitle(type: String): String
}
