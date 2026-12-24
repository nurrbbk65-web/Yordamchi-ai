package uz.yordamchi.quyon.gl

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hand-written OpenGL ES 3.0 renderer for the 3D bunny.
 *
 * The bunny is assembled from ellipsoids (a single procedural sphere mesh is
 * reused for every body part), shaded with a soft toon shader and animated
 * procedurally. No 3D engine, textures or downloaded model files are needed.
 */
class BunnyRenderer(private val controller: BunnyController) : GLSurfaceView.Renderer {

    // ---- GL resources ------------------------------------------------------
    private var objProgram = 0
    private var bgProgram = 0
    private var sphereVao = 0
    private var sphereVbo = 0
    private var sphereIbo = 0
    private var sphereIndexCount = 0
    private var bgVao = 0

    // object program uniforms
    private var uModel = -1
    private var uViewProj = -1
    private var uNormalMat = -1
    private var uOutline = -1
    private var uColor = -1
    private var uLightDir = -1
    private var uCamPos = -1
    private var uSpecStrength = -1
    private var uShininess = -1
    private var uEmissive = -1
    private var uAlpha = -1
    private var uRim = -1
    private var uShadow = -1

    // background program uniforms
    private var uBgAspect = -1
    private var uBgTime = -1

    // ---- matrices ----------------------------------------------------------
    private val projM = FloatArray(16)
    private val viewM = FloatArray(16)
    private val viewProjM = FloatArray(16)
    private val mTmp = FloatArray(16)
    private val mRoot = FloatArray(16)
    private val mHeadPivot = FloatArray(16)
    private val mHead = FloatArray(16)
    private val mEarL = FloatArray(16)
    private val mEarLU = FloatArray(16)
    private val mEarR = FloatArray(16)
    private val mEarRU = FloatArray(16)
    private val mArmL = FloatArray(16)
    private val mArmR = FloatArray(16)
    private val mTail1 = FloatArray(16)
    private val mTail2 = FloatArray(16)
    private val mPart = FloatArray(16)
    private val invM = FloatArray(16)
    private val transposeM = FloatArray(16)
    private val normalM3 = FloatArray(9)
    private val identityM = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val camPos = floatArrayOf(0f, 0.8f, 9f)
    private val lightDir = floatArrayOf(0.45f, 0.85f, 0.65f)

    private var aspect = 1f
    private var cameraDistance = 9f

    // ---- palette -----------------------------------------------------------
    private val colFur = floatArrayOf(1.00f, 0.965f, 0.925f)
    private val colWhite = floatArrayOf(1.00f, 0.995f, 0.980f)
    private val colPink = floatArrayOf(1.00f, 0.56f, 0.68f)
    private val colInnerEar = floatArrayOf(1.00f, 0.70f, 0.79f)
    private val colBlush = floatArrayOf(1.00f, 0.60f, 0.72f)
    private val colEye = floatArrayOf(0.16f, 0.145f, 0.24f)
    private val colMouth = floatArrayOf(0.45f, 0.22f, 0.31f)
    private val colTeal = floatArrayOf(0.18f, 0.72f, 0.69f)
    private val colTealLight = floatArrayOf(0.30f, 0.81f, 0.77f)
    private val colOutline = floatArrayOf(0.23f, 0.17f, 0.31f)
    private val colShadow = floatArrayOf(0.33f, 0.27f, 0.55f)
    private val colSparkWarm = floatArrayOf(1.00f, 0.86f, 0.46f)
    private val colSparkWhite = floatArrayOf(1.00f, 1.00f, 1.00f)
    private val colSparkTeal = floatArrayOf(0.58f, 0.96f, 0.93f)
    private val colSparkPink = floatArrayOf(1.00f, 0.72f, 0.83f)

    // ---- animation state ---------------------------------------------------
    private var lastFrameNanos = 0L
    private var time = 0f
    private var talkPulse = 0.55f
    private var hopTime = 10f
    private var lastMood = BunnyMood.IDLE

    private var headTilt = 0f
    private var headNod = 0f
    private var headTurn = 0f
    private var bodyYaw = 0f
    private var bodyRoll = 0f
    private var bounce = 0f
    private var earWiggleL = 0f
    private var earWiggleR = 0f
    private var earBendL = 0f
    private var earBendR = 0f
    private var earFlapL = 0f
    private var earFlapR = 0f
    private var armL = -23f
    private var armR = 23f
    private var eyeOpen = 1f
    private var mouthOpen = 0f
    private var glow = 0.22f
    private var blush = 0.5f

    // ------------------------------------------------------------------------
    // GLSurfaceView.Renderer
    // ------------------------------------------------------------------------

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(1f, 0.97f, 0.94f, 1f)

        objProgram = buildProgram(OBJECT_VERTEX_SHADER, OBJECT_FRAGMENT_SHADER)
        bgProgram = buildProgram(BG_VERTEX_SHADER, BG_FRAGMENT_SHADER)
        cacheUniforms()

        val len = sqrt(lightDir[0] * lightDir[0] + lightDir[1] * lightDir[1] + lightDir[2] * lightDir[2])
        if (len > 0f) {
            lightDir[0] /= len
            lightDir[1] /= len
            lightDir[2] /= len
        }

