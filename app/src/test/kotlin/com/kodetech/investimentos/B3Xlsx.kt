package com.kodetech.investimentos

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A cell: a String is a shared string, a Number a numeric cell, "~text" an inline string. */
fun xlsx(rows: List<List<Any?>>): ByteArray {
    val shared = rows.flatten().filterIsInstance<String>().filter { !it.startsWith("~") }.distinct()
    fun col(i: Int) = ('A' + i).toString()
    val sheet = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        rows.forEachIndexed { r, cells ->
            append("""<row r="${r + 1}">""")
            cells.forEachIndexed { c, v ->
                val ref = "${col(c)}${r + 1}"
                when {
                    v == null -> {}
                    v is Number -> append("""<c r="$ref"><v>$v</v></c>""")
                    (v as String).startsWith("~") -> append("""<c r="$ref" t="inlineStr"><is><t>${v.drop(1)}</t></is></c>""")
                    else -> append("""<c r="$ref" t="s"><v>${shared.indexOf(v)}</v></c>""")
                }
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }
    val sst = shared.joinToString("", """<?xml version="1.0" encoding="UTF-8"?><sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""", "</sst>") {
        "<si><t>${it.replace("&", "&amp;")}</t></si>"
    }
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { z ->
        z.putNextEntry(ZipEntry("xl/sharedStrings.xml")); z.write(sst.toByteArray())
        z.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml")); z.write(sheet.toByteArray())
    }
    return out.toByteArray()
}
