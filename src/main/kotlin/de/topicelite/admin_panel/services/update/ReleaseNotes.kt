package de.topicelite.admin_panel.services.update

import de.topicelite.admin_panel.i18n.PanelLanguage
import org.springframework.core.io.Resource
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.stereotype.Component

/** The notes of one release in one language: the `# ` heading is the title, the rest the body (changelog Markdown). */
data class ReleaseNote(val version: SemanticVersion, val language: PanelLanguage, val title: String, val body: String)

/**
 * The release notes that ship with the panel: `release-notes/<version>.md` (English, required) and
 * `release-notes/<version>.<language>.md` (optional translations) on the classpath. The same English file is the
 * body of the GitHub release (`release.yml`), so the panel shows exactly what the release page says.
 */
fun interface ReleaseNoteSource {
    fun all(): List<ReleaseNote>
}

@Component
class BundledReleaseNotes : ReleaseNoteSource {

    override fun all(): List<ReleaseNote> =
        PathMatchingResourcePatternResolver(javaClass.classLoader)
            .getResources("classpath*:$FOLDER/*.md")
            .mapNotNull { parse(it) }

    private fun parse(resource: Resource): ReleaseNote? {
        val name = resource.filename ?: return null
        return ReleaseNoteFiles.parse(name, resource.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
    }

    companion object {
        const val FOLDER = "release-notes"
    }
}

/** File name and content rules of the release notes, shared by the panel and its tests. */
object ReleaseNoteFiles {

    /** `1.0.1.md` → English, `1.0.1.de.md` → German; anything else (a README, an unknown language) is no note. */
    fun parse(fileName: String, content: String): ReleaseNote? {
        val stem = fileName.removeSuffix(".md").takeIf { it != fileName } ?: return null
        val language = PanelLanguage.entries.firstOrNull { it != PanelLanguage.ENGLISH && stem.endsWith(".${it.tag}") }
        val versionText = if (language == null) stem else stem.removeSuffix(".${language.tag}")
        val version = SemanticVersion.parse(versionText)?.takeIf { !versionText.startsWith('v') && !versionText.startsWith('V') }
            ?: return null
        val lines = content.replace("\r\n", "\n").lines().dropWhile { it.isBlank() }
        val heading = lines.firstOrNull()?.takeIf { it.startsWith("# ") }?.removePrefix("# ")?.trim()
        val body = (if (heading != null) lines.drop(1) else lines).joinToString("\n").trim()
        return ReleaseNote(version, language ?: PanelLanguage.ENGLISH, heading?.takeIf { it.isNotEmpty() } ?: version.toString(), body)
    }
}
