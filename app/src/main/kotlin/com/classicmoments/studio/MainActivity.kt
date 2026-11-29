package com.classicmoments.studio

import android.os.Bundle
import android.app.Activity
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.classicmoments.albums.*
import coil3.compose.AsyncImage
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = RoomAlbumRepository(applicationContext)
        val mediaStorage = LocalMediaStorage(applicationContext)
        val musicStorage = LocalAlbumMusicStorage(applicationContext)
        setContent {
            StudioTheme {
                val model: AlbumViewModel = viewModel(factory = viewModelFactory {
                    initializer { AlbumViewModel(repository, mediaStorage, musicStorage, LocalAlbumBackupStore(applicationContext, mediaStorage, musicStorage)) }
                })
                val state by model.state.collectAsStateWithLifecycle()
                var pendingAlbumId by rememberSaveable { mutableStateOf<String?>(null) }
                var pendingMusicAlbumId by rememberSaveable { mutableStateOf<String?>(null) }
                val musicPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    pendingMusicAlbumId?.let { id -> uri?.let { model.importMusic(id, it.toString()) } }
                    pendingMusicAlbumId = null
                }
                val capture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                    if (result.resultCode == Activity.RESULT_OK) model.reload("Capture saved to album.")
                }
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
                    pendingAlbumId?.let { id -> model.importMedia(id, uris.map { it.toString() }) }
                    pendingAlbumId = null
                }
                AlbumLibrary(state, model::create, { model.reload() },
                    onImport = { id ->
                        pendingAlbumId = id
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    }, onRename = model::rename, onDelete = model::delete,
                    onRemoveMedia = model::removeMedia, onSetCover = model::setCover,
                    mediaFile = mediaStorage::file, onDismissNotice = model::dismissNotice,
                    onCapture = { id -> capture.launch(Intent(this, CaptureActivity::class.java).putExtra("albumId", id)) },
                    onCalibration = { id -> startActivity(Intent(this, SphereCalibrationActivity::class.java).putExtra("albumId",id)) },
                    onReorder = model::reorderMedia, onTheme = model::setTheme,
                    onMusic = { id -> pendingMusicAlbumId = id; musicPicker.launch(arrayOf("audio/*")) },
                    onRemoveMusic = model::removeMusic, musicFile = musicStorage::file,
                    onMusicVolume = model::setMusicVolume, onMessages = model::setMessages,
                    onTransition = model::setTransition, onPreset = model::applyPreset,
                    onPhotoDuration = model::setPhotoDuration, onEditPhoto = model::saveEditedPhoto,
                    onTrimVideo = model::saveTrimmedVideo, onCancelTrim = model::cancelVideoTrim,
                    onVideoAudio = model::saveEditedVideo, onPhotoCutout = model::savePhotoCutout, onAnimateCutout = model::saveAnimatedCutout,
                    onCreativeResult = { albumId, uri -> model.importMedia(albumId, listOf(uri)) },
                    onBackup = model::writeBackup, onRestoreBackup = model::restoreBackup, onCancelBackup = model::cancelBackup, onClearBackup = model::clearBackupStatus)
            }
        }
    }
}

