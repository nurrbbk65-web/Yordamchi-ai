package uz.yordamchi.quyon.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.isActive
import uz.yordamchi.quyon.bunny.BunnyController
import uz.yordamchi.quyon.bunny.BunnyMood
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// -------------------------------------------------------------------------
// Bunny look & feel: a bright blue, hologram-style phone assistant bunny
// drawn directly on a Compose Canvas (no OpenGL surface required, so it is
// always visible on every device and inside every screenshot/recording).
// -------------------------------------------------------------------------

private const val PI_F = 3.1415927f
private const val DESIGN_W = 360f
private const val DESIGN_H = 492f
private const val CONTENT_OFFSET_Y = 34f

private val INK = Color(0xFF1B2559)
private val FUR_LIGHT = Color(0xFF8FE0FF)
private val FUR_MID = Color(0xFF4FA8FF)
private val FUR_DEEP = Color(0xFF2E6BF0)
private val BELLY_LIGHT = Color(0xFFF4FBFF)
private val BELLY_DEEP = Color(0xFFBFE4FF)
private val NOSE_PINK = Color(0xFFFF8FB0)
private val BLUSH = Color(0xFFFF7FA6)
private val MOUTH_DARK = Color(0xFF5A1B3A)
private val TONGUE_LIGHT = Color(0xFFFF93B2)
private val TONGUE_DEEP = Color(0xFFFF6B92)
private val SPARK_WHITE = Color(0xFFFFFFFF)
private val SPARK_GOLD = Color(0xFFFFE08A)
private val SPARK_CYAN = Color(0xFF8CF2FF)

private fun frac(v: Float): Float = v - kotlin.math.floor(v)

/**
 * All smoothed animation values of the bunny. Updated once per display frame
 * by [BunnyStage] from the current [BunnyController] mood.
 */
class BunnyAnimState {
    var time = 0f
        private set
    var mood = BunnyMood.IDLE
        private set
    var headTilt = 0f
        private set
    var headShiftX = 0f
        private set
    var headShiftY = 0f
        private set
    var bodyLean = 0f
        private set
    var earSwingL = 0f
        private set
    var earSwingR = 0f
        private set
    var armLift = 0f
        private set
    var lookX = 0f
        private set
    var lookY = 0f
        private set
    var talk = 0f
        private set
    var hop = -1f
        private set
    var land = 0f
        private set
    var blink = 0f
        private set
    var happy = 0f
        private set

    private var lastMood = BunnyMood.IDLE
    private var moodAge = 0f
    private var hopsInHappy = 0
    private var blinkTimer = 1.6f
    private var blinkT = -1f

