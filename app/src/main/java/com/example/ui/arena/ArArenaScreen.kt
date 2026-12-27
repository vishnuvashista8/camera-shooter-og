package com.example.ui.arena

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ar.ArCoreCameraSurface
import com.example.ar.RememberGyroAimTracker
import com.example.ar.isArCoreSupportedAndInstalled
import com.example.data.model.ArenaTargetProjection
import com.example.data.model.MatchSummary
import com.example.data.model.TrackingMode
import com.example.data.model.WeaponType
import com.example.ui.components.NeonStatusBadge
import com.example.ui.components.TacticalGlassCard
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepVoid
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HyperVolt
import com.example.ui.theme.IonViolet
import com.example.ui.theme.MistGray
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PlasmaMagenta
import com.example.ui.theme.SolarCoral
import com.example.ui.theme.SuccessGreen
import com.example.ui.viewmodel.ArenaHapticEvent
import com.example.ui.viewmodel.ArenaHudState
import com.example.ui.viewmodel.ArenaViewModel
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ArArenaScreen(
    viewModel: ArenaViewModel,
    onExitArena: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val hud by viewModel.hudState.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDismissed by remember { mutableStateOf(false) }
    var arCoreFailed by remember { mutableStateOf(false) }
    var cameraPreviewFailed by remember { mutableStateOf(false) }
    var isFiringHeld by remember { mutableStateOf(false) }

    val arCoreAvailable = remember(context) { isArCoreSupportedAndInstalled(context) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) permissionDismissed = true
    }

    BackHandler {
        if (hud.matchSummary != null) onExitArena() else viewModel.endAndExitMatch()
    }

    LaunchedEffect(Unit) {
        viewModel.haptics.collect { event ->
            val feedback = when (event) {
                ArenaHapticEvent.Fire -> HapticFeedbackConstants.KEYBOARD_TAP
                ArenaHapticEvent.HitConfirm -> HapticFeedbackConstants.VIRTUAL_KEY
                ArenaHapticEvent.Elimination -> HapticFeedbackConstants.LONG_PRESS
                ArenaHapticEvent.Damaged -> HapticFeedbackConstants.REJECT
                ArenaHapticEvent.ShieldPulse -> HapticFeedbackConstants.CONFIRM
            }
            view.performHapticFeedback(feedback)
        }
    }

    // Continuous auto-fire when user holds trigger
    LaunchedEffect(isFiringHeld) {
        while (isFiringHeld) {
            viewModel.fireWeapon()
            delay(50L)
        }
    }

    val useArCore = hasCameraPermission && arCoreAvailable && !arCoreFailed
    val useCameraX = hasCameraPermission && !useArCore && !cameraPreviewFailed

    RememberGyroAimTracker(
        enabled = !useArCore && hud.matchSummary == null,
        onOrientationUpdated = { yaw, pitch ->
            viewModel.onGyroOrientation(yaw, pitch, hasCamera = useCameraX)
        }
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    viewModel.onTouchPan(
                        deltaXDeg = -dragAmount.x * 0.14f,
                        deltaYDeg = dragAmount.y * 0.12f
                    )
                }
            }
    ) {
        // Layer 1: Camera / ARCore / Tactical Horizon Backdrop
        when {
            useArCore -> {
                ArCoreCameraSurface(
                    modifier = Modifier.fillMaxSize(),
                    onPoseUpdated = viewModel::onArCorePose,
                    onArCoreUnavailable = { arCoreFailed = true }
                )
            }
            useCameraX -> {
                CameraXBackdrop(
                    modifier = Modifier.fillMaxSize(),
                    onCameraFailed = { cameraPreviewFailed = true }
                )
            }
            else -> {
                TacticalHorizonCanvas(
                    yawDeg = hud.yawDeg,
                    pitchDeg = hud.pitchDeg,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Subtle atmospheric readability scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            ObsidianBlack.copy(alpha = 0.42f),
                            Color.Transparent,
                            Color.Transparent,
                            ObsidianBlack.copy(alpha = 0.62f)
                        )
                    )
                )
        )

        // Layer 2: Real-Time Projected AR Entities, Beams, Crosshair, Vignette
        ArenaCombatCanvas(
            hud = hud,
            modifier = Modifier.fillMaxSize()
        )

        // Floating damage text overlays
        hud.floatingDamages.forEach { dmg ->
            val ageFrac = ((System.currentTimeMillis() - dmg.createdAtMs) / 750f).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 0.dp)
            ) {
                Text(
                    text = dmg.text,
                    style = MaterialTheme.typography.headlineMedium,
                    color = dmg.color.copy(alpha = 1f - ageFrac),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(bottom = (90 + ageFrac * 80).dp)
                )
            }
        }

        // Layer 3: Target Nameplate Chips aligned cleanly on screen
        hud.targets.filter { it.onScreen }.forEach { target ->
            TargetLabelOverlay(target = target)
        }

        // Layer 4: HUD Controls
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Bar: Scoreboard + Timer + Radar
            TopCombatBar(
                hud = hud,
                onExit = { viewModel.endAndExitMatch() },
                onRecenter = { viewModel.recenterAim() }
            )

            // Middle: Kill feed on left
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
            ) {
                Column(
                    modifier = Modifier.align(Alignment.TopStart),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    hud.killFeed.forEach { item ->
                        Text(
                            text = item.text,
                            style = MaterialTheme.typography.labelSmall,
                            color = item.color,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ObsidianBlack.copy(alpha = 0.65f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                if (hud.isTargetLocked && hud.lockedTargetName != null) {
                    NeonStatusBadge(
                        label = "LOCK • ${hud.lockedTargetName}",
                        color = HyperVolt,
                        icon = Icons.Filled.GpsFixed,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                    )
                }

                // Eliminated / Respawn Banner
                if (!hud.alive && hud.matchSummary == null) {
                    TacticalGlassCard(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(max = 260.dp),
                        accentColor = PlasmaMagenta
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("SHIELDS DOWN", style = MaterialTheme.typography.headlineMedium, color = PlasmaMagenta)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "REDEPLOY IN ${hud.respawnInSec}s",
                                style = MaterialTheme.typography.titleLarge,
                                color = CrispWhite
                            )
                        }
                    }
                }
            }

            // Bottom Weapon & Fire Deck
            BottomCombatDeck(
                hud = hud,
                onFireHoldChanged = { held -> isFiringHeld = held },
                onTapFire = { viewModel.fireWeapon() },
                onReload = { viewModel.triggerReload() },
                onShield = { viewModel.activateShieldPulse() },
                onSelectWeapon = { viewModel.selectWeapon(it) }
            )
        }

        // Camera Permission Floating Prompt (non-blocking if user picks Tactical Mode)
        if (!hasCameraPermission && !permissionDismissed && hud.matchSummary == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBlack.copy(alpha = 0.78f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                TacticalGlassCard(
                    modifier = Modifier.widthIn(max = 380.dp),
                    accentColor = ElectricCyan
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Filled.ViewInAr,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            stringResource(R.string.camera_permission_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = CrispWhite
                        )
                        Text(
                            stringResource(R.string.camera_permission_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MistGray,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = ObsidianBlack
                            )
                        ) {
                            Text(stringResource(R.string.grant_camera), style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(
                            onClick = { permissionDismissed = true },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            border = BorderStroke(1.dp, MistGray.copy(0.5f))
                        ) {
                            Text(stringResource(R.string.continue_sim), color = CrispWhite)
                        }
                    }
                }
            }
        }

        // Post-Match Summary Overlay
        hud.matchSummary?.let { summary ->
            MatchSummaryOverlay(
                summary = summary,
                onExit = onExitArena
            )
        }
    }
}

