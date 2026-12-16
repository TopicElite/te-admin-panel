package de.topicelite.admin_panel.i18n

import org.springframework.core.io.support.PathMatchingResourcePatternResolver

/**
 * Further message files under `i18n/`: the area bundles of the core (`src/main/resources/i18n/<area>.properties`,
 * texts of one area of pages) and the files of the script modules: `i18n/<module>.properties` (English, required) and
 * `i18n/<module>_de.properties` in each module's resources. [PanelMessageSource] reads them as further
 * basenames after `messages`, so a module's keys appear and disappear with its folder.
 * `MessageBundleTest` checks core and module files together (`docs/development.md#texts-and-languages`).
 */
object ModuleMessages {
    const val FOLDER = "i18n"

    /** `classpath:i18n/<name>` for every base file found on the classpath, sorted. */
    fun basenames(classLoader: ClassLoader? = ModuleMessages::class.java.classLoader): List<String> =
        PathMatchingResourcePatternResolver(classLoader).getResources("classpath*:$FOLDER/*.properties")
            .mapNotNull { it.filename?.removeSuffix(".properties") }
            .filterNot { LOCALE_SUFFIX.containsMatchIn(it) }
            .distinct().sorted()
            .map { "classpath:$FOLDER/$it" }

    private val LOCALE_SUFFIX = Regex("_[a-z]{2}(_[A-Z]{2})?$")
}
