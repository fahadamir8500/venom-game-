package com.example.render

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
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

    private var sphereMesh: MeshBuffer? = null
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
    private val camTargetOut = FloatArray(4)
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
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)

        meshProgram = ShaderCompiler.buildProgram(ArenaShaders.MESH_VERTEX, ArenaShaders.MESH_FRAGMENT)
        floorProgram = ShaderCompiler.buildProgram(ArenaShaders.MESH_VERTEX, ArenaShaders.FLOOR_FRAGMENT)
        shadowProgram = ShaderCompiler.buildProgram(ArenaShaders.MESH_VERTEX, ArenaShaders.SHADOW_FRAGMENT)

        cacheUniformLocations()

        val stacks = quality.sphereStacks
        sphereMesh = MeshBuilder.createSphere(stacks = stacks, slices = stacks + 6)
        cylinderMesh = MeshBuilder.createCylinder(segments = 20, topRadius = 1f, bottomRadius = 1f)
        coneMesh = MeshBuilder.createCylinder(segments = 14, topRadius = 0.08f, bottomRadius = 1f)
        torusMesh = MeshBuilder.createTorus(majorSegments = 24, minorSegments = 10, majorR = 1f, minorR = 0.16f)
        bananaMesh = MeshBuilder.createBananaMesh()
        floorMesh = MeshBuilder.createFloorQuad(simulation.arenaRadius + 38f)
        shadowMesh = MeshBuilder.createShadowQuad()

        boundMesh = null
        lastFrameNs = System.nanoTime()
    }

    private fun cacheUniformLocations() {
        mMvpLoc = GLES30.glGetUniformLocation(meshProgram, "uMVP")
        mModelLoc = GLES30.glGetUniformLocation(meshProgram, "uModel")
        mCamPosLoc = GLES30.glGetUniformLocation(meshProgram, "uCamPos")
        mLightDirLoc = GLES30.glGetUniformLocation(meshProgram, "uLightDir")
        mLightColorLoc = GLES30.glGetUniformLocation(meshProgram, "uLightColor")
        mAmbientColorLoc = GLES30.glGetUniformLocation(meshProgram, "uAmbientColor")
        mColorPrimaryLoc = GLES30.glGetUniformLocation(meshProgram, "uColorPrimary")
        mColorSecondaryLoc = GLES30.glGetUniformLocation(meshProgram, "uColorSecondary")
        mColorBellyLoc = GLES30.glGetUniformLocation(meshProgram, "uColorBelly")
        mMetallicLoc = GLES30.glGetUniformLocation(meshProgram, "uMetallic")
        mEmissiveLoc = GLES30.glGetUniformLocation(meshProgram, "uEmissive")
        mPatternTypeLoc = GLES30.glGetUniformLocation(meshProgram, "uPatternType")
        mTimeLoc = GLES30.glGetUniformLocation(meshProgram, "uTime")
        mSegmentPhaseLoc = GLES30.glGetUniformLocation(meshProgram, "uSegmentPhase")
        mAlphaLoc = GLES30.glGetUniformLocation(meshProgram, "uAlpha")

        fMvpLoc = GLES30.glGetUniformLocation(floorProgram, "uMVP")
        fModelLoc = GLES30.glGetUniformLocation(floorProgram, "uModel")
        fCamPosLoc = GLES30.glGetUniformLocation(floorProgram, "uCamPos")
        fLightDirLoc = GLES30.glGetUniformLocation(floorProgram, "uLightDir")
        fFloorPrimaryLoc = GLES30.glGetUniformLocation(floorProgram, "uFloorPrimary")
        fFloorSecondaryLoc = GLES30.glGetUniformLocation(floorProgram, "uFloorSecondary")
        fGridLineLoc = GLES30.glGetUniformLocation(floorProgram, "uGridLineColor")
        fBorderGlowLoc = GLES30.glGetUniformLocation(floorProgram, "uBorderGlowColor")
        fArenaRadiusLoc = GLES30.glGetUniformLocation(floorProgram, "uArenaRadius")
        fTimeLoc = GLES30.glGetUniformLocation(floorProgram, "uTime")
        fArenaTypeLoc = GLES30.glGetUniformLocation(floorProgram, "uArenaType")

        sMvpLoc = GLES30.glGetUniformLocation(shadowProgram, "uMVP")
        sModelLoc = GLES30.glGetUniformLocation(shadowProgram, "uModel")
        sAlphaLoc = GLES30.glGetUniformLocation(shadowProgram, "uAlpha")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        viewportAspect = aspect
        Matrix.perspectiveM(projMatrix, 0, 54f, aspect, 0.5f, 280f)
    }

    override fun onDrawFrame(gl: GL10?) {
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
            renderArena(dt)
        }
        if (boundMesh != null) {
            GLES30.glBindVertexArray(0)
            boundMesh = null
        }
    }

    private fun renderArena(dt: Float) {
        val theme = simulation.arenaTheme
        GLES30.glClearColor(theme.bgClearRgb[0], theme.bgClearRgb[1], theme.bgClearRgb[2], 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        simulation.writeCameraTarget(camTargetOut)
        val targetX = camTargetOut[0]
        val targetZ = camTargetOut[1]
        val targetMass = camTargetOut[2]
        val isBoosting = camTargetOut[3] > 0.5f

        val aspectFactor = if (viewportAspect < 1f) (1f / viewportAspect).coerceIn(1f, 1.28f) else 1f

        if (simulation.isShowcaseMode) {
            val orbitAng = simulation.timeSec * 0.14f
            val desiredLookX = targetX * 0.5f
            val desiredLookZ = targetZ * 0.5f
            val orbitR = 28f * aspectFactor
            val desiredCamX = lookX + cos(orbitAng) * orbitR
            val desiredCamZ = lookZ + sin(orbitAng) * orbitR
            val desiredCamY = 27f * aspectFactor
            if (snapCameraNextFrame) {
                snapCameraNextFrame = false
                boostZoomOffset = 0f
                lookX = desiredLookX
                lookZ = desiredLookZ
                camX = lookX + cos(orbitAng) * orbitR
                camY = desiredCamY
                camZ = lookZ + sin(orbitAng) * orbitR
            } else {
                val lookAlpha = 1f - exp(-3.0f * dt)
                val camAlpha = 1f - exp(-3.5f * dt)
                lookX = Math3D.lerp(lookX, desiredLookX, lookAlpha)
                lookZ = Math3D.lerp(lookZ, desiredLookZ, lookAlpha)
                camX = Math3D.lerp(camX, desiredCamX, camAlpha)
                camY = Math3D.lerp(camY, desiredCamY, camAlpha)
                camZ = Math3D.lerp(camZ, desiredCamZ, camAlpha)
            }
            cullRadiusSq = 58f * 58f
        } else {
            val boostAlpha = 1f - exp(-4.5f * dt)
            boostZoomOffset = Math3D.lerp(boostZoomOffset, if (isBoosting) 4.2f else 0f, boostAlpha)
            val baseZoom = (34f + targetMass * 0.22f).coerceIn(34f, 54f)
            val zoom = (baseZoom + boostZoomOffset) * aspectFactor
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
                val lookAlpha = 1f - exp(-8.5f * dt)
                val camAlpha = 1f - exp(-7.5f * dt)
                val zoomAlpha = 1f - exp(-4.0f * dt)
                lookX = Math3D.lerp(lookX, targetX, lookAlpha)
                lookZ = Math3D.lerp(lookZ, targetZ, lookAlpha)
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
            if (quality.shadowsEnabled) {
                drawShadows()
            }
            useMeshProgram(theme, simulation.timeSec)
            drawArenaEnvironmentProps(theme, simulation.arenaRadius, simulation.timeSec)
            drawFoods(simulation.timeSec)
            drawSnakes(simulation.timeSec)
            drawParticles()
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
        GLES30.glClearColor(0.03f, 0.05f, 0.09f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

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
        drawMeshPart(
            mesh = cylinderMesh,
            tx = 0f, ty = -0.35f, tz = 0f,
            sx = 4.2f, sy = 0.45f, sz = 4.2f,
            primary = PEDESTAL_BASE_RGB,
            secondary = skin.primaryRgb,
            belly = PEDESTAL_BELLY_RGB,
            metallic = 0.7f,
            emissive = 0.08f,
            patternType = 0,
        )
        drawMeshPart(
            mesh = torusMesh,
            tx = 0f, ty = -0.10f, tz = 0f,
            sx = 4.25f, sy = 0.25f, sz = 4.25f,
            primary = skin.primaryRgb,
            secondary = skin.secondaryRgb,
            belly = skin.bellyRgb,
            metallic = 0.6f,
            emissive = 0.55f,
            patternType = 0,
        )

        val count = 18
        val eye = CosmeticCatalog.eyeById(previewEyeId)
        val acc = CosmeticCatalog.accessoryById(previewAccessoryId)
        val trail = CosmeticCatalog.trailById(previewTrailId)

        var headX = 0f
        var headZ = 0f
        var headAng = 0f

        for (i in count - 1 downTo 0) {
            val t = i.toFloat() / count
            val phase = previewTime * 2.4f - i * 0.34f
            val x = sin(phase) * (1.25f + t * 0.9f)
            val z = -1.6f + i * 0.28f - cos(phase * 0.5f) * 0.35f
            val taper = if (t > 0.72f) 1f - ((t - 0.72f) / 0.28f) * 0.6f else 1f
            val rad = if (i == 0) 0.78f else 0.64f * taper
            val y = rad * 0.85f + sin(previewTime * 3f - i * 0.4f) * 0.05f

            if (i == 0) {
                headX = x
                headZ = z
                headAng = -PI.toFloat() * 0.5f + cos(phase) * 0.45f
            }

            drawMeshPart(
                mesh = sphereMesh,
                tx = x, ty = y, tz = z,
                rotYDeg = Math3D.angleRadToYawDeg(headAng),
                sx = rad, sy = rad * 0.90f, sz = rad * 1.12f,
                primary = skin.primaryRgb,
                secondary = skin.secondaryRgb,
                belly = skin.bellyRgb,
                metallic = skin.metallic,
                emissive = skin.emissive,
                patternType = skin.patternType + 1,
                segPhase = i * 0.55f,
            )
        }

        drawSnakeHeadDetails(
            headX = headX,
            headY = 0.78f * 0.85f,
            headZ = headZ,
            headAngle = headAng,
            headRadius = 0.78f,
            eye = eye,
            acc = acc,
        )

        val tailPhase = previewTime * 2.4f - (count - 1) * 0.34f
        val tx = sin(tailPhase) * 2.15f
        val tz = -1.6f + (count - 1) * 0.28f
        repeat(4) { k ->
            val drift = (previewTime * 1.8f + k * 0.25f) % 1f
            drawMeshPart(
                mesh = sphereMesh,
                tx = tx + sin(k * 2f + previewTime * 3f) * 0.3f,
                ty = 0.35f + drift * 0.6f,
                tz = tz + drift * 1.4f,
                sx = 0.22f * (1f - drift), sy = 0.22f * (1f - drift), sz = 0.22f * (1f - drift),
                primary = trail.rgb, secondary = trail.rgb, belly = trail.rgb,
                metallic = 0.2f, emissive = 0.9f, patternType = 0,
            )
        }
    }

    private fun drawFloor(theme: ArenaTheme, radius: Float, timeSec: Float) {
        GLES30.glUseProgram(floorProgram)
        Math3D.setModelMatrix(modelMatrix, 0f, 0f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUniformMatrix4fv(fMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(fModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform3f(fCamPosLoc, camX, camY, camZ)
        GLES30.glUniform3f(fLightDirLoc, 0.45f, 0.85f, 0.35f)
        GLES30.glUniform3fv(fFloorPrimaryLoc, 1, theme.floorPrimaryRgb, 0)
        GLES30.glUniform3fv(fFloorSecondaryLoc, 1, theme.floorSecondaryRgb, 0)
        GLES30.glUniform3fv(fGridLineLoc, 1, theme.gridLineRgb, 0)
        GLES30.glUniform3fv(fBorderGlowLoc, 1, theme.borderGlowRgb, 0)
        GLES30.glUniform1f(fArenaRadiusLoc, radius)
        GLES30.glUniform1f(fTimeLoc, timeSec)
        GLES30.glUniform1i(fArenaTypeLoc, theme.ordinal)

        val fm = floorMesh ?: return
        fm.bind()
        boundMesh = fm
        fm.drawBound()
    }

    private fun drawArenaEnvironmentProps(theme: ArenaTheme, radius: Float, timeSec: Float) {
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

        val propCount = 16
        for (i in 0 until propCount) {
            val ang = (i.toFloat() / propCount) * Math3D.TWO_PI
            val px = cos(ang) * (radius + 2.4f)
            val pz = sin(ang) * (radius + 2.4f)
            if (!isVisible(px, pz, 5f)) continue

            when (theme) {
                ArenaTheme.JUNGLE -> {
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = px, ty = 1.6f, tz = pz,
                        sx = 1.1f, sy = 3.2f, sz = 1.1f,
                        primary = JUNGLE_STONE_A, secondary = JUNGLE_STONE_B, belly = JUNGLE_STONE_C,
                        metallic = 0.1f, emissive = 0.02f, patternType = 0,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = px, ty = 3.7f, tz = pz,
                        sx = 2.1f, sy = 1.6f, sz = 2.1f,
                        primary = JUNGLE_LEAF_A, secondary = JUNGLE_LEAF_B, belly = JUNGLE_LEAF_C,
                        metallic = 0.05f, emissive = 0.05f, patternType = 1,
                    )
                }
                ArenaTheme.SPACE -> {
                    val hoverY = 2.2f + sin(timeSec * 1.8f + i) * 0.65f
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = px, ty = hoverY, tz = pz,
                        rotYDeg = timeSec * 25f + i * 20f,
                        sx = 1.2f, sy = 3.2f, sz = 1.2f,
                        primary = SPACE_CRYS_A, secondary = SPACE_CRYS_B, belly = SPACE_CRYS_C,
                        metallic = 0.7f, emissive = 0.55f, patternType = 4,
                    )
                }
                ArenaTheme.GOLDEN -> {
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = px, ty = 2.4f, tz = pz,
                        sx = 1.0f, sy = 4.8f, sz = 1.0f,
                        primary = GOLD_PIL_A, secondary = GOLD_PIL_B, belly = GOLD_PIL_C,
                        metallic = 0.92f, emissive = 0.15f, patternType = 0,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = px, ty = 5.2f, tz = pz,
                        sx = 0.9f, sy = 0.9f, sz = 0.9f,
                        primary = GOLD_ORB_A, secondary = GOLD_ORB_B, belly = GOLD_ORB_C,
                        metallic = 0.95f, emissive = 0.40f, patternType = 0,
                    )
                }
                else -> {
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = px, ty = 2.0f, tz = pz,
                        sx = 0.75f, sy = 4.0f, sz = 0.75f,
                        primary = PYLON_BASE_A, secondary = theme.borderGlowRgb, belly = PYLON_BASE_B,
                        metallic = 0.75f, emissive = 0.12f, patternType = 0,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = px, ty = 4.3f, tz = pz,
                        sx = 0.65f, sy = 0.65f, sz = 0.65f,
                        primary = theme.borderGlowRgb, secondary = theme.gridLineRgb, belly = theme.borderGlowRgb,
                        metallic = 0.4f, emissive = 0.85f, patternType = 0,
                    )
                }
            }
        }
    }

    private fun drawShadows() {
        val sm = shadowMesh ?: return
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(shadowProgram)
        sm.bind()
        boundMesh = sm

        GLES30.glUniform1f(sAlphaLoc, 0.34f)
        for (snake in simulation.snakes) {
            if (!snake.alive) continue
            if (!isVisible(snake.boundsCenterX, snake.boundsCenterZ, snake.boundsRadius)) continue
            val step = if (snake.segments.size > 40) 2 else 1
            var i = 0
            while (i < snake.segments.size) {
                val seg = snake.segments[i]
                val s = seg.radius * 1.18f
                Math3D.setModelMatrix(modelMatrix, seg.x + 0.18f, 0.03f, seg.z + 0.18f, sx = s, sy = 1f, sz = s)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(sMvpLoc, 1, false, mvpMatrix, 0)
                GLES30.glUniformMatrix4fv(sModelLoc, 1, false, modelMatrix, 0)
                sm.drawBound()
                i += step
            }
        }

        GLES30.glUniform1f(sAlphaLoc, 0.28f)
        for (food in simulation.foods) {
            if (!isVisible(food.x, food.z, 1.5f)) continue
            val s = food.type.radius * 1.15f
            Math3D.setModelMatrix(modelMatrix, food.x + 0.12f, 0.025f, food.z + 0.12f, sx = s, sy = 1f, sz = s)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(sMvpLoc, 1, false, mvpMatrix, 0)
            GLES30.glUniformMatrix4fv(sModelLoc, 1, false, modelMatrix, 0)
            sm.drawBound()
        }

        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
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

    private fun drawSnakes(timeSec: Float) {
        for (snake in simulation.snakes) {
            if (!snake.alive) continue
            if (!isVisible(snake.boundsCenterX, snake.boundsCenterZ, snake.boundsRadius)) continue
            val skin = CosmeticCatalog.skinById(snake.skinId)
            val eye = CosmeticCatalog.eyeById(snake.eyeId)
            val acc = CosmeticCatalog.accessoryById(snake.accessoryId)
            val boostGlow = if (snake.boosting) 0.35f else 0f
            val invulnBlink = if (snake.invulnTimer > 0f && ((timeSec * 12f).toInt() % 2 == 0)) 0.35f else 0f

            val segs = snake.segments
            for (i in segs.size - 1 downTo 0) {
                val seg = segs[i]
                if (!isVisible(seg.x, seg.z, seg.radius * 2f)) continue
                val isHead = i == 0
                val growScale = if (i <= 2) 1f + snake.growPulse * 0.12f else 1f
                val r = seg.radius * (if (isHead) 1.18f else 1f) * growScale
                val y = r * 0.85f
                drawMeshPart(
                    mesh = sphereMesh,
                    tx = seg.x, ty = y, tz = seg.z,
                    rotYDeg = Math3D.angleRadToYawDeg(seg.angle),
                    sx = r, sy = r * 0.88f, sz = r * (if (isHead) 1.24f else 1.08f),
                    primary = skin.primaryRgb,
                    secondary = skin.secondaryRgb,
                    belly = skin.bellyRgb,
                    metallic = skin.metallic,
                    emissive = skin.emissive + boostGlow + invulnBlink,
                    patternType = skin.patternType + 1,
                    segPhase = i * 0.55f,
                )
            }

            if (segs.isNotEmpty()) {
                val head = segs[0]
                if (isVisible(head.x, head.z, 3f)) {
                    val hr = head.radius * 1.18f
                    drawSnakeHeadDetails(
                        headX = head.x,
                        headY = hr * 0.85f,
                        headZ = head.z,
                        headAngle = snake.angle,
                        headRadius = hr,
                        eye = eye,
                        acc = acc,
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
    ) {
        val fwdX = cos(headAngle)
        val fwdZ = sin(headAngle)
        val rightX = -fwdZ
        val rightZ = fwdX
        val yawDeg = Math3D.angleRadToYawDeg(headAngle)

        for (side in EYE_SIDES) {
            val ex = headX + fwdX * headRadius * 0.42f + rightX * side * headRadius * 0.56f
            val ez = headZ + fwdZ * headRadius * 0.42f + rightZ * side * headRadius * 0.56f
            val ey = headY + headRadius * 0.48f
            val er = headRadius * 0.28f
            drawMeshPart(
                mesh = sphereMesh, tx = ex, ty = ey, tz = ez,
                sx = er, sy = er, sz = er,
                primary = eye.scleraRgb, secondary = eye.scleraRgb, belly = eye.scleraRgb,
                metallic = 0.2f, emissive = 0.22f,
            )
            val px = ex + fwdX * er * 0.58f
            val pz = ez + fwdZ * er * 0.58f
            val pr = er * 0.56f
            drawMeshPart(
                mesh = sphereMesh, tx = px, ty = ey + er * 0.08f, tz = pz,
                sx = pr, sy = pr, sz = pr,
                primary = eye.irisRgb, secondary = eye.irisRgb, belly = eye.irisRgb,
                metallic = 0.1f, emissive = eye.glowStrength,
            )
        }

        when (acc.id) {
            "royal_crown" -> {
                val cy = headY + headRadius * 0.96f
                drawMeshPart(
                    mesh = cylinderMesh, tx = headX, ty = cy, tz = headZ, rotYDeg = yawDeg,
                    sx = headRadius * 0.55f, sy = headRadius * 0.35f, sz = headRadius * 0.55f,
                    primary = acc.rgb, secondary = acc.rgb, belly = acc.rgb,
                    metallic = 0.95f, emissive = 0.30f,
                )
                for (k in 0..3) {
                    val a = headAngle + k * (PI.toFloat() * 0.5f)
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX + cos(a) * headRadius * 0.38f,
                        ty = cy + headRadius * 0.32f,
                        tz = headZ + sin(a) * headRadius * 0.38f,
                        sx = headRadius * 0.14f, sy = headRadius * 0.36f, sz = headRadius * 0.14f,
                        primary = acc.rgb, secondary = acc.rgb, belly = acc.rgb,
                        metallic = 0.95f, emissive = 0.38f,
                    )
                }
            }
            "cyber_horns" -> {
                for (side in EYE_SIDES) {
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * headRadius * 0.15f + rightX * side * headRadius * 0.50f,
                        ty = headY + headRadius * 0.92f,
                        tz = headZ - fwdZ * headRadius * 0.15f + rightZ * side * headRadius * 0.50f,
                        rotYDeg = yawDeg,
                        rotZDeg = side * -28f,
                        sx = headRadius * 0.18f, sy = headRadius * 0.85f, sz = headRadius * 0.18f,
                        primary = acc.rgb, secondary = acc.rgb, belly = acc.rgb,
                        metallic = 0.8f, emissive = 0.65f,
                    )
                }
            }
            "halo_ring" -> {
                drawMeshPart(
                    mesh = torusMesh,
                    tx = headX, ty = headY + headRadius * 1.45f, tz = headZ,
                    sx = headRadius * 0.68f, sy = headRadius * 0.68f, sz = headRadius * 0.68f,
                    primary = acc.rgb, secondary = acc.rgb, belly = acc.rgb,
                    metallic = 0.85f, emissive = 0.80f,
                )
            }
            "battle_crest" -> {
                for (k in 0..2) {
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * (k * headRadius * 0.36f),
                        ty = headY + headRadius * (0.98f - k * 0.08f),
                        tz = headZ - fwdZ * (k * headRadius * 0.36f),
                        rotYDeg = yawDeg,
                        rotXDeg = -25f,
                        sx = headRadius * 0.14f, sy = headRadius * 0.58f, sz = headRadius * 0.24f,
                        primary = acc.rgb, secondary = acc.rgb, belly = acc.rgb,
                        metallic = 0.65f, emissive = 0.45f,
                    )
                }
            }
        }
    }

    private fun drawParticles() {
        if (simulation.particles.isEmpty()) return
        val maxP = quality.maxParticles
        var drawn = 0
        for (p in simulation.particles) {
            if (drawn >= maxP) break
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
        GLES30.glUseProgram(meshProgram)
        GLES30.glUniform3f(mCamPosLoc, camX, camY, camZ)
        GLES30.glUniform3f(mLightDirLoc, 0.45f, 0.85f, 0.35f)
        GLES30.glUniform3fv(mLightColorLoc, 1, theme.lightRgb, 0)
        GLES30.glUniform3fv(mAmbientColorLoc, 1, theme.ambientRgb, 0)
        GLES30.glUniform1f(mTimeLoc, timeSec)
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
        if (mesh == null) return
        Math3D.setModelMatrix(modelMatrix, tx, ty, tz, rotYDeg, rotXDeg, rotZDeg, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUniformMatrix4fv(mMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(mModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform3fv(mColorPrimaryLoc, 1, primary, 0)
        GLES30.glUniform3fv(mColorSecondaryLoc, 1, secondary, 0)
        GLES30.glUniform3fv(mColorBellyLoc, 1, belly, 0)
        GLES30.glUniform1f(mMetallicLoc, metallic)
        GLES30.glUniform1f(mEmissiveLoc, emissive)
        GLES30.glUniform1i(mPatternTypeLoc, patternType)
        GLES30.glUniform1f(mSegmentPhaseLoc, segPhase)
        GLES30.glUniform1f(mAlphaLoc, 1f)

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
        private val PEDESTAL_BASE_RGB = floatArrayOf(0.11f, 0.16f, 0.24f)
        private val PEDESTAL_BELLY_RGB = floatArrayOf(0.08f, 0.11f, 0.17f)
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
