package com.restorationai.android.report

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import com.restorationai.android.data.ProjectEntity
import com.restorationai.android.data.ReadingEntity
import com.restorationai.android.data.EquipmentSizing
import com.restorationai.android.data.MoisturePins
import com.restorationai.android.data.MoisturePointEntity
import com.restorationai.android.data.RoomEntity
import com.restorationai.android.data.SignatureEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Everything that goes into one exported report. */
data class ReportPdfInput(
    val project: ProjectEntity?,
    /** Short report kind, such as "narrative", "compliance", "billing" or "analytics". */
    val reportKind: String,
    val reportTitle: String,
    val reportBody: String,
    val readings: List<ReadingEntity>,
    val rooms: List<RoomEntity>,
    val signatures: List<SignatureEntity> = emptyList(),
    val moisturePoints: List<MoisturePointEntity> = emptyList(),
    val generatedAt: Long = System.currentTimeMillis()
)

/**
 * Builds a real, paginated PDF with android.graphics.pdf.PdfDocument and hands it to the
 * Android share sheet through a FileProvider URI.
 */
object ReportPdfExporter {

    // US Letter at 72 points per inch.
    private const val PAGE_WIDTH = 612
    private const val PAGE_HEIGHT = 792
    private const val MARGIN = 48f
    private const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN
    private const val HEADER_BOTTOM = MARGIN + 22f
    private const val FOOTER_TOP = PAGE_HEIGHT - MARGIN + 8f

    private const val REPORTS_DIR = "reports"
    private const val AUTHORITY_SUFFIX = ".reports.fileprovider"

    private val accent = Color.rgb(0, 120, 140)
    private val muted = Color.rgb(100, 110, 120)
    private val rule = Color.rgb(205, 212, 218)

