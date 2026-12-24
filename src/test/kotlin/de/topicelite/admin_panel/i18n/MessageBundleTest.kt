package de.topicelite.admin_panel.i18n

import de.topicelite.admin_panel.modules.ModuleRegistry
import de.topicelite.admin_panel.driver.controllers.SettingsTabs
import de.topicelite.admin_panel.modules.PanelModules
import de.topicelite.admin_panel.settings.SettingType
import de.topicelite.admin_panel.settings.SettingsRegistry
import de.topicelite.admin_panel.sso.LoginError
import de.topicelite.admin_panel.branding.BrandingImage
import de.topicelite.admin_panel.dataimport.ImportEntityKind
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.type.filter.AssignableTypeFilter
import java.io.File
import java.text.MessageFormat
import java.util.Properties
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The message files stay complete (`docs/development.md#texts-and-languages`): German has exactly the keys of English, and every
 * key the panel uses exists — literal ones in templates, scripts and Kotlin, and the ones the registers derive
 * (settings, modules, navigation, enums that implement [Translatable]). Script modules bring their own files
 * (`i18n/<module>.properties` + `_de`, [ModuleMessages]); they count together with the core files.
 */
class MessageBundleTest {

    private val moduleFiles: List<String> = ModuleMessages.basenames().map { it.removePrefix("classpath:") }
    private val english = load("messages.properties") + moduleFiles.flatMap { load("$it.properties").entries }.associate { it.key to it.value }
    private val german = load("messages_de.properties") + moduleFiles.flatMap { load("${it}_de.properties").entries }.associate { it.key to it.value }

    @Test
    fun `german and english have the same keys`() {
        assertEquals(emptyList(), (english.keys - german.keys).sorted(), "Missing in messages_de.properties")
        assertEquals(emptyList(), (german.keys - english.keys).sorted(), "Missing in messages.properties (English)")
    }

    @Test
    fun `module files have both languages, the same keys, and no key of the core or another module`() {
        val core = load("messages.properties").keys
        val seen = mutableMapOf<String, String>()
        val problems = moduleFiles.flatMap { name ->
            val en = load("$name.properties").keys
            val de = loadOrEmpty("${name}_de.properties").keys
            buildList {
                (en - de).forEach { add("$name: $it missing in German") }
                (de - en).forEach { add("$name: $it missing in English") }
                (en intersect core).forEach { add("$name: $it is a core key") }
                en.forEach { key -> seen.put(key, name)?.let { other -> add("$name: $key also in $other") } }
            }
        }
        assertEquals(emptyList(), problems.sorted())
    }

    @Test
    fun `english texts have no german quotation marks and templates none around a value`() {
        assertEquals(emptyList(), english.filterValues { '„' in it }.keys.sorted())
        // Between a th: attribute and its text: such a mark shows in every language, unlike the sample text of an element.
        val inExpression = Regex("th:[a-z-]+=\"[^\"]*„")
        val roots = listOf(File("src/main/resources/templates")) +
            File("script-modules").listFiles().orEmpty().map { File(it, "src/main/resources/templates") }
        val templates = roots.filter { it.isDirectory }.flatMap { root -> root.walk().filter { it.extension == "html" } }
        assertTrue(templates.isNotEmpty())
        assertEquals(emptyList(), templates.filter { inExpression.containsMatchIn(it.readText()) }.map { it.path })
    }

    @Test
    fun `the english override file stays empty`() {
        assertEquals(emptySet(), load("messages_en.properties").keys, "English belongs into messages.properties")
    }

    @Test
    fun `every key in templates, scripts and kotlin exists`() {
        val missing = literalKeys().filterKeys { it !in english || it !in german }.map { (key, files) -> "$key (${files.first()})" }
        assertEquals(emptyList(), missing.sorted())
    }

    @Test
    fun `scripts only use keys the browser gets`() {
        val wrong = scriptKeys().filterNot { it.startsWith(PanelMessageSource.SCRIPT_PREFIX) }
        assertEquals(emptyList(), wrong, "TEI18n.t only knows keys starting with ${PanelMessageSource.SCRIPT_PREFIX}")
    }

