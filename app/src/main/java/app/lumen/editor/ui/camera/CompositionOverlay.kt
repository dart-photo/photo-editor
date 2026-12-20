package app.lumen.editor.ui.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.camera.CompositionAnalyzer
import app.lumen.editor.camera.CompositionCoach
import app.lumen.editor.camera.PoseCoach
import app.lumen.editor.data.ModelPacks
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.ai.Pose
import app.lumen.editor.model.CropState
import app.lumen.editor.ui.common.formatPackSize
import app.lumen.editor.ui.theme.brandButtonColors
import kotlin.math.abs

private val GOOD_COLOR = Color(0xFF4CD964)
private val WARN_COLOR = Color(0xFFFFD54F)
private val ACCENT_COLOR = Color(0xFF7FD8FF)
private val MASK_DIM = Color(0x66000000)

private val COACH_BONES = listOf(
    11 to 12, 11 to 13, 13 to 15, 12 to 14, 14 to 16,
    11 to 23, 12 to 24, 23 to 24,
    23 to 25, 25 to 27, 24 to 26, 26 to 28,
)

/** Reads smoothed device roll angle in degrees (0° = perfectly level) using gravity or accelerometer sensor. */
@Composable
fun rememberHorizonRollDeg(enabled: Boolean): Float {
    val context = LocalContext.current
    var roll by remember { mutableFloatStateOf(0f) }
    DisposableEffect(context, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return@DisposableEffect onDispose {}
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return@DisposableEffect onDispose {}
        var smoothed = 0f
        var initialized = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val r = CompositionCoach.rollFromGravity(event.values[0], event.values[1])
                if (!initialized) {
                    smoothed = r
                    initialized = true
                } else {
                    smoothed += (r - smoothed) * 0.2f
                }
                roll = smoothed
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(listener) }
    }
    return roll
}

/**
 * Smart composition coach overlay:
 * - Mode switcher: Auto / Portrait / Landscape / Subject.
 * - Live score (0–100) + detected scene badge.
 * - Scene-specific visual masks:
 *   - Portrait: silhouette cutout mask + upper-third eye line + safe headroom zone + optional Pose skeleton.
 *   - Landscape: sky/ground zone mask + target rule-of-thirds horizon line + real-time horizon leveler (with haptic).
 *   - Subject: power-point markers + detected subject box + GAIC-inspired target framing box + move arrow.
 */
