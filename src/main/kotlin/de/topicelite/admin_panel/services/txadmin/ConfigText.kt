package de.topicelite.admin_panel.services.txadmin

import com.github.difflib.DiffUtils
import com.github.difflib.UnifiedDiffUtils

/**
 * Text einer `.cfg` zwischen Platte und Formular. **Das Format der Datei bleibt:** BOM und CRLF werden
 * beim Lesen fürs Formular entfernt und beim Schreiben wieder angesetzt, wie die Datei sie vorher hatte.
 */
internal object ConfigText {
    private const val BOM_CHAR = "﻿"
    private val BOM_BYTES = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private const val DIFF_CONTEXT_LINES = 3

    data class Decoded(val text: String, val bom: Boolean, val crlf: Boolean)

    data class Diff(val text: String, val added: Int, val removed: Int)

    fun decode(bytes: ByteArray): Decoded {
        val bom = bytes.size >= BOM_BYTES.size && bytes.copyOfRange(0, BOM_BYTES.size).contentEquals(BOM_BYTES)
        val text = String(bytes, Charsets.UTF_8).removePrefix(BOM_CHAR)
        return Decoded(text, bom, text.contains("\r\n"))
    }

    fun editorText(d: Decoded) = d.text.replace("\r\n", "\n")

    fun editorText(bytes: ByteArray) = editorText(decode(bytes))

    /** Formular → LF, ohne BOM. */
    fun normalize(text: String) = text.removePrefix(BOM_CHAR).replace("\r\n", "\n").replace('\r', '\n')

    fun encode(text: String, bom: Boolean, crlf: Boolean): ByteArray {
        val body = (if (crlf) text.replace("\n", "\r\n") else text).toByteArray(Charsets.UTF_8)
        return if (bom) BOM_BYTES + body else body
    }

    fun unifiedDiff(fromName: String, toName: String, a: List<String>, b: List<String>): Diff {
        val patch = DiffUtils.diff(a, b)
        if (patch.deltas.isEmpty()) return Diff("", 0, 0)
        val lines = UnifiedDiffUtils.generateUnifiedDiff(fromName, toName, a, patch, DIFF_CONTEXT_LINES)
        return Diff(lines.joinToString("\n"), patch.deltas.sumOf { it.target.size() }, patch.deltas.sumOf { it.source.size() })
    }

    /** Diff zweier Dateistände, wie das Formular sie zeigt. */
    fun unifiedDiff(fromName: String, toName: String, from: ByteArray, to: ByteArray): Diff =
        unifiedDiff(fromName, toName, editorText(from).lines(), editorText(to).lines())
}