        createSphere()
        val bg = IntArray(1)
        GLES30.glGenVertexArrays(1, bg, 0)
        bgVao = bg[0]

        lastFrameNanos = 0L
        time = 0f
        hopTime = 10f
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        aspect = width.toFloat() / max(1, height)
        GLES30.glViewport(0, 0, width, height)

        val fovY = 36f
        val fitWidth = 3.35f
        val fitHeight = 4.2f
        val tanHalf = Math.tan(Math.toRadians(fovY / 2.0)).toFloat()
        cameraDistance = max(fitHeight / (2f * tanHalf), fitWidth / (2f * tanHalf * aspect))

        Matrix.perspectiveM(projM, 0, fovY, aspect, 0.1f, 100f)
        camPos[0] = 0f
        camPos[1] = 0.80f
        camPos[2] = cameraDistance
        // Looking a bit below the bunny places it in the upper-middle part of the
        // screen, leaving space for the speech bubble and controls at the bottom.
        Matrix.setLookAtM(viewM, 0, camPos[0], camPos[1], camPos[2], 0f, -0.42f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProjM, 0, projM, 0, viewM, 0)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = if (lastFrameNanos == 0L) 0.016f else min(0.05f, max(0.001f, (now - lastFrameNanos) / 1_000_000_000f))
        lastFrameNanos = now
        time += dt

        val mood = controller.mood
        val moodChanged = mood != lastMood
        lastMood = mood
        if (controller.consumeHop() || (mood == BunnyMood.HAPPY && moodChanged)) {
            hopTime = 0f
        }
        if (controller.consumePulse()) talkPulse = 1f
        if (mood == BunnyMood.SPEAKING) {
            talkPulse = max(0.58f, talkPulse - dt * 1.5f)
        } else {
            talkPulse = max(0.55f, talkPulse - dt * 2.5f)
        }

        hopTime += dt
        val hopDuration = 0.62f
        val hopActive = hopTime < hopDuration
        val hopProgress = if (hopActive) (hopTime / hopDuration).coerceIn(0f, 1f) else 1f
        val hopY = if (hopActive) sin(PI_F * hopProgress) * 0.26f else 0f

        updatePose(dt, mood, hopActive, hopProgress)

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // ---- background -----------------------------------------------------
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(bgProgram)
        GLES30.glUniform1f(uBgAspect, aspect)
        GLES30.glUniform1f(uBgTime, time)
        GLES30.glBindVertexArray(bgVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindVertexArray(0)

        // ---- 3D bunny -------------------------------------------------------
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glUseProgram(objProgram)
        GLES30.glUniformMatrix4fv(uViewProj, 1, false, viewProjM, 0)
        GLES30.glUniform3f(uLightDir, lightDir[0], lightDir[1], lightDir[2])
        GLES30.glUniform3f(uCamPos, camPos[0], camPos[1], camPos[2])
        GLES30.glBindVertexArray(sphereVao)

        buildTransforms(mood)

        drawBunny(mood, hopY)

        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glBindVertexArray(0)
    }

    // ------------------------------------------------------------------------
    // Pose / animation
    // ------------------------------------------------------------------------