    suspend fun export(context: Context, input: ReportPdfInput): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, REPORTS_DIR).apply { mkdirs() }
        // Keep the cache small: only the most recent exports are needed for sharing.
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach { it.delete() }

        val dateStamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date(input.generatedAt))
        val file = File(dir, ReportText.fileName(input.project?.name, input.reportKind, dateStamp))

        val document = PdfDocument()
        try {
            PageWriter(document, input).writeAll()
            file.outputStream().use { document.writeTo(it) }
        } finally {
            document.close()
        }
        file
    }

    /** Opens the Android share sheet for a file made by [export]. Returns false if nothing can receive it. */
    fun share(context: Context, file: File, subject: String): Boolean {
        val uri = FileProvider.getUriForFile(context, context.packageName + AUTHORITY_SUFFIX, file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TITLE, file.name)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "Share report PDF").apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chooser)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    private class PageWriter(private val document: PdfDocument, private val input: ReportPdfInput) {

        private val titlePaint = textPaint(20f, bold = true, color = Color.BLACK)
        private val h1Paint = textPaint(14.5f, bold = true, color = accent)
        private val h2Paint = textPaint(12.5f, bold = true, color = Color.BLACK)
        private val bodyPaint = textPaint(10.5f)
        private val smallPaint = textPaint(8.5f, color = muted)
        private val tableHeadPaint = textPaint(8.5f, bold = true, color = Color.WHITE)
        private val tablePaint = textPaint(8.5f)
        private val linePaint = Paint().apply { color = rule; strokeWidth = 0.75f }
        private val fillPaint = Paint().apply { style = Paint.Style.FILL }

        private val dateTime = SimpleDateFormat("MMM d, yyyy h:mm a", Locale.US)
        private val shortDateTime = SimpleDateFormat("MM/dd HH:mm", Locale.US)

        private var pageNumber = 0
        private var page: PdfDocument.Page? = null
        private lateinit var canvas: Canvas
        private var y = 0f

        fun writeAll() {
            newPage()
            writeTitleBlock()
            writeReportBody()
            writeReadingsTable()
            writeRooms()
            writeSignatures()
            writeClosingNote()
            finishPage()
        }

        // ---------- pages ----------

        private fun newPage() {
            finishPage()
            pageNumber += 1
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            page = document.startPage(info)
            canvas = page!!.canvas
            drawRunningHeader()
            y = HEADER_BOTTOM + 14f
        }

        private fun finishPage() {
            page?.let {
                drawFooter()
                document.finishPage(it)
            }
            page = null
        }

        private fun ensureSpace(height: Float) {
            if (y + height > FOOTER_TOP - 10f) newPage()
        }

        private fun drawRunningHeader() {
            val left = "RESTORATION-AI FIELD REPORT"
            val right = input.project?.name ?: "All active restorations"
            canvas.drawText(left, MARGIN, MARGIN + 8f, smallPaint)
            val rightText = TextUtils.ellipsize(right, smallPaint, CONTENT_WIDTH / 2, TextUtils.TruncateAt.END).toString()
            canvas.drawText(rightText, PAGE_WIDTH - MARGIN - smallPaint.measureText(rightText), MARGIN + 8f, smallPaint)
            canvas.drawLine(MARGIN, HEADER_BOTTOM, PAGE_WIDTH - MARGIN, HEADER_BOTTOM, linePaint)
        }

        private fun drawFooter() {
            canvas.drawLine(MARGIN, FOOTER_TOP, PAGE_WIDTH - MARGIN, FOOTER_TOP, linePaint)
            val left = "Generated ${dateTime.format(Date(input.generatedAt))}"
            val right = "Page $pageNumber"
            canvas.drawText(left, MARGIN, FOOTER_TOP + 14f, smallPaint)
            canvas.drawText(right, PAGE_WIDTH - MARGIN - smallPaint.measureText(right), FOOTER_TOP + 14f, smallPaint)
        }

        // ---------- sections ----------

        private fun writeTitleBlock() {
            writeWrapped(input.reportTitle, titlePaint, spacingAfter = 6f)
            val project = input.project
            val facts = buildList {
                if (project != null) {
                    add("Job" to project.name)
                    add("Address" to project.address)
                    add("Status" to project.status)
                    add("Opened" to dateTime.format(Date(project.dateCreated)))
                }
                add("Report type" to input.reportKind.replaceFirstChar { it.uppercase() })
                if (project != null) add("Readings logged" to input.readings.size.toString())
            }
            facts.forEach { (label, value) ->
                writeWrapped("$label: $value", bodyPaint, spacingAfter = 1f)
            }
            if (project != null && project.notes.isNotBlank()) {
                y += 4f
                writeWrapped("Field notes: ${project.notes}", bodyPaint, spacingAfter = 0f)
            }
            y += 10f
            sectionRule()
        }

        private fun writeReportBody() {
            sectionHeading("Report")
            val blocks = ReportText.parse(input.reportBody)
            if (blocks.isEmpty()) {
                writeWrapped("No report text was generated.", bodyPaint, spacingAfter = 6f)
                return
            }
            blocks.forEach { block ->
                when (block) {
                    is ReportBlock.Heading -> {
                        y += 4f
                        // Keep a heading with at least two lines of what follows it.
                        ensureSpace(lineHeight(h2Paint) + 2 * lineHeight(bodyPaint))
                        writeWrapped(block.text, if (block.level <= 3) h1Paint else h2Paint, spacingAfter = 4f)
                    }
                    is ReportBlock.Paragraph -> writeWrapped(block.text, bodyPaint, spacingAfter = 6f)
                    is ReportBlock.Bullet -> {
                        val marker = when (block.checked) {
                            true -> "[x]"
                            false -> "[  ]"
                            null -> "•"
                        }
                        writeWrapped(block.text, bodyPaint, spacingAfter = 3f, marker = marker)
                    }
                    ReportBlock.Divider -> {
                        ensureSpace(10f)
                        y += 3f
                        canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, linePaint)
                        y += 8f
                    }
                }
            }
            y += 6f
        }

        private val columns = listOf(
            "Recorded" to 0.15f,
            "Area" to 0.25f,
            "Type" to 0.12f,
            "Temp °F" to 0.11f,
            "RH %" to 0.10f,
            "GPP" to 0.12f,
            "Dew pt °F" to 0.15f
        )

        private fun writeReadingsTable() {
            // Portfolio-wide reports (no single job) have no readings section.
            if (input.project == null) return
            sectionHeading("Psychrometric readings")
            if (input.readings.isEmpty()) {
                writeWrapped("No readings have been logged for this job yet.", bodyPaint, spacingAfter = 8f)
                return
            }
            val rowHeight = 15f
            drawTableHeader(rowHeight)
            input.readings.sortedBy { it.dateRecorded }.forEachIndexed { index, r ->
                if (y + rowHeight > FOOTER_TOP - 10f) {
                    newPage()
                    drawTableHeader(rowHeight)
                }
                if (index % 2 == 1) {
                    fillPaint.color = Color.rgb(243, 246, 248)
                    canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowHeight, fillPaint)
                }
                drawRow(
                    listOf(
                        shortDateTime.format(Date(r.dateRecorded)),
                        r.areaName,
                        r.type,
                        "%.1f".format(Locale.US, r.temperatureF),
                        "%.1f".format(Locale.US, r.relativeHumidity),
                        "%.1f".format(Locale.US, r.gpp),
                        "%.1f".format(Locale.US, r.dewPointF)
                    ),
                    tablePaint,
                    rowHeight
                )
                y += rowHeight
            }
            y += 12f
        }

        private fun drawTableHeader(rowHeight: Float) {
            ensureSpace(rowHeight * 2)
            fillPaint.color = accent
            canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowHeight, fillPaint)
            drawRow(columns.map { it.first }, tableHeadPaint, rowHeight)
            y += rowHeight
        }

        private fun drawRow(cells: List<String>, paint: TextPaint, rowHeight: Float) {
            var x = MARGIN + 4f
            val baseline = y + rowHeight / 2 - (paint.descent() + paint.ascent()) / 2
            cells.forEachIndexed { i, cell ->
                val width = CONTENT_WIDTH * columns[i].second
                val text = TextUtils.ellipsize(cell, paint, width - 6f, TextUtils.TruncateAt.END).toString()
                canvas.drawText(text, x, baseline, paint)
                x += width
            }
        }

        private fun writeRooms() {
            if (input.rooms.isEmpty()) return
            sectionHeading("Rooms and moisture map")
            input.rooms.forEach { room ->
                val spots = MoisturePins.spots(input.moisturePoints.filter { it.roomId == room.id })
                // Rooms from before pins can still hold the old grid's marks; report those too.
                val cells = room.gridStatusString.split(";").filter { it.contains(":") }
                val wet = cells.count { it.substringAfter(":").equals("WET", ignoreCase = true) }
                val dry = cells.count { it.substringAfter(":").equals("DRY", ignoreCase = true) }
                val gridText = "$wet wet / $dry dry points mapped"
                val mapText = when {
                    spots.isNotEmpty() -> {
                        val c = MoisturePins.counts(spots)
                        "${spots.size} moisture spots (${c[MoisturePins.Status.WET]} wet, " +
                            "${c[MoisturePins.Status.DRYING]} drying, ${c[MoisturePins.Status.DRY]} dry)" +
                            if (cells.isNotEmpty()) "; earlier grid: $gridText" else ""
                    }
                    cells.isEmpty() -> "no moisture points mapped"
                    else -> gridText
                }
                val sizing = EquipmentSizing.forRoom(room).summary()
                writeWrapped(
                    "${room.name}: ${room.widthFt} × ${room.heightFt} ft, ${room.floorMaterial} floor, " +
                        "Cat ${room.waterCategory} / Class ${room.waterClass}, " +
                        "dry goal ${"%.0f".format(Locale.US, room.dryGoalGpp)} GPP, $mapText. S500 sizing: $sizing.",
                    bodyPaint,
                    spacingAfter = 3f,
                    marker = "•"
                )
                if (spots.any { it.isPinned }) drawPinPlan(room, spots)
                spots.forEach { spot ->
                    val l = spot.latest
                    val where = if (spot.location.isBlank()) "" else ", ${spot.location}"
                    writeWrapped(
                        "#${spot.number} ${spot.material}$where: ${fmtNum(l.value)} (goal ${fmtNum(l.dryGoal)}), " +
                            "${spot.status.label.lowercase(Locale.US)}, ${spot.history.size} reading" +
                            (if (spot.history.size == 1) "" else "s") + ".",
                        smallPaint,
                        spacingAfter = 1f
                    )
                }
                if (spots.isNotEmpty()) y += 6f
            }
            y += 8f
        }

        /** The room drawn to scale with its numbered moisture pins, coloured wet, drying or dry. */
        private fun drawPinPlan(room: RoomEntity, spots: List<MoisturePins.Spot>) {
            val w = room.widthFt.coerceAtLeast(1).toFloat()
            val l = room.heightFt.coerceAtLeast(1).toFloat()
            val scale = minOf(260f / w, 150f / l)
            val pw = w * scale
            val ph = l * scale
            ensureSpace(ph + 14f)
            val left = MARGIN + 10f
            val top = y + 4f
            val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f; color = accent }
            val grid = Paint().apply { color = Color.rgb(225, 230, 234); strokeWidth = 0.4f }
            val step = if (maxOf(w, l) > 40f) 5 else if (maxOf(w, l) > 16f) 2 else 1
            var gx = step
            while (gx < w) { canvas.drawLine(left + gx * scale, top, left + gx * scale, top + ph, grid); gx += step }
            var gy = step
            while (gy < l) { canvas.drawLine(left, top + gy * scale, left + pw, top + gy * scale, grid); gy += step }
            canvas.drawRect(left, top, left + pw, top + ph, outline)
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val label = textPaint(6.5f, bold = true, color = Color.WHITE).apply { textAlign = Paint.Align.CENTER }
            spots.filter { it.isPinned }.forEach { spot ->
                val cx = left + (spot.x!! * pw).toFloat()
                val cy = top + (spot.y!! * ph).toFloat()
                dot.color = pdfColor(spot.status)
                canvas.drawCircle(cx, cy, 6f, dot)
                canvas.drawText(spot.number.toString(), cx, cy - (label.descent() + label.ascent()) / 2, label)
            }
            canvas.drawText("${room.widthFt} ft", left + pw / 2 - 8f, top + ph + 9f, smallPaint)
            y = top + ph + 14f
        }

        private fun pdfColor(status: MoisturePins.Status): Int = when (status) {
            MoisturePins.Status.WET -> Color.rgb(214, 48, 49)
            MoisturePins.Status.DRYING -> Color.rgb(225, 140, 0)
            MoisturePins.Status.DRY -> Color.rgb(0, 150, 110)
        }

        private fun fmtNum(v: Double): String =
            if (v % 1.0 == 0.0) "%.0f".format(Locale.US, v) else "%.1f".format(Locale.US, v)

        private fun writeSignatures() {
            if (input.signatures.isEmpty()) return
            sectionHeading("Sign-offs")
            val dateFormat = java.text.SimpleDateFormat("MMM d, yyyy h:mm a", Locale.US)
            input.signatures.forEach { sig ->
                val bitmap = android.graphics.BitmapFactory.decodeFile(sig.imagePath)
                val boxHeight = 70f
                ensureSpace(boxHeight + 3 * lineHeight(bodyPaint))
                if (bitmap != null) {
                    val scale = minOf(220f / bitmap.width, boxHeight / bitmap.height)
                    val w = bitmap.width * scale
                    val h = bitmap.height * scale
                    canvas.drawBitmap(bitmap, null, android.graphics.RectF(MARGIN, y, MARGIN + w, y + h), null)
                    canvas.drawLine(MARGIN, y + boxHeight, MARGIN + 240f, y + boxHeight, linePaint)
                    bitmap.recycle()
                    y += boxHeight + 6f
                } else {
                    writeWrapped("(signature image missing)", smallPaint, spacingAfter = 2f)
                }
                writeWrapped(
                    "${sig.signerName}, ${sig.signerRole}. ${sig.purpose}, signed ${dateFormat.format(java.util.Date(sig.signedAt))}.",
                    bodyPaint,
                    spacingAfter = 12f
                )
            }
        }

        private fun writeClosingNote() {
            ensureSpace(40f)
            sectionRule()
            writeWrapped(
                "Report text was compiled by Restoration-AI from the job record and logged psychrometric readings. " +
                    "Readings are as entered or captured on site. Review before submitting to a carrier.",
                smallPaint,
                spacingAfter = 0f
            )
        }

        // ---------- text helpers ----------

        private fun sectionHeading(text: String) {
            y += 4f
            ensureSpace(lineHeight(h1Paint) + 3 * lineHeight(bodyPaint))
            writeWrapped(text.uppercase(Locale.US), h1Paint, spacingAfter = 6f)
        }

        private fun sectionRule() {
            ensureSpace(12f)
            canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, linePaint)
            y += 12f
        }

        private fun lineHeight(paint: TextPaint): Float = paint.fontSpacing

        /**
         * Draws wrapped text line by line so a long paragraph can continue on the next page.
         * With a [marker], the marker hangs in the left gutter and the text is indented.
         */
        private fun writeWrapped(text: String, paint: TextPaint, spacingAfter: Float, marker: String? = null) {
            val indent = if (marker != null) 18f else 0f
            val width = (CONTENT_WIDTH - indent).toInt()
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .build()
            for (line in 0 until layout.lineCount) {
                val height = (layout.getLineBottom(line) - layout.getLineTop(line)).toFloat()
                if (y + height > FOOTER_TOP - 10f) newPage()
                val baseline = y + (layout.getLineBaseline(line) - layout.getLineTop(line))
                if (line == 0 && marker != null) {
                    canvas.drawText(marker, MARGIN, baseline, paint)
                }
                val start = layout.getLineStart(line)
                val end = layout.getLineEnd(line)
                canvas.drawText(text, start, end, MARGIN + indent, baseline, paint)
                y += height
            }
            y += spacingAfter
        }

        private fun textPaint(size: Float, bold: Boolean = false, color: Int = Color.rgb(30, 34, 38)) =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                this.color = color
                typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
            }
    }
}
