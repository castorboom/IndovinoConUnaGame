package it.indovinoconuna.app.tv

import android.app.Application
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.robolectric.annotation.Config

/** Una TV 1920×1080 guidata dal telecomando. */
@Config(
    sdk = [36],
    application = Application::class,
    qualifiers = "w1920dp-h1080dp-land-television-mdpi-notouch-nokeys-dpad",
)
abstract class TvTest : SceneTest() {
    @Before
    fun setUpTv() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }
}