    private fun updatePose(dt: Float, mood: BunnyMood, hopActive: Boolean, hopProgress: Float) {
        val t = time
        val speakOsc = 0.5f + 0.5f * sin(t * 15f + 1.5f * sin(t * 5.3f))
        val speechMouth = (0.28f + 0.72f * speakOsc) * (0.55f + 0.45f * talkPulse)

        val blinkPhase = (t + 0.4f) % 4.6f
        val blink = if (blinkPhase < 0.16f) {
            val p = abs(blinkPhase - 0.08f) / 0.08f // 0 in the middle of the blink, 1 at the edges
            0.10f + 0.90f * p
        } else {
            1f
        }

        var tHeadTilt = 0f
        var tHeadNod = 0f
        var tHeadTurn = 0f
        var tBodyYaw = 0f
        var tBodyRoll = 0f
        var tBounce = 0f
        var tEarWiggleL = 0f
        var tEarWiggleR = 0f
        var tEarBendL = 0f
        var tEarBendR = 0f
        var tEarFlapL = 0f
        var tEarFlapR = 0f
        var tArmL = -23f
        var tArmR = 23f
        var tEyeOpen = 1f
        var tMouthOpen = 0f
        var tGlow = 0.22f
        var tBlush = 0.5f

        when (mood) {
            BunnyMood.IDLE -> {
                tHeadTilt = 3.2f * sin(t * 0.7f)
                tHeadNod = 2.0f * sin(t * 1.05f)
                tHeadTurn = 7f * sin(t * 0.5f)
                tBodyYaw = 6f * sin(t * 0.45f)
                tBodyRoll = 1.2f * sin(t * 0.8f)
                tBounce = 0.018f * sin(t * 1.8f)
                tEarWiggleL = 3f * sin(t * 1.25f)
                tEarWiggleR = 3.5f * sin(t * 1.25f + 0.7f)
                tEarBendL = 2f * sin(t * 0.85f)
                tEarBendR = -6f + 4f * sin(t * 0.8f + 1f)
                tEarFlapL = 2f * sin(t * 0.65f)
                tEarFlapR = 3f * sin(t * 0.65f + 0.5f)
                tArmL = -23f + 3f * sin(t * 1.5f)
                tArmR = 23f - 3f * sin(t * 1.5f)
                tEyeOpen = 1f
                tMouthOpen = 0f
                tGlow = 0.22f
                tBlush = 0.5f

                // occasional cute ear twitch
                val tw = t % 6.1f
                if (tw < 0.42f) {
                    val p = sin(PI_F * tw / 0.42f)
                    tEarWiggleR += p * 11f
                    tEarFlapR += p * 4f
                }
            }

            BunnyMood.LISTENING -> {
                tHeadTilt = 10f + 2f * sin(t * 2.2f)
                tHeadNod = -5f + 1.5f * sin(t * 1.8f)
                tHeadTurn = 3f * sin(t * 1.4f)
                tBodyYaw = -5f + 1.5f * sin(t * 1.6f)
                tBodyRoll = 1.5f
                tBounce = 0.012f + 0.007f * sin(t * 2.4f)
                tEarWiggleL = 3f * sin(t * 2.8f)
                tEarWiggleR = 3f * sin(t * 2.8f + 0.8f)
                tEarBendL = 4f
                tEarBendR = -6f
                tEarFlapL = 7f
                tEarFlapR = 7f
                tArmL = -31f + 2f * sin(t * 2f)
                tArmR = 31f - 2f * sin(t * 2f)
                tEyeOpen = 1.12f
                tMouthOpen = 0f
                tGlow = 0.85f
                tBlush = 0.78f
            }

            BunnyMood.THINKING -> {
                tHeadTilt = -7f + 2f * sin(t * 3f)
                tHeadNod = -7f
                tHeadTurn = 9f + 3f * sin(t * 2.2f)
                tBodyYaw = 4f * sin(t * 1.3f)
                tBodyRoll = -1.5f
                tBounce = 0.010f
                tEarWiggleL = 2f * sin(t * 1.5f)
                tEarWiggleR = 2f * sin(t * 1.5f + 0.5f)
                tEarBendL = 5f
                tEarBendR = -42f + 3f * sin(t * 2f)
                tEarFlapL = 0f
                tEarFlapR = 8f
                tArmL = -21f
                tArmR = 38f + 2f * sin(t * 2f)
                tEyeOpen = 0.9f
                tMouthOpen = 0f
                tGlow = 0.65f
                tBlush = 0.5f
            }

            BunnyMood.SPEAKING -> {
                tHeadTilt = 2.5f + 4.5f * sin(t * 5.2f)
                tHeadNod = -3f + 4.5f * sin(t * 9.5f) * talkPulse
                tHeadTurn = 5f * sin(t * 2.1f)
                tBodyYaw = 5f * sin(t * 1.7f)
                tBodyRoll = 1.5f * sin(t * 3.4f)
                tBounce = 0.012f + 0.014f * sin(t * 2.6f) + 0.009f * sin(t * 12f) * talkPulse
                tEarWiggleL = 6f * sin(t * 7f)
                tEarWiggleR = 7f * sin(t * 7f + 1f)
                tEarBendL = 6f * sin(t * 6f)
                tEarBendR = -8f + 7f * sin(t * 6f + 0.8f)
                tEarFlapL = 3f * sin(t * 3f)
                tEarFlapR = 4f * sin(t * 3f)
                tArmL = -30f + 8f * sin(t * 3.2f)
                tArmR = 118f + 13f * sin(t * 8.5f)
                tEyeOpen = 1.02f
                tMouthOpen = speechMouth
                tGlow = 0.9f
                tBlush = 0.72f
            }

            BunnyMood.HAPPY -> {
                tHeadTilt = 3f + 6f * sin(t * 9f)
                tHeadNod = -3f
                tHeadTurn = 4f * sin(t * 7f)
                tBodyYaw = 8f * sin(t * 6f)
                tBodyRoll = 2.5f * sin(t * 8f)
                tBounce = 0.016f + 0.012f * sin(t * 10f)
                tEarWiggleL = 10f * sin(t * 14f)
                tEarWiggleR = 11f * sin(t * 14f + 1f)
                tEarBendL = 8f * sin(t * 10f)
                tEarBendR = -10f + 8f * sin(t * 10f)
                tEarFlapL = 4f
                tEarFlapR = 4f
                tArmL = -125f + 8f * sin(t * 12f)
                tArmR = 125f - 8f * sin(t * 12f)
                tEyeOpen = 1.08f
                tMouthOpen = 0.55f + 0.25f * sin(t * 12f)
                tGlow = 1f
                tBlush = 0.95f
            }
        }

        if (hopActive) {
            // ears trail behind while the bunny is in the air
            val trail = -cos(PI_F * hopProgress) * 11f
            tEarFlapL += trail
            tEarFlapR += trail
        }
        tEyeOpen *= blink

        val kFast = 1f - exp(-dt * 22f)
        val kMid = 1f - exp(-dt * 11f)
        val kSlow = 1f - exp(-dt * 7f)

        headTilt = approach(headTilt, tHeadTilt, kMid)
        headNod = approach(headNod, tHeadNod, kMid)
        headTurn = approach(headTurn, tHeadTurn, kMid)
        bodyYaw = approach(bodyYaw, tBodyYaw, kSlow)
        bodyRoll = approach(bodyRoll, tBodyRoll, kSlow)
        bounce = approach(bounce, tBounce, kMid)
        earWiggleL = approach(earWiggleL, tEarWiggleL, kMid)
        earWiggleR = approach(earWiggleR, tEarWiggleR, kMid)
        earBendL = approach(earBendL, tEarBendL, kMid)
        earBendR = approach(earBendR, tEarBendR, kMid)
        earFlapL = approach(earFlapL, tEarFlapL, kMid)
        earFlapR = approach(earFlapR, tEarFlapR, kMid)
        armL = approach(armL, tArmL, kMid)
        armR = approach(armR, tArmR, kMid)
        eyeOpen = approach(eyeOpen, tEyeOpen, kFast)
        mouthOpen = approach(mouthOpen, tMouthOpen, kFast)
        glow = approach(glow, tGlow, kSlow)
        blush = approach(blush, tBlush, kSlow)
    }

