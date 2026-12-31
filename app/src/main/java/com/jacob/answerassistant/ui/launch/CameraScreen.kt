package com.jacob.answerassistant.ui.launch

import android.Manifest
import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.camera.core.ZoomState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.component.*
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun CameraPermissionDialog(onClose: () -> Unit, onGranted: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) {
        generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
    }
    var settingsOnly by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pending = false
        if (it) onGranted()
        else settingsOnly = activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) != true
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        pending = false
        if (context.cameraGranted()) onGranted()
    }
    AppDialog(
        title = stringResource(R.string.camera_permission_title),
        headerIcon = AnswerIcons.Camera,
        onDismiss = onClose,
        actions = {
            DialogActionButton(stringResource(R.string.settings_cancel), onClose, compactPadding = true)
            DialogActionButton(
                text = stringResource(if (settingsOnly) R.string.camera_settings else R.string.camera_permission_action),
                tone = ButtonTone.Primary,
                compactPadding = true,
                enabled = !pending,
                onClick = {
                    if (!pending) {
                        pending = true
                        if (settingsOnly) {
                            settings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)))
                        } else {
                            permission.launch(Manifest.permission.CAMERA)
                        }
                    }
                },
            )
        },
    ) {
        Text(
            text = stringResource(if (settingsOnly) R.string.camera_permission_settings else R.string.camera_permission),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            color = LocalAppColors.current.muted,
            textAlign = TextAlign.Center,
            fontSize = 14.sp,
            lineHeight = 21.sp,
        )
    }
}

internal fun android.content.Context.cameraGranted() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

@Composable
internal fun CameraScreen(
    submitting: Boolean,
    error: AlbumImportError?,
    onPhoto: (Bitmap) -> Unit,
    clearError: () -> Unit,
    onClose: () -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!submitting && !context.cameraGranted()) {
            onClose()
        }
    }
    BackHandler(enabled = submitting) { }
    var failed by remember { mutableStateOf(false) }
    val colors = LocalAppColors.current
    ScreenEnter(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                if (!submitting) {
                    CircleIconButton(
                        AnswerIcons.ChevronLeft, stringResource(R.string.camera_close), onClose,
                        modifier = Modifier.align(Alignment.CenterStart), size = 48.dp,
                    )
                }
                Text(stringResource(R.string.camera_title), color = colors.text,
                    fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            }
            when {
                submitting -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = colors.accent)
                        Spacer(Modifier.height(14.dp))
                        Text(stringResource(R.string.camera_busy), color = colors.text)
                    }
                }
                error == AlbumImportError.MissingConfig ->
                    CameraMessage(error.messageRes, error.actionLabelRes, onSettings, needsKey = true)
                error != null -> CameraMessage(error.messageRes, R.string.camera_retake, clearError)
                failed -> CameraMessage(R.string.camera_failed, R.string.launch_retry, { failed = false })
                context.cameraGranted() -> Viewfinder(onPhoto, onUnavailable = { failed = true })
            }
        }
    }
}

@Composable
private fun CameraMessage(
    message: Int,
    action: Int,
    onClick: () -> Unit,
    needsKey: Boolean = false,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
    ) {
        GlassCard(Modifier.fillMaxWidth()) {
            val colors = LocalAppColors.current
            Column(
                Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    if (needsKey) AnswerIcons.Key else AnswerIcons.Camera,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(52.dp).background(colors.accentSoft, CircleShape).padding(12.dp),
                )
                Text(stringResource(message), color = colors.text, lineHeight = 24.sp,
                    textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
                AppButton(
                    text = stringResource(action), onClick = onClick, modifier = Modifier.fillMaxWidth(),
                    icon = if (needsKey) AnswerIcons.Gear else AnswerIcons.Refresh,
                )
            }
        }
    }
}

