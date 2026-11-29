package com.classicmoments.studio

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

class CaptureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val albumId = intent.getStringExtra("albumId") ?: run { finish(); return }
        val stagingDirectory = CaptureStaging.directory(applicationContext, albumId)
        setContent {
            MaterialTheme {
                val saver: CaptureSaveViewModel = viewModel(factory = viewModelFactory {
                    initializer { CaptureSaveViewModel(albumId, RoomAlbumRepository(applicationContext),
                        LocalMediaStorage(applicationContext), { file -> FileProvider.getUriForFile(
                            applicationContext, "$packageName.captures", file).toString() }, createSavedStateHandle(),
                        stagingDirectory = stagingDirectory, photoProcessor = CameraFilterEngine::filteredCopy) }
                })
                val state by saver.state.collectAsStateWithLifecycle()
                var granted by remember { mutableStateOf(hasCameraPermission()) }
                var requested by rememberSaveable { mutableStateOf(false) }
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
                val owner = LocalLifecycleOwner.current
                DisposableEffect(owner) {
                    val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) granted = hasCameraPermission() }
                    owner.lifecycle.addObserver(observer)
                    onDispose { owner.lifecycle.removeObserver(observer) }
                }
                LaunchedEffect(Unit) {
                    if (!granted && !requested) { requested = true; permission.launch(Manifest.permission.CAMERA) }
                }
                LaunchedEffect(state.saved, state.discarded) {
                    if (state.saved) { setResult(Activity.RESULT_OK); finish() }
                    else if (state.discarded) finish()
                }
                if (!granted) CameraPermissionScreen(onRequest = { permission.launch(Manifest.permission.CAMERA) },
                    onSettings = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) },
                    onClose = { finish() })
                else CameraCaptureScreen(state, stagingDirectory, saver::save, saver::discard, onClose = { finish() })
            }
        }
    }
    private fun hasCameraPermission() = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
}

@Composable
fun CameraPermissionScreen(onRequest: () -> Unit, onSettings: () -> Unit, onClose: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Camera access", style = MaterialTheme.typography.headlineMedium)
            Text("Allow camera access to take photos or record videos. Album creation and gallery import still work without it.")
            Button(onClick = onRequest) { Text("Allow camera") }
            Text("If Android no longer asks, enable camera access in this app's Android settings.")
            OutlinedButton(onClick = onSettings) { Text("Open app settings") }
            TextButton(onClick = onClose) { Text("Back to album") }
        }
    }
}
