package com.example.render

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

class MeshBuffer(
    vertices: FloatArray, // interleaved: x, y, z, nx, ny, nz, u, v (8 floats)
    indices: ShortArray,
) {
    val indexCount: Int = indices.size
    private val vboId: Int
    private val iboId: Int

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

        val buffers = IntArray(2)
        GLES20.glGenBuffers(2, buffers, 0)
        vboId = buffers[0]
        iboId = buffers[1]

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, vertices.size * 4, vboBuf, GLES20.GL_STATIC_DRAW)

        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, iboId)
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, iboBuf, GLES20.GL_STATIC_DRAW)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    fun bind() {
        val stride = 8 * 4
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, iboId)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, stride, 0)
        GLES20.glEnableVertexAttribArray(1)
        GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, stride, 3 * 4)
        GLES20.glEnableVertexAttribArray(2)
        GLES20.glVertexAttribPointer(2, 2, GLES20.GL_FLOAT, false, stride, 6 * 4)
    }

    fun drawBound() {
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, 0)
    }

    fun draw() {
        bind()
        drawBound()
        unbind()
    }

    fun release() {
        GLES20.glDeleteBuffers(2, intArrayOf(vboId, iboId), 0)
    }

    companion object {
        fun unbind() {
            GLES20.glDisableVertexAttribArray(0)
            GLES20.glDisableVertexAttribArray(1)
            GLES20.glDisableVertexAttribArray(2)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        }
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
                inds.add(a); inds.add(d); inds.add(b)
                inds.add(d); inds.add(c); inds.add(b)
            }
        }
        return MeshBuffer(verts.toFloatArray(), inds.toShortArray())
    }

    /**
     * Sculpted muscular serpent body segment:
     * slightly wider flanks, flattened belly scute underside, and subtle dorsal ridge.
     */
    fun createBodyLinkMesh(stacks: Int = 12, slices: Int = 18): MeshBuffer {
        val rings = stacks + 1
        val ringVerts = slices + 1
        val pos = FloatArray(rings * ringVerts * 3)
        val uvs = FloatArray(rings * ringVerts * 2)
        val inds = ArrayList<Short>(stacks * slices * 6)

        for (i in 0..stacks) {
            val v = i.toFloat() / stacks
            val phi = v * PI.toFloat() // 0 = +Z nose of link, PI = -Z rear of link
            val z = cos(phi)
            val profile = sin(phi).toDouble().coerceAtLeast(0.0).pow(0.78).toFloat()
            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val theta = u * (PI * 2.0).toFloat()
                val cx = cos(theta)
                val cy = sin(theta)

                // Sculpted cross-section: muscular flanks, flat belly, dorsal crest
                val flankWidth = 1.06f - 0.10f * maxOf(0f, cy)
                var sx = cx * flankWidth * profile
                var sy = if (cy < 0f) cy * 0.74f * profile else cy * 0.96f * profile
                if (cy > 0.62f) {
                    val ridge = (cy - 0.62f) / 0.38f
                    sy += 0.11f * ridge * ridge * profile
                }

                val idx = i * ringVerts + j
                pos[idx * 3] = sx
                pos[idx * 3 + 1] = sy
                pos[idx * 3 + 2] = z
                uvs[idx * 2] = u
                uvs[idx * 2 + 1] = v
            }
        }

        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = (i * ringVerts + j).toShort()
                val b = ((i + 1) * ringVerts + j).toShort()
                val c = ((i + 1) * ringVerts + j + 1).toShort()
                val d = (i * ringVerts + j + 1).toShort()
                // Note: phi goes +Z -> -Z, theta goes +X -> +Y -> -X -> -Y (around Z)
                // Let's verify outward normal at i=stacks/2, j=0 (+X): b-a is -Z, d-a is +Y => (-Z)x(+Y) = -X,
                // so (a, d, b) gives (+Y)x(-Z) = (-X)? Wait: Y x (-Z) = -X! (-Z) x Y = +X!
                // Therefore (a, b, d) is outward (+X)!
                inds.add(a); inds.add(b); inds.add(d)
                inds.add(b); inds.add(c); inds.add(d)
            }
        }
        return buildMeshWithSmoothNormals(pos, uvs, inds.toShortArray())
    }

    /**
     * Sculpted 3D Viper/Cobra head pointing toward +Z:
     * tapered nose snout, flared angular cheek/jaw plates, supraorbital brow ridges, and smooth neck join.
     */
    fun createViperHeadMesh(): MeshBuffer {
        val stacks = 16
        val slices = 22
        val rings = stacks + 1
        val ringVerts = slices + 1
        val pos = FloatArray(rings * ringVerts * 3)
        val uvs = FloatArray(rings * ringVerts * 2)
        val inds = ArrayList<Short>(stacks * slices * 6)

        for (i in 0..stacks) {
            val v = i.toFloat() / stacks // 0 = snout tip (+Z), 1 = neck rear (-Z)
            val phi = v * PI.toFloat()
            val sinPhi = sin(phi).coerceAtLeast(0f)
            val z = cos(phi) * 1.24f

            // Arrowhead viper skull envelope: sharp snout -> orbital socket -> flared temporal cheeks -> neck pinch
            val snoutTaper = if (v < 0.38f) 0.50f + 0.50f * (v / 0.38f) else 1f
            val cheekFlare = 1f + 0.38f * kotlin.math.exp(-((v - 0.58f) * (v - 0.58f)) / 0.028f)
            val neckTaper = if (v > 0.74f) 1f - 0.28f * ((v - 0.74f) / 0.26f) else 1f
            val browBump = kotlin.math.exp(-((v - 0.38f) * (v - 0.38f)) / 0.014f)
            val socketIndent = kotlin.math.exp(-((v - 0.36f) * (v - 0.36f)) / 0.010f)

            val halfW = sinPhi * snoutTaper * cheekFlare * neckTaper * 1.10f
            val halfH = sinPhi * (0.74f + 0.16f * (1f - kotlin.math.abs(v - 0.52f)))

            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val theta = u * (PI * 2.0).toFloat()
                val cx = cos(theta)
                val cy = sin(theta)

                var x = cx * halfW
                var y = if (cy < 0f) cy * halfH * 0.64f else cy * halfH

                // Supraorbital brow shield + nestled eye socket recess
                if (cy > 0.18f && kotlin.math.abs(cx) > 0.34f) {
                    y += 0.20f * browBump * sinPhi * (cy - 0.18f)
                }
                if (cy in -0.05f..0.28f && kotlin.math.abs(cx) > 0.55f) {
                    x *= 1f - 0.10f * socketIndent
                }
                // Crisp dorsal nasal bridge toward snout
                if (cy > 0.45f && v < 0.42f && kotlin.math.abs(cx) < 0.45f) {
                    y += 0.07f * (1f - v / 0.42f) * sinPhi
                }
                if (cy < -0.22f) {
                    x *= 0.90f
                }

                val idx = i * ringVerts + j
                pos[idx * 3] = x
                pos[idx * 3 + 1] = y
                pos[idx * 3 + 2] = z
                uvs[idx * 2] = u
                uvs[idx * 2 + 1] = v
            }
        }

        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = (i * ringVerts + j).toShort()
                val b = ((i + 1) * ringVerts + j).toShort()
                val c = ((i + 1) * ringVerts + j + 1).toShort()
                val d = (i * ringVerts + j + 1).toShort()
                inds.add(a); inds.add(b); inds.add(d)
                inds.add(b); inds.add(c); inds.add(d)
            }
        }
        return buildMeshWithSmoothNormals(pos, uvs, inds.toShortArray())
    }

    /**
     * Sleek curved viper tail tip pointing toward -Z.
     */
    fun createTailTipMesh(): MeshBuffer {
        val stacks = 10
        val slices = 14
        val rings = stacks + 1
        val ringVerts = slices + 1
        val pos = FloatArray(rings * ringVerts * 3)
        val uvs = FloatArray(rings * ringVerts * 2)
        val inds = ArrayList<Short>(stacks * slices * 6)

        for (i in 0..stacks) {
            val v = i.toFloat() / stacks // 0 = front join (+Z), 1 = sharp tip (-Z)
            val z = 0.65f - v * 2.15f
            val r = (1f - v).toDouble().coerceAtLeast(0.02).pow(0.72).toFloat() * 0.95f
            val liftY = v * v * 0.22f
            for (j in 0..slices) {
                val u = j.toFloat() / slices
                val theta = u * (PI * 2.0).toFloat()
                val cx = cos(theta)
                val cy = sin(theta)
                val idx = i * ringVerts + j
                pos[idx * 3] = cx * r
                pos[idx * 3 + 1] = cy * r * 0.82f + liftY
                pos[idx * 3 + 2] = z
                uvs[idx * 2] = u
                uvs[idx * 2 + 1] = v
            }
        }

        for (i in 0 until stacks) {
            for (j in 0 until slices) {
                val a = (i * ringVerts + j).toShort()
                val b = ((i + 1) * ringVerts + j).toShort()
                val c = ((i + 1) * ringVerts + j + 1).toShort()
                val d = (i * ringVerts + j + 1).toShort()
                inds.add(a); inds.add(b); inds.add(d)
                inds.add(b); inds.add(c); inds.add(d)
            }
        }
        return buildMeshWithSmoothNormals(pos, uvs, inds.toShortArray())
    }

    /**
     * Low-poly Y-forked serpent tongue extending along +Z.
     */
    fun createForkedTongueMesh(): MeshBuffer {
        val verts = floatArrayOf(
            // Stem base (y=+0.03 top, y=-0.03 bottom)
            -0.06f, 0.025f, 0.0f, 0f, 1f, 0f, 0f, 0f,
            0.06f, 0.025f, 0.0f, 0f, 1f, 0f, 1f, 0f,
            // Split junction
            -0.045f, 0.025f, 0.56f, 0f, 1f, 0f, 0f, 0.6f,
            0.045f, 0.025f, 0.56f, 0f, 1f, 0f, 1f, 0.6f,
            // Left fork tip
            -0.20f, 0.04f, 0.96f, 0f, 1f, 0f, 0f, 1f,
            // Right fork tip
            0.20f, 0.04f, 0.96f, 0f, 1f, 0f, 1f, 1f,
            // Inner notch
            0.0f, 0.025f, 0.64f, 0f, 1f, 0f, 0.5f, 0.65f,
            // Underside thickness vertices
            -0.06f, -0.025f, 0.0f, 0f, -1f, 0f, 0f, 0f,
            0.06f, -0.025f, 0.0f, 0f, -1f, 0f, 1f, 0f,
            -0.045f, -0.025f, 0.56f, 0f, -1f, 0f, 0f, 0.6f,
            0.045f, -0.025f, 0.56f, 0f, -1f, 0f, 1f, 0.6f,
            -0.20f, -0.01f, 0.96f, 0f, -1f, 0f, 0f, 1f,
            0.20f, -0.01f, 0.96f, 0f, -1f, 0f, 1f, 1f,
            0.0f, -0.025f, 0.64f, 0f, -1f, 0f, 0.5f, 0.65f,
        )
        val inds = shortArrayOf(
            // Top face (CCW from +Y)
            0, 2, 1, 1, 2, 3,
            2, 4, 6,
            6, 5, 3,
            // Bottom face (CCW from -Y)
            7, 8, 9, 8, 10, 9,
            9, 13, 11,
            13, 10, 12,
        )
        return MeshBuffer(verts, inds)
    }

    private fun buildMeshWithSmoothNormals(
        pos: FloatArray,
        uvs: FloatArray,
        indices: ShortArray,
    ): MeshBuffer {
        val vertCount = pos.size / 3
        val norms = FloatArray(pos.size)
        for (k in indices.indices step 3) {
            val i0 = indices[k].toInt() and 0xFFFF
            val i1 = indices[k + 1].toInt() and 0xFFFF
            val i2 = indices[k + 2].toInt() and 0xFFFF

            val ax = pos[i0 * 3]; val ay = pos[i0 * 3 + 1]; val az = pos[i0 * 3 + 2]
            val bx = pos[i1 * 3] - ax; val by = pos[i1 * 3 + 1] - ay; val bz = pos[i1 * 3 + 2] - az
            val cx = pos[i2 * 3] - ax; val cy = pos[i2 * 3 + 1] - ay; val cz = pos[i2 * 3 + 2] - az

            val nx = by * cz - bz * cy
            val ny = bz * cx - bx * cz
            val nz = bx * cy - by * cx

            norms[i0 * 3] += nx; norms[i0 * 3 + 1] += ny; norms[i0 * 3 + 2] += nz
            norms[i1 * 3] += nx; norms[i1 * 3 + 1] += ny; norms[i1 * 3 + 2] += nz
            norms[i2 * 3] += nx; norms[i2 * 3 + 1] += ny; norms[i2 * 3 + 2] += nz
        }

        val interleaved = FloatArray(vertCount * 8)
        for (v in 0 until vertCount) {
            var nx = norms[v * 3]
            var ny = norms[v * 3 + 1]
            var nz = norms[v * 3 + 2]
            val len = kotlin.math.sqrt((nx * nx + ny * ny + nz * nz).toDouble()).toFloat()
            if (len > 0.0001f) {
                nx /= len; ny /= len; nz /= len
            } else {
                nx = 0f; ny = 1f; nz = 0f
            }
            val dst = v * 8
            interleaved[dst] = pos[v * 3]
            interleaved[dst + 1] = pos[v * 3 + 1]
            interleaved[dst + 2] = pos[v * 3 + 2]
            interleaved[dst + 3] = nx
            interleaved[dst + 4] = ny
            interleaved[dst + 5] = nz
            interleaved[dst + 6] = uvs[v * 2]
            interleaved[dst + 7] = uvs[v * 2 + 1]
        }
        return MeshBuffer(interleaved, indices)
    }

    fun createCylinder(segments: Int = 20, topRadius: Float = 1f, bottomRadius: Float = 1f): MeshBuffer {
        val verts = ArrayList<Float>()
        val inds = ArrayList<Short>()
        val halfH = 0.5f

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
                inds.add(a); inds.add(d); inds.add(b)
                inds.add(d); inds.add(c); inds.add(b)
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
                inds.add(a); inds.add(d); inds.add(b)
                inds.add(d); inds.add(c); inds.add(b)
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
