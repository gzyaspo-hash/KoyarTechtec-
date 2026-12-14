package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.camera.TextToSpeechHelper
import com.example.ui.LensightViewModel
import com.example.ui.VisionUiState
import com.example.ui.components.CameraPreviewWithAnalyzer
import com.example.ui.components.OpticalOverlay
import com.example.ui.components.RecognitionPanel
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.OpticAmber
import com.example.ui.theme.OpticCyan
import com.example.ui.theme.OpticLime

@Composable
fun ViewfinderScreen(
    viewModel: LensightViewModel,
    onNavigateToHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity

    val visionState by viewModel.visionState.collectAsStateWithLifecycle()
    val isAutoScanEnabled by viewModel.isAutoScanEnabled.collectAsStateWithLifecycle()
    val isFrontCamera by viewModel.isFrontCamera.collectAsStateWithLifecycle()
    val isFlashEnabled by viewModel.isFlashEnabled.collectAsStateWithLifecycle()
    val selectedObjectIndex by viewModel.selectedObjectIndex.collectAsStateWithLifecycle()
    val selectedPhotoBitmap by viewModel.selectedPhotoBitmap.collectAsStateWithLifecycle()
    val frameAspectRatio by viewModel.frameAspectRatio.collectAsStateWithLifecycle()
    val isInspectorExpanded by viewModel.isInspectorExpanded.collectAsStateWithLifecycle()
    val qaQuestion by viewModel.activeQaQuestion.collectAsStateWithLifecycle()
    val qaAnswer by viewModel.qaAnswer.collectAsStateWithLifecycle()
    val isQaStreaming by viewModel.isQaStreaming.collectAsStateWithLifecycle()
    val qaError by viewModel.qaError.collectAsStateWithLifecycle()
    val scanHistory by viewModel.scanHistory.collectAsStateWithLifecycle()

    val ttsHelper = remember { TextToSpeechHelper(context) }
    val isSpeaking by ttsHelper.isSpeaking.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        onDispose {
            ttsHelper.shutdown()
        }
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasRequestedPermissionOnce by rememberSaveable { mutableStateOf(false) }
    var isPermanentlyDenied by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        hasRequestedPermissionOnce = true
        if (!granted && activity != null) {
            isPermanentlyDenied = !ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.CAMERA
            )
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        hasCameraPermission = granted
        if (granted) {
            isPermanentlyDenied = false
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.analyzePickedPhoto(uri)
        }
    }

    val launchPhotoPicker = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    if (!hasCameraPermission && selectedPhotoBitmap == null) {
        CameraPermissionGate(
            isPermanentlyDenied = isPermanentlyDenied && hasRequestedPermissionOnce,
            historyCount = scanHistory.size,
            onRequestPermission = {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            },
            onOpenSettings = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
                context.startActivity(intent)
            },
            onPickPhoto = launchPhotoPicker,
            onOpenHistory = onNavigateToHistory,
            modifier = modifier
        )
        return
    }

    val detectedObjects = (visionState as? VisionUiState.Success)?.result?.objects.orEmpty()
    val isScanning = visionState is VisionUiState.Scanning

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        val isWideScreen = maxWidth >= 600.dp

        if (isWideScreen) {
            Row(modifier = Modifier.fillMaxSize()) {
                // Left pane: Camera viewfinder / Photo + HUD controls
                Box(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                ) {
                    ViewfinderViewport(
                        selectedPhotoBitmap = selectedPhotoBitmap,
                        isFrontCamera = isFrontCamera,
                        isFlashEnabled = isFlashEnabled,
                        detectedObjects = detectedObjects,
                        selectedObjectIndex = selectedObjectIndex,
                        isScanning = isScanning,
                        frameAspectRatio = frameAspectRatio,
                        onFrameCaptured = viewModel::onLiveFrameCaptured,
                        onSelectObject = viewModel::selectObject,
                        onPickPhoto = launchPhotoPicker
                    )

                    TopHudBar(
                        isPhotoMode = selectedPhotoBitmap != null,
                        isAutoScanEnabled = isAutoScanEnabled,
                        isScanning = isScanning,
                        isFlashEnabled = isFlashEnabled,
                        isFrontCamera = isFrontCamera,
                        onClosePhotoMode = viewModel::clearPickedPhoto,
                        onToggleFlash = viewModel::toggleFlash,
                        onSwitchCamera = viewModel::toggleCameraFacing,
                        onPickPhoto = launchPhotoPicker,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .windowInsetsPadding(WindowInsets.statusBars)
                    )

                    ControlDeck(
                        isPhotoMode = selectedPhotoBitmap != null,
                        isAutoScanEnabled = isAutoScanEnabled,
                        isScanning = isScanning,
                        historyCount = scanHistory.size,
                        onOpenHistory = onNavigateToHistory,
                        onShutterClick = viewModel::captureAndRecognizeNow,
                        onToggleAutoScan = viewModel::toggleAutoScan,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(bottom = 16.dp)
                    )
                }

                // Right pane: Supporting Inspector Panel
                Column(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                        .background(ObsidianBg)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    RecognitionPanel(
                        visionState = visionState,
                        selectedObjectIndex = selectedObjectIndex,
                        isExpanded = true,
                        isSpeaking = isSpeaking,
                        qaQuestion = qaQuestion,
                        qaAnswer = qaAnswer,
                        isQaStreaming = isQaStreaming,
                        qaError = qaError,
                        onSelectObject = viewModel::selectObject,
                        onToggleExpand = viewModel::toggleInspectorExpanded,
                        onSpeakClick = { obj ->
                            ttsHelper.speak("${obj.name}. ${obj.summary}")
                        },
                        onStopSpeakClick = ttsHelper::stop,
                        onSaveClick = viewModel::saveCurrentResultToHistory,
                        onRetryClick = viewModel::captureAndRecognizeNow,
                        onAskQuestion = viewModel::askFollowUp
                    )
                }
            }
        } else {
            // Compact portrait/handheld full-bleed viewfinder + floating bottom HUD
            Box(modifier = Modifier.fillMaxSize()) {
                ViewfinderViewport(
                    selectedPhotoBitmap = selectedPhotoBitmap,
                    isFrontCamera = isFrontCamera,
                    isFlashEnabled = isFlashEnabled,
                    detectedObjects = detectedObjects,
                    selectedObjectIndex = selectedObjectIndex,
                    isScanning = isScanning,
                    frameAspectRatio = frameAspectRatio,
                    onFrameCaptured = viewModel::onLiveFrameCaptured,
                    onSelectObject = viewModel::selectObject,
                    onPickPhoto = launchPhotoPicker
                )

                // Top gradient scrim for crisp HUD contrast
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(ObsidianBg.copy(alpha = 0.78f), Color.Transparent)
                            )
                        )
                )

                // Bottom gradient scrim for floating deck readability
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, ObsidianBg.copy(alpha = 0.88f))
                            )
                        )
                )

                TopHudBar(
                    isPhotoMode = selectedPhotoBitmap != null,
                    isAutoScanEnabled = isAutoScanEnabled,
                    isScanning = isScanning,
                    isFlashEnabled = isFlashEnabled,
                    isFrontCamera = isFrontCamera,
                    onClosePhotoMode = viewModel::clearPickedPhoto,
                    onToggleFlash = viewModel::toggleFlash,
                    onSwitchCamera = viewModel::toggleCameraFacing,
                    onPickPhoto = launchPhotoPicker,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    RecognitionPanel(
                        visionState = visionState,
                        selectedObjectIndex = selectedObjectIndex,
                        isExpanded = isInspectorExpanded,
                        isSpeaking = isSpeaking,
                        qaQuestion = qaQuestion,
                        qaAnswer = qaAnswer,
                        isQaStreaming = isQaStreaming,
                        qaError = qaError,
                        onSelectObject = viewModel::selectObject,
                        onToggleExpand = viewModel::toggleInspectorExpanded,
                        onSpeakClick = { obj ->
                            ttsHelper.speak("${obj.name}. ${obj.summary}")
                        },
                        onStopSpeakClick = ttsHelper::stop,
                        onSaveClick = viewModel::saveCurrentResultToHistory,
                        onRetryClick = viewModel::captureAndRecognizeNow,
                        onAskQuestion = viewModel::askFollowUp
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    ControlDeck(
                        isPhotoMode = selectedPhotoBitmap != null,
                        isAutoScanEnabled = isAutoScanEnabled,
                        isScanning = isScanning,
                        historyCount = scanHistory.size,
                        onOpenHistory = onNavigateToHistory,
                        onShutterClick = viewModel::captureAndRecognizeNow,
                        onToggleAutoScan = viewModel::toggleAutoScan
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewfinderViewport(
    selectedPhotoBitmap: android.graphics.Bitmap?,
    isFrontCamera: Boolean,
    isFlashEnabled: Boolean,
    detectedObjects: List<com.example.domain.RecognizedObject>,
    selectedObjectIndex: Int,
    isScanning: Boolean,
    frameAspectRatio: Float,
    onFrameCaptured: (android.graphics.Bitmap) -> Unit,
    onSelectObject: (Int) -> Unit,
    onPickPhoto: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (selectedPhotoBitmap != null) {
            Image(
                bitmap = selectedPhotoBitmap.asImageBitmap(),
                contentDescription = "Selected photo for object recognition",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBg)
            )
        } else {
            CameraPreviewWithAnalyzer(
                isFrontCamera = isFrontCamera,
                isFlashEnabled = isFlashEnabled,
                onFrameCaptured = onFrameCaptured,
                onPickPhotoClick = onPickPhoto
            )
        }

        OpticalOverlay(
            objects = detectedObjects,
            selectedIndex = selectedObjectIndex,
            isScanning = isScanning,
            frameAspectRatio = frameAspectRatio,
            isFitCenter = selectedPhotoBitmap != null,
            onSelectObject = onSelectObject
        )
    }
}

@Composable
private fun TopHudBar(
    isPhotoMode: Boolean,
    isAutoScanEnabled: Boolean,
    isScanning: Boolean,
    isFlashEnabled: Boolean,
    isFrontCamera: Boolean,
    onClosePhotoMode: () -> Unit,
    onToggleFlash: () -> Unit,
    onSwitchCamera: () -> Unit,
    onPickPhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Brand & Live Status Pill
        Surface(
            shape = CircleShape,
            color = ObsidianSurface.copy(alpha = 0.84f),
            border = BorderStroke(1.dp, ObsidianOutline)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                val dotColor = when {
                    isPhotoMode -> OpticCyan
                    isScanning -> OpticLime
                    isAutoScanEnabled -> OpticLime
                    else -> OpticAmber
                }
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.brand_badge),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        isPhotoMode -> "PHOTO"
                        isAutoScanEnabled -> stringResource(R.string.live_scan_on)
                        else -> stringResource(R.string.live_scan_paused)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = dotColor
                )
            }
        }

        // Right Hardware & Picker Controls
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedVisibility(visible = isPhotoMode, enter = fadeIn(), exit = fadeOut()) {
                HudIconButton(
                    onClick = onClosePhotoMode,
                    contentDescription = stringResource(R.string.close_photo_mode),
                    modifier = Modifier.testTag("close_photo_mode_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close_photo_mode),
                        tint = Color.White
                    )
                }
            }

            if (!isPhotoMode) {
                HudIconButton(
                    onClick = onToggleFlash,
                    enabled = !isFrontCamera,
                    contentDescription = stringResource(R.string.toggle_flash_desc),
                    modifier = Modifier.testTag("flash_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isFlashEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        contentDescription = stringResource(R.string.toggle_flash_desc),
                        tint = if (isFlashEnabled) OpticAmber else Color.White
                    )
                }

                HudIconButton(
                    onClick = onSwitchCamera,
                    contentDescription = stringResource(R.string.switch_camera_desc),
                    modifier = Modifier.testTag("switch_camera_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cameraswitch,
                        contentDescription = stringResource(R.string.switch_camera_desc),
                        tint = Color.White
                    )
                }
            }

            HudIconButton(
                onClick = onPickPhoto,
                contentDescription = stringResource(R.string.pick_photo_desc),
                modifier = Modifier.testTag("photo_picker_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = stringResource(R.string.pick_photo_desc),
                    tint = OpticCyan
                )
            }
        }
    }
}