    fun update(dt: Float, controller: BunnyController) {
        time += dt

        val newMood = controller.mood
        if (newMood != lastMood) {
            lastMood = newMood
            mood = newMood
            moodAge = 0f
            if (newMood == BunnyMood.HAPPY) {
                hopsInHappy = 0
                if (hop < 0f) {
                    hop = 0f
                    hopsInHappy = 1
                }
                talk = max(talk, 0.4f)
            }
            if (newMood == BunnyMood.SPEAKING) talk = max(talk, 0.8f)
        }
        moodAge += dt

        if (controller.consumeHop() && hop < 0f) {
            hop = 0f
        }
        if (controller.consumePulse()) talk = 1f

        // Hop physics (progress 0..1, then a short landing squash).
        if (hop >= 0f) {
            hop += dt / 0.58f
            if (hop >= 1f) {
                hop = -1f
                land = 1f
            }
        } else if (mood == BunnyMood.HAPPY && hopsInHappy < 2 && moodAge > 0.64f) {
            hop = 0f
            hopsInHappy++
        }
        land = max(0f, land - dt * 7f)

        // Speech energy: pulses from TTS word ranges raise it, and while the
        // SPEAKING mood lasts it never fully drops so the mouth keeps moving.
        if (mood == BunnyMood.SPEAKING) {
            talk = max(talk - dt * 2.6f, 0.55f)
        } else {
            talk = max(talk - dt * 3.8f, 0f)
        }

        val happyTarget = if (mood == BunnyMood.HAPPY) 1f else 0f
        happy = approach(happy, happyTarget, if (happyTarget > happy) 7f else 2.4f, dt)

        // Blinking.
        if (blinkT >= 0f) {
            blinkT += dt / 0.15f
            if (blinkT >= 1f) {
                blinkT = -1f
                blink = 0f
                blinkTimer = 1.9f + 2.4f * frac(time * 0.37f)
            } else {
                blink = sin(blinkT * PI_F).coerceIn(0f, 1f)
            }
        } else {
            blinkTimer -= dt
            if (blinkTimer <= 0f) blinkT = 0f
            blink = 0f
        }

        // Mood targets for the smoothed pose.
        var tTilt = 0f
        var tShiftX = 0f
        var tShiftY = 0f
        var tEarL = 0f
        var tEarR = 0f
        var tArm = 0.12f
        var tLookX = 0f
        var tLookY = 0f
        var tLean = 0f
        when (mood) {
            BunnyMood.IDLE -> {
                val twitchWave = sin(time * 0.8f)
                val twitch = if (twitchWave > 0.94f) ((twitchWave - 0.94f) / 0.06f) * 9f else 0f
                tTilt = sin(time * 0.85f) * 4.5f
                tEarL = sin(time * 1.3f) * 5f + twitch * 0.3f
                tEarR = sin(time * 1.3f + 0.9f) * 5f - twitch
                tArm = 0.10f + 0.05f * sin(time * 1.1f)
                tLean = sin(time * 0.6f) * 1.4f
            }
            BunnyMood.LISTENING -> {
                tTilt = -8f + sin(time * 2.6f) * 2.2f
                tEarL = -5f + sin(time * 4.4f) * 2.5f
                tEarR = 7f + sin(time * 4.4f + 0.8f) * 2.5f
                tArm = 0.42f + 0.06f * sin(time * 3.0f)
                tLean = -2.2f
                tLookY = -0.25f
            }
            BunnyMood.THINKING -> {
                tTilt = 9f + sin(time * 1.7f) * 2.5f
                tEarL = 15f + sin(time * 1.9f) * 3f
                tEarR = -3f + sin(time * 5.5f) * 6f
                tArm = 0.04f
                tLean = 2.4f
                tLookX = 0.85f
                tLookY = -0.65f
                tShiftX = 3f
            }
            BunnyMood.SPEAKING -> {
                tTilt = sin(time * 3.4f) * 4.8f
                tEarL = sin(time * 5.2f) * 8f
                tEarR = sin(time * 5.2f + 1.1f) * 8f
                tArm = 0.55f + 0.24f * sin(time * 6.4f)
                tLean = sin(time * 3.1f) * 2.2f
            }
            BunnyMood.HAPPY -> {
                tTilt = sin(time * 7.5f) * 5f
                tEarL = sin(time * 8.2f) * 12f
                tEarR = sin(time * 8.2f + 1.3f) * 12f
                tArm = 0.92f + 0.06f * sin(time * 9f)
                tLean = sin(time * 6.4f) * 2.5f
            }
        }
        headTilt = approach(headTilt, tTilt, 7f, dt)
        headShiftX = approach(headShiftX, tShiftX, 7f, dt)
        headShiftY = approach(headShiftY, tShiftY, 7f, dt)
        earSwingL = approach(earSwingL, tEarL, 8f, dt)
        earSwingR = approach(earSwingR, tEarR, 8f, dt)
        armLift = approach(armLift, tArm, 8f, dt)
        bodyLean = approach(bodyLean, tLean, 6f, dt)
        lookX = approach(lookX, tLookX, 8f, dt)
        lookY = approach(lookY, tLookY, 8f, dt)
    }

    private fun approach(cur: Float, target: Float, speed: Float, dt: Float): Float {
        val k = 1f - exp(-speed * dt)
        return cur + (target - cur) * k
    }
}

/**
 * The animated bunny stage. Tap it to make the bunny hop.
 */
@Composable
fun BunnyStage(controller: BunnyController, modifier: Modifier = Modifier) {
    val anim = remember { BunnyAnimState() }
    var frame by remember { mutableLongStateOf(0L) }

    LaunchedEffect(controller) {
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                anim.update(dt, controller)
                frame = now
            }
        }
    }

    Canvas(
        modifier = modifier.pointerInput(controller) {
            detectTapGestures(onTap = { controller.hop() })
        }
    ) {
        val tick = frame
        drawBunnyStage(anim, tick)
    }
}

// -------------------------------------------------------------------------
// Stage layout & effects
// -------------------------------------------------------------------------

private fun DrawScope.drawBunnyStage(st: BunnyAnimState, @Suppress("UNUSED_PARAMETER") tick: Long) {
    val s = min(size.width / DESIGN_W, size.height / DESIGN_H)
    if (s <= 0f) return
    val ox = (size.width - DESIGN_W * s) / 2f
    val oy = (size.height - DESIGN_H * s) / 2f
    withTransform({
        translate(ox, oy)
        scale(s, s, pivot = Offset.Zero)
        translate(0f, CONTENT_OFFSET_Y)
    }) {
        drawHoloBase(st)
        drawSparkles(st, front = false)
        drawListeningRings(st)
        drawBunny(st)
        drawFrontEffects(st)
    }
}

