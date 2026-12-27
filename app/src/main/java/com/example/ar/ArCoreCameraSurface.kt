package com.example.ar

import android.content.Context
import android.hardware.display.DisplayManager
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.util.Log
import android.view.Display
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.asin
import kotlin.math.atan2

data class ArPoseSample(
    val yawDeg: Float,
    val pitchDeg: Float,
    val posX: Float,
    val posY: Float,
    val posZ: Float,
    val planesDetected: Int,
    val trackingOk: Boolean,
    val lightIntensity: Float
)

fun isArCoreSupportedAndInstalled(context: Context): Boolean {
    return try {
        val availability = ArCoreApk.getInstance().checkAvailability(context)
        availability.isSupported && availability != ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED
    } catch (e: Exception) {
        Log.w("ArCore", "ARCore availability check failed: ${e.message}")
        false
    }
}

@Composable
fun ArCoreCameraSurface(
    modifier: Modifier = Modifier,
    onPoseUpdated: (ArPoseSample) -> Unit,
    onArCoreUnavailable: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val sessionHolder = remember {
        try {
            Session(context).apply {
                val cfg = Config(this).apply {
                    planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                    updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                    lightEstimationMode = Config.LightEstimationMode.AMBIENT_INTENSITY
                }
                configure(cfg)
            }
        } catch (e: Exception) {
            Log.w("ArCore", "Failed to initialize ARCore Session: ${e.message}")
            onArCoreUnavailable(e.message ?: "ARCore unavailable")
            null
        }
    }

    val glView = remember(sessionHolder) {
        if (sessionHolder == null) null
        else GLSurfaceView(context).apply {
            preserveEGLContextOnPause = true
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            val renderer = ArCoreBackgroundRenderer(
                context = context,
                session = sessionHolder,
                onPoseUpdated = onPoseUpdated
            )
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    DisposableEffect(lifecycleOwner, sessionHolder, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    try {
                        sessionHolder?.resume()
                        glView?.onResume()
                    } catch (e: Exception) {
                        Log.w("ArCore", "ARCore resume failed: ${e.message}")
                        onArCoreUnavailable(e.message ?: "ARCore resume failed")
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    glView?.onPause()
                    try {
                        sessionHolder?.pause()
                    } catch (_: Exception) {
                    }
                }
                Lifecycle.Event.ON_DESTROY -> {
                    try {
                        sessionHolder?.close()
                    } catch (_: Exception) {
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView?.onPause()
            try {
                sessionHolder?.pause()
                sessionHolder?.close()
            } catch (_: Exception) {
            }
        }
    }

    if (glView != null) {
        AndroidView(
            factory = { glView },
            modifier = modifier
        )
    }
}

private class ArCoreBackgroundRenderer(
    private val context: Context,
    private val session: Session,
    private val onPoseUpdated: (ArPoseSample) -> Unit
) : GLSurfaceView.Renderer {

    private var textureId = -1
    private var program = 0
    private var posAttr = 0
    private var texAttr = 0
    private var viewportW = 1
    private var viewportH = 1
    private var displayChanged = true
    private var lastEmitMs = 0L

    private val quadCoords: FloatBuffer = createFloatBuffer(
        floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    )
    private val texCoordsRaw: FloatBuffer = createFloatBuffer(
        floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)
    )
    private val texCoordsTransformed: FloatBuffer = createFloatBuffer(FloatArray(8))

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.02f, 0.03f, 0.06f, 1f)
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        textureId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)

        val vShader = loadShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fShader = loadShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        program = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, vShader)
            GLES20.glAttachShader(it, fShader)
            GLES20.glLinkProgram(it)
        }
        posAttr = GLES20.glGetAttribLocation(program, "a_Position")
        texAttr = GLES20.glGetAttribLocation(program, "a_TexCoord")
        try {
            session.setCameraTextureName(textureId)
        } catch (e: Exception) {
            Log.w("ArCore", "setCameraTextureName failed: ${e.message}")
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        displayChanged = true
        GLES20.glViewport(0, 0, viewportW, viewportH)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val frame = try {
            if (displayChanged) {
                val rotation = context.getSystemService(DisplayManager::class.java)
                    ?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
                session.setDisplayGeometry(rotation, viewportW, viewportH)
                displayChanged = false
            }
            session.setCameraTextureName(textureId)
            session.update()
        } catch (_: Exception) {
            return
        }

        if (frame.hasDisplayGeometryChanged() || texCoordsTransformed.get(0) == 0f) {
            frame.transformDisplayUvCoords(texCoordsRaw, texCoordsTransformed)
        }

        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)

        quadCoords.position(0)
        texCoordsTransformed.position(0)
        GLES20.glVertexAttribPointer(posAttr, 2, GLES20.GL_FLOAT, false, 0, quadCoords)
        GLES20.glVertexAttribPointer(texAttr, 2, GLES20.GL_FLOAT, false, 0, texCoordsTransformed)
        GLES20.glEnableVertexAttribArray(posAttr)
        GLES20.glEnableVertexAttribArray(texAttr)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posAttr)
        GLES20.glDisableVertexAttribArray(texAttr)
        GLES20.glDepthMask(true)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)

        val now = System.currentTimeMillis()
        if (now - lastEmitMs >= 33L) {
            lastEmitMs = now
            val camera = frame.camera
            val pose = camera.displayOrientedPose
            val zAxis = pose.zAxis // Camera looks along -Z
            val fwdX = -zAxis[0]
            val fwdY = -zAxis[1]
            val fwdZ = -zAxis[2]
            val yawDeg = Math.toDegrees(atan2(fwdX.toDouble(), (-fwdZ).toDouble())).toFloat()
            val pitchDeg = Math.toDegrees(asin(fwdY.coerceIn(-1f, 1f).toDouble())).toFloat()
            val planesCount = session.getAllTrackables(Plane::class.java)
                .count { it.trackingState == TrackingState.TRACKING }
            val light = frame.lightEstimate.pixelIntensity
            onPoseUpdated(
                ArPoseSample(
                    yawDeg = yawDeg,
                    pitchDeg = pitchDeg,
                    posX = pose.tx(),
                    posY = pose.ty(),
                    posZ = pose.tz(),
                    planesDetected = planesCount,
                    trackingOk = camera.trackingState == TrackingState.TRACKING,
                    lightIntensity = light
                )
            )
        }
    }

    private fun loadShader(type: Int, code: String): Int =
        GLES20.glCreateShader(type).also {
            GLES20.glShaderSource(it, code)
            GLES20.glCompileShader(it)
        }

    private fun createFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }

    private companion object {
        const val VERTEX_SHADER = """
            attribute vec4 a_Position;
            attribute vec2 a_TexCoord;
            varying vec2 v_TexCoord;
            void main() {
                gl_Position = a_Position;
                v_TexCoord = a_TexCoord;
            }
        """

        const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 v_TexCoord;
            uniform samplerExternalOES sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, v_TexCoord);
            }
        """
    }
}
