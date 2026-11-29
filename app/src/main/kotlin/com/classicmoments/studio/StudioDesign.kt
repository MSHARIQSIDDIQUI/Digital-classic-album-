package com.classicmoments.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.classicmoments.albums.*
import java.io.File

internal val StudioInk = Color(0xFF202A32)
private val StudioGold = Color(0xFFE6CBA6)

@Composable
internal fun StudioTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(colorScheme = lightColorScheme(
        primary = Color(0xFF79572D), onPrimary = Color.White,
        secondary = StudioInk, onSecondary = Color.White,
        background = Color(0xFFF5F2EB), onBackground = StudioInk,
        surface = Color(0xFFFFFDFA), onSurface = StudioInk,
        surfaceVariant = Color(0xFFECE7DF), onSurfaceVariant = Color(0xFF555C66),
        secondaryContainer = Color(0xFFE6ECF1), onSecondaryContainer = StudioInk,
        outline = Color(0xFF80796E)),
        typography = base.copy(
            headlineLarge = base.headlineLarge.copy(fontFamily = FontFamily.Serif, fontSize = 32.sp, lineHeight = 38.sp),
            titleLarge = base.titleLarge.copy(fontFamily = FontFamily.Serif, fontSize = 24.sp, lineHeight = 30.sp),
            titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold)),
        shapes = Shapes(medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp)),
        content = content)
}

@Composable
internal fun StudioBrand() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(color = StudioInk, shape = RoundedCornerShape(12.dp)) {
            Text("CM", Modifier.padding(12.dp), color = StudioGold,
                fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(top = 5.dp)) {
            Text("CLASSIC MOMENTS STUDIO", style = MaterialTheme.typography.labelLarge)
            Text("Your private creative studio", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun StudioLibraryHero(albums: List<Album>) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("A LIFE IN MOMENTS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(if (albums.isEmpty()) "Make room for memories." else "Your collection, beautifully kept.",
            style = MaterialTheme.typography.headlineLarge)
        Text(if (albums.isEmpty()) "Create an album for someone, somewhere or something you love."
            else "${albums.sumOf { it.media.size }} memories across ${albums.size} albums. Open a collection to watch, edit or share.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun StudioAlbumHero(album: Album, mediaFile: (AlbumMedia) -> File?, enabled: Boolean, onPlay: () -> Unit) {
    Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().testTag("album-hero")) {
        Box(Modifier.fillMaxWidth()) {
            StudioCover(album, mediaFile, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .20f), Color.Black.copy(alpha = .85f)))))
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = StudioInk.copy(alpha = .85f), contentColor = Color.White) {
                    Text(album.eventLabel, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(64.dp))
                Text(album.title, color = Color.White, style = MaterialTheme.typography.headlineLarge,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${album.media.count { !it.isVideo }} photos / ${album.media.count { it.isVideo }} videos",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onPlay, enabled = enabled && album.media.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Play album")
            }
        }
    }
}

@Composable
internal fun StudioSection(title: String, subtitle: String? = null) {
    Column(Modifier.padding(top = 12.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
internal fun StudioCover(album: Album, mediaFile: (AlbumMedia) -> File?, modifier: Modifier = Modifier) {
    val cover = album.media.find { it.id == album.coverMediaId } ?: album.media.firstOrNull()
    val file = cover?.let(mediaFile)
    var failed by remember(cover?.id, file?.path) { mutableStateOf(false) }
    Box(modifier.background(Brush.linearGradient(listOf(StudioInk, Color(0xFF536277))))) {
        // Lightweight vector artwork stands in for an empty or missing cover.
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width * 0.35f
            val h = size.height * 0.68f
            val origin = Offset((size.width - w) / 2, (size.height - h) / 2)
            drawRoundRect(Color.White.copy(alpha = 0.08f), origin + Offset(14f, 8f), Size(w, h), CornerRadius(12f))
            drawRoundRect(Color(0xFFE6CBA6).copy(alpha = 0.35f), origin, Size(w, h), CornerRadius(12f))
            drawLine(Color.White.copy(alpha = 0.5f), origin + Offset(w * 0.15f, 0f), origin + Offset(w * 0.15f, h), 2f)
            drawLine(Color(0xFFE6CBA6), origin + Offset(w * 0.3f, h * 0.45f), origin + Offset(w * 0.8f, h * 0.45f), 3f)
            drawLine(Color.White.copy(alpha = 0.5f), origin + Offset(w * 0.38f, h * 0.57f), origin + Offset(w * 0.72f, h * 0.57f), 2f)
        }
        if (cover != null && file?.isFile == true && !failed) AsyncImage(model = file,
            contentDescription = "Cover for ${album.title}", contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(), onError = { failed = true })
    }
}

@Composable
internal fun StudioAlbumCard(album: Album, mediaFile: (AlbumMedia) -> File?, onOpen: () -> Unit) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            StudioCover(album, mediaFile, Modifier.fillMaxSize())
            Surface(modifier = Modifier.align(Alignment.TopStart).padding(12.dp), shape = RoundedCornerShape(10.dp),
                color = StudioInk.copy(alpha = .88f), contentColor = Color.White) {
                Text(album.eventLabel, Modifier.padding(horizontal = 10.dp, vertical = 8.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(album.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(if (album.media.isEmpty()) "Ready for your first memory" else "${album.media.size} memories · ${album.media.count { it.isVideo }} videos",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