private fun DrawScope.drawHoloBase(st: BunnyAnimState) {
    val energy = when (st.mood) {
        BunnyMood.IDLE -> 0.35f
        BunnyMood.LISTENING -> 1f
        BunnyMood.THINKING -> 0.45f
        BunnyMood.SPEAKING -> 0.85f
        BunnyMood.HAPPY -> 0.95f
    }

    // Hologram projector beam.
    val beam = Path().apply {
        moveTo(122f, 414f)
        lineTo(64f, 12f)
        lineTo(296f, 12f)
        lineTo(238f, 414f)
        close()
    }
    drawPath(
        path = beam,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0x0019A8FF), Color(0x1219A8FF), Color(0x2E19A8FF)),
            startY = 12f,
            endY = 414f
        )
    )

    // Soft white halo behind the bunny for contrast on the pastel background.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xE6FFFFFF), Color(0x66FFFFFF), Color(0x00FFFFFF)),
            center = Offset(180f, 205f),
            radius = 172f
        ),
        radius = 172f,
        center = Offset(180f, 205f)
    )

    // Projector pad glow.
    val pulse = 0.8f + 0.2f * sin(st.time * 2.4f)
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x8019C8FF), Color(0x3319C8FF), Color(0x0019C8FF)),
            center = Offset(180f, 416f),
            radius = 150f
        ),
        topLeft = Offset(28f, 382f),
        size = Size(304f, 68f)
    )
    drawOval(color = Color(0x3319C8FF), topLeft = Offset(68f, 402f), size = Size(224f, 28f))
    drawOval(
        color = Color(0xFF4FDCFF).copy(alpha = 0.55f + 0.35f * pulse * energy),
        topLeft = Offset(68f, 402f),
        size = Size(224f, 28f),
        style = Stroke(3.5f)
    )
    drawOval(
        color = Color(0xFFB9F3FF).copy(alpha = 0.35f * energy),
        topLeft = Offset(112f, 408f),
        size = Size(136f, 16f),
        style = Stroke(2.5f)
    )

    // Expanding pulse rings.
    for (i in 0 until 2) {
        val p = frac(st.time * 0.5f + i * 0.5f)
        val w = 112f + p * 68f
        val hh = 14f + p * 10f
        drawOval(
            color = Color(0xFF3FD8FF).copy(alpha = (1f - p) * 0.55f * energy),
            topLeft = Offset(180f - w, 416f - hh),
            size = Size(w * 2f, hh * 2f),
            style = Stroke(3f)
        )
    }

    // Contact shadow on the pad.
    val h = if (st.hop >= 0f) sin(st.hop * PI_F).coerceAtLeast(0f) else 0f
    drawOval(
        color = INK.copy(alpha = 0.12f * (1f - 0.6f * h)),
        topLeft = Offset(106f, 398f),
        size = Size(148f, 24f)
    )
}

private fun DrawScope.drawSparkles(st: BunnyAnimState, front: Boolean) {
    val energy = when (st.mood) {
        BunnyMood.IDLE -> 0.45f
        BunnyMood.LISTENING -> 1f
        BunnyMood.THINKING -> 0.6f
        BunnyMood.SPEAKING -> 0.9f
        BunnyMood.HAPPY -> 1f
    }
    val count = 16
    for (i in 0 until count) {
        val isFront = i % 2 != 0
        if (isFront != front) continue
        val fi = i.toFloat()
        val orbit = st.time * (0.08f + 0.025f * (i % 3)) * (if (i % 2 == 0) 1f else -1f)
        val ang = fi * 0.83f + orbit
        val rx = 116f + 48f * frac(fi * 0.37f + 0.2f)
        val ry = 108f + 74f * frac(fi * 0.61f + 0.15f)
        val cx = 180f + cos(ang) * rx
        val cy = 202f + sin(ang) * ry
        val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(st.time * (1.7f + (i % 4) * 0.5f) + fi * 1.9f))
        val r = (4.5f + 5.5f * frac(fi * 0.53f + 0.1f)) * (0.75f + 0.45f * tw) * (0.85f + 0.3f * energy)
        val color = when (i % 3) {
            0 -> SPARK_WHITE
            1 -> SPARK_GOLD
            else -> SPARK_CYAN
        }
        val alpha = (0.35f + 0.65f * tw) * (0.55f + 0.45f * energy)
        drawPath(
            path = sparklePath(cx, cy, r),
            color = color.copy(alpha = if (front) alpha else alpha * 0.85f)
        )
    }
}

private fun sparklePath(cx: Float, cy: Float, r: Float): Path = Path().apply {
    val k = r * 0.16f
    moveTo(cx, cy - r)
    quadraticBezierTo(cx + k, cy - k, cx + r, cy)
    quadraticBezierTo(cx + k, cy + k, cx, cy + r)
    quadraticBezierTo(cx - k, cy + k, cx - r, cy)
    quadraticBezierTo(cx - k, cy - k, cx, cy - r)
    close()
}

