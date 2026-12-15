/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.camera

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import java.util.Locale

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun QuickCameraView(
    onDismiss: () -> Unit,
    onOpenGallery: () -> Unit,
    onMediaCaptured: (uri: Uri, mimeType: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPermission = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasAudioPermission = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission || !hasAudioPermission) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            )
        }
    }

    var useFrontCamera by remember { mutableStateOf(false) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var isCapturingPhoto by remember { mutableStateOf(false) }

    var camera: Camera? by remember { mutableStateOf(null) }
    var imageCapture: ImageCapture? by remember { mutableStateOf(null) }
    var videoCapture: VideoCapture<Recorder>? by remember { mutableStateOf(null) }
    var activeRecording: Recording? by remember { mutableStateOf(null) }
    var holdJob: Job? by remember { mutableStateOf(null) }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 0
            while (isRecording) {
                delay(1000L)
                recordingSeconds++
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            holdJob?.cancel()
            activeRecording?.stop()
            activeRecording = null
        }
    }

    BackHandler {
        holdJob?.cancel()
        activeRecording?.stop()
        activeRecording = null
        onDismiss()
    }

    fun takePhoto() {
        val capture = imageCapture ?: return
        if (isCapturingPhoto || isRecording) return
        isCapturingPhoto = true
        capture.flashMode = flashMode
        val photoFile = File(context.cacheDir, "quick_photo_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isCapturingPhoto = false
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
                    onMediaCaptured(uri, MimeTypes.Jpeg)
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturingPhoto = false
                    Timber.e(exception, "QuickCameraView: failed to capture photo")
                }
            }
        )
    }

    fun startVideoRecording() {
        val vCapture = videoCapture ?: return
        if (isRecording || isCapturingPhoto) return
        val videoFile = File(context.cacheDir, "quick_video_${System.currentTimeMillis()}.mp4")
        val outputOptions = FileOutputOptions.Builder(videoFile).build()
        val pending = vCapture.output.prepareRecording(context, outputOptions).apply {
            if (hasAudioPermission) {
                withAudioEnabled()
            }
        }
        if (flashMode == ImageCapture.FLASH_MODE_ON && !useFrontCamera) {
            camera?.cameraControl?.enableTorch(true)
        }
        isRecording = true
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { recordEvent ->
            if (recordEvent is VideoRecordEvent.Finalize) {
                isRecording = false
                camera?.cameraControl?.enableTorch(false)
                if (!recordEvent.hasError() && videoFile.exists() && videoFile.length() > 0L) {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", videoFile)
                    onMediaCaptured(uri, MimeTypes.Mp4)
                } else {
                    Timber.e("QuickCameraView: video capture finalized with error=${recordEvent.error}")
                    videoFile.delete()
                }
            }
        }
    }

    fun stopVideoRecording() {
        holdJob?.cancel()
        holdJob = null
        activeRecording?.stop()
        activeRecording = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .systemBarsPadding(),
    ) {
        if (!hasCameraPermission) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Necesitamos permiso de cámara para sacar fotos y videos.",
                    color = Color.White,
                    style = ElementTheme.typography.fontBodyLgRegular,
                )
                Button(
                    text = "Conceder permiso",
                    onClick = {
                        permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                    },
                )
            }
        } else {
            val previewView = remember {
                PreviewView(context).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
            }

            LaunchedEffect(useFrontCamera) {
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                cameraProviderFuture.addListener(
                    {
                        try {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val imgCapture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .setFlashMode(flashMode)
                                .build()
                            val recorder = Recorder.Builder()
                                .setQualitySelector(QualitySelector.from(Quality.HD))
                                .build()
                            val vidCapture = VideoCapture.withOutput(recorder)
                            val selector = if (useFrontCamera) {
                                CameraSelector.DEFAULT_FRONT_CAMERA
                            } else {
                                CameraSelector.DEFAULT_BACK_CAMERA
                            }
                            cameraProvider.unbindAll()
                            camera = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                selector,
                                preview,
                                imgCapture,
                                vidCapture,
                            )
                            imageCapture = imgCapture
                            videoCapture = vidCapture
                        } catch (e: Exception) {
                            Timber.e(e, "QuickCameraView: failed to bind CameraX use cases")
                        }
                    },
                    ContextCompat.getMainExecutor(context),
                )
            }

            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Top controls bar: Close, Recording timer pill, Flash mode
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    stopVideoRecording()
                    onDismiss()
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
            ) {
                Icon(
                    imageVector = CompoundIcons.Close(),
                    contentDescription = "Cerrar cámara",
                    tint = Color.White,
                )
            }

            if (isRecording) {
                val mins = recordingSeconds / 60
                val secs = recordingSeconds % 60
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFD32F2F).copy(alpha = 0.9f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = String.format(Locale.US, "%02d:%02d", mins, secs),
                        color = Color.White,
                        style = ElementTheme.typography.fontBodySmMedium,
                    )
                }
            }

            val flashLabel = when (flashMode) {
                ImageCapture.FLASH_MODE_ON -> "Flash: On"
                ImageCapture.FLASH_MODE_AUTO -> "Flash: Auto"
                else -> "Flash: Off"
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (flashMode == ImageCapture.FLASH_MODE_OFF) {
                            Color.Black.copy(alpha = 0.45f)
                        } else {
                            Color(0xFFFFC107).copy(alpha = 0.25f)
                        }
                    )
                    .clickable(enabled = !useFrontCamera && !isRecording) {
                        flashMode = when (flashMode) {
                            ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                            else -> ImageCapture.FLASH_MODE_OFF
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = flashLabel,
                    color = if (flashMode == ImageCapture.FLASH_MODE_OFF) Color.White else Color(0xFFFFD54F),
                    style = ElementTheme.typography.fontBodySmMedium,
                )
            }
        }

        // Bottom controls bar: Gallery (bottom-left), Shutter (center: tap=photo, hold=video), Switch camera (bottom-right)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (isRecording) "Soltá para enviar video" else "Tocá para foto • Mantené para video",
                color = Color.White.copy(alpha = 0.85f),
                style = ElementTheme.typography.fontBodyXsMedium,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Bottom-left: Gallery button
                IconButton(
                    onClick = {
                        if (!isRecording) {
                            onOpenGallery()
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f)),
                ) {
                    Icon(
                        imageVector = CompoundIcons.Image(),
                        contentDescription = "Abrir galería",
                        tint = Color.White,
                    )
                }

                // Center: WhatsApp-style shutter (tap = photo, hold = video)
                val shutterScale by animateFloatAsState(
                    targetValue = if (isRecording) 1.2f else 1f,
                    animationSpec = tween(150),
                    label = "shutterScale",
                )
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .scale(shutterScale)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (isRecording) Color(0xFFE53935) else Color.White)
                        .pointerInteropFilter { motionEvent ->
                            if (!hasCameraPermission) return@pointerInteropFilter false
                            when (motionEvent.actionMasked) {
                                MotionEvent.ACTION_DOWN -> {
                                    holdJob?.cancel()
                                    holdJob = scope.launch {
                                        delay(260L)
                                        startVideoRecording()
                                    }
                                    true
                                }
                                MotionEvent.ACTION_UP -> {
                                    val startedRecording = isRecording
                                    holdJob?.cancel()
                                    holdJob = null
                                    if (startedRecording) {
                                        stopVideoRecording()
                                    } else {
                                        takePhoto()
                                    }
                                    true
                                }
                                MotionEvent.ACTION_CANCEL -> {
                                    holdJob?.cancel()
                                    holdJob = null
                                    if (isRecording) {
                                        stopVideoRecording()
                                    }
                                    true
                                }
                                else -> false
                            }
                        }
                )

                // Bottom-right: Switch front/back camera
                IconButton(
                    onClick = {
                        if (!isRecording) {
                            useFrontCamera = !useFrontCamera
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f)),
                ) {
                    Icon(
                        imageVector = CompoundIcons.SwitchCameraSolid(),
                        contentDescription = "Cambiar cámara",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}
