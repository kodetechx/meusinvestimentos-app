package com.kodetech.investimentos.export

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import com.kodetech.investimentos.R
import com.kodetech.investimentos.ui.common.br
import com.kodetech.investimentos.ui.theme.LightTokens
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.LocalDate

/**
 * INV-BR-48: A4, Inter, KodeTech light tokens. Every page carries the app name, the period, the generation date,
 * the fixed-income notice and "Página x de y". Two passes: lay out into pages, then draw.
 */
class PdfWriter(private val ctx: Context) {
    private val pageW = 595
    private val pageH = 842
    private val margin = 40f
    private val top = 96f
    private val bottom = pageH - 64f

    private val inter: Typeface = ResourcesCompat.getFont(ctx, R.font.inter) ?: Typeface.SANS_SERIF
    private fun paint(size: Float, color: Int = LightTokens.text.toArgb(), bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = if (bold) Typeface.create(inter, Typeface.BOLD) else inter
        textSize = size
        this.color = color
    }
    private val body = paint(9f)
    private val head = paint(12f, bold = true)
    private val muted = paint(8f, LightTokens.text2.toArgb())
    private val th = paint(8f, LightTokens.text2.toArgb(), bold = true)
    private val line = Paint().apply { color = LightTokens.border.toArgb(); strokeWidth = 0.5f }

    /** A drawing step with its height; [draw] gets the y of its top. */
    private class Op(val height: Float, val draw: (android.graphics.Canvas, Float) -> Unit)

    private fun wrap(text: String, p: Paint, width: Float): List<String> {
        val out = mutableListOf<String>()
        var cur = ""
        for (w in text.split(' ')) {
            val next = if (cur.isEmpty()) w else "$cur $w"
            if (p.measureText(next) <= width || cur.isEmpty()) cur = next else { out += cur; cur = w }
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    private fun ops(doc: ReportDoc): List<Op> {
        val w = pageW - 2 * margin
        val ops = mutableListOf<Op>()
        for (b in doc.blocks) when (b) {
            is Block.Heading -> wrap(b.text, head, w).forEachIndexed { i, l -> ops += Op(if (i == 0) 26f else 16f) { c, y -> c.drawText(l, margin, y + (if (i == 0) 20f else 12f), head) } }
            is Block.Para -> wrap(b.text, body, w).forEach { l -> ops += Op(13f) { c, y -> c.drawText(l, margin, y + 10f, body) } }
            is Block.Table -> {
                val n = b.header.size
                // first column wider
                val widths = List(n) { if (it == 0) w * (if (n <= 2) 0.6f else 0.34f) else w * (if (n <= 2) 0.4f else 0.66f / (n - 1)) }
                val xs = widths.runningFold(margin) { a, x -> a + x }
                fun row(cells: List<String>, p: Paint) = Op(14f) { c, y ->
                    cells.forEachIndexed { j, t ->
                        var txt = t
                        while (txt.length > 1 && p.measureText(txt) > widths[j] - 4) txt = txt.dropLast(2) + "…"
                        val x = if (j in b.numeric) xs[j + 1] - 2 - p.measureText(txt) else xs[j]
                        c.drawText(txt, x, y + 10f, p)
                    }
                    c.drawLine(margin, y + 13.5f, margin + w, y + 13.5f, line)
                }
                if (b.header.any { it.isNotEmpty() }) ops += row(b.header, th)
                b.rows.forEach { ops += row(it, body) }
            }
            is Block.Chart -> if (b.points.size >= 2) ops += Op(130f) { c, y -> chart(c, b, y, w) }
        }
        return ops
    }

    private fun chart(c: android.graphics.Canvas, b: Block.Chart, y: Float, w: Float) {
        val h = 110f
        val maxV = b.points.maxOf { maxOf(it.patrimonio, it.investido) }.toFloat().takeIf { it > 0f } ?: 1f
        fun px(i: Int) = margin + w * i / (b.points.size - 1)
        fun py(v: Float) = y + h - v / maxV * h
        for (k in 0..3) c.drawLine(margin, y + h * k / 3, margin + w, y + h * k / 3, Paint().apply { color = LightTokens.chartGrid.toArgb(); strokeWidth = 0.5f })
        listOf(LightTokens.chart1 to { p: com.kodetech.investimentos.domain.portfolio.EvolutionPoint -> p.patrimonio },
            LightTokens.text2 to { p: com.kodetech.investimentos.domain.portfolio.EvolutionPoint -> p.investido }).forEach { (col, f) ->
            val path = Path()
            b.points.forEachIndexed { i, p -> val yy = py(f(p).toFloat()); if (i == 0) path.moveTo(px(i), yy) else path.lineTo(px(i), yy) }
            c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col.toArgb(); style = Paint.Style.STROKE; strokeWidth = 1.5f })
        }
        c.drawText(b.points.first().date.br(), margin, y + h + 12f, muted)
        val last = b.points.last().date.br()
        c.drawText(last, margin + w - muted.measureText(last), y + h + 12f, muted)
    }

    fun render(doc: ReportDoc, generatedOn: LocalDate): ByteArray {
        // INV-BR-60: every PDF ends with the general notice
        val all = ops(doc.copy(blocks = doc.blocks + Block.Para(ctx.getString(R.string.aviso_geral))))
        val pages = mutableListOf<MutableList<Op>>(mutableListOf())
        var y = top
        for (op in all) {
            if (y + op.height > bottom && pages.last().isNotEmpty()) { pages += mutableListOf<Op>(); y = top }
            pages.last() += op
            y += op.height
        }
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { idx, ops ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create())
                val c = page.canvas
                c.drawText(ctx.getString(R.string.app_name) + " · " + doc.title, margin, 44f, head)
                c.drawText(ctx.getString(R.string.pdf_periodo, doc.period) + (doc.ownerName?.let { " · $it" } ?: ""), margin, 60f, muted)
                c.drawLine(margin, 72f, pageW - margin, 72f, line)
                var yy = top
                ops.forEach { it.draw(c, yy); yy += it.height }
                c.drawLine(margin, bottom + 8f, pageW - margin, bottom + 8f, line)
                c.drawText(ctx.getString(R.string.pdf_aviso_rf), margin, bottom + 22f, muted)
                c.drawText(ctx.getString(R.string.pdf_gerado_em, generatedOn.br()), margin, bottom + 34f, muted)
                val pg = ctx.getString(R.string.pdf_pagina, idx + 1, pages.size)
                c.drawText(pg, pageW - margin - muted.measureText(pg), bottom + 34f, muted)
                pdf.finishPage(page)
            }
            return ByteArrayOutputStream().also { pdf.writeTo(it) }.toByteArray()
        } finally {
            pdf.close()
        }
    }
}

/**
 * INV-BR-50: shared files live in cache/exports and are deleted after 1 hour or on the next start.
 * [clock] is injected so the expiry is testable (INV-T-50-01).
 */
class ExportFiles(cacheDir: File, private val clock: Clock) {
    val dir = File(cacheDir, "exports").apply { mkdirs() }

    fun write(name: String, bytes: ByteArray): File {
        cleanup()
        return File(dir, name).apply { writeBytes(bytes); setLastModified(clock.millis()) }
    }

    /** Deletes files older than [maxAge]; [all] = on start. */
    fun cleanup(maxAge: Duration = Duration.ofHours(1), all: Boolean = false) {
        val limit = clock.millis() - maxAge.toMillis()
        dir.listFiles()?.forEach { if (all || it.lastModified() <= limit) it.delete() }
    }
}
