package de.topicelite.admin_panel.utils

/** Colours as `#RRGGBB` (upper case), the form the pages, Discord forms and transcripts show. */
object HexColor {

    /** `#RRGGBB` from an RGB or ARGB value; the alpha byte is dropped. */
    fun of(rgb: Int): String = String.format("#%06X", rgb and RGB_MASK)

    private const val RGB_MASK = 0xFFFFFF
}
