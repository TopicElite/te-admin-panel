package de.topicelite.admin_panel.gameschema

/**
 * The columns a character key is followed through when a character is deleted or its license changes: every text
 * column of the game database (the runtime scan, which also finds what no profile knows) plus the exact
 * `CHARACTER_ID` references of the mapping, minus the columns the mapping says to leave alone.
 *
 * Columns are `table to column` as `information_schema` and [ReferenceEntry] name them.
 */
object CharacterKeyColumns {
    /**
     * Delete: rows of other players (`foreign`), deliberately left alone (`ignored`) and keys inside longer text
     * (`embedded`, deleting the row would take the rest of it along) stay.
     */
    fun forDelete(textColumns: List<Pair<String, String>>, references: List<ReferenceEntry>): List<Pair<String, String>> =
        combine(textColumns, references) { it.role == ReferenceRole.IGNORED || it.role == ReferenceRole.FOREIGN || it.match == ReferenceMatch.EMBEDDED }

    /**
     * License change: the key moves everywhere the character is named, other players' rows included; only
     * `ignored` columns stay, and `embedded` ones, which an equality update cannot reach.
     */
    fun forRename(textColumns: List<Pair<String, String>>, references: List<ReferenceEntry>): List<Pair<String, String>> =
        combine(textColumns, references) { it.role == ReferenceRole.IGNORED || it.match == ReferenceMatch.EMBEDDED }

    private fun combine(
        textColumns: List<Pair<String, String>>,
        references: List<ReferenceEntry>,
        skip: (ReferenceEntry) -> Boolean,
    ): List<Pair<String, String>> {
        val own = references.filter { it.kind == ReferenceKind.CHARACTER_ID }
        val skipped = own.filter(skip).map { it.table.name to it.column.name }.toSet()
        val added = own.filterNot(skip).map { it.table.name to it.column.name }
        return (textColumns + added).distinct().filterNot { it in skipped }
    }
}
