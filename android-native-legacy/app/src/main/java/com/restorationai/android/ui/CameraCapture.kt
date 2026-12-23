package com.restorationai.android.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.restorationai.android.ui.theme.CyanAccent
import com.restorationai.android.ui.theme.SlateTextSecondary
import java.io.File

/**
 * Full-screen CameraX viewfinder. Asks for the camera permission if needed, saves the shot to a
 * cache file and hands it to [onCaptured]; the caller compresses and stores it (and deletes the cache file).
 */
@Composable
fun CameraCaptureDialog(title: String, onDismiss: () -> Unit, onCaptured: (File) -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasCameraPermission(context)) }
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        denied = !ok
    }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            when {
                granted -> CameraViewfinder(onCaptured = onCaptured)
                denied -> Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Camera permission is off. Turn it on in Settings > Apps > Restoration AI to take photos.", color = Color.White)
                    TextButton(onClick = { permission.launch(Manifest.permission.CAMERA) }) { Text("Ask again", color = CyanAccent) }
                }
                else -> CircularProgressIndicator(color = CyanAccent, modifier = Modifier.align(Alignment.Center))
            }
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopStart).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close camera", tint = Color.White) }
                Text(title, color = Color.White)
            }
        }
    }
}

@Composable
private fun BoxScope.CameraViewfinder(onCaptured: (File) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraController = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
        }
    }
    DisposableEffect(lifecycleOwner) {
        cameraController.bindToLifecycle(lifecycleOwner)
        onDispose { cameraController.unbind() }
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            PreviewView(ctx).apply {
                // TextureView-backed so the preview draws correctly inside a dialog window
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
                controller = cameraController
            }
        }
    )

    Column(
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        error?.let { Text(it, color = Color.White, modifier = Modifier.padding(bottom = 12.dp)) }
        Box(
            modifier = Modifier
                .size(72.dp)
                .border(4.dp, Color.White, CircleShape)
                .padding(8.dp)
                .background(if (busy) SlateTextSecondary else Color.White, CircleShape)
        ) {
            Button(
                onClick = {
                    if (busy) return@Button
                    busy = true
                    error = null
                    val file = File(context.cacheDir, "capture-${System.currentTimeMillis()}.jpg")
                    cameraController.takePicture(
                        ImageCapture.OutputFileOptions.Builder(file).build(),
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                busy = false
                                onCaptured(file)
                            }

                            override fun onError(exception: ImageCaptureException) {
                                Log.e("CameraCapture", "Capture failed", exception)
                                busy = false
                                error = "Couldn't take the photo. Try again."
                                file.delete()
                            }
                        }
                    )
                },
                modifier = Modifier.fillMaxSize(),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                contentPadding = PaddingValues(0.dp)
            ) {}
        }
    }
}

private fun hasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
