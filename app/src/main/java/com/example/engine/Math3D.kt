package com.example.engine

import android.opengl.Matrix
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class Vec2(var x: Float = 0f, var z: Float = 0f) {
    fun distTo(ox: Float, oz: Float): Float = hypot(x - ox, z - oz)
}

object Math3D {
    const val TWO_PI = (PI * 2.0).toFloat()
    const val HALF_PI = (PI * 0.5).toFloat()

    fun normalizeAngle(angle: Float): Float {
        var a = angle % TWO_PI
        if (a > PI.toFloat()) a -= TWO_PI
        if (a < -PI.toFloat()) a += TWO_PI
        return a
    }

    fun angleDiff(from: Float, to: Float): Float = normalizeAngle(to - from)

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun lerpAngle(from: Float, to: Float, t: Float): Float =
        normalizeAngle(from + angleDiff(from, to) * t)

    fun clamp(v: Float, minV: Float, maxV: Float): Float =
        if (v < minV) minV else if (v > maxV) maxV else v

    fun distSq(dx: Float, dz: Float): Float = dx * dx + dz * dz

    fun dist(dx: Float, dz: Float): Float = kotlin.math.sqrt(dx * dx + dz * dz)

    fun directionToAngle(dx: Float, dz: Float): Float = atan2(dz, dx)

    fun setModelMatrix(
        out: FloatArray,
        tx: Float,
        ty: Float,
        tz: Float,
        rotYDeg: Float = 0f,
        rotXDeg: Float = 0f,
        rotZDeg: Float = 0f,
        sx: Float = 1f,
        sy: Float = 1f,
        sz: Float = 1f,
    ) {
        Matrix.setIdentityM(out, 0)
        Matrix.translateM(out, 0, tx, ty, tz)
        if (rotYDeg != 0f) Matrix.rotateM(out, 0, rotYDeg, 0f, 1f, 0f)
        if (rotXDeg != 0f) Matrix.rotateM(out, 0, rotXDeg, 1f, 0f, 0f)
        if (rotZDeg != 0f) Matrix.rotateM(out, 0, rotZDeg, 0f, 0f, 1f)
        if (sx != 1f || sy != 1f || sz != 1f) Matrix.scaleM(out, 0, sx, sy, sz)
    }

    fun angleRadToYawDeg(angleRad: Float): Float = -Math.toDegrees(angleRad.toDouble()).toFloat() + 90f

    fun cosF(rad: Float): Float = cos(rad.toDouble()).toFloat()
    fun sinF(rad: Float): Float = sin(rad.toDouble()).toFloat()
}