    @Test
    fun `every key derived from the registers exists`() {
        val keys = buildList {
            SettingsRegistry.all.forEach { setting ->
                add(setting.labelKey)
                (setting.type as? SettingType.Choice)?.let { choice -> choice.options.forEach { add(choice.optionKey(it)) } }
            }
            ModuleRegistry.modules.forEach { module -> add(module.labelKey); addAll(module.navigation.map { it.labelKey }) }
            add("nav.settings")
            listOf(SettingsTabs.GUIDE, SettingsTabs.SERVERS, SettingsTabs.INTEGRATIONS, SettingsTabs.MODULES, SettingsTabs.LOG)
                .forEach { add(SettingsTabs.Tab(it).labelKey) }
            LoginError.entries.forEach { add(it.messageKey) }
            BrandingImage.entries.forEach { add(it.hintKey); add(it.labelKey) }
            ImportEntityKind.entries.forEach { add(it.countKey) }
            addAll(translatableKeys())
        }
        assertEquals(emptyList(), keys.filter { it !in english || it !in german }.distinct().sorted())
    }

    @Test
    fun `texts with arguments are valid message formats without a lone apostrophe`() {
        val all = english.mapKeys { "en ${it.key}" } + german.mapKeys { "de ${it.key}" }
        val broken = all.filter { (_, text) -> ARGUMENT.containsMatchIn(text) }.mapNotNull { (key, text) ->
            when {
                LONE_APOSTROPHE.containsMatchIn(text) -> "$key: write ’ or '' instead of '"
                runCatching { MessageFormat(text) }.isFailure -> "$key: not a valid MessageFormat"
                else -> null
            }
        }
        assertEquals(emptyList(), broken.sorted())
    }

    @Test
    fun `no text sends the reader to a file of the repository`() {
        // Operators read the panel, not the source tree: link the documentation website instead (SettingKey.docs)
        val all = english.mapKeys { "en ${it.key}" } + german.mapKeys { "de ${it.key}" }
        assertEquals(emptyList(), all.filterValues { REPO_DOC.containsMatchIn(it) }.keys.sorted())
    }

    @Test
    fun `settings link existing pages and sections of the documentation website`() {
        val problems = SettingsRegistry.all.mapNotNull { setting -> setting.docs?.let { setting.key to it } }.flatMap { (key, target) ->
            val page = target.substringBefore('#')
            val anchor = target.substringAfter('#', "")
            listOf("docs/$page.md", "docs/$page.de.md").mapNotNull { path ->
                val file = File(path)
                when {
                    !file.exists() -> "$key: $path missing"
                    anchor.isNotEmpty() && file.readLines().none { it.startsWith("#") && it.trimStart('#').trim().lowercase().replace(' ', '-') == anchor } ->
                        "$key: no heading #$anchor in $path"
                    else -> null
                }
            }
        }
        assertEquals(emptyList(), problems)
    }

    @Test
    fun `the resolved languages differ where they should`() {
        val source = PanelMessageSource()
        assertEquals("Settings", source.getMessage("settings.title", null, PanelLanguage.ENGLISH.locale))
        assertEquals("Einstellungen", source.getMessage("settings.title", null, PanelLanguage.GERMAN.locale))
        // A language without a file of its own falls back to English, never to the JVM's language
        assertEquals("Settings", source.getMessage("settings.title", null, java.util.Locale.FRENCH))
        assertTrue(source.forScripts(PanelLanguage.GERMAN.locale).keys.all { it.startsWith("js.") || it in PanelMessageSource.SCRIPT_FORMATS })
        // Scripts and templates share one date pattern per language
        assertEquals("dd.MM.yyyy", source.forScripts(PanelLanguage.GERMAN.locale)["format.date"])
        assertEquals("yyyy-MM-dd HH:mm", source.forScripts(PanelLanguage.ENGLISH.locale)["format.date-time"])
        assertEquals("Abbrechen", source.forScripts(PanelLanguage.GERMAN.locale)["js.common.cancel"])
    }

    private fun translatableKeys(): List<String> {
        val scanner = ClassPathScanningCandidateComponentProvider(false).apply { addIncludeFilter(AssignableTypeFilter(Translatable::class.java)) }
        return scanner.findCandidateComponents("de.topicelite.admin_panel")
            .map { Class.forName(it.beanClassName) }
            .filter { it.isEnum }
            .flatMap { type -> type.enumConstants.map { (it as Translatable).labelKey } }
    }