private fun DrawScope.drawListeningRings(st: BunnyAnimState) {
    if (st.mood != BunnyMood.LISTENING) return
    for (i in 0 until 2) {
        val p = frac(st.time * 0.75f + i * 0.5f)
        val rr = 112f + p * 46f
        drawCircle(
            color = QuyonColors.Teal.copy(alpha = (1f - p) * 0.6f),
            radius = rr,
            center = Offset(180f, 200f),
            style = Stroke(3.5f, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawFrontEffects(st: BunnyAnimState) {
    drawSparkles(st, front = true)
    drawSpeakingWaves(st)
    drawThinkingBubbles(st)
    drawHappyHearts(st)
}

private fun DrawScope.drawSpeakingWaves(st: BunnyAnimState) {
    if (st.talk <= 0.15f || st.happy > 0.55f) return
    val pulse = 0.55f + 0.45f * sin(st.time * 13f + 0.8f * sin(st.time * 4.1f))
    val baseAlpha = (0.25f + 0.65f * st.talk) * (0.55f + 0.45f * pulse)
    for (i in 0 until 3) {
        val rr = 96f + i * 15f
        drawArc(
            color = QuyonColors.Teal.copy(alpha = baseAlpha * (1f - i * 0.24f)),
            startAngle = -24f,
            sweepAngle = 48f,
            useCenter = false,
            topLeft = Offset(180f - rr, 202f - rr),
            size = Size(rr * 2f, rr * 2f),
            style = Stroke(3.5f, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawThinkingBubbles(st: BunnyAnimState) {
    if (st.mood != BunnyMood.THINKING) return
    val pulse = 1f + 0.05f * sin(st.time * 3.6f)
    val bubbles = listOf(Triple(288f, 108f, 7f), Triple(306f, 84f, 11f), Triple(326f, 54f, 15f))
    bubbles.forEachIndexed { idx, (bx, by, r0) ->
        val r = r0 * pulse
        drawCircle(color = Color.White.copy(alpha = 0.92f), radius = r, center = Offset(bx, by))
        drawCircle(color = INK, radius = r, center = Offset(bx, by), style = Stroke(4f))
        if (idx == 2) {
            for (d in 0 until 3) {
                val a = 0.35f + 0.65f * (0.5f + 0.5f * sin(st.time * 5f - d * 0.9f))
                drawCircle(
                    color = QuyonColors.TealDark.copy(alpha = a),
                    radius = 2.6f,
                    center = Offset(bx - 7f + d * 7f, by)
                )
            }
        }
    }
}

private fun DrawScope.drawHappyHearts(st: BunnyAnimState) {
    val happy = st.happy
    if (happy <= 0.04f) return
    val xs = floatArrayOf(86f, 276f, 64f, 298f)
    val colors = listOf(Color(0xFFFF7FA6), Color(0xFFFF9DBB), Color(0xFFFFC857), Color(0xFF7FE8FF))
    for (i in 0 until 4) {
        val p = frac(st.time * 0.8f + i * 0.25f)
        val x = xs[i] + sin(st.time * 3.2f + i * 1.3f) * 8f
        val y = 268f - p * 150f
        val alpha = (happy * (1f - p) * 0.95f).coerceIn(0f, 1f)
        val r = 8.5f + (i % 2) * 2.5f
        drawPath(path = heartPath(Offset(x, y), r), color = colors[i].copy(alpha = alpha))
    }
}

private fun heartPath(c: Offset, r: Float): Path = Path().apply {
    moveTo(c.x, c.y + r * 0.9f)
    cubicTo(c.x - r * 1.6f, c.y - r * 0.1f, c.x - r * 0.85f, c.y - r * 1.05f, c.x, c.y - r * 0.35f)
    cubicTo(c.x + r * 0.85f, c.y - r * 1.05f, c.x + r * 1.6f, c.y - r * 0.1f, c.x, c.y + r * 0.9f)
    close()
}

// -------------------------------------------------------------------------
// The bunny itself
// -------------------------------------------------------------------------

private fun DrawScope.drawBunny(st: BunnyAnimState) {
    val h = if (st.hop >= 0f) sin(st.hop * PI_F).coerceAtLeast(0f) else 0f
    val bob = sin(st.time * 1.7f) * 3.5f
    val lift = 26f * h
    val land = st.land
    val sx = 1f - 0.03f * h + 0.035f * land * land
    val sy = 1f + 0.05f * h - 0.055f * land * land
    withTransform({
        translate(0f, bob - lift)
        rotate(st.bodyLean, pivot = Offset(180f, 398f))
        scale(sx, sy, pivot = Offset(180f, 400f))
    }) {
        drawTail()
        drawArm(isLeft = true, lift = st.armLift)
        drawArm(isLeft = false, lift = st.armLift)
        drawBody()
        drawFoot(140f, 384f, -6f)
        drawFoot(220f, 384f, 6f)
        drawScarfBand()
        withTransform({
            translate(st.headShiftX, st.headShiftY)
            rotate(st.headTilt, pivot = Offset(180f, 264f))
        }) {
            drawTuft()
            drawEar(isLeft = true, swing = st.earSwingL)
            drawEar(isLeft = false, swing = st.earSwingR)
            drawHead()
            drawFace(st)
        }
        drawScarfFront(st)
    }
}

private fun DrawScope.drawTail() {
    withTransform({ rotate(-18f, pivot = Offset(259f, 334f)) }) {
        drawOval(
            brush = Brush.linearGradient(
                colors = listOf(BELLY_LIGHT, FUR_LIGHT),
                start = Offset(240f, 316f),
                end = Offset(284f, 360f)
            ),
            topLeft = Offset(232f, 311f),
            size = Size(54f, 46f)
        )
        drawOval(color = INK, topLeft = Offset(232f, 311f), size = Size(54f, 46f), style = Stroke(5f))
        drawOval(color = Color.White.copy(alpha = 0.45f), topLeft = Offset(244f, 318f), size = Size(18f, 12f))
    }
}

private fun DrawScope.drawArm(isLeft: Boolean, lift: Float) {
    val shoulderX = if (isLeft) 122f else 238f
    val angle = if (isLeft) 22f + 92f * lift else -(22f + 92f * lift)
    withTransform({
        translate(shoulderX, 286f)
        rotate(angle, pivot = Offset.Zero)
    }) {
        drawOval(
            brush = Brush.linearGradient(
                colors = listOf(FUR_LIGHT, FUR_MID),
                start = Offset(-16f, -4f),
                end = Offset(16f, 60f)
            ),
            topLeft = Offset(-15f, -8f),
            size = Size(30f, 64f)
        )
        drawOval(color = INK, topLeft = Offset(-15f, -8f), size = Size(30f, 64f), style = Stroke(5f))
        drawOval(color = BELLY_LIGHT.copy(alpha = 0.5f), topLeft = Offset(-8f, 34f), size = Size(16f, 16f))
    }
}

private fun DrawScope.drawBody() {
    val bodyPath = Path().apply {
        moveTo(180f, 228f)
        cubicTo(236f, 228f, 262f, 278f, 258f, 328f)
        cubicTo(255f, 370f, 224f, 392f, 180f, 392f)
        cubicTo(136f, 392f, 105f, 370f, 102f, 328f)
        cubicTo(98f, 278f, 124f, 228f, 180f, 228f)
        close()
    }
    drawPath(
        path = bodyPath,
        brush = Brush.linearGradient(
            colors = listOf(FUR_LIGHT, FUR_MID, FUR_DEEP),
            start = Offset(118f, 236f),
            end = Offset(250f, 396f)
        )
    )
    drawPath(path = bodyPath, color = INK, style = Stroke(6f, join = StrokeJoin.Round))
    drawOval(
        brush = Brush.linearGradient(
            colors = listOf(BELLY_LIGHT, BELLY_DEEP),
            start = Offset(150f, 270f),
            end = Offset(212f, 386f)
        ),
        topLeft = Offset(125f, 268f),
        size = Size(110f, 114f)
    )
    drawOval(color = Color.White.copy(alpha = 0.35f), topLeft = Offset(146f, 286f), size = Size(26f, 16f))
}

private fun DrawScope.drawFoot(cx: Float, cy: Float, rot: Float) {
    withTransform({ rotate(rot, pivot = Offset(cx, cy)) }) {
        val topLeft = Offset(cx - 36f, cy - 18f)
        val footSize = Size(72f, 36f)
        drawOval(
            brush = Brush.linearGradient(
                colors = listOf(FUR_LIGHT, FUR_MID),
                start = Offset(cx - 30f, cy - 20f),
                end = Offset(cx + 26f, cy + 22f)
            ),
            topLeft = topLeft,
            size = footSize
        )
        drawOval(color = INK, topLeft = topLeft, size = footSize, style = Stroke(5f))
        drawOval(color = Color.White.copy(alpha = 0.35f), topLeft = Offset(cx - 22f, cy - 11f), size = Size(26f, 11f))
    }
}

private fun DrawScope.drawScarfBand() {
    val topLeft = Offset(112f, 236f)
    val bandSize = Size(136f, 24f)
    val radius = CornerRadius(12f, 12f)
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF63EAD6), Color(0xFF22BDB1), Color(0xFF0F908C)),
            startY = 236f,
            endY = 260f
        ),
        topLeft = topLeft,
        size = bandSize,
        cornerRadius = radius
    )
    drawRoundRect(color = INK, topLeft = topLeft, size = bandSize, cornerRadius = radius, style = Stroke(5f))
    drawRoundRect(
        color = Color.White.copy(alpha = 0.35f),
        topLeft = Offset(126f, 242f),
        size = Size(40f, 4f),
        cornerRadius = CornerRadius(2f, 2f)
    )
}

private fun DrawScope.drawScarfFront(st: BunnyAnimState) {
    val sway = sin(st.time * 2.2f) * 5f + st.armLift * 6f
    withTransform({ rotate(14f + sway, pivot = Offset(232f, 258f)) }) {
        val ribbonTopLeft = Offset(221f, 256f)
        val ribbonSize = Size(24f, 86f)
        val ribbonRadius = CornerRadius(12f, 12f)
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF42D9CB), Color(0xFF149995)),
                startY = 258f,
                endY = 342f
            ),
            topLeft = ribbonTopLeft,
            size = ribbonSize,
            cornerRadius = ribbonRadius
        )
        drawRoundRect(
            color = INK,
            topLeft = ribbonTopLeft,
            size = ribbonSize,
            cornerRadius = ribbonRadius,
            style = Stroke(5f)
        )
        drawRoundRect(
            color = Color(0x66C9FFF6),
            topLeft = Offset(223f, 284f),
            size = Size(20f, 6f),
            cornerRadius = CornerRadius(3f, 3f)
        )
        drawRoundRect(
            color = Color(0x66C9FFF6),
            topLeft = Offset(223f, 298f),
            size = Size(20f, 6f),
            cornerRadius = CornerRadius(3f, 3f)
        )
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF6CEEDA), Color(0xFF1CA9A2)),
            center = Offset(228f, 255f),
            radius = 18f
        ),
        radius = 14f,
        center = Offset(232f, 260f)
    )
    drawCircle(color = INK, radius = 14f, center = Offset(232f, 260f), style = Stroke(5f))
    drawCircle(color = Color.White.copy(alpha = 0.4f), radius = 4.5f, center = Offset(227f, 255f))
}

