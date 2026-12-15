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
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_RED_SIZE, 5,
                EGL10.EGL_GREEN_SIZE, 6,
                EGL10.EGL_BLUE_SIZE, 5,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_NONE
            ),
            intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_NONE
            ),
        )

        val numConfig = IntArray(1)
        val configs = arrayOfNulls<EGLConfig>(1)
        for (spec in candidates) {
            if (egl.eglChooseConfig(display, spec, configs, 1, numConfig) && numConfig[0] > 0) {
                configs[0]?.let { return it }
            }
        }
        // Final fallback: pick first available EGL config on display
        val allConfigs = arrayOfNulls<EGLConfig>(1)
        egl.eglGetConfigs(display, allConfigs, 1, numConfig)
        return allConfigs[0] ?: throw IllegalStateException("No EGL configs available on device")
    }

    companion object {
        private const val EGL_OPENGL_ES2_BIT = 4
    }
}

private class OrbitGLSurfaceView(
    context: Context,
    private val arenaRenderer: ArenaGLRenderer,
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
            preserveEGLContextOnPause = true
            setRenderer(arenaRenderer)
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
                arenaRenderer.previewYawDeg += dx * 0.45f
                arenaRenderer.previewPitchDeg = (arenaRenderer.previewPitchDeg + dy * 0.30f).coerceIn(10f, 62f)
                return true
            }
        }
        return super.onTouchEvent(event)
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

    val glView = remember(renderer) {
        OrbitGLSurfaceView(context, renderer)
    }

    DisposableEffect(lifecycleOwner, glView) {
        val observer = LifecycleEventObserver { _, event ->
            if (!glView.glInitialized) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> runCatching { glView.onResume() }
                Lifecycle.Event.ON_PAUSE -> runCatching { glView.onPause() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (glView.glInitialized) {
                runCatching { glView.onPause() }
            }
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
