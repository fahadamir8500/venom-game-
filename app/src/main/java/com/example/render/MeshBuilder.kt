package com.example.render

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class MeshBuffer(
    vertices: FloatArray, // interleaved: x, y, z, nx, ny, nz, u, v (8 floats)
    indices: ShortArray,
) {
    val indexCount: Int = indices.size
    private val vboId: Int
    private val iboId: Int
    private val vaoId: Int

    init {
        val vboBuf: FloatBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(vertices)
        vboBuf.position(0)

        val iboBuf: ShortBuffer = ByteBuffer.allocateDirect(indices.size * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()
            .put(indices)
        iboBuf.position(0)

        val vaos = IntArray(1)
        val buffers = IntArray(2)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(2, buffers, 0)
        vaoId = vaos[0]
        vboId = buffers[0]
        iboId = buffers[1]

        GLES30.glBindVertexArray(vaoId)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vboBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, iboId)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, iboBuf, GLES30.GL_STATIC_DRAW)

        val stride = 8 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)

        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)

        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)

        GLES30.glBindVertexArray(0)
    }

    fun bind() {
        GLES30.glBindVertexArray(vaoId)
    }

    fun drawBound() {
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_SHORT, 0)
    }

    fun draw() {
        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_SHORT, 0)
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        GLES30.glDeleteBuffers(2, intArrayOf(vboId, iboId), 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
    }
}