private fun DrawScope.drawTuft() {
    val tuftPath = Path().apply {
        moveTo(158f, 128f)
        cubicTo(146f, 102f, 166f, 86f, 177f, 106f)
        cubicTo(182f, 84f, 204f, 86f, 195f, 122f)
        close()
    }
    drawPath(
        path = tuftPath,
        brush = Brush.linearGradient(
            colors = listOf(FUR_LIGHT, FUR_MID),
            start = Offset(170f, 86f),
            end = Offset(180f, 128f)
        )
    )
    drawPath(path = tuftPath, color = INK, style = Stroke(5f, join = StrokeJoin.Round))
}

private fun DrawScope.drawEar(isLeft: Boolean, swing: Float) {
    val baseX = if (isLeft) 147f else 213f
    val baseY = 132f
    val angle = (if (isLeft) -10f else 10f) + swing
    withTransform({
        translate(baseX, baseY)
        rotate(angle, pivot = Offset.Zero)
    }) {
        val outerTopLeft = Offset(-19f, -120f)
        val outerSize = Size(38f, 120f)
        drawOval(
            brush = Brush.linearGradient(
                colors = listOf(FUR_LIGHT, FUR_MID),
                start = Offset(0f, -120f),
                end = Offset(0f, 0f)
            ),
            topLeft = outerTopLeft,
            size = outerSize
        )
        drawOval(color = INK, topLeft = outerTopLeft, size = outerSize, style = Stroke(5f))
        drawOval(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFFFC7D8), Color(0xFFFF8FB4)),
                start = Offset(0f, -104f),
                end = Offset(0f, -26f)
            ),
            topLeft = Offset(-8.5f, -104f),
            size = Size(17f, 78f)
        )
        drawOval(
            color = Color.White.copy(alpha = 0.35f),
            topLeft = Offset(-12f, -112f),
            size = Size(10f, 20f)
        )
    }
}

