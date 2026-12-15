package com.example.render

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import com.example.engine.ArenaSimulation
import com.example.engine.Math3D
import com.example.model.ArenaTheme
import com.example.model.CosmeticCatalog
import com.example.model.FoodType
import com.example.model.GraphicsQuality
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

enum class RenderSceneMode {
    ARENA,
    SHOP_PREVIEW,
}

class ArenaGLRenderer(
    val simulation: ArenaSimulation,
) : GLSurfaceView.Renderer {

    @Volatile var sceneMode: RenderSceneMode = RenderSceneMode.ARENA
    @Volatile var quality: GraphicsQuality = GraphicsQuality.HIGH
    @Volatile var previewSkinId: String = "emerald_viper"
    @Volatile var previewEyeId: String = "classic_reptile"
    @Volatile var previewAccessoryId: String = "none"
    @Volatile var previewTrailId: String = "standard_spark"
    @Volatile var previewYawDeg: Float = 28f
    @Volatile var previewPitchDeg: Float = 18f

    private var meshProgram = 0
    private var floorProgram = 0
    private var shadowProgram = 0

    // Cached mesh program uniform locations
    private var mMvpLoc = -1
    private var mModelLoc = -1
    private var mCamPosLoc = -1
    private var mLightDirLoc = -1
    private var mLightColorLoc = -1
    private var mAmbientColorLoc = -1
    private var mColorPrimaryLoc = -1
    private var mColorSecondaryLoc = -1
    private var mColorBellyLoc = -1
    private var mMetallicLoc = -1
    private var mEmissiveLoc = -1
    private var mPatternTypeLoc = -1
    private var mTimeLoc = -1
    private var mSegmentPhaseLoc = -1
    private var mAlphaLoc = -1

    // Cached floor program uniform locations
    private var fMvpLoc = -1
    private var fModelLoc = -1
    private var fCamPosLoc = -1
    private var fLightDirLoc = -1
    private var fFloorPrimaryLoc = -1
    private var fFloorSecondaryLoc = -1
    private var fGridLineLoc = -1
    private var fBorderGlowLoc = -1
    private var fArenaRadiusLoc = -1
    private var fTimeLoc = -1
    private var fArenaTypeLoc = -1

    // Cached shadow program uniform locations
    private var sMvpLoc = -1
    private var sModelLoc = -1
    private var sAlphaLoc = -1

    private var builtQuality: GraphicsQuality? = null
    private var sphereMesh: MeshBuffer? = null
    private var bodyLinkMesh: MeshBuffer? = null
    private var viperHeadMesh: MeshBuffer? = null
    private var tailTipMesh: MeshBuffer? = null
    private var tongueMesh: MeshBuffer? = null
    private var cylinderMesh: MeshBuffer? = null
    private var coneMesh: MeshBuffer? = null
    private var torusMesh: MeshBuffer? = null
    private var bananaMesh: MeshBuffer? = null
    private var floorMesh: MeshBuffer? = null
    private var shadowMesh: MeshBuffer? = null

    private var boundMesh: MeshBuffer? = null

    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    // Pre-allocated scratch buffers to keep GL render loop allocation-free
    private val camTargetOut = FloatArray(5)
    private val particleRgb = FloatArray(3)
    private var cullCenterX = 0f
    private var cullCenterZ = 0f
    private var cullRadiusSq = 3600f

    private var viewportAspect = 1f
    private var boostZoomOffset = 0f
    @Volatile private var snapCameraNextFrame = true
    private var camX = 0f
    private var camY = 38f
    private var camZ = 24f
    private var lookX = 0f
    private var lookZ = 0f
    private var lastFrameNs = 0L
    private var smoothedDt = 1f / 60f
    private var previewTime = 0f

    fun requestCameraSnap() {
        snapCameraNextFrame = true
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        try {
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            GLES20.glEnable(GLES20.GL_CULL_FACE)
            GLES20.glCullFace(GLES20.GL_BACK)

            meshProgram = ShaderCompiler.buildProgram(ArenaShaders.MESH_VERTEX, ArenaShaders.MESH_FRAGMENT)
            floorProgram = ShaderCompiler.buildProgram(ArenaShaders.MESH_VERTEX, ArenaShaders.FLOOR_FRAGMENT)
            shadowProgram = ShaderCompiler.buildProgram(ArenaShaders.MESH_VERTEX, ArenaShaders.SHADOW_FRAGMENT)

            cacheUniformLocations()

            val targetQ = quality
            val stacks = targetQ.sphereStacks
            sphereMesh = MeshBuilder.createSphere(stacks = stacks, slices = stacks + 6)
            bodyLinkMesh = MeshBuilder.createBodyLinkMesh(stacks = stacks.coerceAtLeast(10), slices = stacks + 6)
            viperHeadMesh = MeshBuilder.createViperHeadMesh()
            tailTipMesh = MeshBuilder.createTailTipMesh()
            tongueMesh = MeshBuilder.createForkedTongueMesh()
            builtQuality = targetQ
            cylinderMesh = MeshBuilder.createCylinder(segments = 20, topRadius = 1f, bottomRadius = 1f)
            coneMesh = MeshBuilder.createCylinder(segments = 14, topRadius = 0.08f, bottomRadius = 1f)
            torusMesh = MeshBuilder.createTorus(majorSegments = 24, minorSegments = 10, majorR = 1f, minorR = 0.16f)
            bananaMesh = MeshBuilder.createBananaMesh()
            floorMesh = MeshBuilder.createFloorQuad(simulation.arenaRadius + 38f)
            shadowMesh = MeshBuilder.createShadowQuad()

            boundMesh = null
            lastFrameNs = System.nanoTime()
        } catch (t: Throwable) {
            Log.e("ArenaGLRenderer", "onSurfaceCreated error", t)
        }
    }

    private fun cacheUniformLocations() {
        mMvpLoc = GLES20.glGetUniformLocation(meshProgram, "uMVP")
        mModelLoc = GLES20.glGetUniformLocation(meshProgram, "uModel")
        mCamPosLoc = GLES20.glGetUniformLocation(meshProgram, "uCamPos")
        mLightDirLoc = GLES20.glGetUniformLocation(meshProgram, "uLightDir")
        mLightColorLoc = GLES20.glGetUniformLocation(meshProgram, "uLightColor")
        mAmbientColorLoc = GLES20.glGetUniformLocation(meshProgram, "uAmbientColor")
        mColorPrimaryLoc = GLES20.glGetUniformLocation(meshProgram, "uColorPrimary")
        mColorSecondaryLoc = GLES20.glGetUniformLocation(meshProgram, "uColorSecondary")
        mColorBellyLoc = GLES20.glGetUniformLocation(meshProgram, "uColorBelly")
        mMetallicLoc = GLES20.glGetUniformLocation(meshProgram, "uMetallic")
        mEmissiveLoc = GLES20.glGetUniformLocation(meshProgram, "uEmissive")
        mPatternTypeLoc = GLES20.glGetUniformLocation(meshProgram, "uPatternType")
        mTimeLoc = GLES20.glGetUniformLocation(meshProgram, "uTime")
        mSegmentPhaseLoc = GLES20.glGetUniformLocation(meshProgram, "uSegmentPhase")
        mAlphaLoc = GLES20.glGetUniformLocation(meshProgram, "uAlpha")

        fMvpLoc = GLES20.glGetUniformLocation(floorProgram, "uMVP")
        fModelLoc = GLES20.glGetUniformLocation(floorProgram, "uModel")
        fCamPosLoc = GLES20.glGetUniformLocation(floorProgram, "uCamPos")
        fLightDirLoc = GLES20.glGetUniformLocation(floorProgram, "uLightDir")
        fFloorPrimaryLoc = GLES20.glGetUniformLocation(floorProgram, "uFloorPrimary")
        fFloorSecondaryLoc = GLES20.glGetUniformLocation(floorProgram, "uFloorSecondary")
        fGridLineLoc = GLES20.glGetUniformLocation(floorProgram, "uGridLineColor")
        fBorderGlowLoc = GLES20.glGetUniformLocation(floorProgram, "uBorderGlowColor")
        fArenaRadiusLoc = GLES20.glGetUniformLocation(floorProgram, "uArenaRadius")
        fTimeLoc = GLES20.glGetUniformLocation(floorProgram, "uTime")
        fArenaTypeLoc = GLES20.glGetUniformLocation(floorProgram, "uArenaType")

        sMvpLoc = GLES20.glGetUniformLocation(shadowProgram, "uMVP")
        sModelLoc = GLES20.glGetUniformLocation(shadowProgram, "uModel")
        sAlphaLoc = GLES20.glGetUniformLocation(shadowProgram, "uAlpha")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, safeW, safeH)
        val aspect = safeW.toFloat() / safeH.toFloat()
        viewportAspect = aspect
        Matrix.perspectiveM(projMatrix, 0, 54f, aspect, 0.5f, 280f)
    }

    override fun onDrawFrame(gl: GL10?) {
        try {
            val activeQ = quality
            if (builtQuality != activeQ) {
                sphereMesh?.release()
                bodyLinkMesh?.release()
                val stacks = activeQ.sphereStacks
                sphereMesh = MeshBuilder.createSphere(stacks = stacks, slices = stacks + 6)
                bodyLinkMesh = MeshBuilder.createBodyLinkMesh(stacks = stacks.coerceAtLeast(10), slices = stacks + 6)
                builtQuality = activeQ
            }

            val now = System.nanoTime()
            val rawDt = ((now - lastFrameNs) / 1_000_000_000.0f).coerceIn(0.001f, 0.045f)
            lastFrameNs = now
            smoothedDt = Math3D.lerp(smoothedDt, rawDt, 0.40f)
            val dt = smoothedDt
            previewTime += dt

            boundMesh = null
            if (sceneMode == RenderSceneMode.SHOP_PREVIEW) {
                renderShopPreview()
            } else {
                simulation.step(dt)
                renderArena(dt, activeQ)
            }
            if (boundMesh != null) {
                MeshBuffer.unbind()
                boundMesh = null
            }
        } catch (t: Throwable) {
            Log.e("ArenaGLRenderer", "onDrawFrame error", t)
        }
    }

    private fun renderArena(dt: Float, activeQuality: GraphicsQuality) {
        val theme = simulation.arenaTheme
        GLES20.glClearColor(theme.bgClearRgb[0], theme.bgClearRgb[1], theme.bgClearRgb[2], 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        simulation.writeCameraTarget(camTargetOut)
        val targetX = camTargetOut[0]
        val targetZ = camTargetOut[1]
        val targetMass = camTargetOut[2]
        val isBoosting = camTargetOut[3] > 0.5f
        val targetAngle = camTargetOut[4]

        val aspectFactor = if (viewportAspect < 1f) (1f / viewportAspect).coerceIn(1f, 1.28f) else 1f

        if (simulation.isShowcaseMode) {
            val orbitAng = simulation.timeSec * 0.14f
            val desiredLookX = targetX * 0.5f
            val desiredLookZ = targetZ * 0.5f
            val orbitR = 27f * aspectFactor
            val desiredCamX = lookX + cos(orbitAng) * orbitR
            val desiredCamZ = lookZ + sin(orbitAng) * orbitR
            val desiredCamY = 25.5f * aspectFactor
            if (snapCameraNextFrame) {
                snapCameraNextFrame = false
                boostZoomOffset = 0f
                lookX = desiredLookX
                lookZ = desiredLookZ
                camX = lookX + cos(orbitAng) * orbitR
                camY = desiredCamY
                camZ = lookZ + sin(orbitAng) * orbitR
            } else {
                val lookAlpha = 1f - exp(-3.4f * dt)
                val camAlpha = 1f - exp(-4.0f * dt)
                lookX = Math3D.lerp(lookX, desiredLookX, lookAlpha)
                lookZ = Math3D.lerp(lookZ, desiredLookZ, lookAlpha)
                camX = Math3D.lerp(camX, desiredCamX, camAlpha)
                camY = Math3D.lerp(camY, desiredCamY, camAlpha)
                camZ = Math3D.lerp(camZ, desiredCamZ, camAlpha)
            }
            cullRadiusSq = 58f * 58f
        } else {
            val boostAlpha = 1f - exp(-5.8f * dt)
            boostZoomOffset = Math3D.lerp(boostZoomOffset, if (isBoosting) 4.6f else 0f, boostAlpha)
            val baseZoom = (33f + targetMass * 0.22f).coerceIn(33f, 54f)
            val zoom = (baseZoom + boostZoomOffset) * aspectFactor
            val leadDist = if (isBoosting) 2.2f else 1.15f
            val framedTargetX = targetX + cos(targetAngle) * leadDist
            val framedTargetZ = targetZ + sin(targetAngle) * leadDist
            if (snapCameraNextFrame) {
                snapCameraNextFrame = false
                boostZoomOffset = 0f
                val snapZoom = baseZoom * aspectFactor
                lookX = targetX
                lookZ = targetZ
                camX = targetX
                camY = snapZoom
                camZ = targetZ + snapZoom * 0.64f
            } else {
                val lookAlpha = 1f - exp(-11.0f * dt)
                val camAlpha = 1f - exp(-9.5f * dt)
                val zoomAlpha = 1f - exp(-5.2f * dt)
                lookX = Math3D.lerp(lookX, framedTargetX, lookAlpha)
                lookZ = Math3D.lerp(lookZ, framedTargetZ, lookAlpha)
                camX = Math3D.lerp(camX, lookX, camAlpha)
                camY = Math3D.lerp(camY, zoom, zoomAlpha)
                camZ = Math3D.lerp(camZ, lookZ + zoom * 0.64f, camAlpha)
            }
            val visR = zoom * 1.75f + 16f
            cullRadiusSq = visR * visR
        }
        cullCenterX = lookX
        cullCenterZ = lookZ

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, 0.4f, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        drawFloor(theme, simulation.arenaRadius, simulation.timeSec)

        synchronized(simulation) {
            if (activeQuality.shadowsEnabled) {
                drawShadows(activeQuality)
            }
            useMeshProgram(theme, simulation.timeSec)
            drawArenaEnvironmentProps(theme, simulation.arenaRadius, simulation.timeSec)
            drawFoods(simulation.timeSec)
            drawSnakes(simulation.timeSec, activeQuality)
            drawParticles(activeQuality)
        }
    }

    private fun isVisible(x: Float, z: Float, extraRadius: Float = 2f): Boolean {
        val dx = x - cullCenterX
        val dz = z - cullCenterZ
        val rSq = cullRadiusSq + extraRadius * extraRadius + 2f * extraRadius * 36f
        return dx * dx + dz * dz <= rSq
    }

    private fun renderShopPreview() {
        val theme = ArenaTheme.CLASSIC_DARK
        GLES20.glClearColor(0.03f, 0.05f, 0.09f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val yawRad = Math.toRadians(previewYawDeg.toDouble()).toFloat()
        val pitchRad = Math.toRadians(previewPitchDeg.coerceIn(8f, 65f).toDouble()).toFloat()
        val dist = 9.5f
        camX = cos(pitchRad) * sin(yawRad) * dist
        camY = sin(pitchRad) * dist + 1.2f
        camZ = cos(pitchRad) * cos(yawRad) * dist

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, 0f, 0.7f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        useMeshProgram(theme, previewTime)
        val skin = CosmeticCatalog.skinById(previewSkinId)
        // Studio spotlight stage floor disc + two-tier trophy pedestal
        drawMeshPart(
            mesh = cylinderMesh,
            tx = 0f, ty = -0.78f, tz = 0f,
            sx = 9.8f, sy = 0.14f, sz = 9.8f,
            primary = PEDESTAL_STAGE_RGB,
            secondary = skin.primaryRgb,
            belly = PEDESTAL_LOWER_RGB,
            metallic = 0.45f,
            emissive = 0.04f,
            patternType = 0,
        )
        drawMeshPart(
            mesh = cylinderMesh,
            tx = 0f, ty = -0.52f, tz = 0f,
            sx = 4.65f, sy = 0.36f, sz = 4.65f,
            primary = PEDESTAL_LOWER_RGB,
            secondary = skin.secondaryRgb,
            belly = PEDESTAL_BELLY_RGB,
            metallic = 0.78f,
            emissive = 0.06f,
            patternType = 0,
        )
        drawMeshPart(
            mesh = cylinderMesh,
            tx = 0f, ty = -0.20f, tz = 0f,
            sx = 4.05f, sy = 0.32f, sz = 4.05f,
            primary = PEDESTAL_BASE_RGB,
            secondary = skin.primaryRgb,
            belly = PEDESTAL_BELLY_RGB,
            metallic = 0.85f,
            emissive = 0.10f,
            patternType = 0,
        )
        drawMeshPart(
            mesh = torusMesh,
            tx = 0f, ty = -0.02f, tz = 0f,
            sx = 4.08f, sy = 0.22f, sz = 4.08f,
            primary = skin.primaryRgb,
            secondary = skin.secondaryRgb,
            belly = skin.bellyRgb,
            metallic = 0.65f,
            emissive = 0.72f,
            patternType = 0,
        )
        // Ambient studio stage motes orbiting background
        for (m in 0..7) {
            val ma = previewTime * 0.42f + m * (Math3D.TWO_PI / 8f)
            val mx = cos(ma) * 6.4f
            val mz = sin(ma) * 6.4f
            val my = 0.8f + sin(previewTime * 1.6f + m * 1.2f) * 0.65f
            drawMeshPart(
                mesh = sphereMesh,
                tx = mx, ty = my, tz = mz,
                sx = 0.10f, sy = 0.10f, sz = 0.10f,
                primary = skin.primaryRgb, secondary = skin.secondaryRgb, belly = skin.bellyRgb,
                metallic = 0.2f, emissive = 0.90f, patternType = 0,
            )
        }

        val count = 20
        val eye = CosmeticCatalog.eyeById(previewEyeId)
        val acc = CosmeticCatalog.accessoryById(previewAccessoryId)
        val trail = CosmeticCatalog.trailById(previewTrailId)

        var headX = 0f
        var headY = 0f
        var headZ = 0f
        var headAng = 0f
        var prevX = 0f
        var prevZ = 0f

        // Precompute S-curve spine points front-to-back so each link aims cleanly along the tangent
        val ptsX = FloatArray(count)
        val ptsZ = FloatArray(count)
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val phase = previewTime * 2.3f - i * 0.32f
            ptsX[i] = sin(phase) * (1.20f + t * 0.85f)
            ptsZ[i] = -1.95f + i * 0.23f - cos(phase * 0.5f) * 0.28f
        }

        val linkMesh = bodyLinkMesh ?: sphereMesh
        val headGeo = viperHeadMesh ?: linkMesh
        val tailGeo = tailTipMesh ?: linkMesh

        setMeshMaterial(
            primary = skin.primaryRgb,
            secondary = skin.secondaryRgb,
            belly = skin.bellyRgb,
            metallic = skin.metallic,
            emissive = skin.emissive,
            patternType = skin.patternType + 1,
        )

        for (i in count - 1 downTo 0) {
            val t = i.toFloat() / (count - 1)
            val x = ptsX[i]
            val z = ptsZ[i]
            val taper = if (t > 0.70f) 1f - ((t - 0.70f) / 0.30f) * 0.64f else 1f
            val rad = if (i == 0) 0.78f else 0.65f * taper
            val y = rad * 0.80f + sin(previewTime * 3.0f - i * 0.38f) * 0.04f

            val segAng = if (i == 0) {
                Math3D.directionToAngle(ptsX[0] - ptsX[1], ptsZ[0] - ptsZ[1])
            } else {
                Math3D.directionToAngle(ptsX[i - 1] - x, ptsZ[i - 1] - z)
            }
            if (i == 0) {
                headX = x
                headY = y
                headZ = z
                headAng = segAng
            }
            if (i == count - 1) {
                prevX = x
                prevZ = z
            }

            val segMesh = when {
                i == 0 -> headGeo
                i == count - 1 -> tailGeo
                else -> linkMesh
            }
            if (segMesh != null) {
                drawMeshTransformOnly(
                    mesh = segMesh,
                    tx = x, ty = y, tz = z,
                    rotYDeg = Math3D.angleRadToYawDeg(segAng),
                    sx = rad,
                    sy = rad * (if (i == 0) 0.92f else 0.90f),
                    sz = rad * (if (i == 0) 1.08f else 1.24f),
                    segPhase = i * 0.55f,
                )
            }
        }

        drawSnakeHeadDetails(
            headX = headX,
            headY = headY,
            headZ = headZ,
            headAngle = headAng,
            headRadius = 0.78f,
            eye = eye,
            acc = acc,
            timeSec = previewTime,
            isBoosting = false,
            animOffset = 0.4f,
        )

        repeat(5) { k ->
            val drift = (previewTime * 1.8f + k * 0.20f) % 1f
            drawMeshPart(
                mesh = sphereMesh,
                tx = prevX + sin(k * 2.1f + previewTime * 3f) * 0.32f,
                ty = 0.28f + drift * 0.65f,
                tz = prevZ + drift * 1.35f,
                sx = 0.22f * (1f - drift), sy = 0.22f * (1f - drift), sz = 0.22f * (1f - drift),
                primary = trail.rgb, secondary = trail.rgb, belly = trail.rgb,
                metallic = 0.2f, emissive = 0.95f, patternType = 0,
            )
        }
    }

    private fun drawFloor(theme: ArenaTheme, radius: Float, timeSec: Float) {
        if (floorProgram == 0) return
        GLES20.glUseProgram(floorProgram)
        Math3D.setModelMatrix(modelMatrix, 0f, 0f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glUniformMatrix4fv(fMvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(fModelLoc, 1, false, modelMatrix, 0)
        GLES20.glUniform3f(fCamPosLoc, camX, camY, camZ)
        GLES20.glUniform3f(fLightDirLoc, 0.45f, 0.85f, 0.35f)
        GLES20.glUniform3fv(fFloorPrimaryLoc, 1, theme.floorPrimaryRgb, 0)
        GLES20.glUniform3fv(fFloorSecondaryLoc, 1, theme.floorSecondaryRgb, 0)
        GLES20.glUniform3fv(fGridLineLoc, 1, theme.gridLineRgb, 0)
        GLES20.glUniform3fv(fBorderGlowLoc, 1, theme.borderGlowRgb, 0)
        GLES20.glUniform1f(fArenaRadiusLoc, radius)
        GLES20.glUniform1f(fTimeLoc, timeSec)
        GLES20.glUniform1i(fArenaTypeLoc, theme.ordinal)

        val fm = floorMesh ?: return
        fm.bind()
        boundMesh = fm
        fm.drawBound()
    }

    private fun drawArenaEnvironmentProps(theme: ArenaTheme, radius: Float, timeSec: Float) {
        // Primary boundary curb ring + elevated glowing plasma barrier halo
        drawMeshPart(
            mesh = torusMesh,
            tx = 0f, ty = 0.55f, tz = 0f,
            sx = radius, sy = 2.6f, sz = radius,
            primary = theme.borderGlowRgb,
            secondary = theme.gridLineRgb,
            belly = theme.borderGlowRgb,
            metallic = 0.5f,
            emissive = 0.65f,
            patternType = 0,
        )
        drawMeshPart(
            mesh = torusMesh,
            tx = 0f, ty = 1.68f + sin(timeSec * 2.4f) * 0.12f, tz = 0f,
            sx = radius + 0.35f, sy = 0.95f, sz = radius + 0.35f,
            primary = theme.gridLineRgb,
            secondary = theme.borderGlowRgb,
            belly = theme.gridLineRgb,
            metallic = 0.3f,
            emissive = 0.82f,
            patternType = 0,
        )

        val propCount = 16
        for (i in 0 until propCount) {
            val ang = (i.toFloat() / propCount) * Math3D.TWO_PI
            val px = cos(ang) * (radius + 2.6f)
            val pz = sin(ang) * (radius + 2.6f)
            if (!isVisible(px, pz, 6f)) continue
            val angDeg = -Math.toDegrees(ang.toDouble()).toFloat()

            when (theme) {
                ArenaTheme.JUNGLE -> {
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = px, ty = 1.6f, tz = pz,
                        sx = 1.15f, sy = 3.2f, sz = 1.15f,
                        primary = JUNGLE_STONE_A, secondary = JUNGLE_STONE_B, belly = JUNGLE_STONE_C,
                        metallic = 0.1f, emissive = 0.02f, patternType = 0,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = px, ty = 3.7f, tz = pz,
                        sx = 2.2f, sy = 1.6f, sz = 2.2f,
                        primary = JUNGLE_LEAF_A, secondary = JUNGLE_LEAF_B, belly = JUNGLE_LEAF_C,
                        metallic = 0.05f, emissive = 0.06f, patternType = 1,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = px + cos(ang + 0.5f) * 0.8f, ty = 4.6f, tz = pz + sin(ang + 0.5f) * 0.8f,
                        sx = 1.25f, sy = 1.0f, sz = 1.25f,
                        primary = JUNGLE_LEAF_B, secondary = JUNGLE_LEAF_A, belly = JUNGLE_LEAF_C,
                        metallic = 0.05f, emissive = 0.08f, patternType = 1,
                    )
                }
                ArenaTheme.SPACE -> {
                    val hoverY = 2.5f + sin(timeSec * 1.8f + i) * 0.65f
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = px, ty = hoverY, tz = pz,
                        rotYDeg = timeSec * 25f + i * 20f,
                        sx = 1.25f, sy = 3.4f, sz = 1.25f,
                        primary = SPACE_CRYS_A, secondary = SPACE_CRYS_B, belly = SPACE_CRYS_C,
                        metallic = 0.7f, emissive = 0.62f, patternType = 4,
                    )
                    drawMeshPart(
                        mesh = torusMesh,
                        tx = px, ty = hoverY + 0.4f, tz = pz,
                        rotYDeg = timeSec * -35f + i * 15f, rotXDeg = 28f,
                        sx = 1.75f, sy = 0.85f, sz = 1.75f,
                        primary = SPACE_CRYS_B, secondary = SPACE_CRYS_A, belly = SPACE_CRYS_C,
                        metallic = 0.5f, emissive = 0.80f, patternType = 0,
                    )
                }
                ArenaTheme.GOLDEN -> {
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = px, ty = 2.4f, tz = pz,
                        sx = 1.05f, sy = 4.8f, sz = 1.05f,
                        primary = GOLD_PIL_A, secondary = GOLD_PIL_B, belly = GOLD_PIL_C,
                        metallic = 0.92f, emissive = 0.16f, patternType = 0,
                    )
                    drawMeshPart(
                        mesh = torusMesh,
                        tx = px, ty = 4.85f, tz = pz,
                        sx = 1.25f, sy = 0.90f, sz = 1.25f,
                        primary = GOLD_ORB_A, secondary = GOLD_PIL_A, belly = GOLD_ORB_C,
                        metallic = 0.95f, emissive = 0.35f, patternType = 0,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = px, ty = 5.45f, tz = pz,
                        sx = 0.88f, sy = 0.88f, sz = 0.88f,
                        primary = GOLD_ORB_A, secondary = GOLD_ORB_B, belly = GOLD_ORB_C,
                        metallic = 0.95f, emissive = 0.48f, patternType = 0,
                    )
                }
                else -> {
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = px, ty = 2.1f, tz = pz,
                        rotYDeg = angDeg,
                        sx = 0.80f, sy = 4.2f, sz = 0.80f,
                        primary = PYLON_BASE_A, secondary = theme.borderGlowRgb, belly = PYLON_BASE_B,
                        metallic = 0.78f, emissive = 0.14f, patternType = 0,
                    )
                    drawMeshPart(
                        mesh = torusMesh,
                        tx = px, ty = 3.55f, tz = pz,
                        sx = 1.05f, sy = 0.70f, sz = 1.05f,
                        primary = theme.gridLineRgb, secondary = theme.borderGlowRgb, belly = theme.gridLineRgb,
                        metallic = 0.55f, emissive = 0.72f, patternType = 0,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = px, ty = 4.55f, tz = pz,
                        sx = 0.66f, sy = 0.66f, sz = 0.66f,
                        primary = theme.borderGlowRgb, secondary = theme.gridLineRgb, belly = theme.borderGlowRgb,
                        metallic = 0.4f, emissive = 0.92f, patternType = 0,
                    )
                }
            }
        }

        // Orbiting outer sky / atmosphere motes for parallax depth while steering
        val skyCount = if (quality == GraphicsQuality.LOW) 0 else 16
        for (i in 0 until skyCount) {
            val driftAng = (i.toFloat() / skyCount) * Math3D.TWO_PI + timeSec * (if (i % 2 == 0) 0.045f else -0.032f)
            val dist = radius + 6.5f + (i % 3) * 4.5f
            val sx = cos(driftAng) * dist
            val sz = sin(driftAng) * dist
            if (!isVisible(sx, sz, 2f)) continue
            val sy = 2.4f + (i % 4) * 1.1f + sin(timeSec * 1.7f + i * 1.3f) * 0.55f
            val orbSize = if (i % 2 == 0) 0.24f else 0.16f
            drawMeshPart(
                mesh = sphereMesh,
                tx = sx, ty = sy, tz = sz,
                sx = orbSize, sy = orbSize, sz = orbSize,
                primary = theme.gridLineRgb,
                secondary = theme.borderGlowRgb,
                belly = theme.lightRgb,
                metallic = 0.2f,
                emissive = 0.95f,
                patternType = 0,
            )
        }
    }

    private fun drawShadows(activeQuality: GraphicsQuality) {
        val sm = shadowMesh ?: return
        if (shadowProgram == 0) return
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(shadowProgram)
        sm.bind()
        boundMesh = sm

        GLES20.glUniform1f(sAlphaLoc, 0.34f)
        for (sIdx in simulation.snakes.indices) {
            val snake = simulation.snakes[sIdx]
            if (!snake.alive) continue
            if (!isVisible(snake.boundsCenterX, snake.boundsCenterZ, snake.boundsRadius)) continue
            val segs = snake.segments
            val step = if (activeQuality == GraphicsQuality.MEDIUM && segs.size > 24) 2 else if (segs.size > 40) 2 else 1
            var i = 0
            while (i < segs.size) {
                val seg = segs[i]
                val s = seg.radius * 1.18f
                Math3D.setModelMatrix(modelMatrix, seg.x + 0.18f, 0.03f, seg.z + 0.18f, sx = s, sy = 1f, sz = s)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(sMvpLoc, 1, false, mvpMatrix, 0)
                GLES20.glUniformMatrix4fv(sModelLoc, 1, false, modelMatrix, 0)
                sm.drawBound()
                i += step
            }
        }

        GLES20.glUniform1f(sAlphaLoc, 0.28f)
        for (food in simulation.foods) {
            if (!isVisible(food.x, food.z, 1.5f)) continue
            val s = food.type.radius * 1.15f
            Math3D.setModelMatrix(modelMatrix, food.x + 0.12f, 0.025f, food.z + 0.12f, sx = s, sy = 1f, sz = s)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(sMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniformMatrix4fv(sModelLoc, 1, false, modelMatrix, 0)
            sm.drawBound()
        }

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun drawFoods(timeSec: Float) {
        for (food in simulation.foods) {
            if (!isVisible(food.x, food.z, 2f)) continue
            val scaleFactor = if (food.eatenBySnakeId >= 0) (1f - food.eatProgress).coerceAtLeast(0.1f) else 1f
            val r = food.type.radius * scaleFactor
            val bob = sin(timeSec * 3.2f + food.bobPhase) * 0.14f
            val y = r + 0.25f + bob
            val spinDeg = (timeSec * 90f + food.bobPhase * 57f) % 360f
            val col1 = food.customRgb ?: food.type.primaryRgb
            val col2 = food.type.secondaryRgb

            when (food.type) {
                FoodType.APPLE -> {
                    drawMeshPart(sphereMesh, food.x, y, food.z, rotYDeg = spinDeg, sx = r, sy = r * 0.92f, sz = r,
                        primary = col1, secondary = col1, belly = col1, metallic = 0.35f, emissive = 0.12f)
                    drawMeshPart(cylinderMesh, food.x, y + r * 0.95f, food.z, sx = r * 0.14f, sy = r * 0.45f, sz = r * 0.14f,
                        primary = STEM_BROWN, secondary = col2, belly = col2, metallic = 0.1f, emissive = 0f)
                    drawMeshPart(sphereMesh, food.x + r * 0.24f, y + r * 0.95f, food.z, sx = r * 0.26f, sy = r * 0.10f, sz = r * 0.15f,
                        primary = col2, secondary = col2, belly = col2, metallic = 0.1f, emissive = 0.08f)
                }
                FoodType.BANANA -> {
                    drawMeshPart(bananaMesh, food.x, y + 0.05f, food.z, rotYDeg = spinDeg, sx = r * 1.15f, sy = r * 1.15f, sz = r * 1.15f,
                        primary = col1, secondary = col2, belly = col1, metallic = 0.22f, emissive = 0.12f)
                }
                FoodType.STRAWBERRY -> {
                    drawMeshPart(coneMesh, food.x, y, food.z, rotYDeg = spinDeg, rotXDeg = 180f, sx = r * 0.85f, sy = r * 1.35f, sz = r * 0.85f,
                        primary = col1, secondary = col1, belly = col1, metallic = 0.25f, emissive = 0.14f)
                    drawMeshPart(sphereMesh, food.x, y + r * 0.65f, food.z, sx = r * 0.45f, sy = r * 0.15f, sz = r * 0.45f,
                        primary = col2, secondary = col2, belly = col2, metallic = 0.1f, emissive = 0.08f)
                }
                FoodType.ORANGE -> {
                    drawMeshPart(sphereMesh, food.x, y, food.z, rotYDeg = spinDeg, sx = r, sy = r * 0.96f, sz = r,
                        primary = col1, secondary = col1, belly = col1, metallic = 0.2f, emissive = 0.12f)
                    drawMeshPart(sphereMesh, food.x + r * 0.18f, y + r * 0.92f, food.z, sx = r * 0.22f, sy = r * 0.10f, sz = r * 0.14f,
                        primary = col2, secondary = col2, belly = col2, metallic = 0.1f, emissive = 0.06f)
                }
                FoodType.GRAPES -> {
                    for (idx in 0..2) {
                        drawMeshPart(
                            sphereMesh,
                            food.x + GRAPE_OFFSETS[idx] * r,
                            y + (if (idx == 2) 0.25f else -0.05f) * r,
                            food.z + (idx - 1) * 0.2f * r,
                            sx = r * 0.56f, sy = r * 0.56f, sz = r * 0.56f,
                            primary = col1, secondary = col1, belly = col1, metallic = 0.35f, emissive = 0.14f,
                        )
                    }
                    drawMeshPart(cylinderMesh, food.x, y + r * 0.72f, food.z, sx = r * 0.12f, sy = r * 0.35f, sz = r * 0.12f,
                        primary = col2, secondary = col2, belly = col2, metallic = 0.1f, emissive = 0.06f)
                }
                FoodType.GOLDEN_FRUIT -> {
                    drawMeshPart(sphereMesh, food.x, y + 0.15f, food.z, rotYDeg = spinDeg, sx = r * 1.05f, sy = r * 1.05f, sz = r * 1.05f,
                        primary = col1, secondary = col2, belly = col1, metallic = 0.96f, emissive = 0.45f)
                    drawMeshPart(torusMesh, food.x, y + 0.15f, food.z, rotYDeg = spinDeg * 1.4f, rotXDeg = 55f,
                        sx = r * 1.35f, sy = r * 1.35f, sz = r * 1.35f,
                        primary = col2, secondary = col1, belly = col2, metallic = 0.9f, emissive = 0.65f)
                }
                FoodType.GOLD_COIN -> {
                    drawMeshPart(cylinderMesh, food.x, y + 0.12f, food.z, rotYDeg = spinDeg * 1.5f, rotXDeg = 90f,
                        sx = r * 1.05f, sy = r * 0.30f, sz = r * 1.05f,
                        primary = col1, secondary = col2, belly = col1, metallic = 0.96f, emissive = 0.38f)
                }
                FoodType.ENERGY_ORB, FoodType.SNAKE_DROP -> {
                    val pulse = 1f + 0.12f * sin(timeSec * 6f + food.bobPhase)
                    drawMeshPart(sphereMesh, food.x, y, food.z, sx = r * pulse, sy = r * pulse, sz = r * pulse,
                        primary = col1, secondary = col2, belly = col1, metallic = 0.45f, emissive = 0.78f)
                }
            }
        }
    }

    private fun drawSnakes(timeSec: Float, activeQuality: GraphicsQuality) {
        val linkMesh = bodyLinkMesh ?: sphereMesh
        val headGeo = viperHeadMesh ?: linkMesh
        val tailGeo = tailTipMesh ?: linkMesh
        for (sIdx in simulation.snakes.indices) {
            val snake = simulation.snakes[sIdx]
            if (!snake.alive) continue
            if (!isVisible(snake.boundsCenterX, snake.boundsCenterZ, snake.boundsRadius)) continue
            val skin = CosmeticCatalog.skinById(snake.skinId)
            val eye = CosmeticCatalog.eyeById(snake.eyeId)
            val acc = CosmeticCatalog.accessoryById(snake.accessoryId)
            val boostGlow = if (snake.boosting) 0.38f else 0f
            val invulnBlink = if (snake.invulnTimer > 0f && ((timeSec * 12f).toInt() % 2 == 0)) 0.35f else 0f

            val segs = snake.segments
            if (linkMesh != null && meshProgram != 0 && segs.isNotEmpty()) {
                setMeshMaterial(
                    primary = skin.primaryRgb,
                    secondary = skin.secondaryRgb,
                    belly = skin.bellyRgb,
                    metallic = skin.metallic,
                    emissive = skin.emissive + boostGlow + invulnBlink,
                    patternType = skin.patternType + 1,
                )
                val skipTailAfter = when (activeQuality) {
                    GraphicsQuality.LOW -> if (segs.size > 48) 12 else Int.MAX_VALUE
                    GraphicsQuality.MEDIUM -> if (segs.size > 90) 24 else Int.MAX_VALUE
                    GraphicsQuality.HIGH -> Int.MAX_VALUE
                }
                val lastIdx = segs.size - 1
                var i = lastIdx
                while (i >= 0) {
                    val seg = segs[i]
                    if (isVisible(seg.x, seg.z, seg.radius * 2f)) {
                        val isHead = i == 0
                        val isTail = i == lastIdx && lastIdx >= 2
                        val growScale = if (i <= 2) 1f + snake.growPulse * 0.14f else 1f
                        val lodRadiusBoost = if (!isTail && i > skipTailAfter) 1.14f else 1f
                        val r = seg.radius * (if (isHead) 1.18f else 1f) * growScale * lodRadiusBoost
                        val breathWave = if (isHead) {
                            if (snake.boosting) 0.06f else 0f
                        } else {
                            sin(timeSec * 5.2f - i * 0.52f) * r * 0.045f
                        }
                        val y = r * 0.78f + breathWave
                        val bankWeight = if (i <= 4) (1f - i * 0.18f) else 0.20f
                        val rollDeg = snake.bankAngleDeg * bankWeight
                        val pitchDeg = if (isHead && snake.boosting) -5.5f else 0f
                        val segMesh = when {
                            isHead && headGeo != null -> headGeo
                            isTail && tailGeo != null -> tailGeo
                            else -> linkMesh
                        }
                        drawMeshTransformOnly(
                            mesh = segMesh,
                            tx = seg.x, ty = y, tz = seg.z,
                            rotYDeg = Math3D.angleRadToYawDeg(seg.angle),
                            rotXDeg = pitchDeg,
                            rotZDeg = rollDeg,
                            sx = r,
                            sy = r * (if (isHead) 0.92f else 0.90f),
                            sz = r * (if (isHead) 1.14f else if (isTail) 1.12f else 1.28f),
                            segPhase = i * 0.55f,
                        )
                    }
                    i -= if (i > skipTailAfter + 1) 2 else 1
                }
            }

            if (segs.isNotEmpty()) {
                val head = segs[0]
                if (isVisible(head.x, head.z, 3f)) {
                    val hr = head.radius * 1.18f
                    drawSnakeHeadDetails(
                        headX = head.x,
                        headY = hr * 0.78f + (if (snake.boosting) 0.06f else 0f),
                        headZ = head.z,
                        headAngle = snake.angle,
                        headRadius = hr,
                        eye = eye,
                        acc = acc,
                        timeSec = timeSec,
                        isBoosting = snake.boosting,
                        animOffset = snake.id * 0.9f,
                    )
                }
            }
        }
    }

    private fun drawSnakeHeadDetails(
        headX: Float,
        headY: Float,
        headZ: Float,
        headAngle: Float,
        headRadius: Float,
        eye: com.example.model.EyeStyle,
        acc: com.example.model.HeadAccessory,
        timeSec: Float,
        isBoosting: Boolean,
        animOffset: Float,
    ) {
        val fwdX = cos(headAngle)
        val fwdZ = sin(headAngle)
        val rightX = -fwdZ
        val rightZ = fwdX
        val yawDeg = Math3D.angleRadToYawDeg(headAngle)

        // Expressive angled reptile eyes nestled under brow shields + slit pupil + specular catchlight + tiny fangs
        for (side in EYE_SIDES) {
            val ex = headX + fwdX * headRadius * 0.36f + rightX * side * headRadius * 0.55f
            val ez = headZ + fwdZ * headRadius * 0.36f + rightZ * side * headRadius * 0.55f
            val ey = headY + headRadius * 0.32f
            val er = headRadius * 0.26f
            drawMeshPart(
                mesh = sphereMesh, tx = ex, ty = ey, tz = ez,
                rotYDeg = yawDeg + side * -15f,
                sx = er * 0.85f, sy = er * 0.96f, sz = er * 1.12f,
                primary = eye.scleraRgb, secondary = eye.scleraRgb, belly = eye.scleraRgb,
                metallic = 0.35f, emissive = 0.24f,
            )
            // Colored iris ring
            val px = ex + fwdX * er * 0.42f + rightX * side * er * 0.14f
            val pz = ez + fwdZ * er * 0.42f + rightZ * side * er * 0.14f
            val pr = er * 0.68f
            drawMeshPart(
                mesh = sphereMesh, tx = px, ty = ey + er * 0.04f, tz = pz,
                rotYDeg = yawDeg + side * -15f,
                sx = pr * 0.72f, sy = pr * 0.92f, sz = pr * 0.90f,
                primary = eye.irisRgb, secondary = eye.irisRgb, belly = eye.irisRgb,
                metallic = 0.20f, emissive = eye.glowStrength,
            )
            // Reptilian slit pupil + crisp catchlight
            drawMeshPart(
                mesh = sphereMesh,
                tx = px + fwdX * pr * 0.42f,
                ty = ey + er * 0.04f,
                tz = pz + fwdZ * pr * 0.42f,
                rotYDeg = yawDeg + side * -15f,
                sx = pr * 0.28f, sy = pr * 0.66f, sz = pr * 0.42f,
                primary = PUPIL_BLACK_RGB, secondary = PUPIL_BLACK_RGB, belly = PUPIL_BLACK_RGB,
                metallic = 0.9f, emissive = 0f,
            )
            drawMeshPart(
                mesh = sphereMesh,
                tx = px + fwdX * pr * 0.52f + rightX * side * pr * 0.18f,
                ty = ey + er * 0.34f,
                tz = pz + fwdZ * pr * 0.52f + rightZ * side * pr * 0.18f,
                sx = pr * 0.20f, sy = pr * 0.20f, sz = pr * 0.20f,
                primary = EYE_CATCHLIGHT_RGB, secondary = EYE_CATCHLIGHT_RGB, belly = EYE_CATCHLIGHT_RGB,
                metallic = 0.1f, emissive = 0.95f,
            )

            // Subtle dark snout nostrils
            drawMeshPart(
                mesh = sphereMesh,
                tx = headX + fwdX * headRadius * 1.06f + rightX * side * headRadius * 0.15f,
                ty = headY + headRadius * 0.16f,
                tz = headZ + fwdZ * headRadius * 1.06f + rightZ * side * headRadius * 0.15f,
                sx = headRadius * 0.055f, sy = headRadius * 0.042f, sz = headRadius * 0.075f,
                primary = PUPIL_BLACK_RGB, secondary = PUPIL_BLACK_RGB, belly = PUPIL_BLACK_RGB,
                metallic = 0.1f, emissive = 0f,
            )

            // Twin pearly viper fangs tucked under front lip
            drawMeshPart(
                mesh = coneMesh,
                tx = headX + fwdX * headRadius * 0.92f + rightX * side * headRadius * 0.24f,
                ty = headY - headRadius * 0.22f,
                tz = headZ + fwdZ * headRadius * 0.92f + rightZ * side * headRadius * 0.24f,
                rotYDeg = yawDeg,
                rotXDeg = 165f,
                sx = headRadius * 0.055f, sy = headRadius * 0.18f, sz = headRadius * 0.055f,
                primary = EYE_CATCHLIGHT_RGB, secondary = EYE_CATCHLIGHT_RGB, belly = EYE_CATCHLIGHT_RGB,
                metallic = 0.65f, emissive = 0.18f,
            )
        }

        // Flickering forked serpent tongue (periodic darts, faster while boosting)
        val tonguePeriod = if (isBoosting) 1.15f else 2.55f
        val tongueCycle = ((timeSec + animOffset) % tonguePeriod) / tonguePeriod
        if (tongueCycle < 0.32f && tongueMesh != null) {
            val ext = sin((tongueCycle / 0.32f) * PI.toFloat())
            val flicker = sin(timeSec * 36f) * 9f
            drawMeshPart(
                mesh = tongueMesh,
                tx = headX + fwdX * (headRadius * 1.08f),
                ty = headY - headRadius * 0.12f,
                tz = headZ + fwdZ * (headRadius * 1.08f),
                rotYDeg = yawDeg,
                rotXDeg = flicker,
                sx = headRadius * 0.58f,
                sy = headRadius * 0.58f,
                sz = headRadius * (0.15f + 0.78f * ext),
                primary = TONGUE_CRIMSON_RGB,
                secondary = TONGUE_TIP_RGB,
                belly = TONGUE_CRIMSON_RGB,
                metallic = 0.15f,
                emissive = 0.55f,
            )
        }

        when (acc.id) {
            "royal_crown" -> {
                val cy = headY + headRadius * 0.78f
                val cx = headX - fwdX * headRadius * 0.10f
                val cz = headZ - fwdZ * headRadius * 0.10f
                drawMeshPart(
                    mesh = cylinderMesh, tx = cx, ty = cy, tz = cz, rotYDeg = yawDeg,
                    sx = headRadius * 0.56f, sy = headRadius * 0.32f, sz = headRadius * 0.56f,
                    primary = acc.rgb, secondary = acc.rgb, belly = acc.rgb,
                    metallic = 0.96f, emissive = 0.28f,
                )
                for (k in 0..3) {
                    val a = headAngle + k * (PI.toFloat() * 0.5f)
                    val px = cx + cos(a) * headRadius * 0.40f
                    val pz = cz + sin(a) * headRadius * 0.40f
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = px, ty = cy + headRadius * 0.30f, tz = pz,
                        sx = headRadius * 0.13f, sy = headRadius * 0.36f, sz = headRadius * 0.13f,
                        primary = acc.rgb, secondary = acc.rgb, belly = acc.rgb,
                        metallic = 0.96f, emissive = 0.35f,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = px, ty = cy + headRadius * 0.48f, tz = pz,
                        sx = headRadius * 0.08f, sy = headRadius * 0.08f, sz = headRadius * 0.08f,
                        primary = CROWN_JEWEL_RGB, secondary = CROWN_JEWEL_RGB, belly = CROWN_JEWEL_RGB,
                        metallic = 0.4f, emissive = 0.85f,
                    )
                }
            }
            "cyber_horns" -> {
                for (side in EYE_SIDES) {
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * headRadius * 0.20f + rightX * side * headRadius * 0.46f,
                        ty = headY + headRadius * 0.82f,
                        tz = headZ - fwdZ * headRadius * 0.20f + rightZ * side * headRadius * 0.46f,
                        rotYDeg = yawDeg,
                        rotXDeg = -22f,
                        rotZDeg = side * -28f,
                        sx = headRadius * 0.17f, sy = headRadius * 0.90f, sz = headRadius * 0.17f,
                        primary = acc.rgb, secondary = acc.rgb, belly = acc.rgb,
                        metallic = 0.85f, emissive = 0.70f,
                    )
                }
            }
            "halo_ring" -> {
                val bob = sin(timeSec * 3.4f + animOffset) * headRadius * 0.08f
                drawMeshPart(
                    mesh = torusMesh,
                    tx = headX, ty = headY + headRadius * 1.30f + bob, tz = headZ,
                    rotYDeg = timeSec * 45f,
                    sx = headRadius * 0.66f, sy = headRadius * 0.66f, sz = headRadius * 0.66f,
                    primary = acc.rgb, secondary = acc.rgb, belly = acc.rgb,
                    metallic = 0.85f, emissive = 0.88f,
                )
            }
            "battle_crest" -> {
                for (k in 0..3) {
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX + fwdX * (0.15f - k * headRadius * 0.34f),
                        ty = headY + headRadius * (0.86f - k * 0.07f),
                        tz = headZ + fwdZ * (0.15f - k * headRadius * 0.34f),
                        rotYDeg = yawDeg,
                        rotXDeg = -30f,
                        sx = headRadius * (0.14f - k * 0.015f),
                        sy = headRadius * (0.62f - k * 0.07f),
                        sz = headRadius * 0.26f,
                        primary = acc.rgb, secondary = acc.rgb, belly = acc.rgb,
                        metallic = 0.72f, emissive = 0.50f,
                    )
                }
            }
        }
    }

    private fun drawParticles(activeQuality: GraphicsQuality) {
        if (simulation.particles.isEmpty()) return
        val maxP = activeQuality.maxParticles
        var drawn = 0
        for (i in simulation.particles.indices) {
            if (drawn >= maxP) break
            val p = simulation.particles[i]
            if (!isVisible(p.x, p.z, 1.5f)) continue
            val frac = (p.life / p.maxLife).coerceIn(0f, 1f)
            val s = p.size * frac
            particleRgb[0] = p.r
            particleRgb[1] = p.g
            particleRgb[2] = p.b
            drawMeshPart(
                mesh = sphereMesh,
                tx = p.x, ty = p.y, tz = p.z,
                sx = s, sy = s, sz = s,
                primary = particleRgb, secondary = particleRgb, belly = particleRgb,
                metallic = 0.1f, emissive = 0.95f,
            )
            drawn++
        }
    }

    private fun useMeshProgram(theme: ArenaTheme, timeSec: Float) {
        if (meshProgram == 0) return
        GLES20.glUseProgram(meshProgram)
        GLES20.glUniform3f(mCamPosLoc, camX, camY, camZ)
        GLES20.glUniform3f(mLightDirLoc, 0.45f, 0.85f, 0.35f)
        GLES20.glUniform3fv(mLightColorLoc, 1, theme.lightRgb, 0)
        GLES20.glUniform3fv(mAmbientColorLoc, 1, theme.ambientRgb, 0)
        GLES20.glUniform1f(mTimeLoc, timeSec)
    }

    private fun setMeshMaterial(
        primary: FloatArray,
        secondary: FloatArray,
        belly: FloatArray,
        metallic: Float,
        emissive: Float,
        patternType: Int,
    ) {
        GLES20.glUniform3fv(mColorPrimaryLoc, 1, primary, 0)
        GLES20.glUniform3fv(mColorSecondaryLoc, 1, secondary, 0)
        GLES20.glUniform3fv(mColorBellyLoc, 1, belly, 0)
        GLES20.glUniform1f(mMetallicLoc, metallic)
        GLES20.glUniform1f(mEmissiveLoc, emissive)
        GLES20.glUniform1i(mPatternTypeLoc, patternType)
        GLES20.glUniform1f(mAlphaLoc, 1f)
    }

    private fun drawMeshTransformOnly(
        mesh: MeshBuffer,
        tx: Float,
        ty: Float,
        tz: Float,
        rotYDeg: Float = 0f,
        rotXDeg: Float = 0f,
        rotZDeg: Float = 0f,
        sx: Float = 1f,
        sy: Float = 1f,
        sz: Float = 1f,
        segPhase: Float = 0f,
    ) {
        Math3D.setModelMatrix(modelMatrix, tx, ty, tz, rotYDeg, rotXDeg, rotZDeg, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(mMvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(mModelLoc, 1, false, modelMatrix, 0)
        GLES20.glUniform1f(mSegmentPhaseLoc, segPhase)
        if (boundMesh !== mesh) {
            mesh.bind()
            boundMesh = mesh
        }
        mesh.drawBound()
    }

    private fun drawMeshPart(
        mesh: MeshBuffer?,
        tx: Float,
        ty: Float,
        tz: Float,
        rotYDeg: Float = 0f,
        rotXDeg: Float = 0f,
        rotZDeg: Float = 0f,
        sx: Float = 1f,
        sy: Float = 1f,
        sz: Float = 1f,
        primary: FloatArray,
        secondary: FloatArray,
        belly: FloatArray,
        metallic: Float,
        emissive: Float,
        patternType: Int = 0,
        segPhase: Float = 0f,
    ) {
        if (mesh == null || meshProgram == 0) return
        Math3D.setModelMatrix(modelMatrix, tx, ty, tz, rotYDeg, rotXDeg, rotZDeg, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glUniformMatrix4fv(mMvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(mModelLoc, 1, false, modelMatrix, 0)
        GLES20.glUniform3fv(mColorPrimaryLoc, 1, primary, 0)
        GLES20.glUniform3fv(mColorSecondaryLoc, 1, secondary, 0)
        GLES20.glUniform3fv(mColorBellyLoc, 1, belly, 0)
        GLES20.glUniform1f(mMetallicLoc, metallic)
        GLES20.glUniform1f(mEmissiveLoc, emissive)
        GLES20.glUniform1i(mPatternTypeLoc, patternType)
        GLES20.glUniform1f(mSegmentPhaseLoc, segPhase)
        GLES20.glUniform1f(mAlphaLoc, 1f)

        if (boundMesh !== mesh) {
            mesh.bind()
            boundMesh = mesh
        }
        mesh.drawBound()
    }

    companion object {
        private val EYE_SIDES = floatArrayOf(-1f, 1f)
        private val GRAPE_OFFSETS = floatArrayOf(-0.28f, 0.28f, 0f)
        private val STEM_BROWN = floatArrayOf(0.42f, 0.24f, 0.10f)
        private val PEDESTAL_STAGE_RGB = floatArrayOf(0.05f, 0.08f, 0.14f)
        private val PEDESTAL_LOWER_RGB = floatArrayOf(0.07f, 0.10f, 0.16f)
        private val PEDESTAL_BASE_RGB = floatArrayOf(0.12f, 0.17f, 0.26f)
        private val PEDESTAL_BELLY_RGB = floatArrayOf(0.08f, 0.11f, 0.17f)
        private val PUPIL_BLACK_RGB = floatArrayOf(0.03f, 0.04f, 0.06f)
        private val EYE_CATCHLIGHT_RGB = floatArrayOf(1.0f, 1.0f, 1.0f)
        private val TONGUE_CRIMSON_RGB = floatArrayOf(0.95f, 0.12f, 0.28f)
        private val TONGUE_TIP_RGB = floatArrayOf(1.0f, 0.35f, 0.50f)
        private val CROWN_JEWEL_RGB = floatArrayOf(0.98f, 0.15f, 0.35f)
        private val JUNGLE_STONE_A = floatArrayOf(0.42f, 0.36f, 0.28f)
        private val JUNGLE_STONE_B = floatArrayOf(0.28f, 0.24f, 0.18f)
        private val JUNGLE_STONE_C = floatArrayOf(0.2f, 0.2f, 0.2f)
        private val JUNGLE_LEAF_A = floatArrayOf(0.14f, 0.56f, 0.22f)
        private val JUNGLE_LEAF_B = floatArrayOf(0.08f, 0.38f, 0.14f)
        private val JUNGLE_LEAF_C = floatArrayOf(0.1f, 0.4f, 0.15f)
        private val SPACE_CRYS_A = floatArrayOf(0.45f, 0.22f, 0.95f)
        private val SPACE_CRYS_B = floatArrayOf(0.10f, 0.85f, 1.0f)
        private val SPACE_CRYS_C = floatArrayOf(0.2f, 0.1f, 0.5f)
        private val GOLD_PIL_A = floatArrayOf(0.95f, 0.76f, 0.22f)
        private val GOLD_PIL_B = floatArrayOf(0.65f, 0.45f, 0.12f)
        private val GOLD_PIL_C = floatArrayOf(0.8f, 0.6f, 0.2f)
        private val GOLD_ORB_A = floatArrayOf(1.0f, 0.88f, 0.35f)
        private val GOLD_ORB_B = floatArrayOf(1.0f, 0.75f, 0.15f)
        private val GOLD_ORB_C = floatArrayOf(1f, 0.9f, 0.4f)
        private val PYLON_BASE_A = floatArrayOf(0.14f, 0.18f, 0.28f)
        private val PYLON_BASE_B = floatArrayOf(0.1f, 0.1f, 0.2f)
    }
}