@Composable
private fun TopCombatBar(
    hud: ArenaHudState,
    onExit: () -> Unit,
    onRecenter: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Exit & Tracking Badge
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onExit) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Exit arena", tint = CrispWhite)
                }
                IconButton(onClick = onRecenter) {
                    Icon(Icons.Filled.CenterFocusStrong, contentDescription = "Recenter aim", tint = ElectricCyan)
                }
            }
            NeonStatusBadge(
                label = if (hud.trackingMode == TrackingMode.ARCORE && hud.planesDetected > 0) {
                    "AR • ${hud.planesDetected}P"
                } else {
                    hud.trackingMode.label
                },
                color = if (hud.trackingMode == TrackingMode.ARCORE) SuccessGreen else ElectricCyan,
                icon = Icons.Filled.ViewInAr
            )
        }

        // Center: Match Timer & Score
        Surface(
            color = ObsidianBlack.copy(alpha = 0.72f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, ElectricCyan.copy(0.45f))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val mins = hud.remainingSec / 60
                val secs = hud.remainingSec % 60
                Text(
                    text = String.format("%02d:%02d", mins, secs),
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (hud.remainingSec <= 15) PlasmaMagenta else CrispWhite
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hud.isSoloMode) {
                        Text("PTS ${hud.score}", style = MaterialTheme.typography.labelMedium, color = HyperVolt)
                        Text("K ${hud.kills}", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                    } else {
                        Text("CYN ${hud.cyanScore}", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                        Text("SLR ${hud.solarScore}", style = MaterialTheme.typography.labelMedium, color = SolarCoral)
                    }
                }
            }
        }

        // Right: Circular Tactical Minimap Radar
        RadarMinimap(
            targets = hud.targets,
            modifier = Modifier.size(66.dp)
        )
    }
}