private fun DrawScope.drawHead() {
    val headTopLeft = Offset(98f, 108f)
    val headSize = Size(164f, 140f)
    drawOval(
        brush = Brush.linearGradient(
            colors = listOf(FUR_LIGHT, FUR_MID, FUR_DEEP),
            start = Offset(106f, 106f),
            end = Offset(252f, 252f)
        ),
        topLeft = headTopLeft,
        size = headSize
    )
    drawOval(color = INK, topLeft = headTopLeft, size = headSize, style = Stroke(6f))
    withTransform({
        translate(134f, 141f)
        rotate(-24f, pivot = Offset.Zero)
    }) {
        drawOval(
            color = Color.White.copy(alpha = 0.28f),
            topLeft = Offset(-30f, -11f),
            size = Size(60f, 22f)
        )
    }
}

private fun DrawScope.drawFace(st: BunnyAnimState) {
    val happy = st.happy.coerceIn(0f, 1f)
    val cheekAlpha = 0.45f + 0.35f * happy

    // Blush.
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(BLUSH.copy(alpha = cheekAlpha), Color.Transparent),
            center = Offset(114f, 209f),
            radius = 22f
        ),
        topLeft = Offset(94f, 199f),
        size = Size(40f, 20f)
    )
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(BLUSH.copy(alpha = cheekAlpha), Color.Transparent),
            center = Offset(246f, 209f),
            radius = 22f
        ),
        topLeft = Offset(226f, 199f),
        size = Size(40f, 20f)
    )

    // Light muzzle.
    drawOval(color = Color(0xFFDDF3FF), topLeft = Offset(133f, 187f), size = Size(94f, 48f))

    drawEyes(st)

    // Nose.
    val nose = Path().apply {
        moveTo(170f, 194f)
        quadraticBezierTo(180f, 190f, 190f, 194f)
        quadraticBezierTo(192f, 199f, 180f, 206f)
        quadraticBezierTo(168f, 199f, 170f, 194f)
        close()
    }
    drawPath(path = nose, color = NOSE_PINK)
    drawPath(path = nose, color = INK, style = Stroke(3.5f, join = StrokeJoin.Round))
    drawCircle(color = Color.White.copy(alpha = 0.7f), radius = 2.2f, center = Offset(174.5f, 195.5f))

    drawMouth(st)
}