@Composable
private fun Viewfinder(onPhoto: (Bitmap) -> Unit, onUnavailable: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val controller = remember(context) { LifecycleCameraController(context) }
    val preview = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
    var ready by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var busy by remember { mutableStateOf(false) }
    var shotFailed by remember { mutableStateOf(false) }
    // A busy or disabled camera may never publish a frame despite successful initialization.
    LaunchedEffect(ready, owner) {
        if (!ready) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(12_000)
            if (!ready) onUnavailable()
        }
    }
    DisposableEffect(controller, owner) {
        var active = true
        val stream = Observer<PreviewView.StreamState> { ready = it == PreviewView.StreamState.STREAMING }
        val light = Observer<Int> { torch = it == androidx.camera.core.TorchState.ON }
        val magnification = Observer<ZoomState> { zoom = it.zoomRatio }
        controller.zoomState.observe(owner, magnification)
        preview.previewStreamState.observe(owner, stream)
        controller.torchState.observe(owner, light)
        try {
            controller.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
            controller.isTapToFocusEnabled = true
            controller.isPinchToZoomEnabled = true
            preview.controller = controller
            controller.bindToLifecycle(owner)
            val initialization = controller.initializationFuture
            initialization.addListener({
                if (active) {
                    try {
                        initialization.get()
                        if (!controller.hasCamera(controller.cameraSelector)) onUnavailable()
                    } catch (_: Exception) {
                        onUnavailable()
                    }
                }
            }, ContextCompat.getMainExecutor(context))
        } catch (_: RuntimeException) {
            onUnavailable()
        }
        onDispose {
            active = false
            preview.previewStreamState.removeObserver(stream)
            controller.torchState.removeObserver(light)
            controller.zoomState.removeObserver(magnification)
            preview.controller = null
            controller.unbind()
        }
    }
    val takePhoto = {
        if (ready && !busy) {
            busy = true
            shotFailed = false
            scope.launch {
                try {
                    val photo = withTimeoutOrNull(15_000) { controller.capturePhoto() }
                    if (photo != null) onPhoto(photo) else shotFailed = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    shotFailed = true
                } catch (_: OutOfMemoryError) {
                    shotFailed = true
                } finally {
                    busy = false
                }
            }
        }
    }
    CameraControls(
        ready = ready,
        busy = busy,
        shotFailed = shotFailed,
        hasFlash = ready && controller.cameraInfo?.hasFlashUnit() == true,
        torch = torch,
        zoom = zoom,
        toggleTorch = { controller.enableTorch(!torch) },
        takePhoto = takePhoto,
    ) {
        AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
    }
}

