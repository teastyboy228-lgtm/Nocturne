package com.shadow.nocturne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticReportTest {

    @Test
    fun countsChecksByStatus() {
        val report = DiagnosticReport()

        report.check(CheckStatus.OK, "a")
        report.check(CheckStatus.OK, "b")
        report.check(CheckStatus.WARN, "c")
        report.check(CheckStatus.FAIL, "d")
        report.check(CheckStatus.INFO, "e")

        assertEquals(2, report.okCount)
        assertEquals(1, report.warnCount)
        assertEquals(1, report.failCount)
    }

    @Test
    fun verdictReflectsWorstStatus() {
        val clean = DiagnosticReport().apply { check(CheckStatus.OK, "ok") }
        val warned = DiagnosticReport().apply { check(CheckStatus.WARN, "w") }
        val failed = DiagnosticReport().apply { check(CheckStatus.FAIL, "f") }

        assertEquals("Критичных проблем не найдено", clean.verdict())
        assertTrue(warned.verdict().startsWith("Есть предупреждения"))
        assertTrue(failed.verdict().startsWith("ЕСТЬ ОШИБКИ"))
    }

    @Test
    fun issuesAreListedAtTheTopOfTheFile() {
        val report = DiagnosticReport()

        report.title("Заголовок")
        report.section("Раздел")
        report.check(CheckStatus.OK, "всё хорошо")
        report.check(CheckStatus.WARN, "проблема")

        val text = report.build()

        assertTrue(text.indexOf("Что требует внимания") < text.indexOf("-- Раздел --"))
        assertTrue(text.contains("[ВНИМАНИЕ] проблема"))
        assertTrue(text.contains("[OK] всё хорошо"))
    }

    @Test
    fun percentileUsesNearestRank() {
        assertEquals(0L, percentile(emptyList(), 95.0))
        assertEquals(10L, percentile(listOf(10L, 20L, 30L, 40L), 0.0))
        assertEquals(30L, percentile(listOf(40L, 10L, 30L, 20L), 50.0))
        assertEquals(40L, percentile(listOf(10L, 20L, 30L, 40L), 100.0))
        assertEquals(96L, percentile((1L..100L).toList(), 95.0))
    }
}
