package de.topicelite.admin_panel.gameschema

import org.springframework.stereotype.Component

/**
 * The character keys of the main server, taken apart and built with its [CharacterIdFormat]. Services ask here
 * instead of splitting keys by hand (`NoHandMadeCharacterKeysTest`). Methods that work on many keys should take
 * [format] once and ask it directly.
 */
@Component
class CharacterIds(private val schemas: GameSchemaService, private val characters: GameCharacterRepository) {
    fun format(): CharacterIdFormat = schemas.forPrimary().characterIdFormat

    /** Slot of [raw], `null` when the format has none (`{license}`, `{citizenid}`) or the key does not fit. */
    fun slot(raw: String?): Int? = format().slot(raw)

    fun slot(id: CharacterId?): Int? = format().slot(id?.value)

    /** License hash (lower case) inside [raw]; `null` when the format holds none (`{citizenid}`). */
    fun licenseHash(raw: String?): String? = format().licenseHash(raw)

    fun licenseHash(id: CharacterId?): String? = format().licenseHash(id?.value)

    /**
     * License hash of the player behind a character key: from the key where the format holds one, else from the
     * character row (QBCore `players.license`, one read); `null` when neither has one.
     */
    fun playerLicenseHash(raw: String?): String? {
        val id = CharacterId.parse(raw) ?: return null
        return licenseHash(id) ?: characters.find(id)?.licenseHash
    }

    /** The key of [slot] for [licenseHash]; `null` where the format cannot build one ([CharacterIdFormat.build]). */
    fun of(slot: Int?, licenseHash: String): CharacterId? = format().build(slot, licenseHash)

    /** [raw] is a whole character key in the main server's format. */
    fun isKey(raw: String?): Boolean = format().matches(raw)

    /** [raw] shortened for a log line ([CharacterIdFormat.masked], `LogRedaction.characterKey`). */
    fun masked(raw: String?): String = format().masked(raw)

    fun masked(id: CharacterId?): String = format().masked(id?.value)

    /** A player can have several characters on the main server. */
    fun multiCharacter(): Boolean = format().multiCharacter

    /**
     * The slot number to show and to log for a character: from the key where the format has it, else the
     * `character.slot` column (QBCore `cid`), else 1 for servers with one character per player.
     */
    fun slotOf(id: CharacterId, column: Int?): Int? {
        val format = format()
        return format.slot(id.value) ?: column ?: if (format.multiCharacter) null else 1
    }
}
