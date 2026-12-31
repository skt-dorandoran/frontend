package org.duckdns.dorandoran.callaiassistant.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import org.duckdns.dorandoran.callaiassistant.screens.ScreenTestApp
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = ScreenTestApp::class)
class DumpColorsTest {
    @Test
    fun dump() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val lines = listOf("light" to dynamicLightColorScheme(context), "dark" to dynamicDarkColorScheme(context)).flatMap { (name, scheme) ->
            ColorScheme::class.java.methods.filter { it.name.startsWith("get") && it.name.contains("-0d7_KjU") && it.parameterCount == 0 }
                .sortedBy { it.name }
                .map { "$name,${it.name.removePrefix("get").substringBefore('-')},%08X".format(Color((it.invoke(scheme) as Long).toULong()).toArgb()) }
        }
        File("build/outputs/screens").mkdirs()
        File("build/outputs/screens/colors-dynamic.csv").writeText(lines.joinToString("\n"))
    }
}
