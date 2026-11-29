package com.classicmoments.studio

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import com.classicmoments.albums.AlbumTheme

/** Presentation palette only; never changes pixels in the user's media. */
@Composable
internal fun AlbumPresentationTheme(theme: AlbumTheme, content: @Composable () -> Unit) {
    val colors = when (theme) {
        AlbumTheme.CLASSIC -> lightColorScheme(primary = Color(0xFF70543C),
            onPrimary = Color.White, background = Color(0xFFFBF8F3), surface = Color(0xFFFBF8F3),
            onSurface = Color(0xFF231A14), onBackground = Color(0xFF231A14))
        AlbumTheme.MIDNIGHT -> darkColorScheme(primary = Color(0xFFE8C875),
            onPrimary = Color(0xFF302500), background = Color(0xFF111827), surface = Color(0xFF111827),
            onSurface = Color(0xFFF1F3F9), onBackground = Color(0xFFF1F3F9))
        AlbumTheme.GARDEN -> lightColorScheme(primary = Color(0xFF2D6443),
            onPrimary = Color.White, background = Color(0xFFF3F8F1), surface = Color(0xFFF3F8F1),
            onSurface = Color(0xFF17251A), onBackground = Color(0xFF17251A))
    }
    val base = Typography()
    val family = if (theme == AlbumTheme.CLASSIC) FontFamily.Serif else FontFamily.SansSerif
    MaterialTheme(colorScheme = colors, typography = base.copy(
        titleLarge = base.titleLarge.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family)), content = content)
}