    private fun approach(current: Float, target: Float, k: Float): Float = current + (target - current) * k

    private fun buildTransforms(mood: BunnyMood) {
        // Root: bounce/hop + gentle sway + breathing.
        Matrix.setIdentityM(mRoot, 0)
        val breath = 1f + 0.010f * sin(time * 1.8f) + 0.004f * sin(time * 12f) * talkPulse
        Matrix.translateM(mRoot, 0, 0f, bounce, 0f)
        Matrix.rotateM(mRoot, 0, bodyYaw, 0f, 1f, 0f)
        Matrix.rotateM(mRoot, 0, bodyRoll, 0f, 0f, 1f)
        Matrix.scaleM(mRoot, 0, 1f - 0.004f * sin(time * 1.8f), breath, 1f)

        // Head rotates around a neck pivot.
        trs(mHeadPivot, mRoot, 0f, 0.16f, 0.04f, rotZ = headTilt, rotX = headNod, rotY = headTurn)
        trs(mHead, mHeadPivot, 0f, -0.16f, -0.04f)

        // Ears: lower segment + bending upper segment, attached to the head.
        trs(mEarL, mHead, -0.27f, 0.90f, 0.10f, rotZ = 9f + earWiggleL, rotX = earFlapL)
        trs(mEarLU, mEarL, 0f, 0.50f, 0f, rotZ = earBendL)
        trs(mEarR, mHead, 0.27f, 0.90f, 0.10f, rotZ = -12f + earWiggleR, rotX = earFlapR)
        trs(mEarRU, mEarR, 0f, 0.50f, 0f, rotZ = earBendR)

        // Arms pivot at the shoulders.
        trs(mArmL, mRoot, -0.62f, -0.08f, 0.16f, rotZ = armL)
        trs(mArmR, mRoot, 0.62f, -0.08f, 0.16f, rotZ = armR)

        // Scarf tails swing a little more while talking or celebrating.
        val active = mood == BunnyMood.SPEAKING || mood == BunnyMood.HAPPY
        val tailSway = if (active) 5f * sin(time * 6f) else 2f * sin(time * 1.4f)
        trs(mTail1, mRoot, 0.255f, 0.00f, 0.585f, rotZ = 12.5f + tailSway)
        trs(mTail2, mRoot, 0.315f, -0.26f, 0.61f, rotZ = -3.5f + tailSway * 1.25f)
    }

    /**
     * out = base * T(tx, ty, tz) * Ry(rotY) * Rx(rotX) * Rz(rotZ) * S(sx, sy, sz)
     * rot* are in degrees. Never call with out === base.
     */
    private fun trs(
        out: FloatArray,
        base: FloatArray,
        tx: Float, ty: Float, tz: Float,
        rotZ: Float = 0f,
        rotX: Float = 0f,
        rotY: Float = 0f,
        sx: Float = 1f,
        sy: Float = 1f,
        sz: Float = 1f
    ) {
        Matrix.setIdentityM(mTmp, 0)
        Matrix.translateM(mTmp, 0, tx, ty, tz)
        if (rotY != 0f) Matrix.rotateM(mTmp, 0, rotY, 0f, 1f, 0f)
        if (rotX != 0f) Matrix.rotateM(mTmp, 0, rotX, 1f, 0f, 0f)
        if (rotZ != 0f) Matrix.rotateM(mTmp, 0, rotZ, 0f, 0f, 1f)
        if (sx != 1f || sy != 1f || sz != 1f) Matrix.scaleM(mTmp, 0, sx, sy, sz)
        Matrix.multiplyMM(out, 0, base, 0, mTmp, 0)
    }

    // ------------------------------------------------------------------------
    // Drawing
    // ------------------------------------------------------------------------

