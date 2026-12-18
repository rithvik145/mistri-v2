package com.example.mistri

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import kotlin.math.log10

/** Upper end of the chart, in Hz: the most any phone accelerometer here can show. */
const val CHART_MAX_HZ = 100f

/** The chart's vertical position for a power value: log scale from 1e-6 to 10, so small and large both show. */
fun chartLevel(power: Float) = ((log10(power + 1e-6f) + 6f) / 7f).coerceIn(0f, 1f)

/** Writes one health check as an A4 PDF into [dir] and returns the file. Runs on any thread. */
fun writeReport(dir: File, lang: Lang, check: CheckRecord): File {
    val w = checkWords(lang)
    val r = check.result
    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val c = page.canvas
    var y = 40f
    val left = 40f
    val width = 515

    fun text(s: String, size: Float, bold: Boolean = false, color: Int = Color.BLACK) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val layout = StaticLayout.Builder.obtain(s, 0, s.length, paint, width).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        c.save()
        c.translate(left, y)
        layout.draw(c)
        c.restore()
        y += layout.height + 6f
    }

    text("Mistri · ${w.title}", 20f, bold = true)
    text("${check.machineName} · ${alertTime(lang, check.time)}", 11f, color = Color.DKGRAY)
    check.type?.let { text(machineTypeName(lang, it) + (check.typeConfidence?.let { p -> " (${(p * 100).toInt()}%)" } ?: ""), 11f, color = Color.DKGRAY) }
    y += 8f
    val healthColor = when (r.health) {
        Health.HEALTHY -> Color.rgb(22, 163, 74)
        Health.WARNING -> Color.rgb(217, 119, 6)
        Health.CRITICAL -> Color.rgb(220, 38, 38)
        else -> Color.DKGRAY
    }
    text(w.health(r.health) + (r.score?.let { "  ·  " + w.score(it) } ?: ""), 18f, bold = true, color = healthColor)
    r.defect?.let { d ->
        text("${w.defect}: ${defectName(lang, d)}", 13f, bold = true)
        r.defectConfidence?.let { p ->
            val pct = (p * 100).toInt()
            text(if (r.defectSource == DefectSource.MODEL) w.modelConfidence(pct, "dataset") else w.ruleConfidence(pct), 10f, color = Color.DKGRAY)
        }
    }
    r.taughtName?.let { text(teachWords(lang).looksLike(it), 11f) }
    y += 6f
    text(w.chart, 12f, bold = true)
    drawChart(c, left, y, width.toFloat(), 170f, r)
    y += 178f
    text("— ${w.chartNormal}    — ${w.chartLive}    (0–${CHART_MAX_HZ.toInt()} Hz)", 9f, color = Color.DKGRAY)
    y += 6f
    text(w.whatItMeans, 12f, bold = true)
    text(explanation(lang, r), 11f)
    text(w.whatToDo, 12f, bold = true)
    text(suggestedAction(lang, r), 11f)
    y += 6f
    val tech = techWords(lang)
    text(
        "${tech.strength}: ${"%.2f".format(r.strengthRatio)}×   ${tech.peak}: ${"%.1f".format(r.livePeakHz)} Hz (${w.chartNormal}: ${"%.1f".format(r.normalPeakHz)} Hz)   " +
            "${tech.change}: ${"%.1f".format(r.change)}   ${"%.0f".format(r.seconds)} s",
        9f, color = Color.DKGRAY,
    )
    when (r.reference) {
        Reference.OWN_BASELINE -> text(w.referenceOwn, 9f, color = Color.DKGRAY)
        Reference.TYPE_BASELINE -> text(w.referenceType, 9f, color = Color.DKGRAY)
        Reference.NONE -> Unit
    }
    text(w.rate(r.sampleRate.toInt(), (r.sampleRate / 2).toInt()), 9f, color = Color.DKGRAY)
    text(w.screening, 9f, bold = true, color = Color.DKGRAY)
    doc.finishPage(page)
    dir.mkdirs()
    val file = File(dir, "mistri-check-${check.time}.pdf")
    file.outputStream().use { doc.writeTo(it) }
    doc.close()
    return file
}

private fun drawChart(c: Canvas, x: Float, y: Float, w: Float, h: Float, r: HealthResult) {
    val frame = Paint().apply { color = Color.LTGRAY; style = Paint.Style.STROKE; strokeWidth = 1f }
    c.drawRect(x, y, x + w, y + h, frame)
    fun trace(spectrum: FloatArray?, color: Int) {
        if (spectrum == null) return
        val path = Path()
        var first = true
        for (k in spectrum.indices) {
            val hz = k * r.hzPerBin
            if (hz > CHART_MAX_HZ) break
            val px = x + w * hz / CHART_MAX_HZ
            val py = y + h * (1f - chartLevel(spectrum[k]))
            if (first) path.moveTo(px, py) else path.lineTo(px, py)
            first = false
        }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.STROKE; strokeWidth = 1.5f })
    }
    trace(r.normalSpectrum, Color.rgb(22, 163, 74))
    trace(r.liveSpectrum, Color.rgb(202, 138, 4))
}
