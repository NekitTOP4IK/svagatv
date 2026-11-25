package com.github.andreyasadchy.xtra.ui.player.debug

import com.github.andreyasadchy.xtra.devtools.DebugSection
import com.github.andreyasadchy.xtra.model.chat.RoomState
import com.github.andreyasadchy.xtra.ui.chat.ChatDebugTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerDebugFormattingTest {

    @Test
    fun formatsBitratesBytesAndDurations() {
        assertEquals("6.2 Мбит/с", PlayerDebugReport.bps(6_200_000))
        assertEquals("850 кбит/с", PlayerDebugReport.bps(850_000))
        assertEquals("1.50 МБ", PlayerDebugReport.bytes(1_572_864))
        assertEquals("512 Б", PlayerDebugReport.bytes(512))
        assertEquals("2300 мс", PlayerDebugReport.ms(2_300))
        assertEquals("1:05", PlayerDebugReport.ms(65_000))
        assertEquals("1:01:05", PlayerDebugReport.ms(3_665_000))
        assertEquals("—", PlayerDebugReport.ms(-1))
    }

    @Test
    fun tellsSoftwareDecodersApart() {
        assertTrue(PlayerDebugReport.isSoftwareDecoder("c2.android.avc.decoder"))
        assertTrue(PlayerDebugReport.isSoftwareDecoder("OMX.google.h264.decoder"))
        assertFalse(PlayerDebugReport.isSoftwareDecoder("c2.mtk.avc.decoder"))
        assertFalse(PlayerDebugReport.isSoftwareDecoder("OMX.qcom.video.decoder.avc"))
    }

    @Test
    fun explainsRoomState() {
        val rows = ChatDebugTracker.describeRoomState(RoomState("0", "1440", "1", "30", "0")).toMap()
        assertEquals("выкл (0)", rows["Только смайлы"])
        assertEquals("фолловеры от 1440 мин", rows["Только фолловеры"])
        assertEquals("вкл (1)", rows["Без повторов (r9k)"])
        assertEquals("30 с", rows["Медленный режим"])
        assertEquals("выкл (-1)", ChatDebugTracker.describeRoomState(RoomState("0", "-1", "0", "0", "0")).toMap()["Только фолловеры"])
        assertEquals("ещё не приходил", ChatDebugTracker.describeRoomState(null).toMap()["ROOMSTATE"])
    }

    @Test
    fun trackerKeepsLastRoomStateAndLinkState() {
        val tracker = ChatDebugTracker()
        val state = RoomState("1", "0", "0", "0", "1")
        assertEquals(state, tracker.roomState(state))
        assertEquals(null, tracker.roomState(null))
        assertEquals(state, tracker.lastRoomState)

        assertEquals("не используется", tracker.write.describe(exists = false))
        tracker.read.connected()
        assertTrue(tracker.read.describe(exists = true).startsWith("подключён"))
        Thread.sleep(2)
        tracker.read.disconnected("timeout")
        assertTrue(tracker.read.describe(exists = true).endsWith(": timeout"))
    }

    @Test
    fun plainTextHasTitleAndRows() {
        val text = DebugSection("Видео", listOf("Кодек" to "avc1")).toPlainText()
        assertEquals("== Видео ==\nКодек: avc1\n", text)
        assertEquals("—", DebugSection.age(0))
    }
}