    private fun drawBunny(mood: BunnyMood, hopY: Float) {
        // ---- soft shadow on the ground -------------------------------------
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        val shrink = (1f - hopY * 0.9f).coerceIn(0.65f, 1f)
        drawPart(
            identityM, 0f, -1.245f, 0.06f,
            0.95f * shrink, 0.05f, 0.68f * shrink,
            colShadow,
            outline = 0f, spec = 0f, emissive = 1f,
            alpha = 0.30f * shrink, rim = 0f, shadow = 1f
        )

        // ---- opaque parts ---------------------------------------------------
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)

        // tail behind the body
        drawPart(mRoot, 0f, -0.66f, -0.58f, 0.22f, 0.22f, 0.20f, colWhite, outline = 0.045f)

        // feet
        for (side in SIDES) {
            drawPart(
                mRoot, side * 0.36f, -1.12f, 0.24f,
                0.30f, 0.155f, 0.43f, colWhite,
                outline = 0.045f, rotY = side * 16f
            )
        }

        // body + belly + chest tuft
        drawPart(mRoot, 0f, -0.42f, 0f, 0.72f, 0.78f, 0.62f, colFur, outline = 0.05f, spec = 0.10f, rim = 0.45f)
        drawPart(mRoot, 0f, -0.46f, 0.44f, 0.46f, 0.54f, 0.24f, colWhite, outline = 0f, rim = 0.25f)
        drawPart(mRoot, 0f, 0.20f, 0.40f, 0.25f, 0.17f, 0.16f, colWhite, outline = 0f, rim = 0.20f)

        // arms
        drawPart(mArmL, 0f, -0.28f, 0.02f, 0.155f, 0.33f, 0.155f, colFur, outline = 0.045f)
        drawPart(mArmL, 0f, -0.57f, 0.04f, 0.155f, 0.16f, 0.155f, colWhite, outline = 0.045f)
        drawPart(mArmR, 0f, -0.28f, 0.02f, 0.155f, 0.33f, 0.155f, colFur, outline = 0.045f)
        drawPart(mArmR, 0f, -0.57f, 0.04f, 0.155f, 0.16f, 0.155f, colWhite, outline = 0.045f)

        // scarf: band, hanging tails and knot
        drawPart(mRoot, 0f, 0.10f, 0.04f, 0.57f, 0.105f, 0.50f, colTeal, outline = 0.035f, spec = 0.25f, shininess = 30f, rim = 0.45f)
        drawPart(mTail2, 0f, -0.16f, 0f, 0.095f, 0.21f, 0.058f, colTealLight, outline = 0.035f, spec = 0.20f)
        drawPart(mTail1, 0f, -0.18f, 0f, 0.105f, 0.24f, 0.062f, colTeal, outline = 0.035f, spec = 0.20f)
        drawPart(mRoot, 0.23f, 0.06f, 0.545f, 0.125f, 0.115f, 0.09f, colTeal, outline = 0.035f, spec = 0.25f)

        // ears: outer ellipsoids then pink inner ellipsoids
        drawPart(mEarL, 0f, 0.27f, 0f, 0.155f, 0.345f, 0.105f, colFur, outline = 0.04f)
        drawPart(mEarLU, 0f, 0.25f, 0f, 0.13f, 0.32f, 0.095f, colFur, outline = 0.04f)
        drawPart(mEarR, 0f, 0.27f, 0f, 0.155f, 0.345f, 0.105f, colFur, outline = 0.04f)
        drawPart(mEarRU, 0f, 0.25f, 0f, 0.13f, 0.32f, 0.095f, colFur, outline = 0.04f)

        drawPart(mEarL, 0f, 0.26f, 0.078f, 0.085f, 0.255f, 0.05f, colInnerEar, outline = 0f, spec = 0.05f, rim = 0.20f)
        drawPart(mEarLU, 0f, 0.235f, 0.075f, 0.07f, 0.225f, 0.045f, colInnerEar, outline = 0f, spec = 0.05f, rim = 0.20f)
        drawPart(mEarR, 0f, 0.26f, 0.078f, 0.085f, 0.255f, 0.05f, colInnerEar, outline = 0f, spec = 0.05f, rim = 0.20f)
        drawPart(mEarRU, 0f, 0.235f, 0.075f, 0.07f, 0.225f, 0.045f, colInnerEar, outline = 0f, spec = 0.05f, rim = 0.20f)

        // head
        drawPart(mHead, 0f, 0.52f, 0.12f, 0.60f, 0.54f, 0.53f, colFur, outline = 0.045f, rim = 0.50f)

        // muzzle / cheeks
        drawPart(mHead, -0.14f, 0.40f, 0.555f, 0.21f, 0.17f, 0.16f, colWhite, outline = 0f, rim = 0.22f)
        drawPart(mHead, 0.14f, 0.40f, 0.555f, 0.21f, 0.17f, 0.16f, colWhite, outline = 0f, rim = 0.22f)

        // nose
        drawPart(mHead, 0f, 0.475f, 0.685f, 0.072f, 0.05f, 0.05f, colPink, outline = 0.028f, spec = 0.45f, shininess = 40f, rim = 0.30f)

