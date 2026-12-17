package de.topicelite.admin_panel.utils

/**
 * Keys made from names for URLs and message keys: lower case, German umlauts spelled out, every other run of
 * characters a single `-`. Used for server keys, login provider IDs and the message keys of the rights register.
 */
object Slugs {

    /** "Items, Shops, Crafting" → `items-shops-crafting`, `Grüner Bär` → `gruener-baer`; may be empty. */
    fun of(text: String): String = text.lowercase()
        .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
        .replace(Regex("[^a-z0-9]+"), "-").trim('-')

    /** Like [of], cut to [maxLength] without a trailing `-`; [fallback] if nothing usable is left. */
    fun of(name: String, maxLength: Int, fallback: String): String =
        of(name.trim()).take(maxLength).trim('-').ifEmpty { fallback }

    /**
     * [base] itself if it is not [taken], otherwise `base-2`, `base-3` … The base is shortened so that the
     * suffix fits into [maxLength] (up to three digits).
     */
    fun free(base: String, maxLength: Int, taken: Set<String>): String =
        generateSequence(1) { it + 1 }
            .map { if (it == 1) base else "${base.take(maxLength - SUFFIX_ROOM)}-$it" }
            .first { it !in taken }

    /** `-` plus three digits. */
    private const val SUFFIX_ROOM = 4
}
