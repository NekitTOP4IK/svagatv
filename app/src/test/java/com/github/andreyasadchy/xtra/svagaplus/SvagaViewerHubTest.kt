package com.github.andreyasadchy.xtra.svagaplus

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SvagaViewerHubTest {

    private val json = Json { ignoreUnknownKeys = true }
    private fun obj(raw: String) = json.parseToJsonElement(raw).jsonObject
    private val resolve: (String?) -> String? = { it?.let { p -> if (p.startsWith("/")) "https://svagaplus.com$p" else p } }

    @Test
    fun `css matches the server for colour, gradient, preset and effects`() {
        assertEquals("color: #ff0000;", SvagaStyleCss.build(color = "#ff0000"))
        assertEquals(
            "background: linear-gradient(90deg, #a 0%, #b 100%); -webkit-background-clip: text; -webkit-text-fill-color: transparent;",
            SvagaStyleCss.build(gradient = "linear-gradient(90deg, #a 0%, #b 100%)"),
        )
        val effects = SvagaNameEffects(strokeColor = "#111111", strokeWidth = 1f, glowColor = "#9146ff", glowBlur = 6f)
        assertEquals(
            "color: #fff000; filter: drop-shadow(1px 0 0 #111111) drop-shadow(-1px 0 0 #111111) drop-shadow(0 1px 0 #111111) drop-shadow(0 -1px 0 #111111) drop-shadow(0 0 6px #9146ff);",
            SvagaStyleCss.build(color = "#fff000", effects = effects),
        )
        // A preset wins and drops effects, like the server.
        assertEquals("color: gold;", SvagaStyleCss.build(color = "#fff000", presetCss = "color: gold", effects = effects))
        assertEquals("0.25", SvagaStyleCss.number(0.25f))
        assertEquals("2", SvagaStyleCss.number(2f))
    }

    @Test
    fun `hex helpers round trip`() {
        assertEquals("#9146ff", SvagaStyleCss.hex(SvagaStyleCss.parseHex("#9146FF")!!))
        assertEquals("#ffaa00", SvagaStyleCss.hex(SvagaStyleCss.parseHex("#fa0")!!))
        assertNull(SvagaStyleCss.parseHex("red"))
        assertTrue(SvagaStyleCss.isHexColor("#a1b2c3"))
        assertFalse(SvagaStyleCss.isHexColor("#a1b2c3ff"))
    }

    @Test
    fun `gradient spec parses what it writes and refuses the rest`() {
        val spec = SvagaGradientSpec(radial = false, angle = 45, stops = listOf(SvagaGradientSpec.Stop("#ff0000", 0f), SvagaGradientSpec.Stop("#00ff00", 50f), SvagaGradientSpec.Stop("#0000ff", 100f)))
        assertEquals("linear-gradient(45deg, #ff0000 0%, #00ff00 50%, #0000ff 100%)", spec.toCss())
        assertEquals(spec, SvagaGradientSpec.parse(spec.toCss()))
        val radial = SvagaGradientSpec(radial = true)
        assertEquals(radial.copy(angle = 180), SvagaGradientSpec.parse(radial.toCss()))
        assertEquals(listOf(0f, 100f), SvagaGradientSpec.parse("linear-gradient(90deg, #fff, #000)")!!.stops.map { it.position })
        assertNull(SvagaGradientSpec.parse("conic-gradient(#fff, #000)"))
        assertNull(SvagaGradientSpec.parse("linear-gradient(to right, #fff 0%, #000 100%)"))
        assertNull(SvagaGradientSpec.parse("linear-gradient(90deg, rgba(0,0,0,.5) 0%, #000 100%)"))
    }

    @Test
    fun `adding a gradient colour keeps the other positions`() {
        val spec = SvagaGradientSpec(stops = listOf(
            SvagaGradientSpec.Stop("#ff0000", 0f), SvagaGradientSpec.Stop("#00ff00", 25f), SvagaGradientSpec.Stop("#0000ff", 50f),
        ))
        val (added, index) = spec.withAddedStop()
        assertEquals(listOf(0f, 25f, 50f, 75f), added.stops.map { it.position })
        assertEquals(3, index)
        assertEquals("#0000ff", added.stops[3].color)
        // Out-of-order stops still give valid CSS.
        val shuffled = SvagaGradientSpec(stops = listOf(SvagaGradientSpec.Stop("#000000", 80f), SvagaGradientSpec.Stop("#ffffff", 10f)))
        assertEquals("linear-gradient(90deg, #ffffff 10%, #000000 80%)", shuffled.toCss())
    }

    @Test
    fun `draft builds the website save body`() {
        val none = SvagaStyleDraft().toRequestJson()
        assertEquals("true", none["clear_color"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, none["font_preset_id"])
        assertEquals(JsonNull, none["name_effects"])

        val color = SvagaStyleDraft(mode = SvagaStyleDraft.Mode.COLOR, color = "#ABCDEF", fontPresetId = 3,
            effects = SvagaNameEffects(glowColor = "#ffffff", glowBlur = 4f)).toRequestJson()
        assertEquals("#abcdef", color["name_color"]!!.jsonPrimitive.content)
        assertEquals("3", color["font_preset_id"]!!.jsonPrimitive.content)
        assertEquals("#ffffff", (color["name_effects"] as JsonObject)["glow_color"]!!.jsonPrimitive.content)
        assertFalse((color["name_effects"] as JsonObject).containsKey("stroke_color"))

        val preset = SvagaStyleDraft(mode = SvagaStyleDraft.Mode.PRESET, presetId = 7,
            effects = SvagaNameEffects(strokeColor = "#000000", strokeWidth = 1f)).toRequestJson()
        assertEquals("7", preset["preset_id"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, preset["name_effects"])
    }

    @Test
    fun `draft restores saved styles`() {
        assertEquals(SvagaStyleDraft.Mode.PRESET, SvagaStyleDraft.from(SvagaSavedStyle(presetId = 2, nameColor = "#ffffff")).mode)
        val raw = SvagaStyleDraft.from(SvagaSavedStyle(nameGradient = "conic-gradient(red, blue)"))
        assertEquals(SvagaStyleDraft.Mode.GRADIENT, raw.mode)
        assertEquals("conic-gradient(red, blue)", raw.gradientCss)
        assertEquals("#123456", SvagaStyleDraft.from(SvagaSavedStyle(nameColor = "#123456")).color)
        assertEquals(SvagaStyleDraft.Mode.NONE, SvagaStyleDraft.from(null).mode)
        val saved = SvagaStyleDraft(mode = SvagaStyleDraft.Mode.COLOR, color = "#112233").toSavedStyle("color: #112233;")
        assertEquals(SvagaStyleDraft(mode = SvagaStyleDraft.Mode.COLOR, color = "#112233"), SvagaStyleDraft.from(saved))
    }

    @Test
    fun `parses channels with unlocks`() {
        val body = obj("""
            {"success":true,"channels":[{"channel_name":"Olesha","viewer_colors_enabled":true,"avatar_url":"/cdn/a.png",
             "current_color":{"name_color":"#ff0000","name_gradient":null,"preset_id":null,"font_preset_id":5,
               "name_effects":{"stroke_color":"#111111","stroke_width":1.5},"name_css":"color: #ff0000;","style_source":"custom"},
             "style_unlocks":{"months":2,"is_owner":false,
               "categories":{"color":{"required":1,"unlocked":true},"gradient":{"required":3,"unlocked":false},"glow":{"required":"closed","unlocked":false}},
               "color_presets":{"4":{"required":6,"unlocked":false}},"font_presets":{}}}]}
        """)
        val channel = SvagaViewerParsers.channels(body, resolve).single()
        assertEquals("olesha", channel.channelName)
        assertEquals("https://svagaplus.com/cdn/a.png", channel.avatarUrl)
        assertEquals("#ff0000", channel.current!!.nameColor)
        assertEquals(5, channel.current!!.fontPresetId)
        assertEquals(1.5f, channel.current!!.effects!!.strokeWidth)
        assertFalse(channel.unlocks.category("gradient").unlocked)
        assertEquals(3, channel.unlocks.category("gradient").requiredMonths)
        assertTrue(channel.unlocks.category("glow").closed)
        assertFalse(channel.unlocks.colorPreset(4).unlocked)
        assertTrue(channel.unlocks.category("font").unlocked)
    }

    @Test
    fun `parses slots, collection, subscriptions and errors`() {
        val slots = SvagaViewerParsers.slots(obj("""{"slots":[{"slot_index":2,"kind":"color","value":"#abcdef","is_empty":false},{"slot_index":1,"kind":null,"value":null,"is_empty":true}]}"""))
        assertEquals(10, slots.size)
        assertTrue(slots[0].isEmpty)
        assertEquals("#abcdef", slots[1].value)

        val collection = SvagaViewerParsers.collection(obj("""{"success":true,"data":{"selected_badge_id":"b1","badges":[{"id":"b1","name":"Кот","image_url":"/cdn/c.png","rarity":"epic","is_animated":true}]}}"""), resolve)
        assertEquals("b1", collection.selectedId)
        assertEquals("https://svagaplus.com/cdn/c.png", collection.badges.single().imageUrl)

        val subs = SvagaViewerParsers.subscriptions(obj("""{"subscriptions":[
            {"subscription_id":1,"channel_name":"a","subscription_streak":2,"total_subscription_months":4,"is_active":false,"is_banned":false,"badge_tiers":[{"months_required":6,"badge_url":"x"},{"months_required":1,"badge_url":"y"}]},
            {"subscription_id":2,"channel_name":"b","total_subscription_months":1,"is_active":true,"is_banned":false,"badge_tiers":[]}]}"""), resolve)
        assertEquals(listOf("b", "a"), subs.map { it.channelName })
        assertEquals(listOf(1, 6), subs[1].tiers.map { it.monthsRequired })
        assertEquals("1", subs[1].id)

        val failure = SvagaViewerParsers.failure(403, obj("""{"success":false,"message":"Пока недоступно","code":"style_locked","locked":[{"part":"gradient","required":3}]}"""))
        assertEquals("style_locked", failure.code)
        assertEquals(listOf("gradient"), failure.locked)
        assertEquals("Badge is not currently owned", SvagaViewerParsers.failure(409, obj("""{"error":"Badge is not currently owned"}""")).message)
    }
}