/** Keep camera hardware out of the layout so both orientations can be exercised in Compose tests. */
@Composable
internal fun CameraControls(
    ready: Boolean,
    busy: Boolean,
    shotFailed: Boolean,
    hasFlash: Boolean,
    torch: Boolean,
    toggleTorch: () -> Unit,
    takePhoto: () -> Unit,
    zoom: Float = 1f,
    preview: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = 10.dp)) {
        val wide = maxWidth > maxHeight
        val finder: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier.wrapContentSize().aspectRatio(if (wide) 4f / 3f else 3f / 4f)
                .clip(RoundedCornerShape(Tokens.CardRadius)).background(Color.Black)) {
                FocusPreview(ready && !busy, preview)
                if (ready) {
                    Guide()
                    if (zoom != 1f) {
                        Text(
                            stringResource(R.string.camera_zoom, zoom),
                            modifier = Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = 20.dp)
                                .background(Color.Black.copy(alpha = .56f), CircleShape)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        )
                    }
                    if (hasFlash) {
                        CircleIconButton(
                            if (torch) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                            stringResource(if (torch) R.string.camera_light_off else R.string.camera_light_on),
                            { if (!busy) toggleTorch() },
                            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                            size = 48.dp,
                            tint = if (torch) LocalAppColors.current.accent else LocalAppColors.current.text,
                        )
                    }
                } else {
                    CircularProgressIndicator(Modifier.align(Alignment.Center), color = LocalAppColors.current.accent)
                }
            }
        }
        if (wide) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                finder(Modifier.weight(1f).fillMaxHeight())
                Shutter(ready, busy, shotFailed, takePhoto, Modifier.width(168.dp))
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                finder(Modifier.weight(1f).fillMaxWidth())
                Shutter(ready, busy, shotFailed, takePhoto, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun FocusPreview(enabled: Boolean, preview: @Composable () -> Unit) {
    var point by remember { mutableStateOf<Offset?>(null) }
    var tap by remember { mutableIntStateOf(0) }
    val reducedMotion = rememberReducedMotion()
    val scale = remember { Animatable(1f) }
    val opacity = remember { Animatable(0f) }
    LaunchedEffect(tap, enabled) {
        if (!enabled || point == null) {
            point = null
            return@LaunchedEffect
        }
        scale.snapTo(if (reducedMotion) 1f else 1.25f)
        opacity.snapTo(1f)
        if (!reducedMotion) scale.animateTo(1f, tween(180, easing = Tokens.EaseOut))
        delay(650)
        if (!reducedMotion) opacity.animateTo(0f, tween(160, easing = Tokens.EaseOut))
        point = null
    }
    Box(
        Modifier.fillMaxSize().pointerInput(enabled) {
            if (!enabled) return@pointerInput
            // Observe taps before PreviewView consumes them. Leave focus and pinch handling to CameraX.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull() ?: return@awaitEachGesture
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop ||
                        change.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis
                    ) return@awaitEachGesture
                } while (change.pressed)
                point = down.position
                tap++
            }
        },
    ) {
        preview()
        point?.let { position ->
            Canvas(
                Modifier.offset {
                    val radius = 27.dp.toPx()
                    IntOffset((position.x - radius).toInt(), (position.y - radius).toInt())
                }.size(54.dp).graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    alpha = opacity.value
                },
            ) {
                val radius = size.minDimension / 2 - 2.dp.toPx()
                drawCircle(Color.Black.copy(alpha = .32f), radius, style = Stroke(3.dp.toPx()))
                drawCircle(Color.White, radius, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}

@Composable
private fun Guide() {
    val pink = Color(0xFFFFB6D1)
    Canvas(Modifier.fillMaxSize()) {
        val width = minOf(size.width * .82f, size.height * 1.2f)
        val height = minOf(size.height * .44f, width * .68f)
        val brackets = Path()
        for (x in listOf(-1f, 1f)) for (y in listOf(-1f, 1f)) {
            val corner = center + Offset(x * width / 2, y * height / 2)
            val arm = minOf(28.dp.toPx(), height / 4)
            val radius = arm * .48f
            brackets.moveTo(corner.x - x * arm, corner.y)
            brackets.lineTo(corner.x - x * radius, corner.y)
            brackets.quadraticBezierTo(corner.x, corner.y, corner.x, corner.y - y * radius)
            brackets.lineTo(corner.x, corner.y - y * arm)
        }
        drawPath(brackets, Color.Black.copy(alpha = .25f), style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
        drawPath(brackets, pink, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun Shutter(ready: Boolean, busy: Boolean, failed: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = LocalAppColors.current
    val label = stringResource(R.string.camera_title)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (failed) {
            Text(stringResource(R.string.camera_capture_failed), color = colors.red,
                fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        }
        val hint = stringResource(if (busy) R.string.camera_busy else R.string.camera_hint)
        Box(
            Modifier.size(78.dp).buttonPress(pressed, enabled = ready, pressedScale = .92f)
                .clip(CircleShape).border(2.5.dp, colors.accent, CircleShape)
                .semantics {
                    contentDescription = label
                    stateDescription = hint
                }
                .clickable(
                    interactionSource = interaction, indication = null, enabled = ready && !busy,
                    role = Role.Button, onClick = onClick,
                )
                .padding(6.dp).background(colors.accentFill, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(26.dp), color = colors.onAccent, strokeWidth = 2.dp)
            } else {
                Icon(AnswerIcons.Camera, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(28.dp))
            }
        }
        Text(stringResource(R.string.camera_notice), color = colors.muted, fontSize = 13.sp,
            textAlign = TextAlign.Center)
    }
}
