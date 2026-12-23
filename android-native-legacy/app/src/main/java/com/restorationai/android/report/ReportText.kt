package com.restorationai.android.report

/**
 * One printable block of a report body. Gemini and the offline fallback both return
 * lightweight Markdown, so it is turned into these blocks before it is drawn onto a PDF page.
 */
sealed class ReportBlock {
    data class Heading(val text: String, val level: Int) : ReportBlock()
    data class Paragraph(val text: String) : ReportBlock()
    data class Bullet(val text: String, val checked: Boolean? = null) : ReportBlock()
    object Divider : ReportBlock()
}

/**
 * Pure Kotlin parsing of the report Markdown, kept free of Android classes so it can be unit tested.
 */
object ReportText {

    private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")
    private val checkboxRegex = Regex("^[-*+•]\\s+\\[([ xX])]\\s+(.*)$")
    private val bulletRegex = Regex("^[-*+•]\\s+(.*)$")
    private val dividerRegex = Regex("^(-{3,}|\\*{3,}|_{3,})$")

    fun parse(markdown: String): List<ReportBlock> {
        val blocks = mutableListOf<ReportBlock>()
        val paragraph = StringBuilder()

        fun flushParagraph() {
            if (paragraph.isNotBlank()) {
                blocks += ReportBlock.Paragraph(paragraph.toString().trim())
            }
            paragraph.setLength(0)
        }

        markdown.replace("\r\n", "\n").lines().forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.isEmpty() -> flushParagraph()
                dividerRegex.matches(line) -> {
                    flushParagraph()
                    blocks += ReportBlock.Divider
                }
                headingRegex.matches(line) -> {
                    flushParagraph()
                    val match = headingRegex.find(line)!!
                    val text = stripInline(match.groupValues[2])
                    if (text.isNotEmpty()) {
                        blocks += ReportBlock.Heading(text, match.groupValues[1].length)
                    }
                }
                checkboxRegex.matches(line) -> {
                    flushParagraph()
                    val match = checkboxRegex.find(line)!!
                    blocks += ReportBlock.Bullet(
                        text = stripInline(match.groupValues[2]),
                        checked = match.groupValues[1].isNotBlank()
                    )
                }
                bulletRegex.matches(line) -> {
                    flushParagraph()
                    blocks += ReportBlock.Bullet(stripInline(bulletRegex.find(line)!!.groupValues[1]))
                }
                else -> {
                    if (paragraph.isNotEmpty()) paragraph.append(' ')
                    paragraph.append(stripInline(line))
                }
            }
        }
        flushParagraph()
        return blocks
    }

    /** Removes inline Markdown markers (bold, italics, code, links) and keeps the words. */
    fun stripInline(text: String): String {
        return text
            .replace(Regex("\\[([^\\]]+)]\\(([^)]+)\\)"), "$1")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace(Regex("(?<![\\w*])\\*(?!\\s)([^*]+?)(?<!\\s)\\*(?![\\w*])"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /** A file name that is safe on every share target, e.g. "Smith_Basement_compliance_2026-11-23.pdf". */
    fun fileName(projectName: String?, reportKind: String, dateStamp: String): String {
        val base = (projectName ?: "Restoration_report")
            .replace(Regex("[^A-Za-z0-9]+"), "_")
            .trim('_')
            .take(40)
            .ifEmpty { "Restoration_report" }
        val kind = reportKind.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifEmpty { "report" }
        return "${base}_${kind}_$dateStamp.pdf"
    }
}