        // mouth (opens while talking) and cute buck teeth
        val mouthRy = 0.022f + mouthOpen * 0.078f
        drawPart(mHead, 0f, 0.355f, 0.672f, 0.088f, mouthRy, 0.04f, colMouth, outline = 0f, spec = 0f, rim = 0f, emissive = 0.2f)
        drawPart(mHead, 0f, 0.322f, 0.702f, 0.055f, 0.042f, 0.025f, colWhite, outline = 0f, spec = 0.30f, shininess = 30f, rim = 0.15f)

        // eyes + highlights
        val eyeHalfHeight = 0.135f * eyeOpen
        for (side in SIDES) {
            val eyeCx = side * 0.235f
            drawPart(
                mHead, eyeCx, 0.575f, 0.555f,
                0.105f, eyeHalfHeight, 0.078f, colEye,
                outline = 0f, spec = 1.0f, shininess = 70f, emissive = 0.06f, rim = 0.12f
            )
            if (eyeOpen > 0.55f) {
                val ge = ((eyeOpen - 0.55f) / 0.45f).coerceIn(0f, 1f)
                drawPart(
                    mHead, eyeCx - 0.03f, 0.575f + eyeHalfHeight * 0.37f, 0.622f,
                    0.032f * ge + 0.004f, 0.036f * ge + 0.004f, 0.024f, colWhite,
                    outline = 0f, spec = 0f, emissive = 1f, rim = 0f
                )
                drawPart(
                    mHead, eyeCx + 0.027f, 0.575f - eyeHalfHeight * 0.20f, 0.625f,
                    0.015f * ge + 0.002f, 0.016f * ge + 0.002f, 0.013f, colWhite,
                    outline = 0f, spec = 0f, emissive = 1f, rim = 0f
                )
            }
        }

