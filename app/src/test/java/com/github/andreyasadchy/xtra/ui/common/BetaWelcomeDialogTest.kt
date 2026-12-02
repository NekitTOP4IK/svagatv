package com.github.andreyasadchy.xtra.ui.common

import android.app.Application
import android.content.res.Configuration
import androidx.core.content.edit
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.util.C
import com.github.andreyasadchy.xtra.util.prefs
import java.util.Locale
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(application = Application::class, sdk = [28])
class BetaWelcomeDialogTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test fun `shows until the person has seen it once`() {
        val prefs = context.prefs()
        prefs.edit { remove(C.BETA_WELCOME_SHOWN) }
        assertTrue(BetaWelcomeDialog.shouldShow(prefs))
        prefs.edit { putBoolean(C.BETA_WELCOME_SHOWN, true) }
        assertFalse(BetaWelcomeDialog.shouldShow(prefs))
    }

    @Test fun `both languages link to issues and the viewer hub`() {
        for (locale in listOf("en", "ru")) {
            val configuration = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(locale)) }
            val message = context.createConfigurationContext(configuration).getString(R.string.beta_welcome_message)
            assertTrue(locale, message.contains("href=\"https://github.com/NekitTOP4IK/svagatv/issues\""))
            assertTrue(locale, message.contains("href=\"https://svagaplus.com/viewer/suggestions\""))
        }
    }
}