@Composable
private fun RadarMinimap(
    targets: List<ArenaTargetProjection>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f - 2f
        drawCircle(ObsidianBlack.copy(alpha = 0.75f), radius = radius, center = center)
        drawCircle(ElectricCyan.copy(alpha = 0.55f), radius = radius, center = center, style = Stroke(2f))
        drawCircle(ElectricCyan.copy(alpha = 0.25f), radius = radius * 0.55f, center = center, style = Stroke(1f))

        // FOV wedge
        val wedgePath = Path().apply {
            moveTo(center.x, center.y)
            val leftRad = Math.toRadians(-122.0)
            val rightRad = Math.toRadians(-58.0)
            lineTo(center.x + (cos(leftRad) * radius).toFloat(), center.y + (sin(leftRad) * radius).toFloat())
            lineTo(center.x + (cos(rightRad) * radius).toFloat(), center.y + (sin(rightRad) * radius).toFloat())
            close()
        }
        drawPath(wedgePath, ElectricCyan.copy(alpha = 0.14f))

        targets.forEach { t ->
            val angleRad = Math.toRadians((t.bearingDeg - 90f).toDouble())
            val normDist = (t.distanceM / 22f).coerceIn(0.15f, 0.88f)
            val pt = Offset(
                center.x + (cos(angleRad) * radius * normDist).toFloat(),
                center.y + (sin(angleRad) * radius * normDist).toFloat()
            )
            drawCircle(
                color = if (t.isFriendly) ElectricCyan else t.color,
                radius = if (t.isRemotePlayer) 5f else 4f,
                center = pt
            )
        }
        drawCircle(CrispWhite, radius = 3.5f, center = center)
    }
}

