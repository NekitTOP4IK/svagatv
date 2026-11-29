package com.github.andreyasadchy.xtra.util.chat

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** 7TV Event API `emote_set.update` bodies: entries carry the set name, data the library name. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class StvEmoteSetUpdateTest {

    private fun entry(setName: String, libraryName: String, flags: Int = 0) = JSONObject(
        """{"id":"E","name":"$setName","flags":$flags,"data":{"id":"E","name":"$libraryName","flags":256,"animated":true,
           "host":{"url":"//cdn.7tv.app/emote/E","files":[{"name":"1x.webp","format":"WEBP"}]}}}"""
    )

    @Test
    fun `an emote added under an alias is matched by the alias`() {
        val body = JSONObject().put("id", "SET").put("pushed", org.json.JSONArray().put(JSONObject().put("key", "emotes").put("value", entry("BOOM", "boomExplosion"))))
        val result = StvEventApiUtils.parseEmoteSetUpdate(body, useWebp = true, channelStvEmoteSetId = "SET")!!
        assertEquals(listOf("BOOM"), result.added.map { it.name })
        assertTrue(result.channelSet)
    }

    @Test
    fun `a rename swaps the old set name for the new one`() {
        val body = JSONObject().put("id", "SET").put("updated", org.json.JSONArray().put(
            JSONObject().put("key", "emotes").put("old_value", entry("boom", "boomExplosion")).put("value", entry("BOOM", "boomExplosion"))
        ))
        val (old, new) = StvEventApiUtils.parseEmoteSetUpdate(body, useWebp = true, channelStvEmoteSetId = "SET")!!.updated.single()
        assertEquals("boom", old.name)
        assertEquals("BOOM", new.name)
    }

    @Test
    fun `zero width comes from the set entry flags`() {
        val body = JSONObject().put("id", "SET").put("pushed", org.json.JSONArray()
            .put(JSONObject().put("key", "emotes").put("value", entry("Overlay", "Overlay", flags = 1)))
            .put(JSONObject().put("key", "emotes").put("value", entry("Plain", "Plain"))))
        val added = StvEventApiUtils.parseEmoteSetUpdate(body, useWebp = true, channelStvEmoteSetId = "SET")!!.added
        assertEquals(listOf(true, false), added.map { it.isOverlayEmote })
    }
}
