package com.example.render

import android.content.Context
import android.opengl.GLSurfaceView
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

private class OrbitGLSurfaceView(
    context: Context,
    private val arenaRenderer: ArenaGLRenderer,
) : GLSurfaceView(context) {
    @Volatile var touchOrbitEnabled: Boolean = false
    private var prevX = 0f
    private var prevY = 0f

    init {
        setEGLContextClientVersion(3)
        preserveEGLContextOnPause = true
        setRenderer(arenaRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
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
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glView.onPause()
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