object MeshBuilder {
    fun createSphere(stacks: Int = 14, slices: Int = 20): MeshBuffer {
        val verts = ArrayList<Float>((stacks + 1) * (slices + 1) * 8)
        val inds = ArrayList<Short>(stacks * slices * 6)
        for (i in 0..stacks) {
            val v = i.toFloat() / stacks
            val phi = v * PI.toFloat()
            val sinPhi = sin(phi)
            val cosPhi = cos(phi)
            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val theta = u * (PI * 2.0).toFloat()
                val x = cos(theta) * sinPhi
                val y = cosPhi
                val z = sin(theta) * sinPhi
                verts.add(x); verts.add(y); verts.add(z)
                verts.add(x); verts.add(y); verts.add(z)
                verts.add(u); verts.add(v)
            }
        }
        val stride = slices + 1
        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = (i * stride + j).toShort()
                val b = ((i + 1) * stride + j).toShort()
                val c = ((i + 1) * stride + j + 1).toShort()
                val d = (i * stride + j + 1).toShort()
                inds.add(a); inds.add(b); inds.add(d)
                inds.add(b); inds.add(c); inds.add(d)
            }
        }
        return MeshBuffer(verts.toFloatArray(), inds.toShortArray())
    }

    fun createCylinder(segments: Int = 20, topRadius: Float = 1f, bottomRadius: Float = 1f): MeshBuffer {
        val verts = ArrayList<Float>()
        val inds = ArrayList<Short>()
        val halfH = 0.5f

        // Side
        for (i in 0..1) {
            val y = if (i == 0) -halfH else halfH
            val r = if (i == 0) bottomRadius else topRadius
            for (j in 0..segments) {
                val u = j.toFloat() / segments
                val ang = u * (PI * 2.0).toFloat()
                val nx = cos(ang)
                val nz = sin(ang)
                verts.add(nx * r); verts.add(y); verts.add(nz * r)
                verts.add(nx); verts.add(0f); verts.add(nz)
                verts.add(u); verts.add(i.toFloat())
            }
        }
        val rowStride = segments + 1
        for (j in 0 until segments) {
            val a = j.toShort()
            val b = (rowStride + j).toShort()
            val c = (rowStride + j + 1).toShort()
            val d = (j + 1).toShort()
            inds.add(a); inds.add(b); inds.add(d)
            inds.add(b); inds.add(c); inds.add(d)
        }

        // Top cap
        val topCenterIdx = (verts.size / 8).toShort()
        verts.add(0f); verts.add(halfH); verts.add(0f)
        verts.add(0f); verts.add(1f); verts.add(0f)
        verts.add(0.5f); verts.add(0.5f)
        val topRingStart = (verts.size / 8)
        for (j in 0..segments) {
            val ang = (j.toFloat() / segments) * (PI * 2.0).toFloat()
            val x = cos(ang) * topRadius
            val z = sin(ang) * topRadius
            verts.add(x); verts.add(halfH); verts.add(z)
            verts.add(0f); verts.add(1f); verts.add(0f)
            verts.add(0.5f + 0.5f * cos(ang)); verts.add(0.5f + 0.5f * sin(ang))
        }
        for (j in 0 until segments) {
            inds.add(topCenterIdx)
            inds.add((topRingStart + j + 1).toShort())
            inds.add((topRingStart + j).toShort())
        }

        // Bottom cap
        val botCenterIdx = (verts.size / 8).toShort()
        verts.add(0f); verts.add(-halfH); verts.add(0f)
        verts.add(0f); verts.add(-1f); verts.add(0f)
        verts.add(0.5f); verts.add(0.5f)
        val botRingStart = (verts.size / 8)
        for (j in 0..segments) {
            val ang = (j.toFloat() / segments) * (PI * 2.0).toFloat()
            val x = cos(ang) * bottomRadius
            val z = sin(ang) * bottomRadius
            verts.add(x); verts.add(-halfH); verts.add(z)
            verts.add(0f); verts.add(-1f); verts.add(0f)
            verts.add(0.5f + 0.5f * cos(ang)); verts.add(0.5f + 0.5f * sin(ang))
        }
        for (j in 0 until segments) {
            inds.add(botCenterIdx)
            inds.add((botRingStart + j).toShort())
            inds.add((botRingStart + j + 1).toShort())
        }

        return MeshBuffer(verts.toFloatArray(), inds.toShortArray())
    }

    fun createTorus(majorSegments: Int = 24, minorSegments: Int = 10, majorR: Float = 1f, minorR: Float = 0.14f): MeshBuffer {
        val verts = ArrayList<Float>()
        val inds = ArrayList<Short>()
        for (i in 0..majorSegments) {
            val u = i.toFloat() / majorSegments
            val theta = u * (PI * 2.0).toFloat()
            val cosT = cos(theta)
            val sinT = sin(theta)
            for (j in 0..minorSegments) {
                val v = j.toFloat() / minorSegments
                val phi = v * (PI * 2.0).toFloat()
                val cosP = cos(phi)
                val sinP = sin(phi)
                val x = (majorR + minorR * cosP) * cosT
                val y = minorR * sinP
                val z = (majorR + minorR * cosP) * sinT
                val nx = cosP * cosT
                val ny = sinP
                val nz = cosP * sinT
                verts.add(x); verts.add(y); verts.add(z)
                verts.add(nx); verts.add(ny); verts.add(nz)
                verts.add(u); verts.add(v)
            }
        }
        val stride = minorSegments + 1
        for (i in 0 until majorSegments) {
            for (j in 0 until minorSegments) {
                val a = (i * stride + j).toShort()
                val b = ((i + 1) * stride + j).toShort()
                val c = ((i + 1) * stride + j + 1).toShort()
                val d = (i * stride + j + 1).toShort()
                inds.add(a); inds.add(b); inds.add(d)
                inds.add(b); inds.add(c); inds.add(d)
            }
        }
        return MeshBuffer(verts.toFloatArray(), inds.toShortArray())
    }

    fun createBananaMesh(): MeshBuffer {
        val arcSegs = 14
        val ringSegs = 10
        val verts = ArrayList<Float>()
        val inds = ArrayList<Short>()
        for (i in 0..arcSegs) {
            val t = i.toFloat() / arcSegs
            val ang = (t - 0.5f) * 1.45f
            val cx = sin(ang) * 0.9f
            val cy = (1f - cos(ang)) * 0.8f - 0.15f
            val taper = sin(t * PI.toFloat()).coerceAtLeast(0.15f)
            val rad = 0.28f * taper
            for (j in 0..ringSegs) {
                val v = j.toFloat() / ringSegs
                val phi = v * (PI * 2.0).toFloat()
                val nx = cos(phi) * -sin(ang) * 0.25f + sin(phi) * 0.1f
                val ny = cos(phi)
                val nz = sin(phi)
                verts.add(cx + cos(phi) * rad * 0.35f)
                verts.add(cy + cos(phi) * rad)
                verts.add(sin(phi) * rad)
                verts.add(nx); verts.add(ny); verts.add(nz)
                verts.add(t); verts.add(v)
            }
        }
        val stride = ringSegs + 1
        for (i in 0 until arcSegs) {
            for (j in 0 until ringSegs) {
                val a = (i * stride + j).toShort()
                val b = ((i + 1) * stride + j).toShort()
                val c = ((i + 1) * stride + j + 1).toShort()
                val d = (i * stride + j + 1).toShort()
                inds.add(a); inds.add(b); inds.add(d)
                inds.add(b); inds.add(c); inds.add(d)
            }
        }
        return MeshBuffer(verts.toFloatArray(), inds.toShortArray())
    }

    fun createFloorQuad(radius: Float): MeshBuffer {
        val verts = floatArrayOf(
            -radius, 0f, -radius, 0f, 1f, 0f, -radius, -radius,
            radius, 0f, -radius, 0f, 1f, 0f, radius, -radius,
            radius, 0f, radius, 0f, 1f, 0f, radius, radius,
            -radius, 0f, radius, 0f, 1f, 0f, -radius, radius,
        )
        val inds = shortArrayOf(0, 2, 1, 0, 3, 2)
        return MeshBuffer(verts, inds)
    }

    fun createShadowQuad(): MeshBuffer {
        val verts = floatArrayOf(
            -1f, 0f, -1f, 0f, 1f, 0f, 0f, 0f,
            1f, 0f, -1f, 0f, 1f, 0f, 1f, 0f,
            1f, 0f, 1f, 0f, 1f, 0f, 1f, 1f,
            -1f, 0f, 1f, 0f, 1f, 0f, 0f, 1f,
        )
        val inds = shortArrayOf(0, 2, 1, 0, 3, 2)
        return MeshBuffer(verts, inds)
    }
}