private fun DrawScope.drawEyes(st: BunnyAnimState) {
    val eyeOpen = (1f - 0.94f * st.blink).coerceIn(0f, 1f)
    val happyEyes = st.happy > 0.55f
    val happyLift = if (happyEyes) 5f else 0f
    val thinkLift = if (st.mood == BunnyMood.THINKING) 6f else 0f
    val centers = floatArrayOf(144f, 177f, 216f, 177f)

    for (i in 0 until 2) {
        val cx = centers[i * 2]
        val cy = centers[i * 2 + 1]
        if (happyEyes) {
            val arc = Path().apply {
                moveTo(cx - 16f, cy + 6f)
                quadraticBezierTo(cx, cy - 20f, cx + 16f, cy + 6f)
            }
            drawPath(path = arc, color = INK, style = Stroke(5.5f, cap = StrokeCap.Round))
        } else if (eyeOpen < 0.12f) {
            drawLine(
                color = INK,
                start = Offset(cx - 16f, cy + 2f),
                end = Offset(cx + 16f, cy + 2f),
                strokeWidth = 5f,
                cap = StrokeCap.Round
            )
        } else {
            withTransform({ scale(1f, eyeOpen, pivot = Offset(cx, cy)) }) {
                val eyeTopLeft = Offset(cx - 19f, cy - 23f)
                val eyeSize = Size(38f, 46f)
                drawOval(color = Color(0xFFF9FDFF), topLeft = eyeTopLeft, size = eyeSize)

                val ix = cx + st.lookX * 4.5f
                val iy = cy + st.lookY * 4.2f
                drawOval(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFF7DEBFF), Color(0xFF2BB7F5), Color(0xFF1E5FE0)),
                        startY = iy - 16f,
                        endY = iy + 16f
                    ),
                    topLeft = Offset(ix - 13f, iy - 16f),
                    size = Size(26f, 32f)
                )
                drawOval(color = Color(0xFF101B45), topLeft = Offset(ix - 8f, iy - 11f), size = Size(16f, 22f))
                drawCircle(color = Color.White, radius = 5.5f, center = Offset(ix - 5f, iy - 7f))
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = 2.6f,
                    center = Offset(ix + 4.5f, iy + 6f)
                )
                drawOval(color = INK, topLeft = eyeTopLeft, size = eyeSize, style = Stroke(4.5f))
            }
        }
    }

    // Eyebrows (the left one lifts while thinking).
    drawLine(
        color = INK.copy(alpha = 0.9f),
        start = Offset(128f, 146f - thinkLift - happyLift),
        end = Offset(157f, 143f - thinkLift * 0.4f - happyLift),
        strokeWidth = 5f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = INK.copy(alpha = 0.9f),
        start = Offset(203f, 143f - happyLift),
        end = Offset(232f, 146f - happyLift),
        strokeWidth = 5f,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawMouth(st: BunnyAnimState) {
    when {
        st.happy > 0.55f -> drawOpenMouth(cx = 180f, cy = 223f, rx = 21f, ry = 14.5f, tongue = true)
        st.mood == BunnyMood.THINKING -> {
            drawOval(color = MOUTH_DARK, topLeft = Offset(175f, 213f), size = Size(13f, 16f))
            drawOval(color = INK, topLeft = Offset(175f, 213f), size = Size(13f, 16f), style = Stroke(3.5f))
        }
        st.mood == BunnyMood.SPEAKING || st.talk > 0.12f -> {
            val osc = 0.5f + 0.5f * sin(st.time * 19f + 0.6f * sin(st.time * 5.3f))
            val amt = (st.talk * (0.5f + 0.5f * osc)).coerceIn(0f, 1f)
            drawOpenMouth(
                cx = 180f,
                cy = 221f + 2f * amt,
                rx = 11f + 6f * amt,
                ry = 3.5f + 11f * amt,
                tongue = amt > 0.35f
            )
        }
        else -> drawSmile(wide = if (st.mood == BunnyMood.LISTENING) 1.15f else 1f)
    }
}

private fun DrawScope.drawOpenMouth(cx: Float, cy: Float, rx: Float, ry: Float, tongue: Boolean) {
    val topLeft = Offset(cx - rx, cy - ry)
    val mouthSize = Size(rx * 2f, ry * 2f)
    drawOval(color = MOUTH_DARK, topLeft = topLeft, size = mouthSize)
    if (tongue) {
        drawOval(
            brush = Brush.verticalGradient(
                colors = listOf(TONGUE_LIGHT, TONGUE_DEEP),
                startY = cy + ry * 0.05f,
                endY = cy + ry * 0.85f
            ),
            topLeft = Offset(cx - rx * 0.58f, cy + ry * 0.18f),
            size = Size(rx * 1.16f, ry * 0.62f)
        )
    }
    // Buck teeth.
    val teethW = rx * 0.72f
    val teethH = min(5.5f, ry * 0.45f)
    drawRoundRect(
        color = Color(0xFFFDFEFF),
        topLeft = Offset(cx - teethW / 2f, cy - ry + 2.2f),
        size = Size(teethW, teethH),
        cornerRadius = CornerRadius(1.5f, 1.5f)
    )
    drawOval(color = INK, topLeft = topLeft, size = mouthSize, style = Stroke(4.2f))
}

private fun DrawScope.drawSmile(wide: Float) {
    val stroke = Stroke(4.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawLine(
        color = INK,
        start = Offset(180f, 205f),
        end = Offset(180f, 212f),
        strokeWidth = 4.2f,
        cap = StrokeCap.Round
    )
    val left = Path().apply {
        moveTo(180f, 212f)
        quadraticBezierTo(180f - 4f * wide, 220f, 180f - 13f * wide, 216f)
    }
    val right = Path().apply {
        moveTo(180f, 212f)
        quadraticBezierTo(180f + 4f * wide, 220f, 180f + 13f * wide, 216f)
    }
    drawPath(path = left, color = INK, style = stroke)
    drawPath(path = right, color = INK, style = stroke)
}

// -------------------------------------------------------------------------
// Full-screen pastel holographic background
// -------------------------------------------------------------------------

@Composable
fun HoloBackground(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "bg")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bgDrift"
    )
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFFFF7EC), Color(0xFFF1F0FF), Color(0xFFE6F6FF)),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            )
        )
        val minDim = size.minDimension
        val angle = drift * 2f * PI_F

        val c1 = Offset(size.width * (0.18f + 0.06f * cos(angle)), size.height * 0.26f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x5538BDF8), Color.Transparent),
                center = c1,
                radius = minDim * 0.62f
            ),
            radius = minDim * 0.62f,
            center = c1
        )
        val c2 = Offset(size.width * 0.86f, size.height * (0.58f + 0.05f * sin(angle)))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x55B49CFF), Color.Transparent),
                center = c2,
                radius = minDim * 0.58f
            ),
            radius = minDim * 0.58f,
            center = c2
        )
        val c3 = Offset(size.width * 0.12f, size.height * 0.82f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x40FFD59A), Color.Transparent),
                center = c3,
                radius = minDim * 0.5f
            ),
            radius = minDim * 0.5f,
            center = c3
        )

        // Faint drifting holographic dot grid.
        val step = 36.dp.toPx()
        val dotRadius = 1.4.dp.toPx()
        val shift = drift * step
        var x = -step + shift
        while (x < size.width + step) {
            var y = step * 0.5f
            while (y < size.height) {
                drawCircle(
                    color = Color(0xFF2B2A4C).copy(alpha = 0.05f),
                    radius = dotRadius,
                    center = Offset(x, y)
                )
                y += step
            }
            x += step
        }
    }
}