        // ---- translucent passes --------------------------------------------
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)

        // rosy cheeks
        val blushAlpha = (0.40f + 0.32f * blush).coerceIn(0f, 0.85f)
        drawPart(mHead, -0.395f, 0.435f, 0.505f, 0.115f, 0.062f, 0.055f, colBlush, outline = 0f, spec = 0f, emissive = 0.45f, alpha = blushAlpha, rim = 0f)
        drawPart(mHead, 0.395f, 0.435f, 0.505f, 0.115f, 0.062f, 0.055f, colBlush, outline = 0f, spec = 0f, emissive = 0.45f, alpha = blushAlpha, rim = 0f)

        // sparkles orbiting around the bunny (more visible while listening/talking)
        if (glow > 0.03f) {
            val count = 16
            for (i in 0 until count) {
                val fi = i.toFloat()
                val baseAngle = fi * 2.399963f
                val speed = 0.32f + (i % 4) * 0.08f
                val angle = baseAngle + time * speed
                val radius = 1.02f + 0.32f * sin(fi * 1.7f)
                val sx = cos(angle) * radius * 1.02f
                val sz = sin(angle) * radius * 0.55f - 0.15f
                val sy = 0.25f + sin(time * (0.8f + (i % 3) * 0.17f) + fi * 1.3f) * 1.05f + ((i % 5) - 2) * 0.12f
                val twinkle = 0.55f + 0.45f * sin(time * 2.6f + fi * 1.9f)
                val alpha = (glow * twinkle).coerceIn(0f, 1f)
                if (alpha < 0.03f) continue
                val size = 0.028f + (i % 3) * 0.016f
                val color = when (i % 4) {
                    0 -> colSparkWarm
                    1 -> colSparkWhite
                    2 -> colSparkTeal
                    else -> colSparkPink
                }
                drawPart(identityM, sx, sy, sz, size, size, size, color, outline = 0f, spec = 0f, emissive = 1f, alpha = alpha, rim = 0f)
            }
        }
    }

    private fun drawPart(
        base: FloatArray,
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        color: FloatArray,
        outline: Float = 0.05f,
        rotZ: Float = 0f,
        rotX: Float = 0f,
        rotY: Float = 0f,
        spec: Float = 0.12f,
        shininess: Float = 24f,
        emissive: Float = 0f,
        alpha: Float = 1f,
        rim: Float = 0.38f,
        shadow: Float = 0f
    ) = drawPart(
        base, cx, cy, cz, rx, ry, rz,
        color[0], color[1], color[2],
        outline, rotZ, rotX, rotY, spec, shininess, emissive, alpha, rim, shadow
    )

    private fun drawPart(
        base: FloatArray,
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        r: Float, g: Float, b: Float,
        outline: Float = 0.05f,
        rotZ: Float = 0f,
        rotX: Float = 0f,
        rotY: Float = 0f,
        spec: Float = 0.12f,
        shininess: Float = 24f,
        emissive: Float = 0f,
        alpha: Float = 1f,
        rim: Float = 0.38f,
        shadow: Float = 0f
    ) {
        trs(mPart, base, cx, cy, cz, rotZ = rotZ, rotX = rotX, rotY = rotY, sx = rx, sy = ry, sz = rz)
        computeNormalMatrix(mPart)

        GLES30.glUniformMatrix4fv(uModel, 1, false, mPart, 0)
        GLES30.glUniformMatrix3fv(uNormalMat, 1, false, normalM3, 0)
        GLES30.glUniform1f(uSpecStrength, spec)
        GLES30.glUniform1f(uShininess, shininess)
        GLES30.glUniform1f(uAlpha, alpha)
        GLES30.glUniform1f(uRim, rim)
        GLES30.glUniform1f(uShadow, shadow)
        GLES30.glUniform1f(uEmissive, emissive)
        GLES30.glUniform3f(uColor, r, g, b)

        if (outline > 0f) {
            // inverted hull outline: dark, slightly expanded, front faces culled
            GLES30.glUniform1f(uOutline, outline)
            GLES30.glUniform3f(uColor, colOutline[0], colOutline[1], colOutline[2])
            GLES30.glUniform1f(uEmissive, 1f)
            GLES30.glUniform1f(uSpecStrength, 0f)
            GLES30.glUniform1f(uRim, 0f)
            GLES30.glUniform1f(uAlpha, 1f)
            GLES30.glCullFace(GLES30.GL_FRONT)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, sphereIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)
            GLES30.glCullFace(GLES30.GL_BACK)

            GLES30.glUniform1f(uOutline, 0f)
            GLES30.glUniform3f(uColor, r, g, b)
            GLES30.glUniform1f(uEmissive, emissive)
            GLES30.glUniform1f(uSpecStrength, spec)
            GLES30.glUniform1f(uRim, rim)
            GLES30.glUniform1f(uAlpha, alpha)
        } else {
            GLES30.glUniform1f(uOutline, 0f)
        }
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, sphereIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)
    }

    private fun computeNormalMatrix(model: FloatArray) {
        Matrix.invertM(invM, 0, model, 0)
        Matrix.transposeM(transposeM, 0, invM, 0)
        normalM3[0] = transposeM[0]
        normalM3[1] = transposeM[1]
        normalM3[2] = transposeM[2]
        normalM3[3] = transposeM[4]
        normalM3[4] = transposeM[5]
        normalM3[5] = transposeM[6]
        normalM3[6] = transposeM[8]
        normalM3[7] = transposeM[9]
        normalM3[8] = transposeM[10]
    }

    // ------------------------------------------------------------------------
    // Setup helpers
    // ------------------------------------------------------------------------

    private fun cacheUniforms() {
        uModel = GLES30.glGetUniformLocation(objProgram, "uModel")
        uViewProj = GLES30.glGetUniformLocation(objProgram, "uViewProj")
        uNormalMat = GLES30.glGetUniformLocation(objProgram, "uNormalMat")
        uOutline = GLES30.glGetUniformLocation(objProgram, "uOutline")
        uColor = GLES30.glGetUniformLocation(objProgram, "uColor")
        uLightDir = GLES30.glGetUniformLocation(objProgram, "uLightDir")
        uCamPos = GLES30.glGetUniformLocation(objProgram, "uCamPos")
        uSpecStrength = GLES30.glGetUniformLocation(objProgram, "uSpecStrength")
        uShininess = GLES30.glGetUniformLocation(objProgram, "uShininess")
        uEmissive = GLES30.glGetUniformLocation(objProgram, "uEmissive")
        uAlpha = GLES30.glGetUniformLocation(objProgram, "uAlpha")
        uRim = GLES30.glGetUniformLocation(objProgram, "uRim")
        uShadow = GLES30.glGetUniformLocation(objProgram, "uShadow")

        uBgAspect = GLES30.glGetUniformLocation(bgProgram, "uAspect")
        uBgTime = GLES30.glGetUniformLocation(bgProgram, "uTime")
    }

    private fun createSphere() {
        val stacks = 28
        val slices = 36
        val vertexCount = (stacks + 1) * (slices + 1)
        val data = FloatArray(vertexCount * 6)
        var p = 0
        for (i in 0..stacks) {
            val phi = Math.PI * i / stacks
            val y = cos(phi).toFloat()
            val ringRadius = sin(phi).toFloat()
            for (j in 0..slices) {
                val theta = 2.0 * Math.PI * j / slices
                val x = ringRadius * cos(theta).toFloat()
                val z = ringRadius * sin(theta).toFloat()
                data[p++] = x
                data[p++] = y
                data[p++] = z
                data[p++] = x
                data[p++] = y
                data[p++] = z
            }
        }

        val indexCount = stacks * slices * 6
        val indices = ShortArray(indexCount)
        var k = 0
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = i * (slices + 1) + j
                val b = a + slices + 1
                // counter-clockwise winding when viewed from outside
                indices[k++] = a.toShort()
                indices[k++] = (a + 1).toShort()
                indices[k++] = b.toShort()
                indices[k++] = (a + 1).toShort()
                indices[k++] = (b + 1).toShort()
                indices[k++] = b.toShort()
            }
        }
        sphereIndexCount = indexCount

        val vao = IntArray(1)
        GLES30.glGenVertexArrays(1, vao, 0)
        sphereVao = vao[0]
        val buffers = IntArray(2)
        GLES30.glGenBuffers(2, buffers, 0)
        sphereVbo = buffers[0]
        sphereIbo = buffers[1]

        GLES30.glBindVertexArray(sphereVao)

        val vb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(data).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, sphereVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, vb, GLES30.GL_STATIC_DRAW)

        val ib = ByteBuffer.allocateDirect(indices.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        ib.put(indices).position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sphereIbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, ib, GLES30.GL_STATIC_DRAW)

        val stride = 6 * 4
        val normals = vb.duplicate()
        normals.position(3)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, vb)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, normals)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) throw RuntimeException("Could not create shader")
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            throw RuntimeException("Shader compile failed: $log")
        }
        return shader
    }

    private fun buildProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSource)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            throw RuntimeException("Program link failed: $log")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return program
    }

    private companion object {
        val SIDES = intArrayOf(-1, 1)
        const val PI_F = 3.1415927f

        const val OBJECT_VERTEX_SHADER = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;

uniform mat4 uModel;
uniform mat4 uViewProj;
uniform mat3 uNormalMat;
uniform float uOutline;

out vec3 vNormal;
out vec3 vWorldPos;
out vec3 vLocalPos;

void main() {
    vec3 local = aPos * (1.0 + uOutline);
    vec4 world = uModel * vec4(local, 1.0);
    vWorldPos = world.xyz;
    vLocalPos = aPos;
    vNormal = normalize(uNormalMat * aNormal);
    gl_Position = uViewProj * world;
}
"""

        const val OBJECT_FRAGMENT_SHADER = """#version 300 es
precision highp float;

in vec3 vNormal;
in vec3 vWorldPos;
in vec3 vLocalPos;

uniform vec3 uColor;
uniform vec3 uLightDir;
uniform vec3 uCamPos;
uniform float uSpecStrength;
uniform float uShininess;
uniform float uEmissive;
uniform float uAlpha;
uniform float uRim;
uniform float uShadow;

out vec4 outColor;

void main() {
    vec3 N = normalize(vNormal);
    vec3 L = normalize(uLightDir);
    vec3 V = normalize(uCamPos - vWorldPos);

    float ndl = dot(N, L);
    float band = smoothstep(-0.15, 0.12, ndl) * 0.55 + smoothstep(0.42, 0.72, ndl) * 0.45;
    float lightAmount = mix(0.36, 1.0, band);
    vec3 shadowTint = uColor * vec3(0.62, 0.58, 0.82);
    vec3 lit = mix(shadowTint, uColor, lightAmount);

    float rim = pow(1.0 - max(dot(N, V), 0.0), 2.8);
    lit += vec3(1.0, 0.96, 0.90) * rim * uRim * 0.5;

    vec3 halfVec = L + V;
    vec3 H = halfVec / max(length(halfVec), 0.0001);
    float spec = pow(max(dot(N, H), 0.0), max(uShininess, 1.0)) * uSpecStrength;
    lit += vec3(1.0, 0.98, 0.95) * spec;

    lit = mix(lit, uColor, clamp(uEmissive, 0.0, 1.0));
    float alpha = uAlpha;

    if (uShadow > 0.5) {
        float radius = length(vLocalPos.xz);
        alpha *= 1.0 - smoothstep(0.12, 1.0, radius);
        lit = uColor;
    }

    outColor = vec4(lit, alpha);
}
"""

        const val BG_VERTEX_SHADER = """#version 300 es
precision highp float;

out vec2 vUv;

void main() {
    vec2 pos = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vUv = pos;
    gl_Position = vec4(pos * 2.0 - 1.0, 1.0, 1.0);
}
"""

        const val BG_FRAGMENT_SHADER = """#version 300 es
precision highp float;

in vec2 vUv;
uniform float uAspect;
uniform float uTime;
out vec4 outColor;

void main() {
    vec2 uv = vUv;
    vec3 bottom = vec3(0.86, 0.82, 1.0);
    vec3 top = vec3(1.0, 0.965, 0.93);
    vec3 col = mix(bottom, top, smoothstep(0.0, 1.0, uv.y));

    // warm glow behind the bunny
    vec2 c = uv - vec2(0.5, 0.58);
    c.x *= uAspect;
    float glow = exp(-dot(c, c) * 5.5);
    col = mix(col, vec3(1.0, 0.985, 0.97), glow * 0.6);

    // soft pink glow, top right
    vec2 p = uv - vec2(0.84 + 0.03 * sin(uTime * 0.3), 0.87);
    p.x *= uAspect;
    col += vec3(1.0, 0.72, 0.82) * exp(-dot(p, p) * 10.0) * 0.26;

    // soft teal glow, bottom left
    vec2 q = uv - vec2(0.12, 0.22);
    q.x *= uAspect;
    col += vec3(0.5, 0.9, 0.9) * exp(-dot(q, q) * 9.0) * 0.20;

    // gentle vignette
    vec2 v = uv - 0.5;
    v.x *= uAspect;
    float vig = 1.0 - smoothstep(0.45, 0.95, length(v));
    col *= mix(0.93, 1.0, vig);

    outColor = vec4(col, 1.0);
}
"""
    }
}