@Composable
private fun BottomCombatDeck(
    hud: ArenaHudState,
    onFireHoldChanged: (Boolean) -> Unit,
    onTapFire: () -> Unit,
    onReload: () -> Unit,
    onShield: () -> Unit,
    onSelectWeapon: (WeaponType) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Weapon Quick-Switch Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            WeaponType.entries.forEach { weapon ->
                val active = hud.weapon == weapon
                Surface(
                    color = if (active) ElectricCyan else ObsidianBlack.copy(0.68f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (active) ElectricCyan else MistGray.copy(0.35f)),
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .clickable { onSelectWeapon(weapon) }
                ) {
                    Text(
                        text = weapon.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) ObsidianBlack else MistGray,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Main Action Row: Vitals | Fire Trigger | Reload & Shield
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: HP / Shield / Ammo
            Surface(
                color = ObsidianBlack.copy(alpha = 0.72f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, ElectricCyan.copy(0.35f)),
                modifier = Modifier.width(126.dp)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("SHD ${hud.shield}", style = MaterialTheme.typography.labelSmall, color = IonViolet)
                    LinearProgressIndicator(
                        progress = { hud.shield / 100f },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                        color = IonViolet,
                        trackColor = DeepVoid
                    )
                    Text("HP ${hud.hp}", style = MaterialTheme.typography.labelSmall, color = if (hud.hp < 35) DangerRed else SuccessGreen)
                    LinearProgressIndicator(
                        progress = { hud.hp / 100f },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                        color = if (hud.hp < 35) DangerRed else SuccessGreen,
                        trackColor = DeepVoid
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (hud.reloading) "RELOAD ${(hud.reloadProgress * 100).toInt()}%" else "${hud.ammo} / ${hud.weapon.maxAmmo}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (hud.reloading) HyperVolt else CrispWhite
                    )
                }
            }

            // Center: Glowing Fire Trigger
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                if (hud.isTargetLocked) HyperVolt else PlasmaMagenta,
                                if (hud.isTargetLocked) ElectricCyan.copy(0.7f) else DangerRed.copy(0.85f)
                            )
                        )
                    )
                    .border(3.dp, CrispWhite.copy(alpha = 0.85f), CircleShape)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                onFireHoldChanged(true)
                                onTapFire()
                                tryAwaitRelease()
                                onFireHoldChanged(false)
                            }
                        )
                    }
                    .testTag("fire_button"),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Filled.Bolt,
                        contentDescription = "Fire laser",
                        tint = ObsidianBlack,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        "FIRE",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = ObsidianBlack
                    )
                }
            }

            // Right: Reload + Shield Pulse
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.End
            ) {
                Surface(
                    onClick = onShield,
                    color = if (hud.shieldPulseActive) IonViolet else ObsidianBlack.copy(0.76f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, if (hud.shieldCooldownSec > 0) MistGray.copy(0.4f) else IonViolet),
                    modifier = Modifier.size(width = 96.dp, height = 48.dp).testTag("shield_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Filled.Shield, contentDescription = "Shield pulse", tint = CrispWhite, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (hud.shieldCooldownSec > 0) "${hud.shieldCooldownSec}s" else "SHIELD",
                            style = MaterialTheme.typography.labelSmall,
                            color = CrispWhite
                        )
                    }
                }
                Surface(
                    onClick = onReload,
                    color = ObsidianBlack.copy(0.76f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, ElectricCyan.copy(0.7f)),
                    modifier = Modifier.size(width = 96.dp, height = 48.dp).testTag("reload_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Reload", tint = ElectricCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("RELOAD", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                    }
                }
            }
        }
    }
}

@Composable
private fun ArenaCombatCanvas(
    hud: ArenaHudState,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val center = Offset(w * 0.5f, h * 0.48f)

        // 1. Projected Holographic Targets (Drones & Remote Players)
        hud.targets.forEach { target ->
            if (target.onScreen) {
                drawProjectedTarget(target, w, h)
            } else {
                drawOffscreenArrow(target, center, w, h)
            }
        }

        // 2. Active Laser Beams
        val now = System.currentTimeMillis()
        hud.beams.forEach { beam ->
            val age = ((now - beam.createdAtMs).toFloat() / beam.durationMs).coerceIn(0f, 1f)
            val alpha = (1f - age).coerceIn(0f, 1f)
            val start = Offset(beam.fromXFrac * w, beam.fromYFrac * h)
            val end = Offset(beam.toXFrac * w, beam.toYFrac * h)
            drawLine(
                color = beam.color.copy(alpha = alpha * 0.35f),
                start = start,
                end = end,
                strokeWidth = beam.widthDp * 2.8f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = beam.color.copy(alpha = alpha),
                start = start,
                end = end,
                strokeWidth = beam.widthDp,
                cap = StrokeCap.Round
            )
            drawLine(
                color = CrispWhite.copy(alpha = alpha * 0.9f),
                start = start,
                end = end,
                strokeWidth = beam.widthDp * 0.35f,
                cap = StrokeCap.Round
            )
        }

        // 3. Muzzle Flash Burst
        if (hud.muzzleFlashAlpha > 0.02f) {
            val muzzleCenter = Offset(w * 0.5f, h * 0.90f)
            drawCircle(
                color = ElectricCyan.copy(alpha = hud.muzzleFlashAlpha * 0.35f),
                radius = 90f,
                center = muzzleCenter
            )
            drawCircle(
                color = CrispWhite.copy(alpha = hud.muzzleFlashAlpha * 0.75f),
                radius = 28f,
                center = muzzleCenter
            )
        }

        // 4. Dynamic Crosshair Reticle
        val retColor = when {
            hud.isTargetLocked -> HyperVolt
            hud.reloading -> SolarCoral
            else -> ElectricCyan
        }
        val retRadius = if (hud.isTargetLocked) 32.dp.toPx() else 26.dp.toPx()
        drawCircle(
            color = retColor.copy(alpha = 0.8f),
            radius = retRadius,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
        val tick = 10.dp.toPx()
        drawLine(retColor, Offset(center.x - retRadius - tick, center.y), Offset(center.x - retRadius + 6f, center.y), 2.5f)
        drawLine(retColor, Offset(center.x + retRadius - 6f, center.y), Offset(center.x + retRadius + tick, center.y), 2.5f)
        drawLine(retColor, Offset(center.x, center.y - retRadius - tick), Offset(center.x, center.y - retRadius + 6f), 2.5f)
        drawLine(retColor, Offset(center.x, center.y + retRadius - 6f), Offset(center.x, center.y + retRadius + tick), 2.5f)
        drawCircle(retColor, radius = 3.5.dp.toPx(), center = center)

        // 5. Hit-Confirm X Marker
        if (hud.hitMarkerAlpha > 0.02f) {
            val hm = 14.dp.toPx()
            val gap = 6.dp.toPx()
            val hmColor = HyperVolt.copy(alpha = hud.hitMarkerAlpha)
            drawLine(hmColor, Offset(center.x - hm, center.y - hm), Offset(center.x - gap, center.y - gap), 4f)
            drawLine(hmColor, Offset(center.x + hm, center.y - hm), Offset(center.x + gap, center.y - gap), 4f)
            drawLine(hmColor, Offset(center.x - hm, center.y + hm), Offset(center.x - gap, center.y + gap), 4f)
            drawLine(hmColor, Offset(center.x + hm, center.y + hm), Offset(center.x + gap, center.y + gap), 4f)
        }

        // 6. Shield Pulse Barrier Overlay
        if (hud.shieldPulseActive) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, IonViolet.copy(alpha = 0.28f)),
                    center = center,
                    radius = w * 0.75f
                )
            )
        }

        // 7. Damage Vignette
        if (hud.damageFlashAlpha > 0.02f) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, DangerRed.copy(alpha = hud.damageFlashAlpha * 0.52f)),
                    center = center,
                    radius = w * 0.68f
                )
            )
        }
    }
}

