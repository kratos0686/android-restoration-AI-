package com.restorationai.android.sync.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MeterTextParserTest {

    @Test
    fun parsesFahrenheitAndRh() {
        val r = MeterTextParser.parse(listOf("72.4 °F 45.2 %RH"))
        assertEquals(72.4, r.tempF!!, 0.001)
        assertEquals(45.2, r.rh!!, 0.001)
        assertEquals(1.0, r.confidence, 0.001)
    }

    @Test
    fun numberAndUnitOnSeparateLines() {
        val r = MeterTextParser.parse(listOf("68.0", "°F", "51.3", "%RH"))
        assertEquals(68.0, r.tempF!!, 0.001)
        assertEquals(51.3, r.rh!!, 0.001)
    }

    @Test
    fun convertsCelsius() {
        val r = MeterTextParser.parse(listOf("22.5°C", "50%RH"))
        assertEquals(72.5, r.tempF!!, 0.001)
        assertEquals(50.0, r.rh!!, 0.001)
    }

    @Test
    fun dropsRhOver100() {
        val r = MeterTextParser.parse(listOf("RH 145%"))
        assertNull(r.rh)
        assertEquals(0.0, r.confidence, 0.001)
    }

    @Test
    fun dropsGarbageLikeSegmentTestPattern() {
        val r = MeterTextParser.parse(listOf("88.8.8"))
        assertTrue(r.isEmpty)
        assertEquals(0.0, r.confidence, 0.001)
    }

    @Test
    fun moistureOnlyMeter() {
        val r = MeterTextParser.parse(listOf("18.5 %MC"))
        assertEquals(18.5, r.moisture!!, 0.001)
        assertNull(r.rh)
        assertEquals(1.0, r.confidence, 0.001)
    }

    @Test
    fun moistureLabelBeforeNumber() {
        val r = MeterTextParser.parse(listOf("WME", "22"))
        assertEquals(22.0, r.moisture!!, 0.001)
    }

    @Test
    fun rhLabelBeforeNumberDoesNotStealTemperature() {
        val r = MeterTextParser.parse(listOf("RH 45.2% 72.4F"))
        assertEquals(45.2, r.rh!!, 0.001)
        assertEquals(72.4, r.tempF!!, 0.001)
    }

    @Test
    fun barePercentWithTemperatureIsRh() {
        val r = MeterTextParser.parse(listOf("70.1°F", "38%"))
        assertEquals(38.0, r.rh!!, 0.001)
        assertNull(r.moisture)
    }

    @Test
    fun onlyTemperatureIsHalfConfident() {
        val r = MeterTextParser.parse(listOf("75 °F"))
        assertEquals(0.5, r.confidence, 0.001)
    }

    @Test
    fun fallsBackToServerWhenLowConfidenceAndOnline() = runBlocking {
        var serverCalls = 0
        val ocr = MeterOcr(
            recognizer = { listOf("glare") },
            server = { serverCalls++; MeterReading.of(null, 75.0, 40.0) },
            isOnline = { true }
        )
        val r = ocr.read(File("meter.jpg"))
        assertEquals(1, serverCalls)
        assertEquals(40.0, r.rh!!, 0.001)
    }

    @Test
    fun doesNotCallServerOffline() = runBlocking {
        var serverCalls = 0
        val ocr = MeterOcr(
            recognizer = { listOf("garbage") },
            server = { serverCalls++; MeterReading.of(null, 75.0, 40.0) },
            isOnline = { false }
        )
        val r = ocr.read(File("meter.jpg"))
        assertEquals(0, serverCalls)
        assertTrue(r.isEmpty)
    }

    @Test
    fun serverAnswerIsRangeChecked() {
        val r = MeterOcrResponse(moisture = null, tempF = 70.0, rh = 130.0, confidence = 0.9).toReading()
        assertNull(r.rh)
        assertEquals(0.5, r.confidence, 0.001)
    }
}
