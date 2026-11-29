package com.github.andreyasadchy.xtra.svagaplus

import android.app.Application
import android.graphics.Color
import com.github.andreyasadchy.xtra.util.AvifDecoder
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Server presets as `/api/viewer/presets` returns them (November 2026). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class SvagaPresetPaintTest {

    private fun parse(css: String) = SvagaCssStyleParser.parseViewerStyle("viewer", null, null, css)

    @Test
    fun `image preset becomes an image paint keeping its outline and glow`() {
        val style = parse(
            "background: url(\"https://svagaplus.qzz.io/cdn/shared/paints/pivasik.avif\") center center / cover text;\n" +
                "    color: transparent;\n    -webkit-text-fill-color: transparent;\n" +
                "    filter: drop-shadow(rgb(133, 88, 0) 0px 0px 0.5px) drop-shadow(rgb(133, 88, 0) 0px 0px 0.5px) " +
                "drop-shadow(rgb(133, 88, 0) 0px 0px 0.5px) drop-shadow(rgb(255, 170, 0) 0px 0px 3px);"
        )
        assertNotNull(style.paint)
        val paint = style.paint!!
        assertEquals(SvagaCssStyleParser.TYPE_IMAGE, paint.type)
        assertEquals("https://svagaplus.qzz.io/cdn/shared/paints/pivasik.avif", paint.imageUrl)
        // Three outline passes, then the glow drawn twice to read stronger.
        assertEquals(5, paint.shadows?.size)
        // Shown in the glow colour until the image is loaded.
        assertEquals(Color.rgb(255, 170, 0), style.solidColor)
    }

    @Test
    fun `7TV image layers in presets work the same`() {
        val style = parse("background: url(\"https://cdn.7tv.app/paint/A/layer/B/1x.avif\") center center / cover text; color: transparent;")
        assertEquals(SvagaCssStyleParser.TYPE_IMAGE, style.paint?.type)
        assertEquals("https://cdn.7tv.app/paint/A/layer/B/1x.avif", style.paint?.imageUrl)
    }

    @Test
    fun `glowing gradient presets keep the outline and a doubled glow`() {
        val style = parse(
            "background:\nrepeating-linear-gradient(135deg, #0062ff 0%, #0062ff 100%)\n  center center / cover padding-box text;\n" +
                "color: transparent;\n-webkit-text-fill-color: transparent;\n" +
                "filter:\n  drop-shadow(#00008f 0px 0px 0.1px)\n  drop-shadow(#0062ff 0px 0px 4px);"
        )
        assertEquals("LINEAR_GRADIENT", style.paint?.type)
        assertEquals(listOf(0xFF00008F.toInt(), 0xFF0062FF.toInt(), 0xFF0062FF.toInt()), style.paint?.shadows?.map { it.color })
    }

    @Test
    fun `radial preset with an rgb glow`() {
        val style = parse(
            "background: radial-gradient(circle, rgb(0, 94, 255) 0%, rgb(51, 0, 255) 100%) center center / cover text;\n" +
                "    color: transparent;\n    filter: drop-shadow(rgb(43, 0, 255) 0px 0px 5.1px);"
        )
        assertEquals("RADIAL_GRADIENT", style.paint?.type)
        assertEquals(listOf(Color.rgb(43, 0, 255), Color.rgb(43, 0, 255)), style.paint?.shadows?.map { it.color })
    }

    @Test
    fun `avif sniffing reads the ftyp brand`() {
        fun header(brand: String) = Buffer().write(byteArrayOf(0, 0, 0, 0x1C)).writeUtf8("ftyp$brand").writeUtf8("\u0000\u0000\u0000\u0000")
        assertTrue(AvifDecoder.isAvif(header("avif")))
        assertTrue(AvifDecoder.isAvif(header("avis")))
        assertFalse(AvifDecoder.isAvif(header("heic")))
        assertFalse(AvifDecoder.isAvif(Buffer().writeUtf8("GIF89a")))
    }
}