private fun DrawScope.drawProjectedTarget(
    target: ArenaTargetProjection,
    w: Float,
    h: Float
) {
    val cx = target.screenXFrac * w
    val cy = target.screenYFrac * h
    val baseSize = (if (target.isRemotePlayer) 46.dp.toPx() else 38.dp.toPx()) * target.scale
    val col = if (target.hitFlash) CrispWhite else target.color

    // Outer glow aura
    drawCircle(
        color = col.copy(alpha = 0.16f),
        radius = baseSize * 1.15f,
        center = Offset(cx, cy)
    )

    // Diamond holographic silhouette
    val path = Path().apply {
        moveTo(cx, cy - baseSize)
        lineTo(cx + baseSize * 0.85f, cy)
        lineTo(cx, cy + baseSize)
        lineTo(cx - baseSize * 0.85f, cy)
        close()
    }
    drawPath(path, col.copy(alpha = 0.18f))
    drawPath(path, col, style = Stroke(width = 3.dp.toPx()))

    // Inner core ring
    drawCircle(col, radius = baseSize * 0.28f, center = Offset(cx, cy), style = Stroke(width = 2.dp.toPx()))
    drawCircle(CrispWhite.copy(alpha = 0.9f), radius = baseSize * 0.12f, center = Offset(cx, cy))

    // HP bar above target
    val barW = baseSize * 1.6f
    val barH = 5.dp.toPx()
    val barX = cx - barW / 2f
    val barY = cy - baseSize - 14.dp.toPx()
    drawRect(ObsidianBlack.copy(alpha = 0.7f), Offset(barX, barY), Size(barW, barH))
    drawRect(col, Offset(barX, barY), Size(barW * target.hpFrac, barH))
}

private fun DrawScope.drawOffscreenArrow(
    target: ArenaTargetProjection,
    center: Offset,
    w: Float,
    h: Float
) {
    val rad = Math.toRadians((target.bearingDeg - 90f).toDouble())
    val rx = w * 0.42f
    val ry = h * 0.34f
    val ax = center.x + (cos(rad) * rx).toFloat()
    val ay = center.y + (sin(rad) * ry).toFloat()
    drawCircle(
        color = target.color.copy(alpha = 0.85f),
        radius = 8.dp.toPx(),
        center = Offset(ax, ay)
    )
    drawCircle(
        color = CrispWhite,
        radius = 3.dp.toPx(),
        center = Offset(ax, ay)
    )
}

