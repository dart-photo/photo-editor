package app.lumen.editor.camera

import app.lumen.editor.engine.ai.Pose
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Smart camera composition coach combining:
 * 1. Scene classification (Portrait / Landscape / Subject) from live face, pose, sky and saliency signals.
 * 2. Classic photography rules (rule of thirds, headroom, joint cuts, horizon ratio & levelness).
 * 3. Grid-Anchor composition evaluation (inspired by GAIC) over a lightweight saliency grid to produce a
 *    0–100 score, optimal target framing box, and directional move hint.
 *
 * Pure Kotlin (no Android types) so every rule and scorer stays unit-testable.
 */
object CompositionCoach {
    const val LEVEL_TOLERANCE_DEG = 1.8f
    const val ALIGN_TOLERANCE = 0.048f
    const val READY_SCORE = 75
    const val MAX_TIPS = 2

    enum class Mode { Auto, Portrait, Landscape, Subject }
    enum class Scene { Portrait, Landscape, Subject }
    enum class MasterTag { None, Portrait, BlueSky, Sunset, Greenery, Night, Food }

    /** Huawei-style alignment target dot in output uv; camera is aligned when (x, y) meets (0.5, 0.5). */
    data class TargetDot(val x: Float, val y: Float, val aligned: Boolean)

    /** Master AI look suggestion matched to the detected scene tag. */
    data class LookSuggestion(
        val tag: MasterTag,
        val filterId: String,
        val filterStrength: Float,
        val suggestBeauty: Boolean = false,
    )

    enum class MoveHint {
        MoveLeft, MoveRight, MoveUp, MoveDown, MoveCloser, StepBack, TiltLevel,
    }

    enum class Tip {
        LevelCamera,
        NoPerson,
        MoveCloser,
        StepBack,
        Headroom,
        CutAtKnees,
        FeetCut,
        CutAtWaist,
        TooMuchHeadroom,
        LowerCamera,
        AlignEyes,
        AlignHorizonTop,
        AlignHorizonBottom,
        PlaceOnThird,
        MoveToTarget,
        TurnBody,
        Ready,
    }

    data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width: Float get() = (right - left).coerceAtLeast(0f)
        val height: Float get() = (bottom - top).coerceAtLeast(0f)
        val cx: Float get() = (left + right) / 2f
        val cy: Float get() = (top + bottom) / 2f
        val area: Float get() = width * height