    /**
     * Literal keys: `#{key}` and `#messages.msg('key')` in templates, `TEI18n.t('key')`, `UiMessage("key")`,
     * `messages.get("key")`, `StoredText.of("key")`, `Flash.success("key")`, `bot.get("key")` and whole
     * `"bot.command.…"` keys.
     */
    private fun literalKeys(): Map<String, List<String>> {
        val found = mutableMapOf<String, MutableList<String>>()
        fun scan(dir: String, extension: String, patterns: List<Regex>) = File(dir).walkTopDown()
            .filter { it.isFile && it.extension == extension }
            .forEach { file ->
                val text = file.readText()
                patterns.forEach { pattern ->
                    pattern.findAll(text).forEach { match ->
                        match.groupValues.drop(1).filter { it.isNotEmpty() }.forEach { found.getOrPut(it) { mutableListOf() } += file.path }
                    }
                }
            }
        roots().forEach { root ->
            scan("$root/$TEMPLATES", "html", listOf(TEMPLATE_KEY, MESSAGES_UTILITY, SCRIPT_KEY))
            scan("$root/$SCRIPTS", "js", listOf(SCRIPT_KEY, SCRIPT_KEY_CHOICE))
            scan("$root/$KOTLIN", "kt", listOf(KOTLIN_MESSAGE, KOTLIN_GET, KOTLIN_GET_CHOICE, STORED_TEXT, STORED_TEXT_CHOICE, DEPLOY_LOG_LINE, FLASH_SUCCESS, BOT_TEXT, BOT_TEXT_CHOICE, BOT_COMMAND))
        }
        return found
    }

    private fun scriptKeys(): List<String> = roots().flatMap { root -> File("$root/$SCRIPTS").walkTopDown().filter { it.isFile && it.extension == "js" }.toList() }
        .flatMap { file -> (SCRIPT_KEY.findAll(file.readText()) + SCRIPT_KEY_CHOICE.findAll(file.readText())).flatMap { it.groupValues.drop(1) } }
        .filter { it.isNotEmpty() }

    /** The core (`.`) and every script module folder present. */
    private fun roots(): List<String> =
        listOf(".") + (File("script-modules").listFiles { f -> f.isDirectory }?.map { it.path }?.sorted().orEmpty())

    private fun load(name: String): Map<String, String> {
        val properties = Properties()
        javaClass.classLoader.getResourceAsStream(name)!!.reader(Charsets.UTF_8).use(properties::load)
        return properties.stringPropertyNames().associateWith(properties::getProperty)
    }

    private fun loadOrEmpty(name: String): Map<String, String> =
        if (javaClass.classLoader.getResource(name) == null) emptyMap() else load(name)

    private companion object {
        const val TEMPLATES = "src/main/resources/templates"
        const val SCRIPTS = "src/main/resources/static/js"
        const val KOTLIN = "src/main/kotlin"
        private const val KEY = "([a-zA-Z0-9][a-zA-Z0-9._-]*)"
        val REPO_DOC = Regex("\\bdocs/[a-z0-9-]+\\.md")

        val TEMPLATE_KEY = Regex("#\\{$KEY[}(]")
        val MESSAGES_UTILITY = Regex("#messages\\.msg(?:OrNull|WithParams)?\\('$KEY'")
        val SCRIPT_KEY = Regex("TEI18n\\.t\\('$KEY'")
        val SCRIPT_KEY_CHOICE = Regex("TEI18n\\.t\\(\\w+ \\? '$KEY' : '$KEY'")
        val KOTLIN_MESSAGE = Regex("UiMessage\\(\\s*\"$KEY\"")
        val KOTLIN_GET = Regex("messages\\.get\\(\\s*\"$KEY\"")
        val KOTLIN_GET_CHOICE = Regex("messages\\.get\\(if \\([^)]*\\) \"$KEY\" else \"$KEY\"")
        // Texts stored as tokens (StoredText) and the lines of the deploy transfer log
        val STORED_TEXT = Regex("StoredText\\.of\\(\\s*\"$KEY\"")
        val STORED_TEXT_CHOICE = Regex("StoredText\\.of\\(if \\([^)]*\\) \"$KEY\" else \"$KEY\"")
        val DEPLOY_LOG_LINE = Regex("\\bline\\(\\s*\"(js\\.deploy\\.log\\.[a-z-]+)\"")
        val FLASH_SUCCESS = Regex("Flash\\.success\\(\\s*\"$KEY\"")
        // Texts of the Discord bot (BotTexts, injected as `bot`) and the keys of its commands (CommandTexts)
        val BOT_TEXT = Regex("\\bbot\\.get\\(\\s*\"$KEY\"")
        val BOT_TEXT_CHOICE = Regex("\\bbot\\.get\\(if \\([^)]*\\) \"$KEY\" else \"$KEY\"")
        val BOT_COMMAND = Regex("\"(bot\\.command\\.[a-z0-9.-]+)\"")
        val ARGUMENT = Regex("\\{\\d")
        val LONE_APOSTROPHE = Regex("(?<!')'(?!')")
    }
}