@Composable
private fun TargetLabelOverlay(target: ArenaTargetProjection) {
    // Crisp minimal floating readout near locked/close targets is rendered via screen alignment
    if (target.distanceM < 18f && target.screenXFrac in 0.36f..0.64f && target.screenYFrac in 0.28f..0.68f) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${target.label} • ${String.format("%.1f", target.distanceM)}m",
                style = MaterialTheme.typography.labelSmall,
                color = target.color,
                modifier = Modifier
                    .padding(top = 110.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ObsidianBlack.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun TacticalHorizonCanvas(
    yawDeg: Float,
    pitchDeg: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val horizonY = (h * 0.50f) + (pitchDeg / 60f) * (h * 0.28f)

        // Sky gradient
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF03050B), Color(0xFF0B152A), Color(0xFF14213D)),
                startY = 0f,
                endY = horizonY.coerceAtLeast(10f)
            )
        )
        // Ground gradient
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF0D1B2A), ObsidianBlack),
                startY = horizonY,
                endY = h
            ),
            topLeft = Offset(0f, horizonY.coerceAtLeast(0f)),
            size = Size(w, (h - horizonY).coerceAtLeast(0f))
        )

        // Glowing horizon line
        drawLine(
            color = ElectricCyan.copy(alpha = 0.55f),
            start = Offset(0f, horizonY),
            end = Offset(w, horizonY),
            strokeWidth = 2.5f
        )

        // Perspective grid lines drifting with yaw
        val drift = ((yawDeg % 30f) / 30f)
        for (i in -6..6) {
            val topX = w * 0.5f + (i - drift) * (w * 0.08f)
            val botX = w * 0.5f + (i - drift) * (w * 0.34f)
            drawLine(
                color = ElectricCyan.copy(alpha = 0.16f),
                start = Offset(topX, horizonY),
                end = Offset(botX, h),
                strokeWidth = 1.5f
            )
        }
        // Horizontal depth rings
        for (row in 1..6) {
            val t = (row / 6f)
            val y = horizonY + (h - horizonY) * (t * t)
            drawLine(
                color = PlasmaMagenta.copy(alpha = 0.12f * t + 0.05f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.5f
            )
        }
    }
}

@Composable
private fun CameraXBackdrop(
    modifier: Modifier = Modifier,
    onCameraFailed: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }

    DisposableEffect(lifecycleOwner, context) {
        val future = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
            } catch (e: Exception) {
                Log.w("CameraX", "CameraX fallback failed: ${e.message}")
                onCameraFailed()
            }
        }, executor)
        onDispose {
            try {
                future.get().unbindAll()
            } catch (_: Exception) {
            }
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

@Composable
private fun MatchSummaryOverlay(
    summary: MatchSummary,
    onExit: () -> Unit
) {
    val bannerColor = when (summary.resultLabel) {
        "VICTORY" -> HyperVolt
        "DEFEAT" -> PlasmaMagenta
        else -> ElectricCyan
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack.copy(alpha = 0.88f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        TacticalGlassCard(
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
            accentColor = bannerColor
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                NeonStatusBadge(summary.modeLabel.uppercase(), bannerColor)
                Text(
                    text = summary.resultLabel,
                    style = MaterialTheme.typography.displayLarge,
                    color = bannerColor
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    SummaryStat("SCORE", "${summary.score}", HyperVolt)
                    SummaryStat("KILLS", "${summary.kills}", ElectricCyan)
                    SummaryStat("ACC", "${summary.accuracyPct}%", SuccessGreen)
                    SummaryStat("XP", "+${summary.xpEarned}", IonViolet)
                }

                if (summary.standings.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        summary.standings.take(4).forEachIndexed { i, p ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DeepVoid)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("#${i + 1} ${p.callsign.uppercase()}", style = MaterialTheme.typography.labelMedium, color = CrispWhite)
                                Text("${p.score} PTS • ${p.kills}K", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                            }
                        }
                    }
                }

                Button(
                    onClick = onExit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("return_arena_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = ObsidianBlack
                    )
                ) {
                    Text("RETURN TO HUB", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MistGray)
    }
}