@Composable
fun AlbumLibrary(state: AlbumState, onCreate: (String, EventType, String?) -> Unit, onRetry: () -> Unit,
    onImport: (String) -> Unit = {}, onRename: (String, String) -> Unit = { _, _ -> },
    onDelete: (String) -> Unit = {}, onRemoveMedia: (String, String) -> Unit = { _, _ -> },
    onSetCover: (String, String) -> Unit = { _, _ -> }, mediaFile: (AlbumMedia) -> File? = { null },
    onDismissNotice: () -> Unit = {}, onCapture: (String) -> Unit = {},
    onReorder: (String, List<String>) -> Boolean = { _, _ -> false },
    onTheme: (String, AlbumTheme) -> Unit = { _, _ -> },
    onMusic: (String) -> Unit = {}, onRemoveMusic: (String) -> Unit = {},
    musicFile: (AlbumMusic) -> File? = { null }, onMusicVolume: (String, Int) -> Unit = { _, _ -> },
    onMessages: (String, String?, String?) -> Unit = { _, _, _ -> },
    onTransition: (String, AlbumTransition) -> Unit = { _, _ -> },
    onPreset: (String, PresentationPreset) -> Unit = { _, _ -> },
    onPhotoDuration: (String, PhotoDuration) -> Unit = { _, _ -> },
    onEditPhoto: (String, String, PhotoEdits) -> Boolean = { _, _, _ -> false },
    onTrimVideo: (String, String, VideoTrim) -> Boolean = { _, _, _ -> false }, onCancelTrim: () -> Unit = {},
    onVideoAudio: (String, String, VideoStudioEdit) -> Boolean = { _, _, _ -> false },
    onPhotoCutout: (String, String, PhotoCutout) -> Boolean = { _, _, _ -> false },
    onAnimateCutout: (String, String, PhotoCutout, CutoutAnimation) -> Boolean = { _, _, _, _ -> false },
    onCreativeResult: (String, String) -> Unit = { _, _ -> },
    onBackup: (String, String) -> Boolean = { _, _ -> false }, onRestoreBackup: (String) -> Boolean = { false },
    onCancelBackup: () -> Unit = {}, onClearBackup: () -> Unit = {}, onCalibration: (String) -> Unit = {}) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var libraryQuery by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val visibleAlbums = remember(state.albums, libraryQuery) {
        val query = libraryQuery.trim()
        state.albums.filter { query.isEmpty() || it.title.contains(query, ignoreCase = true) || it.eventLabel.contains(query, ignoreCase = true) }
    }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = state.albums.find { it.id == selectedId }
    val selectedMusic = selected?.music
    var viewingId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingPhotoId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingPhoto = selected?.media?.find { it.id == editingPhotoId && !it.isVideo }
    var cuttingPhotoId by rememberSaveable { mutableStateOf<String?>(null) }
    val cuttingPhoto = selected?.media?.find { it.id == cuttingPhotoId && !it.isVideo }
    var trimmingVideoId by rememberSaveable { mutableStateOf<String?>(null) }
    val trimmingVideo = selected?.media?.find { it.id == trimmingVideoId && it.isVideo }
    var audioVideoId by rememberSaveable { mutableStateOf<String?>(null) }
    val audioVideo = selected?.media?.find { it.id == audioVideoId && it.isVideo }
    var extractingVideoId by rememberSaveable { mutableStateOf<String?>(null) }
    val extractingVideo = selected?.media?.find { it.id == extractingVideoId && it.isVideo }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var renameTitle by rememberSaveable { mutableStateOf("") }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var arranging by rememberSaveable { mutableStateOf(false) }
    var backupOpen by rememberSaveable { mutableStateOf(false) }
    var creatingMovie by rememberSaveable { mutableStateOf(false) }
    var creativeStudio by rememberSaveable { mutableStateOf(false) }
    var creativeSourceId by rememberSaveable { mutableStateOf<String?>(null) }
    var sharingAlbum by rememberSaveable { mutableStateOf(false) }
    var playingAlbum by rememberSaveable { mutableStateOf(false) }
    var choosingTheme by remember { mutableStateOf(false) }
    var choosingTransition by remember { mutableStateOf(false) }
    var removingMusic by remember { mutableStateOf(false) }
    var editingVolume by rememberSaveable { mutableStateOf(false) }
    var volumeDraft by rememberSaveable { mutableIntStateOf(35) }
    var editingMessages by rememberSaveable { mutableStateOf(false) }
    var choosingPreset by rememberSaveable { mutableStateOf(false) }
    var choosingDuration by remember { mutableStateOf(false) }
    val viewing = selected?.media?.find { it.id == viewingId }
    val enabled = !state.busy && state.error == null
    fun viewerHome() {
        viewingId = null
        playingAlbum = false
        selectedId = null
    }

    if (backupOpen) AlbumBackupScreen(selected, state, onBackup, onRestoreBackup, onCancelBackup,
        onOpen = { id -> backupOpen = false; libraryQuery = ""; selectedId = id; onClearBackup() },
        onClose = { backupOpen = false; onClearBackup() })
    if (creativeStudio && selected != null) CreativePromptScreen(selected, creativeSourceId, mediaFile, state.busy, state.error,
        onImportResult = { uri -> onCreativeResult(selected.id, uri) }, onRetry = onRetry, onClose = { creativeStudio = false })
    if (creatingMovie && selected != null) AlbumMovieScreen(selected, mediaFile, musicFile) { creatingMovie = false }
    if (sharingAlbum && selected != null) AlbumShareScreen(selected, mediaFile) { sharingAlbum = false }

    BackHandler(selectedId != null && viewing == null && editingPhoto == null && cuttingPhoto == null && trimmingVideo == null && audioVideo == null && extractingVideo == null && !playingAlbum && !arranging && !creatingMovie && !sharingAlbum && !creativeStudio && !backupOpen) { selectedId = null }
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        key(selectedId) {
        val scrollState = rememberLazyListState()
        val navigationScope = rememberCoroutineScope()
        // Keep these offsets beside the matching section order below. Status rows are optional.
        val headingRows = 1 + (if (state.busy) 1 else 0) + (if (state.error != null) 1 else 0) + (if (state.notice != null) 1 else 0)
        val galleryRows = selected?.let { maxOf(1, (it.media.size + 1) / 2) } ?: 0
        val galleryIndex = headingRows + 1
        val addIndex = galleryIndex + 1 + galleryRows
        val styleIndex = addIndex + 4
        LaunchedEffect(libraryQuery) { if (selected == null) scrollState.scrollToItem(0) }
        Column(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = selectedId != null, onClick = { selectedId = null }) { Text("Home") }
                    Text(if (selectedId == null) "Your library" else "Album studio",
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (selected != null) TextButton(enabled = enabled, onClick = {
                        onClearBackup(); backupOpen = true
                    }) { Text("Backup") }
                    TextButton(enabled = scrollState.canScrollBackward, onClick = {
                        navigationScope.launch { scrollState.animateScrollToItem(0) }
                    }) { Text("Top") }
                }
            }
            if (selected != null) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Gallery" to galleryIndex, "Add & share" to addIndex, "Style & music" to styleIndex).forEachIndexed { position, (label, target) ->
                        val current = when { scrollState.firstVisibleItemIndex < addIndex -> 0; scrollState.firstVisibleItemIndex < styleIndex -> 1; else -> 2 }
                        FilterChip(selected = current == position, enabled = !state.busy, onClick = {
                            navigationScope.launch { scrollState.animateScrollToItem(target) }
                        }, label = { Text(label) }, modifier = Modifier.heightIn(min = 48.dp).testTag("album-section-$position"))
                    }
                }
            } else if (state.albums.isNotEmpty()) {
                OutlinedTextField(value = libraryQuery, onValueChange = { if (it.length <= 80) libraryQuery = it },
                    label = { Text("Search albums") }, placeholder = { Text("Album name or occasion") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    trailingIcon = { if (libraryQuery.isNotEmpty()) TextButton(onClick = { libraryQuery = "" }) { Text("Clear search") } },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("library-search"))
            }
        Box(Modifier.weight(1f)) {
        LazyColumn(Modifier.fillMaxSize().padding(start = 20.dp, end = 36.dp).testTag("album-content"), state = scrollState,
            contentPadding = PaddingValues(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                if (selected == null) StudioBrand()
                else Text("CLASSIC MOMENTS STUDIO", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { error -> item {
                Text(error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRetry, enabled = !state.busy) { Text("Retry loading") }
            } }
            state.notice?.let { notice -> item {
                Text(notice)
                if (!state.busy) TextButton(onClick = onDismissNotice) { Text("Dismiss") }
            } }
            if (selected != null) {
                item {
                    TextButton(onClick = { selectedId = null }) { Text("Back to albums") }
                    StudioAlbumHero(selected, mediaFile, enabled, onPlay = { playingAlbum = true })
                }
                item(key = "gallery-heading") { StudioSection("Memories", "${selected.media.size} items · tap a memory to view or edit its album cover") }
                if (selected.media.isEmpty()) item {
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("This album is ready for memories.", style = MaterialTheme.typography.titleLarge)
                            Text("Import photos and videos to start your story.", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                items(selected.media.chunked(2), key = { "media-${it.first().id}" }) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { media ->
                            Card(onClick = { viewingId = media.id }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                                    MediaThumbnail(media, mediaFile(media), Modifier.fillMaxSize())
                                    if (media.isVideo) Surface(modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                                        shape = RoundedCornerShape(10.dp), color = StudioInk, contentColor = androidx.compose.ui.graphics.Color.White) {
                                        Text("Video", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                Text(media.displayName, Modifier.padding(12.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                if (selected.coverMediaId == media.id) Text("Album cover", Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                item(key = "add-heading") { StudioSection("Build your story", "Bring your favorite moments into this album.") }
                item {
                    Text(if (selected.media.isEmpty()) "Add photos & videos to this album" else "Add more photos & videos to this album",
                        style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { onImport(selected.id) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                        Text("Import photos & videos")
                    }
                    OutlinedButton(onClick = { onCapture(selected.id) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                        Text("Capture photo or video")
                    }
                    OutlinedButton(onClick = { onCalibration(selected.id) }, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag("sphere-calibration-open")) {
                        Text("360 camera calibration (experimental)")
                    }
                    OutlinedButton(onClick = { arranging = true }, enabled = enabled && selected.media.size > 1,
                        modifier = Modifier.fillMaxWidth()) { Text("Arrange media") }
                    Text("Add one file or up to 20 per import, 500 MB per file. Import again to keep adding to this same album; 20 is not the album limit. Originals stay unchanged.",
                        style = MaterialTheme.typography.bodySmall)
                }
                item {
                    OutlinedButton(onClick = { sharingAlbum = true }, enabled = enabled && selected.media.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()) { Text("Share selected memories") }
                }
                item {
                    Button(onClick = { creatingMovie = true }, enabled = enabled && selected.media.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()) { Text("Create album video") }
                    OutlinedButton(onClick = { creativeSourceId = null; creativeStudio = true }, enabled = enabled && selected.media.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()) { Text("Creative Prompt Studio") }
                }
                item(key = "style-heading") { StudioSection("Presentation", "Shape the look and rhythm of your album.") }
                item {
                    Box {
                        OutlinedButton(onClick = { choosingTheme = true }, enabled = enabled,
                            modifier = Modifier.fillMaxWidth()) { Text("Album theme: ${selected.theme.label}") }
                        DropdownMenu(expanded = choosingTheme, onDismissRequest = { choosingTheme = false }) {
                            AlbumTheme.entries.forEach { theme ->
                                DropdownMenuItem(text = { Text(theme.label) }, enabled = enabled,
                                    onClick = { choosingTheme = false; onTheme(selected.id, theme) },
                                    leadingIcon = { RadioButton(selected = selected.theme == theme, onClick = null) })
                            }
                        }
                    }
                    Box {
                        OutlinedButton(enabled = enabled, onClick = { choosingDuration = true },
                            modifier = Modifier.fillMaxWidth()) { Text("Photo duration: ${selected.photoDuration.seconds} seconds") }
                        DropdownMenu(expanded = choosingDuration, onDismissRequest = { choosingDuration = false }) {
                            PhotoDuration.entries.forEach { duration ->
                                DropdownMenuItem(text = { Text("${duration.seconds} seconds") }, enabled = enabled,
                                    onClick = { choosingDuration = false; onPhotoDuration(selected.id, duration) },
                                    leadingIcon = { RadioButton(selected = selected.photoDuration == duration, onClick = null) })
                            }
                        }
                    }
                    OutlinedButton(enabled = enabled, onClick = { choosingPreset = true },
                        modifier = Modifier.fillMaxWidth()) { Text("Presentation presets") }
                    Box {
                        OutlinedButton(enabled = enabled, onClick = { choosingTransition = true },
                            modifier = Modifier.fillMaxWidth()) { Text("Page transition: ${selected.transition.label}") }
                        DropdownMenu(expanded = choosingTransition, onDismissRequest = { choosingTransition = false }) {
                            AlbumTransition.entries.forEach { transition ->
                                DropdownMenuItem(text = { Text(transition.label) }, enabled = enabled,
                                    onClick = { choosingTransition = false; onTransition(selected.id, transition) },
                                    leadingIcon = { RadioButton(selected = selected.transition == transition, onClick = null) })
                            }
                        }
                    }
                    OutlinedButton(enabled = enabled, onClick = { editingMessages = true },
                        modifier = Modifier.fillMaxWidth()) { Text("Personalize messages") }
                }
                item { StudioSection("Soundtrack", "A little atmosphere for your favorite moments.") }
                item {
                    OutlinedButton(onClick = { onMusic(selected.id) }, enabled = enabled,
                        modifier = Modifier.fillMaxWidth()) { Text(if (selected.music == null) "Add album music" else "Replace album music") }
                    selected.music?.let { track ->
                        Text("Music: ${track.displayName}", maxLines = 2)
                        TextButton(enabled = enabled, onClick = { volumeDraft = track.volumePercent; editingVolume = true }) {
                            Text("Music volume: ${track.volumePercent}%")
                        }
                        TextButton(onClick = { removingMusic = true }, enabled = enabled) { Text("Remove album music") }
                    }
                }
                item { StudioSection("Manage album") }
                item {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = enabled, modifier = Modifier.fillMaxWidth(), onClick = { onClearBackup(); backupOpen = true }) { Text("Back up this album") }
                        OutlinedButton(enabled = enabled, modifier = Modifier.fillMaxWidth(),
                            onClick = { renameTitle = selected.title; renaming = true }) { Text("Rename album") }
                        TextButton(enabled = enabled, onClick = { deleting = true }) {
                            Text("Delete album", color = if (enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                item { StudioLibraryHero(state.albums) }
                item { OutlinedButton(enabled = enabled, modifier = Modifier.fillMaxWidth(), onClick = { onClearBackup(); backupOpen = true }) { Text("Restore album backup") } }
                item { StudioSection("Your albums", if (libraryQuery.isBlank()) "${state.albums.size} collections of moments that matter." else "${visibleAlbums.size} matching albums") }
                if (!state.busy && state.error == null && state.albums.isNotEmpty() && visibleAlbums.isEmpty()) item {
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("No matching albums", style = MaterialTheme.typography.titleLarge)
                            Text("Try another album name or occasion.")
                            TextButton(onClick = { libraryQuery = "" }) { Text("Show all albums") }
                        }
                    }
                }
                if (!state.busy && state.error == null && state.albums.isEmpty()) item {
                    Text("Every story starts with a moment.", style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(top = 32.dp))
                    Text("Celebrate Mother's Day, a graduation, a family gathering or any occasion of your own.", modifier = Modifier.padding(top = 8.dp))
                }
                items(visibleAlbums, key = { it.id }) { album ->
                    StudioAlbumCard(album, mediaFile, onOpen = { focusManager.clearFocus(); selectedId = album.id })
                }
            }
        }
        StudioScrollBar(scrollState, Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(32.dp).padding(vertical = 12.dp))
        }
        if (selected == null) Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Button(onClick = { focusManager.clearFocus(); creating = true }, enabled = enabled,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).heightIn(min = 56.dp)) { Text("Create album") }
        }
        }
        }
        }
    }
    if (renaming && selected != null) AlertDialog(onDismissRequest = { renaming = false },
        title = { Text("Rename album") }, text = {
            OutlinedTextField(value = renameTitle, onValueChange = { if (it.length <= 80) renameTitle = it },
                label = { Text("New album name") }, singleLine = true)
        }, confirmButton = { TextButton(enabled = renameTitle.isNotBlank(), onClick = {
            onRename(selected.id, renameTitle); renaming = false
        }) { Text("Save name") } }, dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } })
    if (deleting && selected != null) AlertDialog(onDismissRequest = { deleting = false },
        title = { Text("Delete this album?") }, text = { Text("The album and its private media copies will be removed. Gallery originals stay unchanged.") },
        confirmButton = { TextButton(onClick = {
            onDelete(selected.id); deleting = false; selectedId = null
        }) { Text("Delete permanently") } }, dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } })
    if (arranging && selected != null) ArrangeMediaScreen(selected, state.busy, state.error, mediaFile,
        onSave = { ids -> onReorder(selected.id, ids) }, onRetry = onRetry, onClose = { arranging = false })
    if (choosingPreset && selected != null) PresentationPresetDialog(selected, enabled,
        onDismiss = { choosingPreset = false }, onApply = { preset ->
            onPreset(selected.id, preset); choosingPreset = false
        })
    if (editingMessages && selected != null) AlbumMessagesDialog(selected, enabled,
        onDismiss = { editingMessages = false }, onSave = { opening, closing ->
            onMessages(selected.id, opening, closing); editingMessages = false
        })
    if (editingVolume && selected != null && selectedMusic != null) AlertDialog(onDismissRequest = { editingVolume = false },
        title = { Text("Album music volume") }, text = {
            Column {
                Text("Volume: $volumeDraft%")
                Slider(value = volumeDraft.toFloat(), onValueChange = { volumeDraft = it.roundToInt().coerceIn(0, 100) },
                    valueRange = 0f..100f, steps = 19, modifier = Modifier.testTag("music-volume"))
                Text("0% is silent. This does not change your phone's system volume.")
            }
        }, confirmButton = { TextButton(enabled = enabled && volumeDraft != selectedMusic.volumePercent,
            onClick = { onMusicVolume(selected.id, volumeDraft); editingVolume = false }) { Text("Save volume") } },
        dismissButton = { TextButton(onClick = { editingVolume = false }) { Text("Cancel") } })
    if (removingMusic && selected != null) AlertDialog(onDismissRequest = { removingMusic = false },
        title = { Text("Remove album music?") }, text = { Text("Only the private music copy is removed. The original stays unchanged.") },
        confirmButton = { TextButton(onClick = { removingMusic = false; onRemoveMusic(selected.id) }) { Text("Remove music copy") } },
        dismissButton = { TextButton(onClick = { removingMusic = false }) { Text("Cancel") } })
    if (playingAlbum && selected != null) AlbumPlayerScreen(selected, mediaFile,
        onClose = { playingAlbum = false }, musicFile = musicFile, onHome = { viewerHome() })
    if (viewing != null) MediaViewer(viewing, mediaFile(viewing), enabled, selected.coverMediaId == viewing.id,
        onClose = { viewingId = null }, onCover = { onSetCover(selected.id, viewing.id) },
        onRemove = { onRemoveMedia(selected.id, viewing.id); viewingId = null },
        onEdit = { editingPhotoId = viewing.id; viewingId = null },
        onTrim = { trimmingVideoId = viewing.id; viewingId = null },
        onAudio = { audioVideoId = viewing.id; viewingId = null },
        onExtractAudio = { extractingVideoId = viewing.id; viewingId = null },
        mediaItems = selected.media, mediaFile = mediaFile, onSelect = { viewingId = it.id }, onHome = { viewerHome() },
        onBackground = { cuttingPhotoId = viewing.id; viewingId = null },
        onCreative = { creativeSourceId = viewing.id; viewingId = null; creativeStudio = true })
    if (cuttingPhoto != null && selected != null) PhotoBackgroundScreen(cuttingPhoto, mediaFile(cuttingPhoto), selected.media.size,
        state.busy, state.error, onSave = { onPhotoCutout(selected.id, cuttingPhoto.id, it) },
        onRetry = onRetry, onClose = { cuttingPhotoId = null },
        onAnimate = { cutout, animation -> onAnimateCutout(selected.id, cuttingPhoto.id, cutout, animation) },
        animationProgress = state.trimProgress, canCancelAnimation = state.trimCanCancel, onCancelAnimation = onCancelTrim)
    if (extractingVideo != null) AudioExtractionScreen(extractingVideo, mediaFile(extractingVideo),
        onClose = { extractingVideoId = null })
    if (audioVideo != null && selected != null) VideoAudioScreen(audioVideo, mediaFile(audioVideo), selected.media.size,
        state.busy, state.trimProgress, state.trimCanCancel, state.error,
        onSave = { edit: VideoStudioEdit -> onVideoAudio(selected.id, audioVideo.id, edit) }, onCancel = onCancelTrim, onRetry = onRetry,
        onClose = { audioVideoId = null })
    if (trimmingVideo != null && selected != null) VideoTrimScreen(trimmingVideo, mediaFile(trimmingVideo), selected.media.size,
        state.busy, state.trimProgress, state.trimCanCancel, state.error,
        onSave = { onTrimVideo(selected.id, trimmingVideo.id, it) }, onCancel = onCancelTrim, onRetry = onRetry,
        onClose = { trimmingVideoId = null })
    if (editingPhoto != null && selected != null) PhotoEditorScreen(editingPhoto, mediaFile(editingPhoto), selected.media.size,
        state.busy, state.error, onSave = { onEditPhoto(selected.id, editingPhoto.id, it) }, onRetry = onRetry,
        onClose = { editingPhotoId = null })
    if (creating) CreateAlbumDialog(onDismiss = { creating = false }) { title, type, occasion ->
        libraryQuery = ""
        onCreate(title, type, occasion)
        creating = false
    }
}

@Composable
private fun MediaThumbnail(media: AlbumMedia, file: File?, modifier: Modifier = Modifier) {
    var loaded by remember(file?.path) { mutableStateOf(false) }
    Box(modifier) {
        if (!loaded) Text(if (media.isVideo) "Video" else "Photo", Modifier.padding(8.dp), style = MaterialTheme.typography.labelMedium)
        AsyncImage(model = file, contentDescription = media.displayName,
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            onSuccess = { loaded = true }, onError = { loaded = false })
    }
}

@Composable
private fun CreateAlbumDialog(onDismiss: () -> Unit, onCreate: (String, EventType, String?) -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var typeName by rememberSaveable { mutableStateOf(EventType.WEDDING.name) }
    var customName by rememberSaveable { mutableStateOf("") }
    var choosingOccasion by remember { mutableStateOf(false) }
    val custom = typeName == EventType.CUSTOM.name
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Create an album") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(value = title, onValueChange = { if (it.length <= 80) title = it },
                label = { Text("Album name") }, supportingText = { Text("${title.length}/80") }, singleLine = true)
            Spacer(Modifier.height(12.dp))
            Text("Occasion", style = MaterialTheme.typography.labelLarge)
            Box {
                OutlinedButton(onClick = { choosingOccasion = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(EventType.valueOf(typeName).label)
                }
                DropdownMenu(expanded = choosingOccasion, onDismissRequest = { choosingOccasion = false },
                    modifier = Modifier.heightIn(max = 240.dp)) {
                    EventType.entries.forEach { type ->
                        DropdownMenuItem(text = { Text(type.label) }, onClick = {
                            typeName = type.name
                            choosingOccasion = false
                        })
                    }
                }
            }
            if (custom) {
                OutlinedTextField(value = customName, onValueChange = { if (it.length <= 60) customName = it },
                    label = { Text("Occasion name") }, supportingText = { Text("${customName.length}/60") }, singleLine = true)
            }
        }
    }, confirmButton = {
        TextButton(enabled = title.isNotBlank() && (!custom || customName.isNotBlank()),
            onClick = { onCreate(title, EventType.valueOf(typeName), if (custom) customName else null) }) { Text("Create") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
