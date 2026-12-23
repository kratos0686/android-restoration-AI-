package com.restorationai.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric for org.json, which is only a stub in plain JVM tests.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FieldLogParserTest {

    private val rooms = listOf("Kitchen", "Master bath", "Bath", "Executive Boardroom")

    @Test
    fun readsAirMoistureRoomAndToDos() {
        val log = FieldLogParser.parse(
            "Executive Boardroom reading 74.2°F, 48.5% RH, North drywall wicking at 27.6% MC. Add 32 LF of 24-inch CAT 2 flood cut.",
            rooms
        )
        assertEquals("Executive Boardroom", log.roomName)
        assertEquals(74.2, log.tempF!!, 0.0)
        assertEquals(48.5, log.rh!!, 0.0)
        assertEquals(27.6, log.mc!!, 0.0)
        assertEquals("Drywall", log.material)
        assertEquals("North", log.location)
        assertEquals(listOf("Add 32 LF of 24-inch CAT 2 flood cut"), log.tasks)
    }

    @Test
    fun spokenWordsWorkToo() {
        val log = FieldLogParser.parse(
            "master bath 72 degrees humidity 41 percent. sill plate moisture 17.5 on the east wall. need to pull the baseboard",
            rooms
        )
        assertEquals("Master bath", log.roomName)
        assertEquals(72.0, log.tempF!!, 0.0)
        assertEquals(41.0, log.rh!!, 0.0)
        assertEquals(17.5, log.mc!!, 0.0)
        assertEquals("Sill plate", log.material)
        assertEquals("East wall", log.location)
        assertEquals(listOf("Need to pull the baseboard"), log.tasks)
    }

    @Test
    fun nothingIsMadeUp() {
        val log = FieldLogParser.parse("Talked to the owner about the insurance adjuster", rooms)
        assertNull(log.tempF)
        assertNull(log.rh)
        assertNull(log.mc)
        assertNull(log.roomName)
        assertTrue(log.isEmpty)
    }

    @Test
    fun geminiAnswerIsCheckedAndGapsFilledFromThePhone() {
        val json = """{"roomName":"the kitchen","tempF":75,"rhPercent":140,"mcPercent":null,"material":"Drywall","location":null,"tasks":["Bring 2 dehus"]}"""
        val ai = FieldLogParser.fromGeminiJson(json, rooms)!!
        assertEquals("Kitchen", ai.roomName)
        assertEquals(75.0, ai.tempF!!, 0.0)
        assertNull(ai.rh) // out of range, dropped
        assertTrue(ai.readByGemini)

        val local = FieldLogParser.parse("Kitchen 75 F 45% RH, drywall 22% MC", rooms)
        val merged = FieldLogParser.merge(ai, local)
        assertEquals(45.0, merged.rh!!, 0.0)
        assertEquals(22.0, merged.mc!!, 0.0)
        assertEquals(listOf("Bring 2 dehus"), merged.tasks)
    }

    @Test
    fun roomNamesMatchWholeWordsOnly() {
        assertNull(FieldLogParser.matchRoom("guest bathroom ceiling", listOf("Bath")))
        assertEquals("Bath", FieldLogParser.matchRoom("hall bath, 70 F", listOf("Bath", "Kitchen")))
        assertEquals("Master bath", FieldLogParser.matchRoom("MASTER BATH floor", rooms))
    }

    @Test
    fun moistureBarrierThicknessIsNotAReading() {
        assertNull(FieldLogParser.parse("Laid moisture barrier 6 mil in the crawlspace", rooms).mc)
        assertEquals(17.5, FieldLogParser.parse("sill plate moisture 17.5", rooms).mc!!, 0.0)
    }

    @Test
    fun badGeminiAnswerFallsBack() {
        assertNull(FieldLogParser.fromGeminiJson("not json", rooms))
    }
}
