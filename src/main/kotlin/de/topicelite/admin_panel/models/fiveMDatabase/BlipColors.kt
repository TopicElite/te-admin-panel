package de.topicelite.admin_panel.models.fiveMDatabase

import java.util.Locale

/**
 * A position in the game world (x, y, z), used by the job and world pages of script modules. The name stays from the
 * time it belonged to the job page alone.
 */
data class JobVec3(val x: Double, val y: Double, val z: Double) {
    /** Für das Eingabefeld — Punkt als Dezimaltrenner, unabhängig von der Server-Locale. */
    val text: String get() = String.format(Locale.ROOT, "%.2f, %.2f, %.2f", x, y, z)
}

/** Eine GTA-Blipfarbe: gespeichert wird [id] (`colour` am Blip), [hex] ist nur die Vorschau. */
data class BlipColor(val id: Int, val name: String, val hex: String, val transparent: Boolean = false)

/**
 * GTA-Blipfarben 0–85 für die Farbauswahl (Panel). Namen nach docs.fivem.net/docs/game-references/blips
 * („Blip Colors"). **Die Hex-Werte sind Näherungen**: die Doku zeigt keine Farbwerte, sie sind aus den
 * Namen und dem Spiel abgeleitet und dienen nur der Vorschau — gespeichert wird immer die Nummer.
 * Dieselbe Liste steht für das IC-Menü in `te_staff/html/js/app.js` (`BLIP_COLORS`).
 */
object BlipColors {
    val all: List<BlipColor> = listOf(
        BlipColor(0, "Weiß", "#fefefe"), BlipColor(1, "Rot", "#e03232"), BlipColor(2, "Grün", "#71cb71"),
        BlipColor(3, "Blau", "#5db6e5"), BlipColor(4, "Weiß", "#f0f0f0"), BlipColor(5, "Gelb", "#eec64e"),
        BlipColor(6, "Hellrot", "#c25050"), BlipColor(7, "Violett", "#9c6eaf"), BlipColor(8, "Pink", "#fe7ac3"),
        BlipColor(9, "Hellorange", "#f59d79"), BlipColor(10, "Hellbraun", "#b18f83"), BlipColor(11, "Hellgrün", "#8dcea7"),
        BlipColor(12, "Hellblau", "#70a8ae"), BlipColor(13, "Helllila", "#d3d1e7"), BlipColor(14, "Dunkellila", "#8f7e98"),
        BlipColor(15, "Cyan", "#6ac4bf"), BlipColor(16, "Hellgelb", "#d5c398"), BlipColor(17, "Orange", "#ea8e50"),
        BlipColor(18, "Hellblau", "#97cae9"), BlipColor(19, "Dunkelpink", "#b26287"), BlipColor(20, "Dunkelgelb", "#8f8d79"),
        BlipColor(21, "Dunkelorange", "#a6755e"), BlipColor(22, "Hellgrau", "#afa8a8"), BlipColor(23, "Hellpink", "#e78d9a"),
        BlipColor(24, "Limettengrün", "#bbd65b"), BlipColor(25, "Waldgrün", "#0c7b56"), BlipColor(26, "Elektroblau", "#7ac3fe"),
        BlipColor(27, "Leuchtlila", "#ab3ce6"), BlipColor(28, "Dunkelgelb", "#cda80c"), BlipColor(29, "Dunkelblau", "#4561ab"),
        BlipColor(30, "Dunkelcyan", "#29a5b8"), BlipColor(31, "Hellbraun", "#b89b7b"), BlipColor(32, "Hellblau", "#c8e0fe"),
        BlipColor(33, "Hellgelb", "#f0f096"), BlipColor(34, "Hellpink", "#ed8ca1"), BlipColor(35, "Hellrot", "#f98a8a"),
        BlipColor(36, "Beige", "#fbeea5"), BlipColor(37, "Weiß", "#fefefe"), BlipColor(38, "Blau", "#2c6db8"),
        BlipColor(39, "Hellgrau", "#9a9a9a"), BlipColor(40, "Dunkelgrau", "#4c4c4c"), BlipColor(41, "Rosarot", "#f29d9d"),
        BlipColor(42, "Blau", "#6cb7d6"), BlipColor(43, "Hellgrün", "#afedae"), BlipColor(44, "Hellorange", "#ffa75f"),
        BlipColor(45, "Weiß", "#f1f1f1"), BlipColor(46, "Gold", "#ecf029"), BlipColor(47, "Orange", "#ff9a18"),
        BlipColor(48, "Rosé", "#f644a5"), BlipColor(49, "Rot", "#e03a3a"), BlipColor(50, "Mittellila", "#8a6de3"),
        BlipColor(51, "Lachs", "#ff8b5c"), BlipColor(52, "Dunkelgrün", "#416c41"), BlipColor(53, "Eisblau", "#b3ddf3"),
        BlipColor(54, "Orakelblau", "#3a6479"), BlipColor(55, "Silber", "#a0a0a0"), BlipColor(56, "Braun", "#846a1e"),
        BlipColor(57, "Blau", "#3ec5da"), BlipColor(58, "East Bay", "#4c4c8c"), BlipColor(59, "Rot", "#c43636"),
        BlipColor(60, "Gelborange", "#f0a530"), BlipColor(61, "Maulbeerpink", "#c64f88"), BlipColor(62, "Hellgrau", "#d8d8d8"),
        BlipColor(63, "Jellybean-Blau", "#3a7fa6"), BlipColor(64, "Dunkelorange", "#c86e1e"), BlipColor(65, "Mamba", "#8d7f8f"),
        BlipColor(66, "Gelborange", "#f0a530"), BlipColor(67, "Blau", "#5d9be5"), BlipColor(68, "Blau", "#5d9be5"),
        BlipColor(69, "Grün", "#71cb71"), BlipColor(70, "Gelborange", "#f0a530"), BlipColor(71, "Gelborange", "#f0a530"),
        BlipColor(72, "Schwarz (transparent)", "#000000", true), BlipColor(73, "Gelborange", "#f0a530"), BlipColor(74, "Blau", "#5d9be5"),
        BlipColor(75, "Rot", "#e03232"), BlipColor(76, "Tiefrot", "#7a1a1a"), BlipColor(77, "Blau", "#5d9be5"),
        BlipColor(78, "Orakelblau", "#3a6479"), BlipColor(79, "Rot (transparent)", "#e03232", true), BlipColor(80, "Blau (transparent)", "#5d9be5", true),
        BlipColor(81, "Orange", "#ff9a18"), BlipColor(82, "Hellgrün", "#afedae"), BlipColor(83, "Lila", "#9c4fd6"),
        BlipColor(84, "Blau", "#5d9be5"), BlipColor(85, "Schwarz (transparent)", "#000000", true),
    )

    fun of(id: Int): BlipColor = all.firstOrNull { it.id == id } ?: all[0]
}
