package com.classicmoments.studio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.*

class SphereCalibrationActivity: ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store=SphereCalibrationStore(applicationContext,"device-calibration-v1")
        val resolver=applicationContext.contentResolver
        setContent { MaterialTheme {
            val model: SphereCalibrationViewModel=viewModel(factory=viewModelFactory { initializer { SphereCalibrationViewModel(store) } })
            var granted by remember { mutableStateOf(hasPermission()) }
            val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted=it }
            val document=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
                if(uri!=null) model.export { set -> withContext(Dispatchers.IO) {
                    val output=resolver.openOutputStream(uri,"w") ?: error("Destination unavailable")
                    output.use { store.export(set,it) }
                } }
            }
            val owner=LocalLifecycleOwner.current
            DisposableEffect(owner) {
                val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_RESUME) granted=hasPermission() }
                owner.lifecycle.addObserver(observer);onDispose { owner.lifecycle.removeObserver(observer) }
            }
            if(!granted) CameraPermissionScreen({ permission.launch(Manifest.permission.CAMERA) },
                { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName"))) },{ finish() })
            else SphereCalibrationScreen(model,store,onExport={ document.launch("ClassicMoments-360-calibration.zip") },onClose={ finish() })
        } }
    }
    private fun hasPermission()=ContextCompat.checkSelfPermission(this,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED
}
