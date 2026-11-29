package com.classicmoments.studio
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
class LauncherIconTest {
    @Test fun adaptiveIconHasForegroundBackgroundAndThemedLayerWhenSupported() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = context.resources.getIdentifier("ic_launcher", "mipmap", context.packageName)
        assertTrue(id != 0)
        assertEquals(id, context.applicationInfo.icon)
        val icon = context.resources.getDrawable(id, context.theme)
        assertTrue(icon is AdaptiveIconDrawable)
        icon as AdaptiveIconDrawable
        assertNotNull(icon.foreground); assertNotNull(icon.background)
        if (Build.VERSION.SDK_INT >= 33) assertNotNull(icon.monochrome)
    }
}
