package com.example.render

import android.content.Context
import android.opengl.GLSurfaceView
import android.util.Log
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

private class SafeEs2ConfigChooser : GLSurfaceView.EGLConfigChooser {
    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        val candidates = listOf(
            intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                EGL10.EGL_RED_SIZE, 5,
                EGL10.EGL_GREEN_SIZE, 6,
                EGL10.EGL_BLUE_SIZE, 5,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_NONE
            ),
        )

        val numConfig = IntArray(1)
        val configs = arrayOfNulls<EGLConfig>(32)
        for (spec in candidates) {
            if (egl.eglChooseConfig(display, spec, configs, configs.size, numConfig) && numConfig[0] > 0) {
                var best: EGLConfig? = null
                var bestDepth = -1
                val count = minOf(numConfig[0], configs.size)
                for (i in 0 until count) {
                    val cfg = configs[i] ?: continue
                    val renderable = getAttrib(egl, display, cfg, EGL10.EGL_RENDERABLE_TYPE)
                    if ((renderable and EGL_OPENGL_ES2_BIT) == 0) continue
                    val depth = getAttrib(egl, display, cfg, EGL10.EGL_DEPTH_SIZE)
                    if (best == null || depth > bestDepth) {
                        best = cfg
                        bestDepth = depth
                    }
                }
                if (best != null) return best
            }
        }
        throw IllegalStateException("No OpenGL ES 2.0 compatible EGL configs available on device")
    }

    private fun getAttrib(egl: EGL10, display: EGLDisplay, config: EGLConfig, attrib: Int): Int {
        val value = IntArray(1)
        return if (egl.eglGetConfigAttrib(display, config, attrib, value)) value[0] else 0
    }

    companion object {
        private const val EGL_OPENGL_ES2_BIT = 4
    }
}

private class OrbitGLSurfaceView(
    context: Context,
    private val viewRenderer: ArenaGLRenderer,
    private val sharedConfig: ArenaGLRenderer,
) : GLSurfaceView(context) {
    @Volatile var touchOrbitEnabled: Boolean = false
    private var prevX = 0f
    private var prevY = 0f
    var glInitialized: Boolean = false
        private set

    init {
        try {
            setEGLContextClientVersion(2)
            setEGLConfigChooser(SafeEs2ConfigChooser())
            preserveEGLContextOnPause = false
            setRenderer(viewRenderer)
            renderMode = RENDERMODE_CONTINUOUSLY
            glInitialized = true
        } catch (t: Throwable) {
            Log.e("ArenaGLView", "Failed to initialize GLSurfaceView", t)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!touchOrbitEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                prevX = event.x
                prevY = event.y
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - prevX
                val dy = event.y - prevY
                prevX = event.x
                prevY = event.y
                sharedConfig.previewYawDeg += dx * 0.45f
                sharedConfig.previewPitchDeg = (sharedConfig.previewPitchDeg + dy * 0.30f).coerceIn(10f, 62f)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    fun releaseGlResources() {
        viewRenderer.activeForRendering = false
        if (!glInitialized) return
        runCatching { onPause() }
        runCatching { queueEvent { viewRenderer.release() } }
    }
}

@Composable
fun ArenaGLView(
    renderer: ArenaGLRenderer,
    modifier: Modifier = Modifier,
    enableTouchOrbit: Boolean = false,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Each GLSurfaceView gets an isolated renderer with its own GL program/VBO handles
    // while reading shared configuration and ArenaSimulation state from the ViewModel renderer.
    val viewRenderer = remember(renderer) {
        ArenaGLRenderer(
            simulation = renderer.simulation,
            sharedConfig = renderer,
        )
    }

    val glView = remember(viewRenderer, context) {
        OrbitGLSurfaceView(
            context = context,
            viewRenderer = viewRenderer,
            sharedConfig = renderer,
        )
    }

    DisposableEffect(lifecycleOwner, glView, viewRenderer) {
        viewRenderer.activeForRendering = true
        val observer = LifecycleEventObserver { _, event ->
            if (!glView.glInitialized) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewRenderer.activeForRendering = true
                    runCatching { glView.onResume() }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    viewRenderer.activeForRendering = false
                    runCatching { glView.onPause() }
                }
                Lifecycle.Event.ON_DESTROY -> glView.releaseGlResources()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView.releaseGlResources()
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier,
        update = { view ->
            view.touchOrbitEnabled = enableTouchOrbit
        }
    )
}