        fun clamped(): NormRect = NormRect(
            left.coerceIn(0f, 1f),
            top.coerceIn(0f, 1f),
            right.coerceIn(0f, 1f),
            bottom.coerceIn(0f, 1f),
        )
    }

    /** Optional hook for a downloaded GAIC / aesthetic-crop ONNX model returning a recommended box and 0..100 score. */
    data class ModelRecommendation(val box: NormRect, val score: Int)

    data class SceneSignals(
        val pose: Pose? = null,
        val faceBoxes: List<NormRect> = emptyList(),
        val eyeY: Float? = null,
        val skyFraction: Float = 0f,
        val horizonY: Float? = null,
        val saliencyGrid: FloatArray? = null,
        val gridW: Int = 0,
        val gridH: Int = 0,
        val rollDeg: Float = 0f,
        val isPortraitFrame: Boolean = true,
        val avgLuma: Float = 0.5f,
        val warmSkyRatio: Float = 0f,
        val greenRatio: Float = 0f,
        val warmSubjectRatio: Float = 0f,
        val modelHint: ModelRecommendation? = null,
    )

    data class Advice(
        val scene: Scene,
        val shot: PoseCoach.Shot?,
        val score: Int,
        val ready: Boolean,
        val isLevel: Boolean,
        val targetHorizonY: Float?,
        val subjectBox: NormRect?,
        val recommendedBox: NormRect?,
        val targetDot: TargetDot? = null,
        val lookSuggestion: LookSuggestion? = null,
        val moveHint: MoveHint?,
        val tips: List<Tip>,
    )

    /** Computes camera roll in degrees relative to the nearest upright orientation (0° = level). */
    fun rollFromGravity(gx: Float, gy: Float): Float {
        if (!gx.isFinite() || !gy.isFinite() || (gx == 0f && gy == 0f)) return 0f
        val raw = Math.toDegrees(atan2(gx.toDouble(), gy.toDouble())).toFloat()
        // Fold to nearest cardinal orientation (0, ±90, 180) so landscape & portrait both read 0° when level.
        val snapped = ((raw / 90f).roundToInt()) * 90f
        var diff = raw - snapped
        while (diff > 45f) diff -= 90f
        while (diff < -45f) diff += 90f
        return diff
    }

    fun classifyScene(mode: Mode, s: SceneSignals): Scene = when (mode) {
        Mode.Portrait -> Scene.Portrait
        Mode.Landscape -> Scene.Landscape
        Mode.Subject -> Scene.Subject
        Mode.Auto -> when {
            s.faceBoxes.isNotEmpty() || s.pose != null -> Scene.Portrait
            s.skyFraction >= 0.16f && s.horizonY != null -> Scene.Landscape
            else -> Scene.Subject
        }
    }

    fun analyze(mode: Mode, s: SceneSignals): Advice {
        val scene = classifyScene(mode, s)
        val isLevel = abs(s.rollDeg) <= LEVEL_TOLERANCE_DEG
        return when (scene) {
            Scene.Portrait -> analyzePortrait(s, isLevel)
            Scene.Landscape -> analyzeLandscape(s, isLevel)
            Scene.Subject -> analyzeSubject(s, isLevel)
        }
    }

    private fun analyzePortrait(s: SceneSignals, isLevel: Boolean): Advice {
        val tips = ArrayList<Tip>()
        var score = 100
        var moveHint: MoveHint? = null
        val face = s.faceBoxes.maxByOrNull { it.area }
        val pose = s.pose
        var shot: PoseCoach.Shot? = null
        var subjectBox: NormRect? = null

        if (pose != null) {
            val pa = PoseCoach.advise(pose)
            shot = pa.shot
            subjectBox = poseBounds(pose)
            for (t in pa.all) {
                when (t) {
                    PoseCoach.Tip.NoPerson -> { score -= 45; tips += Tip.NoPerson }
                    PoseCoach.Tip.TooSmall -> { score -= 24; tips += Tip.MoveCloser; if (moveHint == null) moveHint = MoveHint.MoveCloser }
                    PoseCoach.Tip.NoHeadroom -> { score -= 22; tips += Tip.Headroom; if (moveHint == null) moveHint = MoveHint.MoveDown }
                    PoseCoach.Tip.CutAtKnees -> { score -= 20; tips += Tip.CutAtKnees; if (moveHint == null) moveHint = MoveHint.StepBack }
                    PoseCoach.Tip.FeetCut -> { score -= 18; tips += Tip.FeetCut; if (moveHint == null) moveHint = MoveHint.MoveUp }
                    PoseCoach.Tip.CutAtWaist -> { score -= 18; tips += Tip.CutAtWaist; if (moveHint == null) moveHint = MoveHint.StepBack }
                    PoseCoach.Tip.TooMuchHeadroom -> { score -= 14; tips += Tip.TooMuchHeadroom; if (moveHint == null) moveHint = MoveHint.MoveUp }
                    PoseCoach.Tip.LowerCamera -> { score -= 10; tips += Tip.LowerCamera }
                    PoseCoach.Tip.Tilted -> { score -= 12; tips += Tip.LevelCamera; if (moveHint == null) moveHint = MoveHint.TiltLevel }
                    PoseCoach.Tip.EyesLow -> { score -= 12; tips += Tip.AlignEyes; if (moveHint == null) moveHint = MoveHint.MoveUp }
                    PoseCoach.Tip.OffCentre -> {
                        score -= 10
                        tips += Tip.PlaceOnThird
                        val cx = subjectBox?.cx ?: 0.5f
                        if (moveHint == null) moveHint = if (cx < 0.3f) MoveHint.MoveLeft else MoveHint.MoveRight
                    }
                    PoseCoach.Tip.TurnBody -> { score -= 6; tips += Tip.TurnBody }
                }
            }
        } else if (face != null) {
            subjectBox = face
            shot = when {
                face.height >= 0.34f -> PoseCoach.Shot.Close
                face.height >= 0.14f -> PoseCoach.Shot.Half
                else -> PoseCoach.Shot.Full
            }
            val eyeY = s.eyeY ?: (face.top + face.height * 0.38f)
            val headTop = (face.top - face.height * 0.25f)
            if (headTop < 0.04f) {
                score -= 22; tips += Tip.Headroom
                if (moveHint == null) moveHint = MoveHint.MoveDown
            } else if (shot != PoseCoach.Shot.Full && headTop > 0.26f) {
                score -= 12; tips += Tip.TooMuchHeadroom
                if (moveHint == null) moveHint = MoveHint.MoveUp
            }
            if (face.height < 0.09f) {
                score -= 20; tips += Tip.MoveCloser
                if (moveHint == null) moveHint = MoveHint.MoveCloser
            } else if (face.height > 0.62f) {
                score -= 16; tips += Tip.StepBack
                if (moveHint == null) moveHint = MoveHint.StepBack
            }
            // Classic portrait rule: eyes near upper rule-of-thirds line (~0.33).
            if (abs(eyeY - 1f / 3f) > 0.13f && shot != PoseCoach.Shot.Full) {
                score -= 14; tips += Tip.AlignEyes
                if (moveHint == null) moveHint = if (eyeY > 1f / 3f) MoveHint.MoveUp else MoveHint.MoveDown
            }
            if (face.cx < 0.18f || face.cx > 0.82f) {
                score -= 12; tips += Tip.PlaceOnThird
                if (moveHint == null) moveHint = if (face.cx < 0.5f) MoveHint.MoveLeft else MoveHint.MoveRight
            }
        } else {
            score = 20
            tips += Tip.NoPerson
        }

        if (!isLevel && subjectBox != null) {
            score -= min(18, (abs(s.rollDeg) * 1.4f).roundToInt())
            tips.add(0, Tip.LevelCamera)
            if (moveHint == null) moveHint = MoveHint.TiltLevel
        }

        val rec = s.modelHint?.box?.clamped() ?: portraitTargetBox(shot, s.isPortraitFrame)
        val finalScore = (s.modelHint?.score?.let { (score * 0.5f + it * 0.5f).roundToInt() } ?: score).coerceIn(0, 100)
        val ready = finalScore >= READY_SCORE && subjectBox != null && isLevel
        val shownTips = if (ready) listOf(Tip.Ready) else tips.distinct().take(MAX_TIPS)
        val targetDot = subjectBox?.let { box ->
            val eyeNow = s.eyeY ?: (box.top + box.height * 0.36f)
            val aimY = if (shot == PoseCoach.Shot.Full) 0.5f else (0.5f + (eyeNow - 1f / 3f) * 0.7f)
            val aimX = 0.5f + (box.cx - 0.5f) * 0.7f
            makeTargetDot(aimX, aimY)
        }
        return Advice(
            scene = Scene.Portrait,
            shot = shot,
            score = finalScore,
            ready = ready,
            isLevel = isLevel,
            targetHorizonY = null,
            subjectBox = subjectBox,
            recommendedBox = rec,
            targetDot = targetDot,
            lookSuggestion = suggestLook(Scene.Portrait, s),
            moveHint = if (ready) null else moveHint,
            tips = shownTips,
        )
    }

    private fun analyzeLandscape(s: SceneSignals, isLevel: Boolean): Advice {
        val tips = ArrayList<Tip>()
        var score = 100
        var moveHint: MoveHint? = null
        val hY = s.horizonY?.coerceIn(0.05f, 0.95f)
        // Pick the closer rule-of-thirds line (1/3 = more ground/foreground, 2/3 = dramatic sky).
        val targetH = if (hY != null) {
            if (abs(hY - 1f / 3f) <= abs(hY - 2f / 3f)) 1f / 3f else 2f / 3f
        } else 2f / 3f

        if (!isLevel) {
            score -= min(28, (abs(s.rollDeg) * 2.2f).roundToInt())
            tips += Tip.LevelCamera
            moveHint = MoveHint.TiltLevel
        }
        if (hY != null) {
            val diff = hY - targetH
            val absDiff = abs(diff)
            if (absDiff > 0.08f) {
                score -= min(26, ((absDiff - 0.06f) * 120f).roundToInt())
                tips += if (targetH < 0.5f) Tip.AlignHorizonTop else Tip.AlignHorizonBottom
                if (moveHint == null) moveHint = if (diff > 0f) MoveHint.MoveUp else MoveHint.MoveDown
            }
        }
        // Subtle balance score from saliency grid if present.
        val sal = if (s.saliencyGrid != null && s.gridW > 0 && s.gridH > 0) {
            GridAnchorScorer.evaluate(s.saliencyGrid, s.gridW, s.gridH)
        } else null
        if (sal != null) {
            score = (score * 0.72f + sal.score * 0.28f).roundToInt()
        }
        val finalScore = (s.modelHint?.score?.let { (score * 0.5f + it * 0.5f).roundToInt() } ?: score).coerceIn(0, 100)
        val ready = finalScore >= READY_SCORE && isLevel
        val shownTips = if (ready) listOf(Tip.Ready) else tips.distinct().take(MAX_TIPS)
        val targetDot = hY?.let { y ->
            makeTargetDot(0.5f, 0.5f + (y - targetH) * 0.9f)
        }
        return Advice(
            scene = Scene.Landscape,
            shot = null,
            score = finalScore,
            ready = ready,
            isLevel = isLevel,
            targetHorizonY = targetH,
            subjectBox = sal?.subjectBox,
            recommendedBox = s.modelHint?.box?.clamped() ?: sal?.recommendedBox,
            targetDot = targetDot,
            lookSuggestion = suggestLook(Scene.Landscape, s),
            moveHint = if (ready) null else moveHint,
            tips = shownTips,
        )
    }

    private fun analyzeSubject(s: SceneSignals, isLevel: Boolean): Advice {
        val tips = ArrayList<Tip>()
        var moveHint: MoveHint? = null
        val sal = if (s.saliencyGrid != null && s.gridW > 0 && s.gridH > 0) {
            GridAnchorScorer.evaluate(s.saliencyGrid, s.gridW, s.gridH)
        } else null
        var score = sal?.score ?: 65
        val subjectBox = sal?.subjectBox
        val recBox = s.modelHint?.box?.clamped() ?: sal?.recommendedBox

        if (!isLevel) {
            score -= min(18, (abs(s.rollDeg) * 1.6f).roundToInt())
            tips += Tip.LevelCamera
            moveHint = MoveHint.TiltLevel
        }
        if (subjectBox != null) {
            if (subjectBox.area < 0.08f) {
                score -= 18; tips += Tip.MoveCloser
                if (moveHint == null) moveHint = MoveHint.MoveCloser
            } else if (subjectBox.area > 0.72f) {
                score -= 14; tips += Tip.StepBack
                if (moveHint == null) moveHint = MoveHint.StepBack
            }
            val distToThird = nearestThirdDist(subjectBox.cx, subjectBox.cy)
            if (distToThird > 0.16f && recBox != null) {
                score -= 14
                tips += Tip.PlaceOnThird
                if (moveHint == null) {
                    val dx = subjectBox.cx - recBox.cx
                    val dy = subjectBox.cy - recBox.cy
                    moveHint = if (abs(dx) >= abs(dy)) {
                        if (dx > 0f) MoveHint.MoveRight else MoveHint.MoveLeft
                    } else {
                        if (dy > 0f) MoveHint.MoveDown else MoveHint.MoveUp
                    }
                }
            }
        }
        val finalScore = (s.modelHint?.score?.let { (score * 0.5f + it * 0.5f).roundToInt() } ?: score).coerceIn(0, 100)
        val ready = finalScore >= READY_SCORE && isLevel
        val shownTips = if (ready) listOf(Tip.Ready) else tips.distinct().take(MAX_TIPS).ifEmpty { listOf(Tip.MoveToTarget) }
        val targetDot = if (subjectBox != null && recBox != null) {
            makeTargetDot(0.5f + (subjectBox.cx - recBox.cx) * 0.85f, 0.5f + (subjectBox.cy - recBox.cy) * 0.85f)
        } else null
        return Advice(
            scene = Scene.Subject,
            shot = null,
            score = finalScore,
            ready = ready,
            isLevel = isLevel,
            targetHorizonY = null,
            subjectBox = subjectBox,
            recommendedBox = recBox,
            targetDot = targetDot,
            lookSuggestion = suggestLook(Scene.Subject, s),
            moveHint = if (ready) null else moveHint,
            tips = shownTips,
        )
    }

    private fun makeTargetDot(rawX: Float, rawY: Float): TargetDot {
        val x = rawX.coerceIn(0.12f, 0.88f)
        val y = rawY.coerceIn(0.12f, 0.88f)
        val aligned = hypot(x - 0.5f, y - 0.5f) <= ALIGN_TOLERANCE
        return TargetDot(x, y, aligned)
    }

    /** Huawei Master AI-style scene look suggestion using zero-download colour/luminance cues. */
    fun suggestLook(scene: Scene, s: SceneSignals): LookSuggestion? = when {
        s.avgLuma < 0.24f -> LookSuggestion(MasterTag.Night, "cool", 0.45f)
        scene == Scene.Portrait -> LookSuggestion(MasterTag.Portrait, "seoul", 0.55f, suggestBeauty = true)
        s.warmSkyRatio >= 0.14f -> LookSuggestion(MasterTag.Sunset, "sunset", 0.65f)
        scene == Scene.Landscape && s.skyFraction >= 0.20f -> LookSuggestion(MasterTag.BlueSky, "ocean", 0.55f)
        s.greenRatio >= 0.26f -> LookSuggestion(MasterTag.Greenery, "forest", 0.55f)
        s.warmSubjectRatio >= 0.30f && scene == Scene.Subject -> LookSuggestion(MasterTag.Food, "kodak", 0.60f)
        else -> null
    }

    private fun portraitTargetBox(shot: PoseCoach.Shot?, isPortraitFrame: Boolean): NormRect = when (shot) {
        PoseCoach.Shot.Full -> if (isPortraitFrame) NormRect(0.22f, 0.10f, 0.78f, 0.92f) else NormRect(0.32f, 0.08f, 0.68f, 0.92f)
        PoseCoach.Shot.Close -> if (isPortraitFrame) NormRect(0.18f, 0.12f, 0.82f, 0.86f) else NormRect(0.28f, 0.12f, 0.72f, 0.86f)
        else -> if (isPortraitFrame) NormRect(0.20f, 0.12f, 0.80f, 0.90f) else NormRect(0.30f, 0.10f, 0.70f, 0.90f)
    }

    private fun poseBounds(p: Pose): NormRect? {
        var l = 1f; var t = 1f; var r = 0f; var b = 0f
        var found = false
        for (i in 0 until Pose.COUNT) {
            if (p.visibility(i) >= 0.45f) {
                val x = p.x(i); val y = p.y(i)
                l = min(l, x); t = min(t, y); r = max(r, x); b = max(b, y)
                found = true
            }
        }
        return if (found && r > l && b > t) NormRect(l, t, r, b).clamped() else null
    }

    private fun nearestThirdDist(cx: Float, cy: Float): Float {
        val pts = floatArrayOf(1f / 3f, 2f / 3f)
        var best = Float.MAX_VALUE
        for (px in pts) for (py in pts) {
            val d = hypot(cx - px, cy - py)
            if (d < best) best = d
        }
        return best
    }

    /**
     * Fast Grid-Anchor Composition Scorer (inspired by GAIC / CACNet).
     * Operates on a tiny normalised saliency grid to find the dominant subject box, score the current frame,
     * and propose a higher-aesthetic target framing box in < 0.2 ms.
     */
    object GridAnchorScorer {
        data class Result(val subjectBox: NormRect?, val recommendedBox: NormRect?, val score: Int)

        private val THIRDS = floatArrayOf(1f / 3f, 2f / 3f)

        fun evaluate(grid: FloatArray, w: Int, h: Int): Result {
            if (w <= 0 || h <= 0 || grid.size < w * h) return Result(null, null, 60)
            var total = 0f
            var maxV = 0f
            for (i in 0 until w * h) {
                val v = grid[i].coerceIn(0f, 1f)
                total += v
                if (v > maxV) maxV = v
            }
            if (total < 1e-3f || maxV < 0.1f) return Result(null, null, 58)

            // Dominant subject bounding box via adaptive saliency threshold.
            val thresh = max(0.32f, maxV * 0.52f)
            var minX = w; var maxX = -1; var minY = h; var maxY = -1
            var sumX = 0f; var sumY = 0f; var sumW = 0f
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val v = grid[y * w + x].coerceIn(0f, 1f)
                    if (v >= thresh) {
                        minX = min(minX, x); maxX = max(maxX, x)
                        minY = min(minY, y); maxY = max(maxY, y)
                        sumX += (x + 0.5f) / w * v
                        sumY += (y + 0.5f) / h * v
                        sumW += v
                    }
                }
            }
            val subject = if (maxX >= minX && maxY >= minY) {
                NormRect(
                    minX.toFloat() / w,
                    minY.toFloat() / h,
                    (maxX + 1f) / w,
                    (maxY + 1f) / h,
                ).clamped()
            } else null

            val cx = if (sumW > 0f) sumX / sumW else 0.5f
            val cy = if (sumW > 0f) sumY / sumW else 0.5f

            // Current frame score: rule-of-thirds power-point alignment + fill ratio + edge breathing room.
            var bestThirdDist = Float.MAX_VALUE
            var bestPx = 1f / 3f
            var bestPy = 1f / 3f
            for (px in THIRDS) for (py in THIRDS) {
                val d = hypot(cx - px, cy - py)
                if (d < bestThirdDist) {
                    bestThirdDist = d; bestPx = px; bestPy = py
                }
            }
            val thirdScore = (1f - (bestThirdDist / 0.42f)).coerceIn(0f, 1f)
            val fill = subject?.area ?: 0.25f
            val fillScore = when {
                fill < 0.06f -> fill / 0.06f * 0.4f
                fill in 0.14f..0.58f -> 1f
                fill > 0.80f -> 0.55f
                else -> 0.8f
            }
            val edgePenalty = if (subject != null && (subject.left < 0.02f || subject.right > 0.98f || subject.top < 0.02f || subject.bottom > 0.98f)) 0.18f else 0f
            val score = (((thirdScore * 0.52f + fillScore * 0.48f) - edgePenalty).coerceIn(0f, 1f) * 100f).roundToInt()

            // Recommend a target crop/frame box that places the subject centroid cleanly near the nearest power point.
            val targetW = ((subject?.width ?: 0.45f) * 1.45f).coerceIn(0.45f, 0.88f)
            val targetH = ((subject?.height ?: 0.45f) * 1.45f).coerceIn(0.45f, 0.88f)
            val recLeft = (cx - bestPx * targetW).coerceIn(0f, 1f - targetW)
            val recTop = (cy - bestPy * targetH).coerceIn(0f, 1f - targetH)
            val recommended = NormRect(recLeft, recTop, recLeft + targetW, recTop + targetH).clamped()

            return Result(subject, recommended, score)
        }
    }
}
