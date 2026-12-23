package com.restorationai.android.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportTextTest {

    @Test
    fun `parses headings, bullets, checkboxes, dividers and paragraphs`() {
        val markdown = """
            ### RESTORATION-AI COMPLIANCE CHECKLIST
            **Project Audited:** Smith Basement

            ---

            - [x] **Category of Water Verification:** Determined Category 2.
            - [ ] **Structural Equilibrium Check:** Monitored.
            - Air movers positioned at 45 degrees.

            #### 1. Site Status
            The technician completed checks.
            Drying is on target.
        """.trimIndent()

        val blocks = ReportText.parse(markdown)

        assertEquals(
            listOf(
                ReportBlock.Heading("RESTORATION-AI COMPLIANCE CHECKLIST", 3),
                ReportBlock.Paragraph("Project Audited: Smith Basement"),
                ReportBlock.Divider,
                ReportBlock.Bullet("Category of Water Verification: Determined Category 2.", checked = true),
                ReportBlock.Bullet("Structural Equilibrium Check: Monitored.", checked = false),
                ReportBlock.Bullet("Air movers positioned at 45 degrees."),
                ReportBlock.Heading("1. Site Status", 4),
                ReportBlock.Paragraph("The technician completed checks. Drying is on target.")
            ),
            blocks
        )
    }

    @Test
    fun `strips inline markdown but keeps the words`() {
        assertEquals(
            "Field notes: \" Ceiling leak \" see S500",
            ReportText.stripInline("Field notes: *\" Ceiling leak \"* see [S500](https://iicrc.org)")
        )
        assertEquals("Use LGR units", ReportText.stripInline("Use `LGR` __units__"))
        assertEquals("2 * 3 = 6", ReportText.stripInline("2 * 3 = 6"))
    }

    @Test
    fun `empty or blank text gives no blocks`() {
        assertTrue(ReportText.parse("").isEmpty())
        assertTrue(ReportText.parse("   \n\n ").isEmpty())
    }

    @Test
    fun `file name is safe for share targets`() {
        assertEquals(
            "Smith_Residence_Basement_compliance_2026-11-23_0915.pdf",
            ReportText.fileName("Smith Residence / Basement!", "compliance", "2026-11-23_0915")
        )
        assertEquals(
            "Restoration_report_analytics_2026-11-23_0915.pdf",
            ReportText.fileName(null, "analytics", "2026-11-23_0915")
        )
        assertEquals(
            "Restoration_report_report_2026-11-23_0915.pdf",
            ReportText.fileName("///", "", "2026-11-23_0915")
        )
    }
}
