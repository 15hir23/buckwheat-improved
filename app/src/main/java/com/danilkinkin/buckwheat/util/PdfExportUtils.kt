package com.danilkinkin.buckwheat.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.danilkinkin.buckwheat.data.ExtendCurrency
import com.danilkinkin.buckwheat.data.entities.Transaction
import java.io.OutputStream
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Date
import java.util.Locale

private const val PAGE_W = 595
private const val PAGE_H = 842
private const val MARGIN = 40f
private const val ROW_H = 18f
private const val FOOTER_RESERVE = 26f

fun formatAmountForPdf(value: BigDecimal, currency: ExtendCurrency): String {
    return when (currency.type) {
        ExtendCurrency.Type.FROM_LIST -> {
            val fmt = NumberFormat.getCurrencyInstance(Locale.getDefault())
            fmt.currency = Currency.getInstance(currency.value)
            fmt.format(value)
        }
        ExtendCurrency.Type.CUSTOM -> {
            val fmt = NumberFormat.getNumberInstance(Locale.getDefault())
            "${fmt.format(value)} ${currency.value}"
        }
        else -> NumberFormat.getNumberInstance(Locale.getDefault()).format(value)
    }
}

fun generateExpensesPdf(
    outputStream: OutputStream,
    spends: List<Transaction>,
    budget: BigDecimal,
    currency: ExtendCurrency,
    startDate: Date,
    finishDate: Date,
) {
    val pdfDoc = PdfDocument()

    // Column X positions (page width 595, margin 40 each side → 515 usable)
    val c1 = MARGIN          // row #  (width ~28)
    val c2 = MARGIN + 28f    // date/time (width ~192)
    val c3Amt = MARGIN + 240f + 110f // right-align point for amount column
    val c4 = MARGIN + 365f   // tag (remaining ~190)

    fun paint(size: Float, bold: Boolean = false, argb: Int = Color.BLACK, align: Paint.Align = Paint.Align.LEFT) =
        Paint().apply {
            textSize = size
            color = argb
            isAntiAlias = true
            textAlign = align
            if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

    val titleP    = paint(20f, bold = true, align = Paint.Align.CENTER)
    val periodP   = paint(11f, argb = Color.rgb(80, 80, 80), align = Paint.Align.CENTER)
    val labelP    = paint(9f, argb = Color.rgb(110, 110, 110), align = Paint.Align.CENTER)
    val summaryP  = paint(11f, argb = Color.rgb(40, 40, 40), align = Paint.Align.CENTER)
    val tblHeadP  = paint(9f, bold = true, argb = Color.rgb(60, 60, 60))
    val cellP     = paint(10f, argb = Color.rgb(40, 40, 40))
    val tagP      = paint(9f, argb = Color.rgb(100, 100, 100))
    val footerP   = paint(8f, argb = Color.rgb(130, 130, 130), align = Paint.Align.CENTER)

    val divLine   = Paint().apply { color = Color.rgb(170, 170, 170); strokeWidth = 0.75f }
    val thinLine  = Paint().apply { color = Color.rgb(215, 215, 215); strokeWidth = 0.5f }
    val rowAltBg  = Paint().apply { color = Color.rgb(245, 247, 251) }
    val tblHeadBg = Paint().apply { color = Color.rgb(232, 236, 244) }

    val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
    val dtFmt   = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)

    var pageNum = 0
    var yPos    = 0f
    var page: PdfDocument.Page? = null
    var cv: Canvas? = null

    fun drawFooter() {
        val fy = PAGE_H.toFloat() - 8f
        cv?.drawLine(MARGIN, fy - 14f, PAGE_W - MARGIN, fy - 14f, divLine)
        cv?.drawText("Page $pageNum  •  Buckwheat Expense Report", PAGE_W / 2f, fy, footerP)
    }

    fun drawTableHeader() {
        cv?.drawRect(MARGIN, yPos, PAGE_W - MARGIN, yPos + ROW_H, tblHeadBg)
        val ty = yPos + ROW_H - 4f
        cv?.drawText("#", c1 + 2f, ty, tblHeadP)
        cv?.drawText("Date & Time", c2 + 2f, ty, tblHeadP)
        tblHeadP.textAlign = Paint.Align.RIGHT
        cv?.drawText("Amount", c3Amt, ty, tblHeadP)
        tblHeadP.textAlign = Paint.Align.LEFT
        cv?.drawText("Tag", c4 + 2f, ty, tblHeadP)
        cv?.drawLine(MARGIN, yPos + ROW_H, PAGE_W - MARGIN, yPos + ROW_H, divLine)
        yPos += ROW_H
    }

    fun startPage() {
        pageNum++
        val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create()
        page = pdfDoc.startPage(info)
        cv = page!!.canvas
        yPos = MARGIN
    }

    fun finishPage() {
        drawFooter()
        pdfDoc.finishPage(page!!)
        page = null
        cv = null
    }

    fun ensureSpace(needed: Float) {
        if (yPos + needed > PAGE_H - MARGIN - FOOTER_RESERVE) {
            finishPage()
            startPage()
            drawTableHeader()
        }
    }

    startPage()

    // ── Title ──────────────────────────────────────────────────────────────
    cv?.drawText("Expense Report", PAGE_W / 2f, yPos + 22f, titleP)
    yPos += 30f

    // ── Period line ────────────────────────────────────────────────────────
    val startStr  = dateFmt.format(startDate.toLocalDate())
    val finishStr = dateFmt.format(finishDate.toLocalDate())
    cv?.drawText("$startStr  —  $finishStr", PAGE_W / 2f, yPos + 12f, periodP)
    yPos += 20f

    cv?.drawLine(MARGIN, yPos, PAGE_W - MARGIN, yPos, divLine)
    yPos += 8f

    // ── Summary row ────────────────────────────────────────────────────────
    val totalSpent = spends.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.value }
    val colW = (PAGE_W - 2 * MARGIN) / 3f
    listOf(
        "Total Budget"  to formatAmountForPdf(budget, currency),
        "Total Spent"   to formatAmountForPdf(totalSpent, currency),
        "Remaining"     to formatAmountForPdf(budget - totalSpent, currency),
    ).forEachIndexed { i, (lbl, v) ->
        val cx = MARGIN + i * colW + colW / 2f
        cv?.drawText(lbl, cx, yPos + 11f, labelP)
        cv?.drawText(v,   cx, yPos + 24f, summaryP)
    }
    yPos += 32f

    cv?.drawLine(MARGIN, yPos, PAGE_W - MARGIN, yPos, divLine)
    yPos += 8f

    // ── Transaction table ──────────────────────────────────────────────────
    val sorted = spends.sortedByDescending { it.date }

    if (sorted.isEmpty()) {
        cv?.drawText("No expenses recorded in this period.", PAGE_W / 2f, yPos + 20f, periodP)
    } else {
        // "N transactions" label
        cellP.color = Color.rgb(90, 90, 90)
        cv?.drawText(
            "${sorted.size} transaction${if (sorted.size == 1) "" else "s"}",
            c1, yPos + 12f, cellP,
        )
        cellP.color = Color.rgb(40, 40, 40)
        yPos += 18f

        drawTableHeader()

        sorted.forEachIndexed { idx, tx ->
            ensureSpace(ROW_H)

            if (idx % 2 == 1) {
                cv?.drawRect(MARGIN, yPos, PAGE_W - MARGIN, yPos + ROW_H, rowAltBg)
            }

            val ty = yPos + ROW_H - 4f
            cv?.drawText("${idx + 1}", c1 + 2f, ty, cellP)
            cv?.drawText(dtFmt.format(tx.date.toLocalDateTime()), c2 + 2f, ty, cellP)
            cellP.textAlign = Paint.Align.RIGHT
            cv?.drawText(formatAmountForPdf(tx.value, currency), c3Amt, ty, cellP)
            cellP.textAlign = Paint.Align.LEFT
            if (tx.comment.isNotEmpty()) cv?.drawText(tx.comment, c4 + 2f, ty, tagP)

            cv?.drawLine(MARGIN, yPos + ROW_H, PAGE_W - MARGIN, yPos + ROW_H, thinLine)
            yPos += ROW_H
        }
    }

    finishPage()
    pdfDoc.writeTo(outputStream)
    pdfDoc.close()
}