@Composable
fun CompositionOverlay(
    vm: CameraViewModel,
    pose: FloatArray?,
    faces: List<FloatArray>,
    metrics: CompositionAnalyzer.FrameMetrics?,
    frame: Pair<Int, Int>,
    crop: CropState,
    modifier: Modifier = Modifier,
) {
    val (fw, fh) = frame
    if (fw <= 0 || fh <= 0) return

    val rollDeg = rememberHorizonRollDeg(enabled = true)
    val haptic = LocalHapticFeedback.current
    var wasLevel by remember { mutableStateOf(false) }
    var wasAligned by remember { mutableStateOf(false) }
    var dismissedTag by remember { mutableStateOf<CompositionCoach.MasterTag?>(null) }

    val (outW, outH) = Geometry.outputSize(fw, fh, crop)
    val outPose = pose?.let { p ->
        FloatArray(p.size).also { o ->
            for (i in 0 until Pose.COUNT) {
                val (x, y) = Geometry.sourceToOutput(p[i * 3], p[i * 3 + 1], fw, fh, crop)
                o[i * 3] = x; o[i * 3 + 1] = y; o[i * 3 + 2] = p[i * 3 + 2]
            }
        }
    }
    val (faceBoxes, eyeY) = CompositionAnalyzer.facesToBoxes(faces, fw, fh, crop)
    val signals = CompositionCoach.SceneSignals(
        pose = outPose?.let { Pose(it) },
        faceBoxes = faceBoxes,
        eyeY = eyeY,
        skyFraction = metrics?.skyFraction ?: 0f,
        horizonY = metrics?.horizonY,
        saliencyGrid = metrics?.saliency,
        gridW = metrics?.gridW ?: 0,
        gridH = metrics?.gridH ?: 0,
        rollDeg = rollDeg,
        isPortraitFrame = outH >= outW,
        avgLuma = metrics?.avgLuma ?: 0.5f,
        warmSkyRatio = metrics?.warmSkyRatio ?: 0f,
        greenRatio = metrics?.greenRatio ?: 0f,
        warmSubjectRatio = metrics?.warmSubjectRatio ?: 0f,
    )
    val advice = CompositionCoach.analyze(vm.coachMode, signals)

    // Subtle haptic click when the phone snaps level or the 2 alignment dots overlap.
    LaunchedEffect(advice.isLevel) {
        if (advice.isLevel && !wasLevel) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        wasLevel = advice.isLevel
    }
    val dotAligned = advice.targetDot?.aligned == true
    LaunchedEffect(dotAligned) {
        if (dotAligned && !wasAligned) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        wasAligned = dotAligned
    }

    val scoreColor = when {
        advice.ready -> GOOD_COLOR
        advice.score >= 55 -> WARN_COLOR
        else -> Color(0xFFFF6E6E)
    }

    Box(modifier) {
        Canvas(
            Modifier
                .fillMaxSize()
                // Offscreen compositing so BlendMode.Clear punches clean silhouette cutouts without turning black.
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
        ) {
            val box = Geometry.fit(size.width, size.height, outW.toFloat() / outH)
            val bRect = Rect(box.left, box.top, box.left + box.width, box.top + box.height)

            // 1. Scene-specific visual mask
            when (advice.scene) {
                CompositionCoach.Scene.Portrait -> drawPortraitMask(bRect, advice, eyeY, outPose)
                CompositionCoach.Scene.Landscape -> drawLandscapeMask(bRect, advice, metrics?.horizonY)
                CompositionCoach.Scene.Subject -> drawSubjectMask(bRect, advice)
            }

            // 2. Shared rule-of-thirds grid + power-point dots
            drawRuleOfThirds(bRect, advice.scene == CompositionCoach.Scene.Subject || advice.scene == CompositionCoach.Scene.Portrait)

            // 3. Center horizon leveler (rotates with device roll, green when level)
            drawHorizonLeveler(bRect, rollDeg, advice.isLevel)

            // 4. Huawei-style 2-circle alignment reticle (move camera so both rings overlap)
            advice.targetDot?.let { dot -> drawAlignmentDots(bRect, dot) }

            // 5. Directional move arrow if framing needs adjustment
            advice.moveHint?.let { hint -> drawMoveHint(bRect, hint, if (advice.ready) GOOD_COLOR else WARN_COLOR) }

            // 6. Green ready border around output frame
            if (advice.ready) {
                drawRect(GOOD_COLOR, Offset(bRect.left, bRect.top), Size(bRect.width, bRect.height), style = Stroke(3.5.dp.toPx()))
            }
        }

        // Top HUD: mode pills + score & scene badges + actionable tips
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = 6.dp, start = 12.dp, end = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Mode selector row
            Row(
                Modifier
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (m in CompositionCoach.Mode.entries) {
                    val selected = vm.coachMode == m
                    Text(
                        stringResource(coachModeLabel(m)),
                        color = if (selected) Color.Black else Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) Color.White else Color.Transparent)
                            .clickable { vm.chooseCoachMode(m) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            // Detected scene + score badge
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(sceneBadgeLabel(advice.scene)),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
                Text(
                    "${advice.score}/100",
                    color = Color.Black,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(scoreColor, RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }

            // Primary guidance tips
            for (tip in advice.tips) {
                Text(
                    stringResource(coachTipLabel(tip)),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .background((if (advice.ready) GOOD_COLOR.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.65f)), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            // Master AI-style one-tap look suggestion chip (dismissible per detected tag).
            val suggestion = advice.lookSuggestion
            val alreadyApplied = suggestion != null && vm.look.filterId == suggestion.filterId
            if (suggestion != null && suggestion.tag != dismissedTag && !alreadyApplied) {
                Row(
                    Modifier
                        .padding(top = 2.dp)
                        .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(16.dp))
                        .border(1.dp, WARN_COLOR.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                        .padding(start = 10.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(R.string.cam_ai_suggest, stringResource(masterTagLabel(suggestion.tag))),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(
                        stringResource(R.string.cam_ai_apply),
                        color = Color.Black,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(WARN_COLOR)
                            .clickable {
                                vm.setFilter(suggestion.filterId)
                                vm.setFilterStrength(suggestion.filterStrength)
                                if (suggestion.suggestBeauty && vm.look.smooth == 0f && vm.look.bright == 0f) {
                                    vm.setSmooth(0.28f)
                                    vm.setBright(0.18f)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                    Text(
                        "✕",
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier
                            .clickable { dismissedTag = suggestion.tag }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }

            // Optional prompt to download the Pose pack for full-body skeleton coaching (non-blocking).
            if (advice.scene == CompositionCoach.Scene.Portrait && !vm.poseReady) {
                val progress = vm.downloadProgress?.collectAsState()?.value?.get(ModelPacks.POSE.id)
                if (progress != null) {
                    LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.width(180.dp))
                } else {
                    Button(
                        colors = brandButtonColors(),
                        onClick = vm::downloadPose,
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        Text(stringResource(R.string.cam_coach_download, formatPackSize(ModelPacks.POSE.bytes)), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawRuleOfThirds(b: Rect, showPowerPoints: Boolean) {
    val lineColor = Color.White.copy(alpha = 0.30f)
    val stroke = 1.dp.toPx()
    for (k in 1..2) {
        val x = b.left + b.width * k / 3f
        val y = b.top + b.height * k / 3f
        drawLine(lineColor, Offset(x, b.top), Offset(x, b.bottom), stroke)
        drawLine(lineColor, Offset(b.left, y), Offset(b.right, y), stroke)
    }
    if (showPowerPoints) {
        val r = 4.dp.toPx()
        for (ix in 1..2) for (iy in 1..2) {
            val cx = b.left + b.width * ix / 3f
            val cy = b.top + b.height * iy / 3f
            drawCircle(Color.White.copy(alpha = 0.55f), r, Offset(cx, cy), style = Stroke(1.5.dp.toPx()))
        }
    }
}

/** Portrait mask: translucent dark scrim with head-and-shoulders/full-body cutout + upper-third eye line. */
private fun DrawScope.drawPortraitMask(
    b: Rect,
    advice: CompositionCoach.Advice,
    eyeY: Float?,
    outPose: FloatArray?,
) {
    val full = advice.shot == PoseCoach.Shot.Full
    val cx = b.center.x
    // Subtle dark outer mask so the user immediately sees where to stand.
    drawRect(MASK_DIM, Offset(b.left, b.top), Size(b.width, b.height))

    val headR = if (full) b.width * 0.085f else b.width * 0.14f
    val headCy = if (full) b.top + b.height * 0.19f else b.top + b.height * 0.30f

    // Punch out head silhouette.
    drawCircle(Color.Transparent, radius = headR, center = Offset(cx, headCy), blendMode = BlendMode.Clear)
    // Punch out torso / body silhouette.
    val bodyRect = if (full) {
        Rect(cx - b.width * 0.17f, headCy + headR * 1.15f, cx + b.width * 0.17f, b.top + b.height * 0.90f)
    } else {
        Rect(cx - b.width * 0.31f, headCy + headR * 1.18f, cx + b.width * 0.31f, b.bottom + b.height * 0.08f)
    }
    drawRoundRect(
        color = Color.Transparent,
        topLeft = Offset(bodyRect.left, bodyRect.top),
        size = Size(bodyRect.width, bodyRect.height),
        cornerRadius = CornerRadius(bodyRect.width * 0.42f, bodyRect.width * 0.42f),
        blendMode = BlendMode.Clear,
    )

    val guideColor = (if (advice.ready) GOOD_COLOR else Color.White.copy(alpha = 0.72f))
    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
    drawCircle(guideColor, radius = headR, center = Offset(cx, headCy), style = Stroke(2.dp.toPx(), pathEffect = dash))
    drawRoundRect(
        color = guideColor,
        topLeft = Offset(bodyRect.left, bodyRect.top),
        size = Size(bodyRect.width, bodyRect.height),
        cornerRadius = CornerRadius(bodyRect.width * 0.42f, bodyRect.width * 0.42f),
        style = Stroke(2.dp.toPx(), pathEffect = dash),
    )

    // Upper-third eye alignment line.
    if (!full) {
        val targetEyeY = b.top + b.height / 3f
        val eyesAligned = eyeY != null && abs(eyeY - 1f / 3f) <= 0.08f
        val eyeColor = if (eyesAligned) GOOD_COLOR else WARN_COLOR.copy(alpha = 0.85f)
        drawLine(
            eyeColor,
            Offset(b.left + b.width * 0.15f, targetEyeY),
            Offset(b.right - b.width * 0.15f, targetEyeY),
            1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
        )
    }

    // Headroom safe zone line at top.
    val headroomY = b.top + b.height * 0.05f
    drawLine(
        Color.White.copy(alpha = 0.4f),
        Offset(b.left + b.width * 0.2f, headroomY),
        Offset(b.right - b.width * 0.2f, headroomY),
        1.dp.toPx(),
    )

    // Draw skeleton if Pose model is active.
    if (outPose != null) {
        fun pt(i: Int) = Offset(b.left + outPose[i * 3] * b.width, b.top + outPose[i * 3 + 1] * b.height)
        val boneColor = (if (advice.ready) GOOD_COLOR else ACCENT_COLOR).copy(alpha = 0.85f)
        for ((a, c) in COACH_BONES) {
            if (outPose[a * 3 + 2] > 0.5f && outPose[c * 3 + 2] > 0.5f) {
                drawLine(boneColor, pt(a), pt(c), 3.dp.toPx(), cap = StrokeCap.Round)
            }
        }
    }
}

/** Landscape mask: sky/ground zone tints + target rule-of-thirds horizon line + real detected horizon line. */
private fun DrawScope.drawLandscapeMask(
    b: Rect,
    advice: CompositionCoach.Advice,
    detectedHorizonY: Float?,
) {
    val targetFrac = advice.targetHorizonY ?: (2f / 3f)
    val targetY = b.top + targetFrac * b.height
    // Subtle sky band tint above target horizon & earth tint below so user sees the 1/3–2/3 split clearly.
    drawRect(Color(0x284FC3F7), Offset(b.left, b.top), Size(b.width, targetY - b.top))
    drawRect(Color(0x1E81C784), Offset(b.left, targetY), Size(b.width, b.bottom - targetY))

    val aligned = detectedHorizonY != null && abs(detectedHorizonY - targetFrac) <= 0.07f
    val targetColor = if (aligned && advice.isLevel) GOOD_COLOR else WARN_COLOR
    drawLine(
        targetColor,
        Offset(b.left, targetY),
        Offset(b.right, targetY),
        2.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 10f), 0f),
    )

    // Real detected sky/ground edge line.
    if (detectedHorizonY != null) {
        val dy = b.top + detectedHorizonY * b.height
        drawLine(ACCENT_COLOR.copy(alpha = 0.9f), Offset(b.left + b.width * 0.1f, dy), Offset(b.right - b.width * 0.1f, dy), 2.5.dp.toPx())
    }
}

/** Subject / Auto mask: highlights the detected subject box and GAIC-inspired target framing box. */
private fun DrawScope.drawSubjectMask(b: Rect, advice: CompositionCoach.Advice) {
    advice.recommendedBox?.let { r ->
        val tl = Offset(b.left + r.left * b.width, b.top + r.top * b.height)
        val sz = Size(r.width * b.width, r.height * b.height)
        val c = if (advice.ready) GOOD_COLOR else WARN_COLOR.copy(alpha = 0.9f)
        drawRoundRect(
            color = c,
            topLeft = tl,
            size = sz,
            cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
            style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)),
        )
    }
    advice.subjectBox?.let { s ->
        val tl = Offset(b.left + s.left * b.width, b.top + s.top * b.height)
        val sz = Size(s.width * b.width, s.height * b.height)
        val c = if (advice.ready) GOOD_COLOR else ACCENT_COLOR.copy(alpha = 0.85f)
        drawRoundRect(
            color = c,
            topLeft = tl,
            size = sz,
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            style = Stroke(1.5.dp.toPx()),
        )
    }
}

/** Center horizon leveler inspired by ProCameraX: rotates with device roll, snaps green when level. */
private fun DrawScope.drawHorizonLeveler(b: Rect, rollDeg: Float, isLevel: Boolean) {
    val cx = b.center.x
    val cy = b.center.y
    val halfW = b.width * 0.18f
    val refColor = Color.White.copy(alpha = 0.45f)
    // Fixed reference ticks
    drawLine(refColor, Offset(cx - halfW - 14.dp.toPx(), cy), Offset(cx - halfW - 4.dp.toPx(), cy), 1.5.dp.toPx())
    drawLine(refColor, Offset(cx + halfW + 4.dp.toPx(), cy), Offset(cx + halfW + 14.dp.toPx(), cy), 1.5.dp.toPx())

    val activeColor = if (isLevel) GOOD_COLOR else Color.White.copy(alpha = 0.85f)
    rotate(degrees = -rollDeg.coerceIn(-45f, 45f), pivot = Offset(cx, cy)) {
        drawLine(activeColor, Offset(cx - halfW, cy), Offset(cx + halfW, cy), if (isLevel) 2.5.dp.toPx() else 1.5.dp.toPx(), cap = StrokeCap.Round)
    }
}

/**
 * Huawei-style 2-circle alignment reticle: a fixed hollow ring at the viewfinder centre and a moving
 * target dot representing the optimal composition aim point. Pan/tilt the camera until both overlap.
 */
private fun DrawScope.drawAlignmentDots(b: Rect, dot: CompositionCoach.TargetDot) {
    val center = b.center
    val target = Offset(b.left + dot.x * b.width, b.top + dot.y * b.height)
    val ringR = 14.dp.toPx()
    val dotR = 7.dp.toPx()
    val color = if (dot.aligned) GOOD_COLOR else WARN_COLOR
    if (!dot.aligned) {
        drawLine(
            color.copy(alpha = 0.55f),
            center,
            target,
            1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
        )
    }
    // Fixed centre reticle ring
    drawCircle(
        if (dot.aligned) GOOD_COLOR else Color.White.copy(alpha = 0.85f),
        ringR,
        center,
        style = Stroke(if (dot.aligned) 2.5.dp.toPx() else 1.8.dp.toPx()),
    )
    // Moving optimal target dot
    drawCircle(color.copy(alpha = if (dot.aligned) 0.9f else 0.85f), dotR, target)
    drawCircle(Color.Black.copy(alpha = 0.35f), dotR + 1.dp.toPx(), target, style = Stroke(1.dp.toPx()))
}

/** Subtle directional arrow near center showing which way to move/pan the camera. */
private fun DrawScope.drawMoveHint(b: Rect, hint: CompositionCoach.MoveHint, color: Color) {
    val cx = b.center.x
    val cy = b.center.y
    val r = 20.dp.toPx()
    val angle = when (hint) {
        CompositionCoach.MoveHint.MoveLeft -> 180f
        CompositionCoach.MoveHint.MoveRight -> 0f
        CompositionCoach.MoveHint.MoveUp -> -90f
        CompositionCoach.MoveHint.MoveDown -> 90f
        else -> return
    }
    rotate(angle, pivot = Offset(cx, cy)) {
        val start = Offset(cx + r * 0.5f, cy)
        val end = Offset(cx + r * 1.9f, cy)
        drawLine(color, start, end, 2.5.dp.toPx(), cap = StrokeCap.Round)
        val head = Path().apply {
            moveTo(end.x, end.y)
            lineTo(end.x - 8.dp.toPx(), end.y - 6.dp.toPx())
            lineTo(end.x - 8.dp.toPx(), end.y + 6.dp.toPx())
            close()
        }
        drawPath(head, color)
    }
}

private fun coachModeLabel(m: CompositionCoach.Mode) = when (m) {
    CompositionCoach.Mode.Auto -> R.string.cam_coach_mode_auto
    CompositionCoach.Mode.Portrait -> R.string.cam_coach_mode_portrait
    CompositionCoach.Mode.Landscape -> R.string.cam_coach_mode_landscape
    CompositionCoach.Mode.Subject -> R.string.cam_coach_mode_subject
}

private fun sceneBadgeLabel(s: CompositionCoach.Scene) = when (s) {
    CompositionCoach.Scene.Portrait -> R.string.cam_coach_scene_portrait
    CompositionCoach.Scene.Landscape -> R.string.cam_coach_scene_landscape
    CompositionCoach.Scene.Subject -> R.string.cam_coach_scene_subject
}

private fun masterTagLabel(t: CompositionCoach.MasterTag) = when (t) {
    CompositionCoach.MasterTag.Portrait -> R.string.cam_ai_portrait
    CompositionCoach.MasterTag.BlueSky -> R.string.cam_ai_blue_sky
    CompositionCoach.MasterTag.Sunset -> R.string.cam_ai_sunset
    CompositionCoach.MasterTag.Greenery -> R.string.cam_ai_greenery
    CompositionCoach.MasterTag.Night -> R.string.cam_ai_night
    CompositionCoach.MasterTag.Food -> R.string.cam_ai_food
    CompositionCoach.MasterTag.None -> R.string.cam_coach_mode_auto
}

private fun coachTipLabel(t: CompositionCoach.Tip) = when (t) {
    CompositionCoach.Tip.LevelCamera -> R.string.cam_coach_tilted
    CompositionCoach.Tip.NoPerson -> R.string.cam_coach_no_person
    CompositionCoach.Tip.MoveCloser -> R.string.cam_coach_too_small
    CompositionCoach.Tip.StepBack -> R.string.cam_coach_step_back
    CompositionCoach.Tip.Headroom -> R.string.cam_coach_headroom
    CompositionCoach.Tip.CutAtKnees -> R.string.cam_coach_knees
    CompositionCoach.Tip.FeetCut -> R.string.cam_coach_feet
    CompositionCoach.Tip.CutAtWaist -> R.string.cam_coach_waist
    CompositionCoach.Tip.TooMuchHeadroom -> R.string.cam_coach_too_much_headroom
    CompositionCoach.Tip.LowerCamera -> R.string.cam_coach_lower
    CompositionCoach.Tip.AlignEyes -> R.string.cam_coach_eyes
    CompositionCoach.Tip.AlignHorizonTop -> R.string.cam_coach_horizon_top
    CompositionCoach.Tip.AlignHorizonBottom -> R.string.cam_coach_horizon_bottom
    CompositionCoach.Tip.PlaceOnThird -> R.string.cam_coach_centre
    CompositionCoach.Tip.MoveToTarget -> R.string.cam_coach_move_target
    CompositionCoach.Tip.TurnBody -> R.string.cam_coach_turn
    CompositionCoach.Tip.Ready -> R.string.cam_coach_ready
}