@Composable
private fun HudIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = ObsidianSurface.copy(alpha = if (enabled) 0.84f else 0.45f),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            content()
        }
    }
}

@Composable
private fun ControlDeck(
    isPhotoMode: Boolean,
    isAutoScanEnabled: Boolean,
    isScanning: Boolean,
    historyCount: Int,
    onOpenHistory: () -> Unit,
    onShutterClick: () -> Unit,
    onToggleAutoScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // History button with badge
        Surface(
            shape = CircleShape,
            color = ObsidianSurface.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, ObsidianOutline)
        ) {
            IconButton(
                onClick = onOpenHistory,
                modifier = Modifier
                    .size(54.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("history_button")
            ) {
                BadgedBox(
                    badge = {
                        if (historyCount > 0) {
                            Badge(
                                containerColor = OpticCyan,
                                contentColor = ObsidianBg
                            ) {
                                Text(
                                    text = if (historyCount > 99) "99+" else historyCount.toString()
                                )
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = stringResource(R.string.open_history_desc),
                        tint = Color.White
                    )
                }
            }
        }

        // Tactile Optical Shutter Button
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .border(
                    width = 3.dp,
                    color = if (isScanning) OpticLime else OpticCyan,
                    shape = CircleShape
                )
                .clickable(enabled = !isScanning) { onShutterClick() }
                .padding(6.dp)
                .testTag("shutter_button")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(if (isScanning) OpticLime.copy(alpha = 0.25f) else Color.White),
                contentAlignment = Alignment.Center
            ) {
                if (isScanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 3.dp,
                        color = OpticLime
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = stringResource(R.string.shutter_button_desc),
                        tint = ObsidianBg,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        // Live Auto-Scan Toggle
        Surface(
            shape = CircleShape,
            color = if (isAutoScanEnabled && !isPhotoMode) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                ObsidianSurface.copy(alpha = 0.88f)
            },
            border = BorderStroke(
                1.dp,
                if (isAutoScanEnabled && !isPhotoMode) OpticLime else ObsidianOutline
            )
        ) {
            IconButton(
                onClick = onToggleAutoScan,
                enabled = !isPhotoMode,
                modifier = Modifier
                    .size(54.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("auto_scan_toggle_button")
            ) {
                Icon(
                    imageVector = if (isAutoScanEnabled) Icons.Rounded.AutoMode else Icons.Rounded.PauseCircleOutline,
                    contentDescription = stringResource(R.string.toggle_auto_scan_desc),
                    tint = if (isAutoScanEnabled && !isPhotoMode) OpticLime else Color.White
                )
            }
        }
    }
}

@Composable
private fun CameraPermissionGate(
    isPermanentlyDenied: Boolean,
    historyCount: Int,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onPickPhoto: () -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Text(
                        text = stringResource(R.string.brand_badge),
                        style = MaterialTheme.typography.labelMedium,
                        color = OpticCyan,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                if (historyCount > 0) {
                    OutlinedButton(
                        onClick = onOpenHistory,
                        modifier = Modifier.testTag("permission_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Log ($historyCount)")
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Image(
                painter = painterResource(id = R.drawable.img_camera_vision_hero_1797265038248),
                contentDescription = "Camera lens scanning objects",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, ObsidianOutline, RoundedCornerShape(24.dp))
            )

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = stringResource(R.string.permission_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = if (isPermanentlyDenied) {
                    stringResource(R.string.permission_denied_note)
                } else {
                    stringResource(R.string.permission_subtitle)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(28.dp))

            Button(
                onClick = if (isPermanentlyDenied) onOpenSettings else onRequestPermission,
                colors = ButtonDefaults.buttonColors(
                    containerColor = OpticCyan,
                    contentColor = ObsidianBg
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("enable_camera_button")
            ) {
                Icon(
                    imageVector = if (isPermanentlyDenied) Icons.Rounded.Settings else Icons.Rounded.CameraAlt,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(
                        if (isPermanentlyDenied) R.string.permission_open_settings else R.string.permission_grant_button
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = onPickPhoto,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, ObsidianOutline),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("pick_photo_permission_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = OpticCyan
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.pick_photo_button),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
