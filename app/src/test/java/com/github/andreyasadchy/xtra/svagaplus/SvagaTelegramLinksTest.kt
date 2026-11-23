package com.github.andreyasadchy.xtra.svagaplus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SvagaTelegramLinksTest {

    @Test
    fun recognisesTelegramChatLinks() {
        assertTrue(SvagaTelegramLinks.isTelegramChatLink("https://t.me/svaga_bot?start=link_abc"))
        assertTrue(SvagaTelegramLinks.isTelegramChatLink("https://www.t.me/svaga_bot"))
        assertTrue(SvagaTelegramLinks.isTelegramChatLink("https://telegram.me/svaga_bot"))
        assertTrue(SvagaTelegramLinks.isTelegramChatLink("tg://resolve?domain=svaga_bot"))
    }

    @Test
    fun keepsTelegramLoginAndOtherPagesInTheWebView() {
        assertFalse(SvagaTelegramLinks.isTelegramChatLink("https://oauth.telegram.org/auth?bot_id=1"))
        assertFalse(SvagaTelegramLinks.isTelegramChatLink("https://svagaplus.com/viewer-connect"))
        assertFalse(SvagaTelegramLinks.isTelegramChatLink("https://t.me.evil.example/bot"))
        assertFalse(SvagaTelegramLinks.isTelegramChatLink("not a url"))
    }

    @Test
    fun convertsBotStartLinkToTgScheme() {
        assertEquals(
            "tg://resolve?domain=svaga_bot&start=link_abc.def-1",
            SvagaTelegramLinks.toTgScheme("https://t.me/svaga_bot?start=link_abc.def-1"),
        )
        assertEquals("tg://resolve?domain=svaga_bot", SvagaTelegramLinks.toTgScheme("https://t.me/svaga_bot"))
    }

    @Test
    fun leavesNonBotLinksAlone() {
        assertNull(SvagaTelegramLinks.toTgScheme("https://t.me/+invitehash"))
        assertNull(SvagaTelegramLinks.toTgScheme("https://t.me/c/123/45"))
        assertNull(SvagaTelegramLinks.toTgScheme("tg://resolve?domain=svaga_bot"))
        assertNull(SvagaTelegramLinks.toTgScheme("https://svagaplus.com/viewer"))
    }

    @Test
    fun detectsViewerSettingsPage() {
        assertTrue(SvagaTelegramLinks.isViewerSettingsPage("https://svagaplus.com/viewer/settings"))
        assertTrue(SvagaTelegramLinks.isViewerSettingsPage("http://localhost:5170/viewer/settings/style?x=1"))
        assertFalse(SvagaTelegramLinks.isViewerSettingsPage("https://svagaplus.com/viewer-connect?code=1"))
        assertFalse(SvagaTelegramLinks.isViewerSettingsPage("https://svagaplus.com/viewer/settingsx"))
    }
}
