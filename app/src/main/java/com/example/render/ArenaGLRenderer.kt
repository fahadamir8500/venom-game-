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
import com.example.model.GameMode
import com.example.model.GraphicsQuality
import com.example.model.SkillType
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

enum class RenderSceneMode {
    ARENA,
    SHOP_PREVIEW,
    SKILL_PREVIEW,
}

class ArenaGLRenderer(
    val simulation: ArenaSimulation,
    private val sharedConfig: ArenaGLRenderer? = null,
) : GLSurfaceView.Renderer {

    @Volatile var sceneMode: RenderSceneMode = RenderSceneMode.ARENA
    @Volatile var quality: GraphicsQuality = GraphicsQuality.HIGH
    @Volatile var previewSkinId: String = "emerald_viper"
    @Volatile var previewEyeId: String = "classic_reptile"
    @Volatile var previewAccessoryId: String = "none"
    @Volatile var previewTrailId: String = "standard_spark"
    @Volatile var previewSkillId: String = "magnet"
    @Volatile var previewYawDeg: Float = 28f
    @Volatile var previewPitchDeg: Float = 18f
    @Volatile var activeForRendering: Boolean = true
    @Volatile private var released: Boolean = false
    @Volatile private var snapEpoch: Int = 0
    private var lastHandledSnapEpoch: Int = -1

    private val configSource: ArenaGLRenderer
        get() = sharedConfig ?: this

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
    private val bossWorldPos = FloatArray(4)
    private val bossClipPos = FloatArray(4)
    private val previewPtsX = FloatArray(20)
    private val previewPtsZ = FloatArray(20)
    private var cullCenterX = 0f
    private var cullCenterZ = 0f
    private var cullRadiusSq = 3600f

    private var viewportAspect = 1f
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
        snapEpoch += 1
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        try {
            released = false
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            GLES20.glEnable(GLES20.GL_CULL_FACE)
            GLES20.glCullFace(GLES20.GL_BACK)

            meshProgram = ShaderCompiler.buildProgram(ArenaShaders.MESH_VERTEX, ArenaShaders.MESH_FRAGMENT)
            floorProgram = ShaderCompiler.buildProgram(ArenaShaders.MESH_VERTEX, ArenaShaders.FLOOR_FRAGMENT)
            shadowProgram = ShaderCompiler.buildProgram(ArenaShaders.MESH_VERTEX, ArenaShaders.SHADOW_FRAGMENT)

            cacheUniformLocations()

            val targetQ = configSource.quality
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
            floorMesh = MeshBuilder.createFloorQuad(simulation.arenaRadius + 56f)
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
        Matrix.perspectiveM(projMatrix, 0, 54f, aspect, 0.5f, 360f)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (!activeForRendering || released) return
        try {
            val cfg = configSource
            if (cfg.snapEpoch != lastHandledSnapEpoch) {
                lastHandledSnapEpoch = cfg.snapEpoch
                snapCameraNextFrame = true
            }

            val activeQ = cfg.quality
            if (builtQuality != activeQ) {
                sphereMesh?.release()
                bodyLinkMesh?.release()
                val stacks = activeQ.sphereStacks
                sphereMesh = MeshBuilder.createSphere(stacks = stacks, slices = stacks + 6)
                bodyLinkMesh = MeshBuilder.createBodyLinkMesh(stacks = stacks.coerceAtLeast(10), slices = stacks + 6)
                builtQuality = activeQ
            }

            val now = System.nanoTime()
            val rawDt = ((now - lastFrameNs) / 1_000_000_000.0f).coerceIn(0.001f, 0.10f)
            lastFrameNs = now
            smoothedDt = Math3D.lerp(smoothedDt, rawDt.coerceAtMost(0.045f), 0.40f)
            val dt = smoothedDt
            previewTime += dt

            boundMesh = null
            val activeMode = cfg.sceneMode
            if (activeMode == RenderSceneMode.SHOP_PREVIEW || activeMode == RenderSceneMode.SKILL_PREVIEW) {
                renderShopPreview(cfg = cfg, showSkillShowcase = activeMode == RenderSceneMode.SKILL_PREVIEW)
            } else {
                // Fixed 60 Hz physics accumulator with spike clamp prevents stutter spirals on mobile devices
                simulation.stepAccumulated(rawDt.coerceAtMost(0.05f))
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

    @Synchronized
    fun release() {
        if (released) return
        released = true
        activeForRendering = false
        boundMesh = null
        sphereMesh?.release(); sphereMesh = null
        bodyLinkMesh?.release(); bodyLinkMesh = null
        viperHeadMesh?.release(); viperHeadMesh = null
        tailTipMesh?.release(); tailTipMesh = null
        tongueMesh?.release(); tongueMesh = null
        cylinderMesh?.release(); cylinderMesh = null
        coneMesh?.release(); coneMesh = null
        torusMesh?.release(); torusMesh = null
        bananaMesh?.release(); bananaMesh = null
        floorMesh?.release(); floorMesh = null
        shadowMesh?.release(); shadowMesh = null
        if (meshProgram != 0) { GLES20.glDeleteProgram(meshProgram); meshProgram = 0 }
        if (floorProgram != 0) { GLES20.glDeleteProgram(floorProgram); floorProgram = 0 }
        if (shadowProgram != 0) { GLES20.glDeleteProgram(shadowProgram); shadowProgram = 0 }
    }

    private fun renderArena(dt: Float, activeQuality: GraphicsQuality) {
        synchronized(simulation) {
            val theme = simulation.arenaTheme
            GLES20.glClearColor(theme.bgClearRgb[0], theme.bgClearRgb[1], theme.bgClearRgb[2], 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

            simulation.writeCameraTarget(camTargetOut)
            val targetX = camTargetOut[0]
            val targetZ = camTargetOut[1]
            val targetMass = camTargetOut[2]
            val targetAngle = camTargetOut[4]

            val aspectFactor = if (viewportAspect < 1f) (1f / viewportAspect).coerceIn(1f, 1.28f) else 1f
            // Wrap modulo 1 hour so shader sin/cos waves stay crisp during 2+ hour Endless sessions
            val curTimeSec = simulation.timeSec % 3600f

            if (simulation.isShowcaseMode) {
                val orbitAng = curTimeSec * 0.14f
                val desiredLookX = targetX * 0.5f
                val desiredLookZ = targetZ * 0.5f
                val orbitR = 27f * aspectFactor
                val desiredCamX = lookX + cos(orbitAng) * orbitR
                val desiredCamZ = lookZ + sin(orbitAng) * orbitR
                val desiredCamY = 25.5f * aspectFactor
                if (snapCameraNextFrame) {
                    snapCameraNextFrame = false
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
                val baseZoom = (33f + targetMass * 0.22f).coerceIn(33f, 54f)
                val zoom = baseZoom * aspectFactor
                val leadDist = 1.15f
                val framedTargetX = targetX + cos(targetAngle) * leadDist
                val framedTargetZ = targetZ + sin(targetAngle) * leadDist
                if (snapCameraNextFrame) {
                    snapCameraNextFrame = false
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
            if (!simulation.isShowcaseMode && simulation.matchEnded && simulation.lastEndResult?.victory == true) {
                val orbitAng = simulation.victoryDanceTime * 0.65f
                val celebRadius = 18f * aspectFactor
                lookX = Math3D.lerp(lookX, targetX, 0.12f)
                lookZ = Math3D.lerp(lookZ, targetZ, 0.12f)
                camX = lookX + cos(orbitAng) * celebRadius
                camY = (16f + sin(simulation.victoryDanceTime * 2.1f) * 1.8f) * aspectFactor
                camZ = lookZ + sin(orbitAng) * celebRadius
            }
            cullCenterX = lookX
            cullCenterZ = lookZ

            Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, 0.4f, lookZ, 0f, 1f, 0f)
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

            val activeRingRadius = simulation.effectiveArenaRadius
            drawFloor(theme, activeRingRadius, curTimeSec)

            updateBossScreenProjection()
            projectScorePopup()
            if (activeQuality.shadowsEnabled) {
                drawShadows(activeQuality)
            }
            useMeshProgram(theme, curTimeSec)
            drawArenaEnvironmentProps(theme, activeRingRadius, curTimeSec)
            drawArenaObstacles(theme, curTimeSec)
            drawFoods(curTimeSec)
            drawSkillPickups(curTimeSec)
            drawSnakes(curTimeSec, activeQuality)
            drawParticles(activeQuality)
        }
    }

    private fun updateBossScreenProjection() {
        var targetHeadX = 0f
        var targetHeadY = 0f
        var targetHeadZ = 0f
        var foundTarget = false
        var isSlayer = false

        for (i in simulation.snakes.indices) {
            val s = simulation.snakes[i]
            if (s.isBoss && s.alive && s.segments.isNotEmpty()) {
                val head = s.segments[0]
                val hr = head.radius * 1.18f * (1f + s.growPulse * 0.04f)
                targetHeadX = head.x
                targetHeadY = hr * 0.78f + hr * 2.08f
                targetHeadZ = head.z
                foundTarget = true
                isSlayer = simulation.bossDefeatedLabelActive && s.uid == simulation.bossSlayerUid
                break
            }
        }
        if (!foundTarget && simulation.bossDefeatedLabelActive) {
            val slayerUid = simulation.bossSlayerUid
            if (!slayerUid.isNullOrBlank()) {
                for (i in simulation.snakes.indices) {
                    val s = simulation.snakes[i]
                    if (s.uid == slayerUid && s.alive && s.segments.isNotEmpty()) {
                        val head = s.segments[0]
                        val hr = head.radius * 1.18f * (1f + s.growPulse * 0.04f)
                        targetHeadX = head.x
                        targetHeadY = hr * 0.78f + hr * 2.08f
                        targetHeadZ = head.z
                        foundTarget = true
                        isSlayer = true
                        break
                    }
                }
            }
        }
        if (!foundTarget || simulation.isShowcaseMode) {
            simulation.bossOnScreen = false
            simulation.bossBadgeIsSlayer = false
            return
        }
        bossWorldPos[0] = targetHeadX
        bossWorldPos[1] = targetHeadY
        bossWorldPos[2] = targetHeadZ
        bossWorldPos[3] = 1f
        Matrix.multiplyMV(bossClipPos, 0, vpMatrix, 0, bossWorldPos, 0)
        val w = bossClipPos[3]
        if (w <= 0.1f) {
            simulation.bossOnScreen = false
            simulation.bossBadgeIsSlayer = false
            return
        }
        val ndcX = bossClipPos[0] / w
        val ndcY = bossClipPos[1] / w
        simulation.bossScreenNormX = (ndcX + 1f) * 0.5f
        simulation.bossScreenNormY = (1f - ndcY) * 0.5f
        simulation.bossOnScreen = ndcX in -0.95f..0.95f && ndcY in -0.92f..0.92f
        simulation.bossBadgeIsSlayer = isSlayer
    }

    private fun projectScorePopup() {
        if (simulation.isShowcaseMode) {
            simulation.scorePopupOnScreen = false
            return
        }
        bossWorldPos[0] = simulation.scorePopupWorldX
        bossWorldPos[1] = 2.0f
        bossWorldPos[2] = simulation.scorePopupWorldZ
        bossWorldPos[3] = 1f
        Matrix.multiplyMV(bossClipPos, 0, vpMatrix, 0, bossWorldPos, 0)
        val w = bossClipPos[3]
        if (w <= 0.1f) {
            simulation.scorePopupOnScreen = false
            return
        }
        val ndcX = bossClipPos[0] / w
        val ndcY = bossClipPos[1] / w
        simulation.scorePopupScreenNormX = (ndcX + 1f) * 0.5f
        simulation.scorePopupScreenNormY = (1f - ndcY) * 0.5f
        simulation.scorePopupOnScreen = ndcX in -0.95f..0.95f && ndcY in -0.92f..0.92f
    }

    private fun isVisible(x: Float, z: Float, extraRadius: Float = 2f): Boolean {
        val dx = x - cullCenterX
        val dz = z - cullCenterZ
        val rSq = cullRadiusSq + extraRadius * extraRadius + 2f * extraRadius * 36f
        return dx * dx + dz * dz <= rSq
    }

    private fun renderShopPreview(cfg: ArenaGLRenderer, showSkillShowcase: Boolean = false) {
        val theme = ArenaTheme.CLASSIC_DARK
        GLES20.glClearColor(0.03f, 0.05f, 0.09f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val yawRad = Math.toRadians(cfg.previewYawDeg.toDouble()).toFloat()
        val pitchRad = Math.toRadians(cfg.previewPitchDeg.coerceIn(8f, 65f).toDouble()).toFloat()
        val dist = 9.5f
        camX = cos(pitchRad) * sin(yawRad) * dist
        camY = sin(pitchRad) * dist + 1.2f
        camZ = cos(pitchRad) * cos(yawRad) * dist

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, 0f, 0.7f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        useMeshProgram(theme, previewTime)
        val skin = CosmeticCatalog.skinById(cfg.previewSkinId)
        val showcaseSkill = if (showSkillShowcase) cfg.previewSkillId else ""
        val previewFatScale = if (showcaseSkill == "fat") 1.44f else 1f
        val previewGhost = showcaseSkill == "ghost"
        val previewAlpha = if (previewGhost) 0.44f else 1f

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
        val eye = CosmeticCatalog.eyeById(cfg.previewEyeId)
        val acc = CosmeticCatalog.accessoryById(cfg.previewAccessoryId)
        val trail = CosmeticCatalog.trailById(cfg.previewTrailId)

        var headX = 0f
        var headY = 0f
        var headZ = 0f
        var headAng = 0f
        var prevX = 0f
        var prevZ = 0f

        val animRate = if (showcaseSkill == "speed") 4.2f else 2.3f
        val ptsX = previewPtsX
        val ptsZ = previewPtsZ
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val phase = previewTime * animRate - i * 0.32f
            ptsX[i] = sin(phase) * (1.20f + t * 0.85f)
            ptsZ[i] = -1.95f + i * 0.23f - cos(phase * 0.5f) * 0.28f
        }

        val linkMesh = bodyLinkMesh ?: sphereMesh
        val headGeo = viperHeadMesh ?: linkMesh
        val tailGeo = tailTipMesh ?: linkMesh

        if (previewGhost) {
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        }
        setMeshMaterial(
            primary = skin.primaryRgb,
            secondary = skin.secondaryRgb,
            belly = skin.bellyRgb,
            metallic = skin.metallic,
            emissive = skin.emissive + (if (previewGhost) 0.30f else if (showcaseSkill == "speed") 0.38f else 0f),
            patternType = skin.patternType + 1,
            alpha = previewAlpha,
        )

        for (i in count - 1 downTo 0) {
            val t = i.toFloat() / (count - 1)
            val x = ptsX[i]
            val z = ptsZ[i]
            val taper = if (t > 0.70f) 1f - ((t - 0.70f) / 0.30f) * 0.64f else 1f
            val rad = (if (i == 0) 0.78f else 0.65f * taper) * previewFatScale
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
        if (previewGhost) {
            GLES20.glDisable(GLES20.GL_BLEND)
        }

        if (skin.isLegendary) {
            for (i in 1 until count - 1 step 2) {
                val t = i.toFloat() / (count - 1)
                val taper = if (t > 0.70f) 1f - ((t - 0.70f) / 0.30f) * 0.64f else 1f
                val rad = 0.65f * taper * previewFatScale
                val y = rad * 0.80f + sin(previewTime * 3.0f - i * 0.38f) * 0.04f
                val segAng = Math3D.directionToAngle(ptsX[i - 1] - ptsX[i], ptsZ[i - 1] - ptsZ[i])
                drawLegendarySegmentSpike(
                    skinId = skin.id,
                    x = ptsX[i],
                    y = y,
                    z = ptsZ[i],
                    angleRad = segAng,
                    segRadius = rad,
                    timeSec = previewTime,
                    segIndex = i,
                )
            }
        }

        drawSnakeHeadDetails(
            headX = headX,
            headY = headY,
            headZ = headZ,
            headAngle = headAng,
            headRadius = 0.78f * previewFatScale,
            skinId = skin.id,
            eye = eye,
            acc = acc,
            timeSec = previewTime,
            isBoosting = showcaseSkill == "speed",
            animOffset = 0.4f,
        )

        if (showcaseSkill.isNotBlank()) {
            drawActiveSkillEffect(
                skillId = showcaseSkill,
                headX = headX,
                headY = headY,
                headZ = headZ,
                headAngle = headAng,
                headRadius = 0.78f * previewFatScale,
                timeSec = previewTime,
            )
        }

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
        // Strict border cleanup: perimeter border is rendered solely as a crisp thin solid ~5px line in FLOOR_FRAGMENT.
        // Zero torus rings, poles, pads, or decorative arena rings across all stages.
    }

    private fun drawArenaObstacles(theme: ArenaTheme, timeSec: Float) {
        // All poles, pads, and rings removed from every arena stage.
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

        GLES20.glUniform1f(sAlphaLoc, 0.40f)
        for (sIdx in simulation.snakes.indices) {
            val snake = simulation.snakes[sIdx]
            if (!snake.alive) continue
            if (!isVisible(snake.boundsCenterX, snake.boundsCenterZ, snake.boundsRadius)) continue
            val segs = snake.segments
            val step = if (activeQuality == GraphicsQuality.MEDIUM && segs.size > 24) 2 else if (segs.size > 40) 2 else 1
            var i = 0
            while (i < segs.size) {
                val seg = segs[i]
                val s = seg.radius * 1.20f
                Math3D.setModelMatrix(modelMatrix, seg.x + 0.19f, 0.03f, seg.z + 0.19f, sx = s, sy = 1f, sz = s)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(sMvpLoc, 1, false, mvpMatrix, 0)
                GLES20.glUniformMatrix4fv(sModelLoc, 1, false, modelMatrix, 0)
                sm.drawBound()
                i += step
            }
        }

        GLES20.glUniform1f(sAlphaLoc, 0.32f)
        val foodsList = simulation.foods
        for (fIdx in foodsList.indices) {
            val food = foodsList[fIdx]
            if (!isVisible(food.x, food.z, 1.5f)) continue
            val s = food.type.radius * food.sizeScale * 1.18f
            Math3D.setModelMatrix(modelMatrix, food.x + 0.13f, 0.025f, food.z + 0.13f, sx = s, sy = 1f, sz = s)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(sMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniformMatrix4fv(sModelLoc, 1, false, modelMatrix, 0)
            sm.drawBound()
        }

        GLES20.glUniform1f(sAlphaLoc, 0.36f)
        for (i in simulation.skillPickups.indices) {
            val pickup = simulation.skillPickups[i]
            if (!pickup.active || !isVisible(pickup.x, pickup.z, 2.5f)) continue
            Math3D.setModelMatrix(modelMatrix, pickup.x + 0.14f, 0.03f, pickup.z + 0.14f, sx = 1.48f, sy = 1f, sz = 1.48f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(sMvpLoc, 1, false, mvpMatrix, 0)
            GLES20.glUniformMatrix4fv(sModelLoc, 1, false, modelMatrix, 0)
            sm.drawBound()
        }

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun drawFoods(timeSec: Float) {
        // Warm golden additive glow halo underneath dead-snake loot trail items (matches Snake Lite reference)
        var hasDeathLoot = false
        for (i in simulation.foods.indices) {
            if (simulation.foods[i].isDeathLoot) {
                hasDeathLoot = true
                break
            }
        }
        if (hasDeathLoot && cylinderMesh != null) {
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
            GLES20.glDepthMask(false)
            setMeshMaterial(
                primary = LOOT_GLOW_GOLD_RGB,
                secondary = LOOT_GLOW_AMBER_RGB,
                belly = LOOT_GLOW_GOLD_RGB,
                metallic = 0.0f,
                emissive = 1.0f,
                patternType = -1,
                alpha = 0.34f,
            )
            val glowMesh = cylinderMesh!!
            for (i in simulation.foods.indices) {
                val food = simulation.foods[i]
                if (!food.isDeathLoot || !isVisible(food.x, food.z, 2.8f)) continue
                val pulse = 0.94f + 0.12f * sin(timeSec * 4.2f + food.bobPhase)
                val hr = food.type.radius * food.sizeScale * 2.15f * pulse
                drawMeshTransformOnly(
                    mesh = glowMesh,
                    tx = food.x, ty = 0.045f, tz = food.z,
                    sx = hr, sy = 0.03f, sz = hr,
                )
            }
            GLES20.glDepthMask(true)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glDisable(GLES20.GL_BLEND)
        }

        for (i in simulation.foods.indices) {
            val food = simulation.foods[i]
            if (!isVisible(food.x, food.z, 2.2f)) continue
            val r = food.type.radius * food.sizeScale * (if (food.isDeathLoot) 1.04f else 1.0f)
            val bob = sin(timeSec * 3.0f + food.bobPhase) * (if (food.isDeathLoot) 0.10f else 0.13f)
            val y = r + 0.24f + bob
            val spinDeg = (timeSec * 82f + food.bobPhase * 57f) % 360f
            val spinRad = Math.toRadians(spinDeg.toDouble()).toFloat()
            val cYaw = cos(spinRad)
            val sYaw = sin(spinRad)
            val col1 = food.customRgb ?: food.type.primaryRgb
            val col2 = food.type.secondaryRgb

            when (food.type) {
                FoodType.APPLE -> {
                    // Crisp glossy Honeycrisp apple with twin plump lobes, curved stem & bright emerald leaf
                    drawMeshPart(sphereMesh, food.x - r * 0.16f * cYaw, y, food.z + r * 0.16f * sYaw, rotYDeg = spinDeg,
                        sx = r * 0.96f, sy = r * 1.00f, sz = r * 1.02f,
                        primary = col1, secondary = APPLE_BLUSH_RGB, belly = APPLE_GLOSS_RGB, metallic = 0.62f, emissive = 0.22f)
                    drawMeshPart(sphereMesh, food.x + r * 0.16f * cYaw, y, food.z - r * 0.16f * sYaw, rotYDeg = spinDeg,
                        sx = r * 0.96f, sy = r * 1.00f, sz = r * 1.02f,
                        primary = col1, secondary = APPLE_BLUSH_RGB, belly = APPLE_GLOSS_RGB, metallic = 0.62f, emissive = 0.22f)
                    drawMeshPart(cylinderMesh, food.x, y + r * 0.94f, food.z, rotZDeg = -10f,
                        sx = r * 0.12f, sy = r * 0.46f, sz = r * 0.12f,
                        primary = STEM_BROWN, secondary = STEM_BROWN, belly = col2, metallic = 0.14f, emissive = 0.04f)
                    drawMeshPart(sphereMesh, food.x + r * 0.34f * cYaw, y + r * 0.95f, food.z - r * 0.34f * sYaw,
                        rotYDeg = spinDeg + 20f, rotZDeg = -22f,
                        sx = r * 0.40f, sy = r * 0.11f, sz = r * 0.22f,
                        primary = col2, secondary = LEAF_LIME_RGB, belly = col2, metallic = 0.24f, emissive = 0.22f)
                }
                FoodType.BANANA -> {
                    // Plump golden banana with dark chocolate tip caps & glossy curve
                    drawMeshPart(bananaMesh, food.x, y + 0.06f, food.z, rotYDeg = spinDeg,
                        sx = r * 1.32f, sy = r * 1.32f, sz = r * 1.32f,
                        primary = col1, secondary = col2, belly = EYE_CATCHLIGHT_RGB, metallic = 0.46f, emissive = 0.26f)
                    drawMeshPart(cylinderMesh, food.x + r * 0.56f * cYaw, y + r * 0.30f, food.z - r * 0.56f * sYaw,
                        rotYDeg = spinDeg, rotZDeg = -34f,
                        sx = r * 0.14f, sy = r * 0.28f, sz = r * 0.14f,
                        primary = STEM_BROWN, secondary = ROLL_DARK_RGB, belly = STEM_BROWN, metallic = 0.16f, emissive = 0.04f)
                    drawMeshPart(sphereMesh, food.x - r * 0.54f * cYaw, y + r * 0.16f, food.z + r * 0.54f * sYaw,
                        sx = r * 0.13f, sy = r * 0.13f, sz = r * 0.13f,
                        primary = ROLL_DARK_RGB, secondary = STEM_BROWN, belly = ROLL_DARK_RGB, metallic = 0.14f, emissive = 0.04f)
                }
                FoodType.STRAWBERRY -> {
                    // Glossy heart-shaped ruby berry with leafy crown & golden seed sparkles
                    drawMeshPart(sphereMesh, food.x, y + r * 0.10f, food.z, rotYDeg = spinDeg,
                        sx = r * 1.02f, sy = r * 1.04f, sz = r * 1.02f,
                        primary = col1, secondary = STRAWBERRY_TIP_RGB, belly = col1, metallic = 0.54f, emissive = 0.24f)
                    drawMeshPart(coneMesh, food.x, y - r * 0.34f, food.z, rotYDeg = spinDeg, rotXDeg = 180f,
                        sx = r * 0.78f, sy = r * 0.90f, sz = r * 0.78f,
                        primary = col1, secondary = STRAWBERRY_TIP_RGB, belly = col1, metallic = 0.48f, emissive = 0.20f)
                    for (si in 0..3) {
                        val sa = spinRad + si * 1.5708f
                        drawMeshPart(sphereMesh,
                            food.x + cos(sa) * r * 0.72f, y + r * 0.06f, food.z + sin(sa) * r * 0.72f,
                            sx = r * 0.11f, sy = r * 0.13f, sz = r * 0.11f,
                            primary = LOOT_GLOW_GOLD_RGB, secondary = EYE_CATCHLIGHT_RGB, belly = LOOT_GLOW_GOLD_RGB,
                            metallic = 0.40f, emissive = 0.32f)
                    }
                    drawMeshPart(sphereMesh, food.x, y + r * 0.78f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.74f, sy = r * 0.22f, sz = r * 0.74f,
                        primary = col2, secondary = LEAF_LIME_RGB, belly = col2, metallic = 0.22f, emissive = 0.22f)
                    drawMeshPart(cylinderMesh, food.x, y + r * 1.02f, food.z,
                        sx = r * 0.12f, sy = r * 0.30f, sz = r * 0.12f,
                        primary = col2, secondary = STEM_BROWN, belly = col2, metallic = 0.16f, emissive = 0.16f)
                }
                FoodType.ORANGE -> {
                    // Glossy mandarin citrus with sunny highlight ring & twin bright leaves
                    drawMeshPart(sphereMesh, food.x, y, food.z, rotYDeg = spinDeg,
                        sx = r * 1.14f, sy = r * 0.98f, sz = r * 1.14f,
                        primary = col1, secondary = MANDARIN_GLOW_RGB, belly = LOOT_GLOW_GOLD_RGB, metallic = 0.50f, emissive = 0.26f)
                    drawMeshPart(torusMesh, food.x, y + r * 0.78f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.24f, sy = r * 0.08f, sz = r * 0.24f,
                        primary = col2, secondary = LEAF_LIME_RGB, belly = col2, metallic = 0.18f, emissive = 0.14f)
                    drawMeshPart(sphereMesh, food.x + r * 0.28f * cYaw, y + r * 0.96f, food.z - r * 0.28f * sYaw,
                        rotYDeg = spinDeg + 18f, rotZDeg = -18f,
                        sx = r * 0.36f, sy = r * 0.11f, sz = r * 0.20f,
                        primary = col2, secondary = LEAF_LIME_RGB, belly = col2, metallic = 0.22f, emissive = 0.22f)
                    drawMeshPart(sphereMesh, food.x - r * 0.24f * cYaw, y + r * 0.94f, food.z + r * 0.24f * sYaw,
                        rotYDeg = spinDeg - 22f, rotZDeg = 22f,
                        sx = r * 0.28f, sy = r * 0.10f, sz = r * 0.17f,
                        primary = LEAF_LIME_RGB, secondary = col2, belly = LEAF_LIME_RGB, metallic = 0.22f, emissive = 0.22f)
                    drawMeshPart(cylinderMesh, food.x, y + r * 0.98f, food.z,
                        sx = r * 0.10f, sy = r * 0.26f, sz = r * 0.10f,
                        primary = STEM_BROWN, secondary = col2, belly = STEM_BROWN, metallic = 0.12f, emissive = 0.04f)
                }
                FoodType.GRAPES -> {
                    // Fuller royal-purple grape cluster (6 plump berries + green vine & leaf)
                    for (idx in 0..2) {
                        val ox = GRAPE_OFFSETS[idx] * r * 1.1f
                        val oz = (idx - 1) * 0.20f * r
                        drawMeshPart(
                            sphereMesh,
                            food.x + ox * cYaw - oz * sYaw,
                            y - 0.10f * r,
                            food.z + ox * sYaw + oz * cYaw,
                            sx = r * 0.54f, sy = r * 0.54f, sz = r * 0.54f,
                            primary = col1, secondary = GRAPE_SHINE_RGB, belly = col1, metallic = 0.58f, emissive = 0.24f,
                        )
                    }
                    for (idx in 0..1) {
                        val ox = (if (idx == 0) -0.34f else 0.34f) * r
                        drawMeshPart(
                            sphereMesh,
                            food.x + ox * cYaw, y + 0.32f * r, food.z + ox * sYaw,
                            sx = r * 0.52f, sy = r * 0.52f, sz = r * 0.52f,
                            primary = GRAPE_SHINE_RGB, secondary = col1, belly = EYE_CATCHLIGHT_RGB, metallic = 0.62f, emissive = 0.26f,
                        )
                    }
                    drawMeshPart(sphereMesh, food.x, y - 0.44f * r, food.z,
                        sx = r * 0.46f, sy = r * 0.46f, sz = r * 0.46f,
                        primary = col1, secondary = GRAPE_SHINE_RGB, belly = col1, metallic = 0.58f, emissive = 0.24f)
                    drawMeshPart(cylinderMesh, food.x, y + r * 0.82f, food.z,
                        sx = r * 0.11f, sy = r * 0.40f, sz = r * 0.11f,
                        primary = col2, secondary = LEAF_LIME_RGB, belly = col2, metallic = 0.18f, emissive = 0.14f)
                    drawMeshPart(sphereMesh, food.x + r * 0.26f * cYaw, y + r * 0.90f, food.z - r * 0.26f * sYaw,
                        rotYDeg = spinDeg, rotZDeg = -20f,
                        sx = r * 0.34f, sy = r * 0.10f, sz = r * 0.19f,
                        primary = LEAF_LIME_RGB, secondary = col2, belly = col2, metallic = 0.20f, emissive = 0.18f)
                }
                FoodType.FRIES -> {
                    // Tilted crimson carton with golden band & 6 staggered crispy golden fries
                    drawMeshPart(cylinderMesh, food.x, y - r * 0.18f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.86f, sy = r * 0.96f, sz = r * 0.58f,
                        primary = col2, secondary = FRIES_TRIM_RGB, belly = col2, metallic = 0.32f, emissive = 0.28f)
                    drawMeshPart(torusMesh, food.x, y - r * 0.16f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.66f, sy = r * 0.18f, sz = r * 0.48f,
                        primary = FRIES_TRIM_RGB, secondary = col1, belly = EYE_CATCHLIGHT_RGB, metallic = 0.42f, emissive = 0.32f)
                    for (fi in -2..2) {
                        val lat = fi * r * 0.21f
                        val hBoost = (2 - kotlin.math.abs(fi)) * r * 0.14f
                        drawMeshPart(
                            mesh = cylinderMesh,
                            tx = food.x + lat * cYaw,
                            ty = y + r * 0.54f + hBoost,
                            tz = food.z - lat * sYaw,
                            rotYDeg = spinDeg,
                            rotZDeg = fi * -10f,
                            sx = r * 0.15f, sy = r * 0.78f + hBoost, sz = r * 0.15f,
                            primary = col1, secondary = LOOT_GLOW_GOLD_RGB, belly = EYE_CATCHLIGHT_RGB,
                            metallic = 0.30f, emissive = 0.36f,
                        )
                    }
                    drawMeshPart(cylinderMesh, food.x + r * 0.08f * cYaw, y + r * 0.68f, food.z + r * 0.16f * sYaw,
                        rotYDeg = spinDeg, rotXDeg = 12f,
                        sx = r * 0.15f, sy = r * 0.82f, sz = r * 0.15f,
                        primary = FRIES_TRIM_RGB, secondary = col1, belly = EYE_CATCHLIGHT_RGB,
                        metallic = 0.30f, emissive = 0.36f)
                }
                FoodType.CINNAMON_ROLL -> {
                    // Chunky glazed bakery swirl bun with rich cinnamon spiral & thick cream icing
                    drawMeshPart(cylinderMesh, food.x, y - r * 0.08f, food.z, rotYDeg = spinDeg,
                        sx = r * 1.12f, sy = r * 0.66f, sz = r * 1.12f,
                        primary = col1, secondary = ROLL_DARK_RGB, belly = col1, metallic = 0.26f, emissive = 0.22f)
                    drawMeshPart(torusMesh, food.x, y + r * 0.26f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.80f, sy = r * 0.36f, sz = r * 0.80f,
                        primary = ROLL_DARK_RGB, secondary = col1, belly = col2, metallic = 0.36f, emissive = 0.24f)
                    drawMeshPart(torusMesh, food.x, y + r * 0.34f, food.z, rotYDeg = spinDeg + 35f,
                        sx = r * 0.50f, sy = r * 0.28f, sz = r * 0.50f,
                        primary = col2, secondary = EYE_CATCHLIGHT_RGB, belly = col2, metallic = 0.54f, emissive = 0.30f)
                    drawMeshPart(sphereMesh, food.x, y + r * 0.40f, food.z,
                        sx = r * 0.34f, sy = r * 0.22f, sz = r * 0.34f,
                        primary = col2, secondary = EYE_CATCHLIGHT_RGB, belly = col2, metallic = 0.56f, emissive = 0.32f)
                }
                FoodType.DRAGONFRUIT -> {
                    // Vivid tropical dragonfruit with fanned lime scale tips & glossy magenta shell
                    drawMeshPart(sphereMesh, food.x, y + r * 0.06f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.96f, sy = r * 1.22f, sz = r * 0.96f,
                        primary = col1, secondary = DRAGON_CORE_RGB, belly = col1, metallic = 0.52f, emissive = 0.30f)
                    drawMeshPart(coneMesh, food.x, y + r * 0.98f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.48f, sy = r * 0.62f, sz = r * 0.48f,
                        primary = col2, secondary = LEAF_LIME_RGB, belly = col2, metallic = 0.22f, emissive = 0.24f)
                    for (side in EYE_SIDES) {
                        drawMeshPart(coneMesh,
                            food.x + side * r * 0.36f * cYaw, y + r * 0.80f, food.z - side * r * 0.36f * sYaw,
                            rotYDeg = spinDeg, rotZDeg = side * -44f,
                            sx = r * 0.22f, sy = r * 0.48f, sz = r * 0.22f,
                            primary = LEAF_LIME_RGB, secondary = col2, belly = col2, metallic = 0.22f, emissive = 0.24f)
                        drawMeshPart(coneMesh,
                            food.x + side * r * 0.72f * cYaw, y + r * 0.22f, food.z - side * r * 0.72f * sYaw,
                            rotYDeg = spinDeg, rotZDeg = side * -72f,
                            sx = r * 0.18f, sy = r * 0.36f, sz = r * 0.18f,
                            primary = col2, secondary = LEAF_LIME_RGB, belly = col2, metallic = 0.22f, emissive = 0.22f)
                    }
                }
                FoodType.CUPCAKE -> {
                    // Fluted cocoa base + triple-tier glossy frosting swirl + sprinkles + cherry topper
                    drawMeshPart(cylinderMesh, food.x, y - r * 0.24f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.92f, sy = r * 0.58f, sz = r * 0.92f,
                        primary = col2, secondary = STEM_BROWN, belly = col2, metallic = 0.22f, emissive = 0.14f)
                    drawMeshPart(torusMesh, food.x, y + r * 0.16f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.76f, sy = r * 0.32f, sz = r * 0.76f,
                        primary = DONUT_PINK_RGB, secondary = EYE_CATCHLIGHT_RGB, belly = DONUT_PINK_RGB, metallic = 0.44f, emissive = 0.30f)
                    drawMeshPart(sphereMesh, food.x, y + r * 0.42f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.72f, sy = r * 0.54f, sz = r * 0.72f,
                        primary = col1, secondary = EYE_CATCHLIGHT_RGB, belly = col1, metallic = 0.48f, emissive = 0.32f)
                    drawMeshPart(sphereMesh, food.x, y + r * 0.80f, food.z,
                        sx = r * 0.32f, sy = r * 0.30f, sz = r * 0.32f,
                        primary = APPLE_GLOSS_RGB, secondary = CUPCAKE_TOP_RGB, belly = WATERMELON_RED_RGB,
                        metallic = 0.62f, emissive = 0.38f)
                    drawMeshPart(sphereMesh, food.x + r * 0.22f * cYaw, y + r * 0.90f, food.z - r * 0.22f * sYaw,
                        rotYDeg = spinDeg + 25f,
                        sx = r * 0.20f, sy = r * 0.09f, sz = r * 0.12f,
                        primary = SKILL_HEAL_RGB, secondary = LEAF_LIME_RGB, belly = SKILL_HEAL_RGB,
                        metallic = 0.22f, emissive = 0.24f)
                }
                FoodType.BURGER -> {
                    // Stacked deluxe burger: bottom bun, patty, cheddar slice, crisp lettuce, tomato, sesame top bun
                    drawMeshPart(cylinderMesh, food.x, y - r * 0.36f, food.z, rotYDeg = spinDeg,
                        sx = r * 1.04f, sy = r * 0.28f, sz = r * 1.04f,
                        primary = col1, secondary = BUN_TOAST_RGB, belly = col1, metallic = 0.18f, emissive = 0.18f)
                    drawMeshPart(cylinderMesh, food.x, y - r * 0.10f, food.z, rotYDeg = spinDeg,
                        sx = r * 1.08f, sy = r * 0.28f, sz = r * 1.08f,
                        primary = col2, secondary = ROLL_DARK_RGB, belly = col2, metallic = 0.20f, emissive = 0.12f)
                    drawMeshPart(cylinderMesh, food.x, y + r * 0.10f, food.z, rotYDeg = spinDeg + 18f,
                        sx = r * 1.12f, sy = r * 0.12f, sz = r * 1.12f,
                        primary = CHEESE_GOLD_RGB, secondary = LOOT_GLOW_GOLD_RGB, belly = CHEESE_GOLD_RGB, metallic = 0.34f, emissive = 0.28f)
                    drawMeshPart(torusMesh, food.x, y + r * 0.22f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.88f, sy = r * 0.20f, sz = r * 0.88f,
                        primary = LEAF_LIME_RGB, secondary = SKILL_HEAL_RGB, belly = LEAF_LIME_RGB, metallic = 0.22f, emissive = 0.24f)
                    drawMeshPart(cylinderMesh, food.x, y + r * 0.32f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.96f, sy = r * 0.12f, sz = r * 0.96f,
                        primary = WATERMELON_RED_RGB, secondary = APPLE_GLOSS_RGB, belly = WATERMELON_RED_RGB, metallic = 0.36f, emissive = 0.24f)
                    drawMeshPart(sphereMesh, food.x, y + r * 0.44f, food.z, rotYDeg = spinDeg,
                        sx = r * 1.06f, sy = r * 0.56f, sz = r * 1.06f,
                        primary = col1, secondary = BUN_TOAST_RGB, belly = LOOT_GLOW_GOLD_RGB, metallic = 0.26f, emissive = 0.22f)
                    for (si in 0..3) {
                        val sa = spinRad + si * 1.5708f + 0.4f
                        drawMeshPart(sphereMesh,
                            food.x + cos(sa) * r * 0.52f, y + r * 0.84f, food.z + sin(sa) * r * 0.52f,
                            sx = r * 0.12f, sy = r * 0.08f, sz = r * 0.10f,
                            primary = EYE_CATCHLIGHT_RGB, secondary = col1, belly = EYE_CATCHLIGHT_RGB,
                            metallic = 0.18f, emissive = 0.28f)
                    }
                }
                FoodType.DONUT -> {
                    // Glossy frosted ring donut with bright strawberry glaze & rainbow sprinkles
                    drawMeshPart(torusMesh, food.x, y + r * 0.02f, food.z, rotYDeg = spinDeg, rotXDeg = 22f,
                        sx = r * 0.92f, sy = r * 0.72f, sz = r * 0.92f,
                        primary = col2, secondary = BUN_TOAST_RGB, belly = col2, metallic = 0.24f, emissive = 0.20f)
                    drawMeshPart(torusMesh, food.x, y + r * 0.18f, food.z, rotYDeg = spinDeg, rotXDeg = 22f,
                        sx = r * 0.90f, sy = r * 0.44f, sz = r * 0.90f,
                        primary = col1, secondary = DONUT_PINK_RGB, belly = EYE_CATCHLIGHT_RGB, metallic = 0.58f, emissive = 0.34f)
                    for (si in 0..5) {
                        val sa = spinRad + si * 1.0472f
                        val spCol = when (si % 3) {
                            0 -> LOOT_GLOW_GOLD_RGB
                            1 -> ZAMO_CYAN_RGB
                            else -> EYE_CATCHLIGHT_RGB
                        }
                        drawMeshPart(sphereMesh,
                            food.x + cos(sa) * r * 0.84f, y + r * 0.38f, food.z + sin(sa) * r * 0.84f,
                            sx = r * 0.13f, sy = r * 0.09f, sz = r * 0.13f,
                            primary = spCol, secondary = EYE_CATCHLIGHT_RGB, belly = spCol,
                            metallic = 0.36f, emissive = 0.42f)
                    }
                }
                FoodType.PIZZA -> {
                    // Cheesy triangular pizza wedge with golden crust, pepperoni discs & basil leaf
                    drawMeshPart(coneMesh, food.x, y + r * 0.08f, food.z,
                        rotYDeg = spinDeg, rotXDeg = 82f,
                        sx = r * 1.08f, sy = r * 1.65f, sz = r * 0.30f,
                        primary = col1, secondary = CHEESE_GOLD_RGB, belly = LOOT_GLOW_GOLD_RGB, metallic = 0.28f, emissive = 0.28f)
                    drawMeshPart(cylinderMesh, food.x, y + r * 0.20f, food.z - r * 0.72f * cYaw,
                        rotYDeg = spinDeg, rotZDeg = 90f,
                        sx = r * 0.26f, sy = r * 1.24f, sz = r * 0.26f,
                        primary = BUN_TOAST_RGB, secondary = col1, belly = BUN_TOAST_RGB, metallic = 0.20f, emissive = 0.18f)
                    for (pi in 0..2) {
                        val ox = (pi - 1) * r * 0.34f
                        val oz = if (pi == 1) 0.14f * r else -0.26f * r
                        drawMeshPart(cylinderMesh,
                            food.x + ox * cYaw - oz * sYaw, y + r * 0.22f, food.z + ox * sYaw + oz * cYaw,
                            rotYDeg = spinDeg,
                            sx = r * 0.28f, sy = r * 0.10f, sz = r * 0.28f,
                            primary = col2, secondary = APPLE_GLOSS_RGB, belly = col2, metallic = 0.32f, emissive = 0.24f)
                    }
                    drawMeshPart(sphereMesh, food.x, y + r * 0.28f, food.z,
                        rotYDeg = spinDeg + 15f,
                        sx = r * 0.24f, sy = r * 0.08f, sz = r * 0.15f,
                        primary = LEAF_LIME_RGB, secondary = SKILL_HEAL_RGB, belly = LEAF_LIME_RGB, metallic = 0.22f, emissive = 0.26f)
                }
                FoodType.WATERMELON -> {
                    // Juicy watermelon wedge: green rind arc, pale rim, bright coral flesh & glossy seeds
                    drawMeshPart(coneMesh, food.x, y + r * 0.12f, food.z,
                        rotYDeg = spinDeg, rotXDeg = 180f,
                        sx = r * 1.12f, sy = r * 1.10f, sz = r * 0.46f,
                        primary = col1, secondary = STRAWBERRY_TIP_RGB, belly = col1, metallic = 0.40f, emissive = 0.28f)
                    drawMeshPart(cylinderMesh, food.x, y + r * 0.56f, food.z,
                        rotYDeg = spinDeg, rotXDeg = 90f,
                        sx = r * 1.18f, sy = r * 0.48f, sz = r * 0.22f,
                        primary = EYE_CATCHLIGHT_RGB, secondary = LEAF_LIME_RGB, belly = EYE_CATCHLIGHT_RGB, metallic = 0.20f, emissive = 0.18f)
                    drawMeshPart(cylinderMesh, food.x, y + r * 0.68f, food.z,
                        rotYDeg = spinDeg, rotXDeg = 90f,
                        sx = r * 1.24f, sy = r * 0.50f, sz = r * 0.22f,
                        primary = col2, secondary = LEAF_LIME_RGB, belly = col2, metallic = 0.34f, emissive = 0.24f)
                    for (si in -1..1) {
                        val ox = si * r * 0.34f
                        drawMeshPart(sphereMesh,
                            food.x + ox * cYaw, y + r * 0.08f, food.z + ox * sYaw + r * 0.24f,
                            sx = r * 0.10f, sy = r * 0.14f, sz = r * 0.08f,
                            primary = NORI_DARK_RGB, secondary = ROLL_DARK_RGB, belly = NORI_DARK_RGB, metallic = 0.50f, emissive = 0.08f)
                    }
                }
                FoodType.SUSHI -> {
                    // Gourmet salmon nigiri/maki: crisp nori wrap, fluffy rice bed, bright salmon slab & wasabi pearl
                    drawMeshPart(cylinderMesh, food.x, y - r * 0.08f, food.z, rotYDeg = spinDeg,
                        sx = r * 1.08f, sy = r * 0.58f, sz = r * 0.84f,
                        primary = col2, secondary = EYE_CATCHLIGHT_RGB, belly = col2, metallic = 0.22f, emissive = 0.26f)
                    drawMeshPart(cylinderMesh, food.x, y - r * 0.08f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.54f, sy = r * 0.66f, sz = r * 0.90f,
                        primary = NORI_DARK_RGB, secondary = STEM_BROWN, belly = NORI_DARK_RGB, metallic = 0.30f, emissive = 0.12f)
                    drawMeshPart(sphereMesh, food.x, y + r * 0.32f, food.z, rotYDeg = spinDeg,
                        sx = r * 1.24f, sy = r * 0.34f, sz = r * 0.80f,
                        primary = col1, secondary = SALMON_GLOSS_RGB, belly = EYE_CATCHLIGHT_RGB, metallic = 0.48f, emissive = 0.32f)
                    drawMeshPart(sphereMesh, food.x + r * 0.42f * cYaw, y + r * 0.44f, food.z - r * 0.42f * sYaw,
                        sx = r * 0.22f, sy = r * 0.18f, sz = r * 0.22f,
                        primary = LEAF_LIME_RGB, secondary = SKILL_HEAL_RGB, belly = LEAF_LIME_RGB, metallic = 0.28f, emissive = 0.28f)
                }
                FoodType.ICE_CREAM -> {
                    // Waffle cone topped with twin mint & strawberry scoops and a shiny cherry
                    drawMeshPart(coneMesh, food.x, y - r * 0.28f, food.z, rotYDeg = spinDeg, rotXDeg = 180f,
                        sx = r * 0.66f, sy = r * 1.18f, sz = r * 0.66f,
                        primary = col2, secondary = BUN_TOAST_RGB, belly = col2, metallic = 0.22f, emissive = 0.18f)
                    drawMeshPart(sphereMesh, food.x, y + r * 0.26f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.78f, sy = r * 0.66f, sz = r * 0.78f,
                        primary = col1, secondary = EYE_CATCHLIGHT_RGB, belly = col1, metallic = 0.40f, emissive = 0.30f)
                    drawMeshPart(sphereMesh, food.x, y + r * 0.70f, food.z, rotYDeg = spinDeg,
                        sx = r * 0.62f, sy = r * 0.56f, sz = r * 0.62f,
                        primary = DONUT_PINK_RGB, secondary = EYE_CATCHLIGHT_RGB, belly = DONUT_PINK_RGB, metallic = 0.44f, emissive = 0.32f)
                    drawMeshPart(sphereMesh, food.x, y + r * 1.12f, food.z,
                        sx = r * 0.24f, sy = r * 0.24f, sz = r * 0.24f,
                        primary = WATERMELON_RED_RGB, secondary = APPLE_GLOSS_RGB, belly = WATERMELON_RED_RGB, metallic = 0.64f, emissive = 0.36f)
                }
                FoodType.GOLDEN_FRUIT -> {
                    val pulse = 1f + 0.10f * sin(timeSec * 5f + food.bobPhase)
                    drawMeshPart(torusMesh, food.x, 0.07f, food.z, sx = r * 1.48f * pulse, sy = 0.08f, sz = r * 1.48f * pulse,
                        primary = col2, secondary = EYE_CATCHLIGHT_RGB, belly = col2, metallic = 0.90f, emissive = 0.72f)
                    drawMeshPart(sphereMesh, food.x, y + 0.18f, food.z, rotYDeg = spinDeg, sx = r * 1.08f, sy = r * 1.08f, sz = r * 1.08f,
                        primary = col1, secondary = col2, belly = col1, metallic = 0.96f, emissive = 0.52f)
                    drawMeshPart(torusMesh, food.x, y + 0.18f, food.z, rotYDeg = spinDeg * 1.5f, rotXDeg = 55f,
                        sx = r * 1.42f, sy = r * 1.42f, sz = r * 1.42f,
                        primary = col2, secondary = EYE_CATCHLIGHT_RGB, belly = col2, metallic = 0.94f, emissive = 0.78f)
                }
                FoodType.GOLD_COIN -> {
                    val pulse = 1f + 0.10f * sin(timeSec * 5.5f + food.bobPhase)
                    drawMeshPart(torusMesh, food.x, 0.06f, food.z, sx = r * 1.32f * pulse, sy = 0.07f, sz = r * 1.32f * pulse,
                        primary = col1, secondary = EYE_CATCHLIGHT_RGB, belly = col2, metallic = 0.85f, emissive = 0.65f)
                    drawMeshPart(cylinderMesh, food.x, y + 0.14f, food.z, rotYDeg = spinDeg * 1.65f, rotXDeg = 90f,
                        sx = r * 1.12f, sy = r * 0.28f, sz = r * 1.12f,
                        primary = col1, secondary = col2, belly = col1, metallic = 0.98f, emissive = 0.48f)
                    drawMeshPart(torusMesh, food.x, y + 0.14f, food.z, rotYDeg = spinDeg * 1.65f, rotXDeg = 90f,
                        sx = r * 1.10f, sy = r * 0.20f, sz = r * 1.10f,
                        primary = EYE_CATCHLIGHT_RGB, secondary = col1, belly = col2, metallic = 0.98f, emissive = 0.58f)
                }
                FoodType.ENERGY_ORB, FoodType.SNAKE_DROP -> {
                    val pulse = 1f + 0.12f * sin(timeSec * 5.5f + food.bobPhase)
                    drawMeshPart(sphereMesh, food.x, y, food.z, sx = r * pulse, sy = r * pulse, sz = r * pulse,
                        primary = col1, secondary = EYE_CATCHLIGHT_RGB, belly = col2, metallic = 0.55f, emissive = 0.86f)
                    drawMeshPart(torusMesh, food.x, y, food.z, rotYDeg = spinDeg * 1.2f, rotXDeg = 35f,
                        sx = r * 1.26f * pulse, sy = 0.12f, sz = r * 1.26f * pulse,
                        primary = col2, secondary = col1, belly = EYE_CATCHLIGHT_RGB, metallic = 0.55f, emissive = 0.72f)
                }
            }
        }
    }

    private fun drawSkillPickups(timeSec: Float) {
        val pickups = simulation.skillPickups
        if (pickups.isEmpty()) return
        for (i in pickups.indices) {
            val pickup = pickups[i]
            if (!pickup.active || !isVisible(pickup.x, pickup.z, 3.2f)) continue
            val col = pickup.skill.accentRgb
            val bob = sin(timeSec * 2.8f + pickup.bobPhase) * 0.24f
            val py = 1.48f + bob
            val spinDeg = (timeSec * 62f + pickup.bobPhase * 57f) % 360f
            val spinRad = Math.toRadians(spinDeg.toDouble()).toFloat()
            val cYaw = cos(spinRad)
            val sYaw = sin(spinRad)
            val pulse = 0.90f + 0.12f * sin(timeSec * 4.4f + pickup.bobPhase)

            // Soft glowing ground halo ring + tilted orbital ring
            drawMeshPart(
                mesh = torusMesh,
                tx = pickup.x, ty = 0.08f, tz = pickup.z,
                sx = 1.50f * pulse, sy = 0.14f, sz = 1.50f * pulse,
                primary = col, secondary = EYE_CATCHLIGHT_RGB, belly = col,
                metallic = 0.35f, emissive = 0.94f,
            )
            drawMeshPart(
                mesh = torusMesh,
                tx = pickup.x, ty = py, tz = pickup.z,
                rotYDeg = spinDeg * 1.35f, rotXDeg = 68f,
                sx = 1.12f, sy = 0.22f, sz = 1.12f,
                primary = col, secondary = EYE_CATCHLIGHT_RGB, belly = col,
                metallic = 0.50f, emissive = 0.92f,
            )

            when (pickup.skill) {
                SkillType.MAGNET -> {
                    // Horseshoe U-Magnet with silver magnetic tips
                    for (side in EYE_SIDES) {
                        val lx = side * 0.34f
                        val wx = pickup.x + lx * cYaw
                        val wz = pickup.z - lx * sYaw
                        drawMeshPart(
                            mesh = cylinderMesh,
                            tx = wx, ty = py + 0.12f, tz = wz,
                            rotYDeg = spinDeg,
                            sx = 0.16f, sy = 0.62f, sz = 0.16f,
                            primary = col, secondary = GOLD_PIL_A, belly = col,
                            metallic = 0.92f, emissive = 0.85f,
                        )
                        drawMeshPart(
                            mesh = cylinderMesh,
                            tx = wx, ty = py + 0.48f, tz = wz,
                            rotYDeg = spinDeg,
                            sx = 0.17f, sy = 0.18f, sz = 0.17f,
                            primary = EYE_CATCHLIGHT_RGB, secondary = col, belly = EYE_CATCHLIGHT_RGB,
                            metallic = 0.95f, emissive = 0.90f,
                        )
                    }
                    // Bottom curved yoke connecting the two magnetic poles
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = pickup.x, ty = py - 0.22f, tz = pickup.z,
                        rotYDeg = spinDeg, rotZDeg = 90f,
                        sx = 0.16f, sy = 0.72f, sz = 0.16f,
                        primary = col, secondary = GOLD_PIL_A, belly = col,
                        metallic = 0.92f, emissive = 0.85f,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = pickup.x, ty = py - 0.22f, tz = pickup.z,
                        sx = 0.22f, sy = 0.20f, sz = 0.22f,
                        primary = col, secondary = EYE_CATCHLIGHT_RGB, belly = col,
                        metallic = 0.90f, emissive = 0.92f,
                    )
                }
                SkillType.GHOST -> {
                    // Translucent floating cyan Ghost icon
                    GLES20.glEnable(GLES20.GL_BLEND)
                    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                    setMeshMaterial(
                        primary = col,
                        secondary = EYE_CATCHLIGHT_RGB,
                        belly = col,
                        metallic = 0.25f,
                        emissive = 0.96f,
                        patternType = 0,
                        alpha = 0.68f,
                    )
                    sphereMesh?.let { sm ->
                        drawMeshTransformOnly(
                            mesh = sm,
                            tx = pickup.x, ty = py + 0.18f, tz = pickup.z,
                            rotYDeg = spinDeg,
                            sx = 0.44f, sy = 0.48f, sz = 0.44f,
                        )
                    }
                    cylinderMesh?.let { cm ->
                        drawMeshTransformOnly(
                            mesh = cm,
                            tx = pickup.x, ty = py - 0.08f, tz = pickup.z,
                            rotYDeg = spinDeg,
                            sx = 0.43f, sy = 0.48f, sz = 0.43f,
                        )
                    }
                    GLES20.glDisable(GLES20.GL_BLEND)
                    // Expressive ghost eyes on front face
                    for (side in EYE_SIDES) {
                        val lx = side * 0.15f
                        val lz = 0.38f
                        val ex = pickup.x + lx * cYaw + lz * sYaw
                        val ez = pickup.z - lx * sYaw + lz * cYaw
                        drawMeshPart(
                            mesh = sphereMesh,
                            tx = ex, ty = py + 0.20f, tz = ez,
                            sx = 0.08f, sy = 0.10f, sz = 0.08f,
                            primary = PUPIL_BLACK_RGB, secondary = EYE_CATCHLIGHT_RGB, belly = PUPIL_BLACK_RGB,
                            metallic = 0.2f, emissive = 0.1f,
                        )
                    }
                }
                SkillType.SHIELD -> {
                    // Glowing emerald Shield crest + reinforced rim
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = pickup.x, ty = py, tz = pickup.z,
                        rotYDeg = spinDeg, rotXDeg = 90f,
                        sx = 0.56f, sy = 0.16f, sz = 0.64f,
                        primary = col, secondary = EYE_CATCHLIGHT_RGB, belly = col,
                        metallic = 0.85f, emissive = 0.88f,
                    )
                    drawMeshPart(
                        mesh = torusMesh,
                        tx = pickup.x, ty = py, tz = pickup.z,
                        rotYDeg = spinDeg, rotXDeg = 90f,
                        sx = 0.60f, sy = 0.24f, sz = 0.66f,
                        primary = EYE_CATCHLIGHT_RGB, secondary = col, belly = EYE_CATCHLIGHT_RGB,
                        metallic = 0.90f, emissive = 0.95f,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = pickup.x, ty = py, tz = pickup.z,
                        sx = 0.24f, sy = 0.24f, sz = 0.24f,
                        primary = EYE_CATCHLIGHT_RGB, secondary = col, belly = EYE_CATCHLIGHT_RGB,
                        metallic = 0.92f, emissive = 0.98f,
                    )
                }
                SkillType.FAT -> {
                    // 4-way outward expand arrows around molten orange core
                    val expand = 0.36f + 0.08f * sin(timeSec * 5.2f + pickup.bobPhase)
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = pickup.x, ty = py, tz = pickup.z,
                        sx = 0.32f, sy = 0.32f, sz = 0.32f,
                        primary = col, secondary = GOLD_ORB_A, belly = col,
                        metallic = 0.72f, emissive = 0.92f,
                    )
                    for (k in 0..3) {
                        val ang = spinRad + k * (PI.toFloat() * 0.5f)
                        val ax = pickup.x + cos(ang) * expand
                        val az = pickup.z + sin(ang) * expand
                        drawMeshPart(
                            mesh = coneMesh,
                            tx = ax, ty = py, tz = az,
                            rotYDeg = Math3D.angleRadToYawDeg(ang), rotXDeg = 90f,
                            sx = 0.16f, sy = 0.36f, sz = 0.16f,
                            primary = col, secondary = GOLD_ORB_A, belly = EYE_CATCHLIGHT_RGB,
                            metallic = 0.80f, emissive = 0.95f,
                        )
                    }
                }
                SkillType.SPEED -> {
                    // 3D Lightning Bolt silhouette
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = pickup.x + 0.08f * cYaw, ty = py + 0.26f, tz = pickup.z - 0.08f * sYaw,
                        rotYDeg = spinDeg, rotZDeg = -28f,
                        sx = 0.14f, sy = 0.54f, sz = 0.14f,
                        primary = col, secondary = EYE_CATCHLIGHT_RGB, belly = col,
                        metallic = 0.75f, emissive = 0.98f,
                    )
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = pickup.x - 0.02f * cYaw, ty = py + 0.02f, tz = pickup.z + 0.02f * sYaw,
                        rotYDeg = spinDeg, rotZDeg = 68f,
                        sx = 0.13f, sy = 0.34f, sz = 0.13f,
                        primary = EYE_CATCHLIGHT_RGB, secondary = col, belly = EYE_CATCHLIGHT_RGB,
                        metallic = 0.82f, emissive = 1.0f,
                    )
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = pickup.x - 0.08f * cYaw, ty = py - 0.28f, tz = pickup.z + 0.08f * sYaw,
                        rotYDeg = spinDeg, rotXDeg = 180f, rotZDeg = 28f,
                        sx = 0.16f, sy = 0.56f, sz = 0.16f,
                        primary = col, secondary = EYE_CATCHLIGHT_RGB, belly = col,
                        metallic = 0.78f, emissive = 0.98f,
                    )
                }
                SkillType.HEALING -> {
                    // Glowing emerald Medical Cross emblem
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = pickup.x, ty = py, tz = pickup.z,
                        rotYDeg = spinDeg,
                        sx = 0.20f, sy = 0.96f, sz = 0.20f,
                        primary = col, secondary = EYE_CATCHLIGHT_RGB, belly = col,
                        metallic = 0.45f, emissive = 0.96f,
                    )
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = pickup.x, ty = py, tz = pickup.z,
                        rotYDeg = spinDeg, rotZDeg = 90f,
                        sx = 0.20f, sy = 0.96f, sz = 0.20f,
                        primary = col, secondary = EYE_CATCHLIGHT_RGB, belly = col,
                        metallic = 0.45f, emissive = 0.96f,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = pickup.x, ty = py, tz = pickup.z,
                        sx = 0.28f, sy = 0.28f, sz = 0.28f,
                        primary = EYE_CATCHLIGHT_RGB, secondary = col, belly = EYE_CATCHLIGHT_RGB,
                        metallic = 0.6f, emissive = 1.0f,
                    )
                }
                SkillType.SCORE_5X -> {
                    // Rotating golden 5X multiplier medallion (outer ring + crossed star + gem core)
                    drawMeshPart(
                        mesh = torusMesh,
                        tx = pickup.x, ty = py, tz = pickup.z,
                        rotYDeg = spinDeg * 1.25f, rotXDeg = 20f,
                        sx = 0.64f, sy = 0.20f, sz = 0.64f,
                        primary = GOLD_ORB_A, secondary = EYE_CATCHLIGHT_RGB, belly = LOOT_GLOW_AMBER_RGB,
                        metallic = 0.94f, emissive = 0.96f,
                    )
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = pickup.x, ty = py, tz = pickup.z,
                        rotYDeg = spinDeg * 1.5f, rotZDeg = 45f,
                        sx = 0.18f, sy = 0.88f, sz = 0.18f,
                        primary = col, secondary = EYE_CATCHLIGHT_RGB, belly = col,
                        metallic = 0.88f, emissive = 1.0f,
                    )
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = pickup.x, ty = py, tz = pickup.z,
                        rotYDeg = spinDeg * 1.5f, rotZDeg = -45f,
                        sx = 0.18f, sy = 0.88f, sz = 0.18f,
                        primary = col, secondary = EYE_CATCHLIGHT_RGB, belly = col,
                        metallic = 0.88f, emissive = 1.0f,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = pickup.x, ty = py, tz = pickup.z,
                        sx = 0.30f, sy = 0.30f, sz = 0.30f,
                        primary = EYE_CATCHLIGHT_RGB, secondary = GOLD_ORB_A, belly = LOOT_GLOW_GOLD_RGB,
                        metallic = 0.95f, emissive = 1.0f,
                    )
                }
                SkillType.MYSTERY -> {
                    // Glowing Golden Question Mark (?) floating mystery pickup
                    drawMeshPart(
                        mesh = torusMesh,
                        tx = pickup.x, ty = py + 0.30f, tz = pickup.z,
                        rotYDeg = spinDeg, rotXDeg = 90f,
                        sx = 0.36f, sy = 0.24f, sz = 0.36f,
                        primary = col, secondary = GOLD_ORB_A, belly = EYE_CATCHLIGHT_RGB,
                        metallic = 0.88f, emissive = 1.0f,
                    )
                    drawMeshPart(
                        mesh = cylinderMesh,
                        tx = pickup.x, ty = py - 0.04f, tz = pickup.z,
                        rotYDeg = spinDeg,
                        sx = 0.14f, sy = 0.42f, sz = 0.14f,
                        primary = col, secondary = EYE_CATCHLIGHT_RGB, belly = col,
                        metallic = 0.88f, emissive = 1.0f,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = pickup.x, ty = py - 0.42f, tz = pickup.z,
                        sx = 0.18f, sy = 0.18f, sz = 0.18f,
                        primary = EYE_CATCHLIGHT_RGB, secondary = col, belly = col,
                        metallic = 0.90f, emissive = 1.0f,
                    )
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
            val isVictoryChamp = snake.isPlayer && simulation.matchEnded && simulation.lastEndResult?.victory == true
            val boostGlow = if (isVictoryChamp) 0.42f else 0f
            val invulnBlink = if (snake.invulnTimer > 0f && ((timeSec * 12f).toInt() % 2 == 0)) 0.35f else 0f
            val drawBossRedOutline = snake.isBoss
            val drawBtHumanOutline = !drawBossRedOutline && simulation.gameMode == GameMode.BLUETOOTH_MULTIPLAYER && snake.isHumanOpponent
            val legendaryOutlineRgb = if (!drawBossRedOutline && !drawBtHumanOutline) skin.outlineRgb else null
            val activeOutlineRgb = when {
                drawBossRedOutline -> BOSS_OUTLINE_RGB
                drawBtHumanOutline -> BT_OPPONENT_OUTLINE_RGB
                legendaryOutlineRgb != null -> legendaryOutlineRgb
                else -> null
            }

            val segs = snake.segments
            val hasActiveSkill = snake.activeSkillId.isNotBlank() && (snake.activeSkillTimer > 0f || snake.isRemoteMultiplayer)
            val isGhost = hasActiveSkill && snake.activeSkillId == "ghost"
            val isFat = hasActiveSkill && snake.activeSkillId == "fat"
            val snakeAlpha = if (isGhost) 0.42f else 1f
            if (linkMesh != null && meshProgram != 0 && segs.isNotEmpty()) {
                if (isGhost) {
                    GLES20.glEnable(GLES20.GL_BLEND)
                    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                }
                setMeshMaterial(
                    primary = skin.primaryRgb,
                    secondary = skin.secondaryRgb,
                    belly = skin.bellyRgb,
                    metallic = skin.metallic,
                    emissive = skin.emissive + boostGlow + invulnBlink + (if (isGhost) 0.34f else 0f),
                    patternType = skin.patternType + 1,
                    alpha = snakeAlpha,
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
                        val growScale = if (i <= 2) 1f + snake.growPulse * 0.04f else 1f
                        val lodRadiusBoost = if (!isTail && i > skipTailAfter) 1.14f else 1f
                        val r = seg.radius * (if (isHead) 1.18f else 1f) * growScale * lodRadiusBoost
                        val celebWave = if (isVictoryChamp) sin(timeSec * 6.5f - i * 0.45f) * r * 0.22f + r * 0.16f else 0f
                        val breathWave = if (isHead) {
                            celebWave
                        } else {
                            sin(timeSec * 5.2f - i * 0.52f) * r * 0.045f + celebWave
                        }
                        val y = r * 0.78f + breathWave
                        val bankWeight = if (i <= 4) (1f - i * 0.18f) else 0.20f
                        val rollDeg = snake.bankAngleDeg * bankWeight
                        val pitchDeg = 0f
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
                if (isGhost) {
                    GLES20.glDisable(GLES20.GL_BLEND)
                }

                // Draw armored dorsal dragon spikes & energy fins for Zamo, Lishu, and Zaman
                if (skin.isLegendary && activeQuality != GraphicsQuality.LOW) {
                    val spikeStep = if (segs.size > 44) 3 else 2
                    var si = 2
                    while (si < lastIdx) {
                        val seg = segs[si]
                        if (isVisible(seg.x, seg.z, seg.radius * 2f)) {
                            val sy = seg.radius * 0.78f + sin(timeSec * 5.2f - si * 0.52f) * seg.radius * 0.045f
                            drawLegendarySegmentSpike(
                                skinId = skin.id,
                                x = seg.x,
                                y = sy,
                                z = seg.z,
                                angleRad = seg.angle,
                                segRadius = seg.radius,
                                timeSec = timeSec,
                                segIndex = si,
                            )
                        }
                        si += spikeStep
                    }
                }

                // Glowing outline pass: vivid red border for Boss & BT human opponent, orange for Fat, or theme outline for Legendary
                val resolvedOutline = if (isFat && activeOutlineRgb == null) FAT_OUTLINE_RGB else activeOutlineRgb
                if (resolvedOutline != null && !isGhost) {
                    val outlineAlpha = when {
                        drawBossRedOutline -> 0.74f + 0.20f * sin(timeSec * 6.5f)
                        drawBtHumanOutline -> 0.78f + 0.14f * sin(timeSec * 6.0f)
                        isFat -> 0.46f + 0.16f * sin(timeSec * 6f)
                        else -> 0.40f + 0.14f * sin(timeSec * 4.5f)
                    }
                    val outlineScale = if (drawBossRedOutline || drawBtHumanOutline) 1.18f else 1.11f
                    GLES20.glEnable(GLES20.GL_BLEND)
                    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                    GLES20.glDepthMask(false)
                    GLES20.glCullFace(GLES20.GL_FRONT)
                    setMeshMaterial(
                        primary = resolvedOutline,
                        secondary = resolvedOutline,
                        belly = resolvedOutline,
                        metallic = 0f,
                        emissive = if (drawBossRedOutline || drawBtHumanOutline) 0.94f else 0.42f,
                        patternType = -1,
                        alpha = outlineAlpha,
                    )
                    var oi = lastIdx
                    while (oi >= 0) {
                        val seg = segs[oi]
                        if (isVisible(seg.x, seg.z, seg.radius * 2f)) {
                            val isHead = oi == 0
                            val isTail = oi == lastIdx && lastIdx >= 2
                            val growScale = if (oi <= 2) 1f + snake.growPulse * 0.04f else 1f
                            val lodRadiusBoost = if (!isTail && oi > skipTailAfter) 1.14f else 1f
                            val r = seg.radius * (if (isHead) 1.18f else 1f) * growScale * lodRadiusBoost
                            val breathWave = if (isHead) {
                                0f
                            } else {
                                sin(timeSec * 5.2f - oi * 0.52f) * r * 0.045f
                            }
                            val y = r * 0.78f + breathWave
                            val bankWeight = if (oi <= 4) (1f - oi * 0.18f) else 0.20f
                            val rollDeg = snake.bankAngleDeg * bankWeight
                            val pitchDeg = 0f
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
                                sx = r * outlineScale,
                                sy = r * (if (isHead) 0.92f else 0.90f) * outlineScale,
                                sz = r * (if (isHead) 1.14f else if (isTail) 1.12f else 1.28f) * (outlineScale - 0.03f),
                                segPhase = oi * 0.55f,
                            )
                        }
                        oi -= if (oi > skipTailAfter + 1) 2 else 1
                    }
                    GLES20.glCullFace(GLES20.GL_BACK)
                    GLES20.glDepthMask(true)
                    GLES20.glDisable(GLES20.GL_BLEND)
                }
            }

            if (segs.isNotEmpty()) {
                val head = segs[0]
                if (isVisible(head.x, head.z, 3f)) {
                    // Lock face details to the EXACT same head position, angle, scale & wave as the head mesh (zero face lag)
                    val headGrowScale = 1f + snake.growPulse * 0.04f
                    val hr = head.radius * 1.18f * headGrowScale
                    val celebWave = if (isVictoryChamp) sin(timeSec * 6.5f) * hr * 0.22f + hr * 0.16f else 0f
                    val hy = hr * 0.78f + celebWave
                    drawSnakeHeadDetails(
                        headX = head.x,
                        headY = hy,
                        headZ = head.z,
                        headAngle = head.angle,
                        headRadius = hr,
                        skinId = snake.skinId,
                        eye = eye,
                        acc = acc,
                        timeSec = timeSec,
                        isBoosting = false,
                        animOffset = snake.id * 0.9f,
                    )
                    if (hasActiveSkill) {
                        drawActiveSkillEffect(
                            skillId = snake.activeSkillId,
                            headX = head.x,
                            headY = hy,
                            headZ = head.z,
                            headAngle = snake.angle,
                            headRadius = hr,
                            timeSec = timeSec,
                        )
                    }
                    if (snake.isBoss) {
                        drawFloatingBossCrown(
                            headX = head.x,
                            headY = hy,
                            headZ = head.z,
                            headRadius = hr,
                            timeSec = timeSec,
                        )
                    }
                }
            }
        }
    }

    private fun drawActiveSkillEffect(
        skillId: String,
        headX: Float,
        headY: Float,
        headZ: Float,
        headAngle: Float,
        headRadius: Float,
        timeSec: Float,
    ) {
        when (skillId) {
            "shield" -> {
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                GLES20.glDepthMask(false)
                setMeshMaterial(
                    primary = SKILL_SHIELD_RGB,
                    secondary = EYE_CATCHLIGHT_RGB,
                    belly = SKILL_SHIELD_RGB,
                    metallic = 0.25f,
                    emissive = 0.92f,
                    patternType = -1,
                    alpha = 0.26f + 0.06f * sin(timeSec * 6f),
                )
                sphereMesh?.let { sm ->
                    drawMeshTransformOnly(
                        mesh = sm,
                        tx = headX, ty = headY, tz = headZ,
                        rotYDeg = timeSec * 50f,
                        sx = headRadius * 2.15f, sy = headRadius * 1.95f, sz = headRadius * 2.15f,
                    )
                }
                GLES20.glDepthMask(true)
                GLES20.glDisable(GLES20.GL_BLEND)
                drawMeshPart(
                    mesh = torusMesh,
                    tx = headX, ty = headY, tz = headZ,
                    rotYDeg = timeSec * 120f, rotXDeg = 18f,
                    sx = headRadius * 2.05f, sy = headRadius * 0.65f, sz = headRadius * 2.05f,
                    primary = SKILL_SHIELD_RGB, secondary = EYE_CATCHLIGHT_RGB, belly = SKILL_SHIELD_RGB,
                    metallic = 0.65f, emissive = 0.95f,
                )
            }
            "magnet" -> {
                val pulseR = 1.65f + ((timeSec * 1.5f) % 1f) * 1.45f
                drawMeshPart(
                    mesh = torusMesh,
                    tx = headX, ty = headY * 0.55f, tz = headZ,
                    rotYDeg = timeSec * 140f,
                    sx = headRadius * pulseR, sy = headRadius * 0.45f, sz = headRadius * pulseR,
                    primary = GOLD_ORB_A, secondary = GOLD_ORB_C, belly = GOLD_ORB_A,
                    metallic = 0.9f, emissive = 0.92f,
                )
            }
            "speed" -> {
                // Intentionally clean: no speed jet ring or glowing trail streaks during Speed Surge
            }
            "healing" -> {
                val pulseR = 1.35f + 0.35f * sin(timeSec * 6.0f)
                drawMeshPart(
                    mesh = torusMesh,
                    tx = headX, ty = headY * 0.65f, tz = headZ,
                    rotYDeg = timeSec * 90f,
                    sx = headRadius * pulseR, sy = headRadius * 0.35f, sz = headRadius * pulseR,
                    primary = SKILL_HEAL_RGB, secondary = EYE_CATCHLIGHT_RGB, belly = SKILL_HEAL_RGB,
                    metallic = 0.4f, emissive = 0.96f,
                )
            }
            "score_5x" -> {
                val pulseR = 1.48f + 0.22f * sin(timeSec * 7.2f)
                drawMeshPart(
                    mesh = torusMesh,
                    tx = headX, ty = headY * 0.58f, tz = headZ,
                    rotYDeg = timeSec * 165f,
                    sx = headRadius * pulseR, sy = headRadius * 0.26f, sz = headRadius * pulseR,
                    primary = GOLD_ORB_A, secondary = EYE_CATCHLIGHT_RGB, belly = LOOT_GLOW_AMBER_RGB,
                    metallic = 0.94f, emissive = 0.95f,
                )
                drawMeshPart(
                    mesh = torusMesh,
                    tx = headX, ty = headY + headRadius * 0.45f, tz = headZ,
                    rotYDeg = -timeSec * 140f, rotXDeg = 22f,
                    sx = headRadius * 1.18f, sy = headRadius * 0.16f, sz = headRadius * 1.18f,
                    primary = LOOT_GLOW_GOLD_RGB, secondary = EYE_CATCHLIGHT_RGB, belly = GOLD_ORB_A,
                    metallic = 0.92f, emissive = 0.92f,
                )
            }
        }
    }

    private fun drawFloatingBossCrown(
        headX: Float,
        headY: Float,
        headZ: Float,
        headRadius: Float,
        timeSec: Float,
    ) {
        val hoverBob = sin(timeSec * 3.8f) * headRadius * 0.12f
        val cy = headY + headRadius * 1.48f + hoverBob
        val spinRad = timeSec * 0.85f
        val spinDeg = Math.toDegrees(spinRad.toDouble()).toFloat()

        // Glowing golden base band
        drawMeshPart(
            mesh = cylinderMesh,
            tx = headX, ty = cy, tz = headZ,
            rotYDeg = spinDeg,
            sx = headRadius * 0.78f, sy = headRadius * 0.30f, sz = headRadius * 0.78f,
            primary = GOLD_ORB_A, secondary = GOLD_PIL_A, belly = GOLD_ORB_C,
            metallic = 0.98f, emissive = 0.65f,
        )
        // Outer golden rim ring
        drawMeshPart(
            mesh = torusMesh,
            tx = headX, ty = cy - headRadius * 0.06f, tz = headZ,
            rotYDeg = spinDeg,
            sx = headRadius * 0.84f, sy = headRadius * 0.42f, sz = headRadius * 0.84f,
            primary = GOLD_ORB_A, secondary = BOSS_OUTLINE_RGB, belly = GOLD_ORB_C,
            metallic = 0.96f, emissive = 0.75f,
        )
        // 4 royal spires + crimson boss jewels
        for (k in 0..3) {
            val a = spinRad + k * (PI.toFloat() * 0.5f)
            val px = headX + cos(a) * headRadius * 0.55f
            val pz = headZ + sin(a) * headRadius * 0.55f
            drawMeshPart(
                mesh = coneMesh,
                tx = px, ty = cy + headRadius * 0.34f, tz = pz,
                sx = headRadius * 0.16f, sy = headRadius * 0.48f, sz = headRadius * 0.16f,
                primary = GOLD_ORB_A, secondary = GOLD_PIL_A, belly = GOLD_ORB_C,
                metallic = 0.98f, emissive = 0.65f,
            )
            drawMeshPart(
                mesh = sphereMesh,
                tx = px, ty = cy + headRadius * 0.58f, tz = pz,
                sx = headRadius * 0.11f, sy = headRadius * 0.11f, sz = headRadius * 0.11f,
                primary = CROWN_JEWEL_RGB, secondary = BOSS_OUTLINE_RGB, belly = CROWN_JEWEL_RGB,
                metallic = 0.3f, emissive = 1.0f,
            )
        }
    }

    private fun drawLegendarySegmentSpike(
        skinId: String,
        x: Float,
        y: Float,
        z: Float,
        angleRad: Float,
        segRadius: Float,
        timeSec: Float,
        segIndex: Int,
    ) {
        val yawDeg = Math3D.angleRadToYawDeg(angleRad)
        val pulse = 0.92f + 0.16f * sin(timeSec * 5.2f - segIndex * 0.55f)
        when (skinId) {
            "zamo" -> {
                // Imperial Astral Dragon (Void Indigo, Celestial Gold & Astral Cyan): swept gilded dorsal blades & crystal fins
                drawMeshPart(
                    mesh = coneMesh,
                    tx = x, ty = y + segRadius * 1.00f, tz = z,
                    rotYDeg = yawDeg, rotXDeg = -32f,
                    sx = segRadius * 0.19f, sy = segRadius * 0.78f * pulse, sz = segRadius * 0.28f,
                    primary = ZAMO_GOLD_RGB, secondary = ZAMO_VOID_RGB, belly = ZAMO_CYAN_RGB,
                    metallic = 0.92f, emissive = 0.84f,
                )
                if (segIndex % 4 == 2) {
                    val rightX = -sin(angleRad)
                    val rightZ = cos(angleRad)
                    for (side in EYE_SIDES) {
                        drawMeshPart(
                            mesh = coneMesh,
                            tx = x + rightX * side * segRadius * 0.45f,
                            ty = y + segRadius * 0.56f,
                            tz = z + rightZ * side * segRadius * 0.45f,
                            rotYDeg = yawDeg, rotXDeg = -22f, rotZDeg = side * -38f,
                            sx = segRadius * 0.11f, sy = segRadius * 0.48f * pulse, sz = segRadius * 0.16f,
                            primary = ZAMO_CYAN_RGB, secondary = ZAMO_GOLD_RGB, belly = ZAMO_VOID_RGB,
                            metallic = 0.90f, emissive = 0.88f,
                        )
                    }
                }
            }
            "lishu" -> {
                // Dark Horror Snake (Black & Light Green): jagged obsidian bone-spikes glowing toxic green
                drawMeshPart(
                    mesh = coneMesh,
                    tx = x, ty = y + segRadius * 1.00f, tz = z,
                    rotYDeg = yawDeg, rotXDeg = -34f,
                    sx = segRadius * 0.17f, sy = segRadius * 0.78f * pulse, sz = segRadius * 0.26f,
                    primary = LISHU_TOXIC_RGB, secondary = LISHU_DARK_RGB, belly = LISHU_DARK_RGB,
                    metallic = 0.60f, emissive = 0.88f,
                )
                if (segIndex % 4 == 2) {
                    val rightX = -sin(angleRad)
                    val rightZ = cos(angleRad)
                    for (side in EYE_SIDES) {
                        drawMeshPart(
                            mesh = coneMesh,
                            tx = x + rightX * side * segRadius * 0.44f,
                            ty = y + segRadius * 0.50f,
                            tz = z + rightZ * side * segRadius * 0.44f,
                            rotYDeg = yawDeg, rotXDeg = -28f, rotZDeg = side * -44f,
                            sx = segRadius * 0.10f, sy = segRadius * 0.44f * pulse, sz = segRadius * 0.14f,
                            primary = LISHU_DARK_RGB, secondary = LISHU_TOXIC_RGB, belly = LISHU_TOXIC_RGB,
                            metallic = 0.55f, emissive = 0.72f,
                        )
                    }
                }
            }
            "zaman" -> {
                // Lava Demon Snake (Red & Black): volcanic obsidian spines blazing with molten lava orange
                drawMeshPart(
                    mesh = coneMesh,
                    tx = x, ty = y + segRadius * 1.02f, tz = z,
                    rotYDeg = yawDeg, rotXDeg = -36f,
                    sx = segRadius * 0.21f, sy = segRadius * 0.80f * pulse, sz = segRadius * 0.30f,
                    primary = ZAMAN_LAVA_RED_RGB, secondary = ZAMAN_LAVA_ORANGE_RGB, belly = ZAMAN_OBSIDIAN_RGB,
                    metallic = 0.82f, emissive = 0.90f,
                )
                if (segIndex % 4 == 2) {
                    val rightX = -sin(angleRad)
                    val rightZ = cos(angleRad)
                    for (side in EYE_SIDES) {
                        drawMeshPart(
                            mesh = coneMesh,
                            tx = x + rightX * side * segRadius * 0.46f,
                            ty = y + segRadius * 0.54f,
                            tz = z + rightZ * side * segRadius * 0.46f,
                            rotYDeg = yawDeg, rotXDeg = -24f, rotZDeg = side * -42f,
                            sx = segRadius * 0.12f, sy = segRadius * 0.46f * pulse, sz = segRadius * 0.16f,
                            primary = ZAMAN_LAVA_ORANGE_RGB, secondary = ZAMAN_LAVA_RED_RGB, belly = ZAMAN_OBSIDIAN_RGB,
                            metallic = 0.86f, emissive = 0.92f,
                        )
                    }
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
        skinId: String,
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

        val isAstralZamo = skinId == "zamo"
        val isHorrorLishu = skinId == "lishu"
        val isLavaZaman = skinId == "zaman"

        val scleraRgb = when {
            isAstralZamo -> ZAMO_VOID_RGB
            isHorrorLishu -> LISHU_DARK_RGB
            isLavaZaman -> ZAMAN_OBSIDIAN_RGB
            else -> eye.scleraRgb
        }
        val irisRgb = when {
            isAstralZamo -> ZAMO_GOLD_RGB
            isHorrorLishu -> LISHU_TOXIC_RGB
            isLavaZaman -> ZAMAN_LAVA_ORANGE_RGB
            else -> eye.irisRgb
        }

        // Expressive, realistic 3D eyes tailored to each skin identity
        for (side in EYE_SIDES) {
            val ex = headX + fwdX * headRadius * 0.36f + rightX * side * headRadius * 0.48f
            val ez = headZ + fwdZ * headRadius * 0.36f + rightZ * side * headRadius * 0.48f
            val ey = headY + headRadius * 0.56f
            val er = headRadius * when {
                isAstralZamo -> 0.34f
                isHorrorLishu -> 0.33f
                isLavaZaman -> 0.32f
                else -> 0.31f
            }
            drawMeshPart(
                mesh = sphereMesh, tx = ex, ty = ey, tz = ez,
                rotYDeg = yawDeg + side * -12f,
                sx = er * 0.96f, sy = er * 1.02f, sz = er * 1.12f,
                primary = scleraRgb, secondary = scleraRgb, belly = scleraRgb,
                metallic = 0.35f, emissive = if (isAstralZamo || isHorrorLishu || isLavaZaman) 0.16f else 0.44f,
            )
            // Colored vivid iris clearly visible above head silhouette
            val px = ex + fwdX * er * 0.38f + rightX * side * er * 0.14f
            val pz = ez + fwdZ * er * 0.38f + rightZ * side * er * 0.14f
            val pr = er * 0.80f
            drawMeshPart(
                mesh = sphereMesh, tx = px, ty = ey + er * 0.22f, tz = pz,
                rotYDeg = yawDeg + side * -12f,
                sx = pr * 0.86f, sy = pr * 0.94f, sz = pr * 0.98f,
                primary = irisRgb, secondary = irisRgb, belly = irisRgb,
                metallic = 0.25f, emissive = if (isAstralZamo || isHorrorLishu || isLavaZaman) 0.96f else maxOf(eye.glowStrength, 0.45f),
            )
            // Sharp intimidating vertical slit pupil across all fierce combat & legendary skins
            drawMeshPart(
                mesh = sphereMesh,
                tx = px + fwdX * pr * 0.35f,
                ty = ey + er * 0.30f,
                tz = pz + fwdZ * pr * 0.35f,
                rotYDeg = yawDeg + side * -12f,
                sx = pr * 0.26f,
                sy = pr * 0.72f,
                sz = pr * 0.42f,
                primary = PUPIL_BLACK_RGB, secondary = PUPIL_BLACK_RGB, belly = PUPIL_BLACK_RGB,
                metallic = 0.92f, emissive = 0f,
            )
            // Bright glossy catchlight glint
            drawMeshPart(
                mesh = sphereMesh,
                tx = px + fwdX * pr * 0.42f + rightX * side * pr * 0.18f,
                ty = ey + er * 0.56f,
                tz = pz + fwdZ * pr * 0.42f + rightZ * side * pr * 0.18f,
                sx = pr * 0.24f,
                sy = pr * 0.24f,
                sz = pr * 0.24f,
                primary = if (isAstralZamo) ZAMO_CYAN_RGB else EYE_CATCHLIGHT_RGB,
                secondary = EYE_CATCHLIGHT_RGB,
                belly = EYE_CATCHLIGHT_RGB,
                metallic = 0.1f, emissive = 1.0f,
            )
            // Sculpted menacing supraorbital brow ridge for fierce legendary & combat expressions
            val browColor = when {
                isAstralZamo -> ZAMO_GOLD_RGB
                isLavaZaman -> ZAMAN_LAVA_RED_RGB
                isHorrorLishu -> LISHU_DARK_RGB
                else -> PUPIL_BLACK_RGB
            }
            drawMeshPart(
                mesh = cylinderMesh,
                tx = ex + fwdX * headRadius * 0.08f,
                ty = ey + er * 0.78f,
                tz = ez + fwdZ * headRadius * 0.08f,
                rotYDeg = yawDeg + side * -18f,
                rotZDeg = side * 24f,
                sx = headRadius * 0.10f,
                sy = headRadius * 0.46f,
                sz = headRadius * 0.14f,
                primary = browColor, secondary = browColor, belly = browColor,
                metallic = if (isAstralZamo) 0.92f else 0.5f,
                emissive = when {
                    isAstralZamo -> 0.72f
                    isLavaZaman -> 0.55f
                    else -> 0.12f
                },
            )

            // Sculpted dark snout nostrils
            drawMeshPart(
                mesh = sphereMesh,
                tx = headX + fwdX * headRadius * 1.04f + rightX * side * headRadius * 0.16f,
                ty = headY + headRadius * 0.20f,
                tz = headZ + fwdZ * headRadius * 1.04f + rightZ * side * headRadius * 0.16f,
                sx = headRadius * 0.06f, sy = headRadius * 0.046f, sz = headRadius * 0.08f,
                primary = PUPIL_BLACK_RGB, secondary = PUPIL_BLACK_RGB, belly = PUPIL_BLACK_RGB,
                metallic = 0.1f, emissive = 0f,
            )

            // Teeth & Fangs: jagged horror teeth for Lishu, molten demon fangs for Zaman, gilded dragon fangs for Zamo
            if (isHorrorLishu) {
                for (toothIdx in 0..2) {
                    val fwdFactor = 0.96f - toothIdx * 0.16f
                    val latFactor = 0.22f + toothIdx * 0.17f
                    val toothLen = if (toothIdx == 0) 0.54f else if (toothIdx == 1) 0.40f else 0.30f
                    val toothW = if (toothIdx == 0) 0.115f else 0.09f
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX + fwdX * headRadius * fwdFactor + rightX * side * headRadius * latFactor,
                        ty = headY - headRadius * 0.18f,
                        tz = headZ + fwdZ * headRadius * fwdFactor + rightZ * side * headRadius * latFactor,
                        rotYDeg = yawDeg,
                        rotXDeg = 160f,
                        rotZDeg = side * 10f,
                        sx = headRadius * toothW, sy = headRadius * toothLen, sz = headRadius * toothW,
                        primary = EYE_CATCHLIGHT_RGB, secondary = LISHU_TOXIC_RGB, belly = EYE_CATCHLIGHT_RGB,
                        metallic = 0.55f, emissive = 0.42f,
                    )
                }
            } else if (isLavaZaman) {
                // Sharp protruding double demon fangs
                for (toothIdx in 0..1) {
                    val fwdFactor = 0.94f - toothIdx * 0.18f
                    val latFactor = 0.24f + toothIdx * 0.16f
                    val toothLen = if (toothIdx == 0) 0.42f else 0.26f
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX + fwdX * headRadius * fwdFactor + rightX * side * headRadius * latFactor,
                        ty = headY - headRadius * 0.20f,
                        tz = headZ + fwdZ * headRadius * fwdFactor + rightZ * side * headRadius * latFactor,
                        rotYDeg = yawDeg,
                        rotXDeg = 162f,
                        sx = headRadius * 0.09f, sy = headRadius * toothLen, sz = headRadius * 0.09f,
                        primary = EYE_CATCHLIGHT_RGB, secondary = ZAMAN_LAVA_ORANGE_RGB, belly = EYE_CATCHLIGHT_RGB,
                        metallic = 0.65f, emissive = 0.36f,
                    )
                }
            } else if (isAstralZamo) {
                // Sharp gilded double astral dragon fangs
                for (toothIdx in 0..1) {
                    val fwdFactor = 0.94f - toothIdx * 0.17f
                    val latFactor = 0.23f + toothIdx * 0.16f
                    val toothLen = if (toothIdx == 0) 0.44f else 0.28f
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX + fwdX * headRadius * fwdFactor + rightX * side * headRadius * latFactor,
                        ty = headY - headRadius * 0.20f,
                        tz = headZ + fwdZ * headRadius * fwdFactor + rightZ * side * headRadius * latFactor,
                        rotYDeg = yawDeg,
                        rotXDeg = 161f,
                        sx = headRadius * 0.092f, sy = headRadius * toothLen, sz = headRadius * 0.092f,
                        primary = ZAMO_GOLD_RGB, secondary = ZAMO_CYAN_RGB, belly = ZAMO_GOLD_RGB,
                        metallic = 0.92f, emissive = 0.56f,
                    )
                }
            } else {
                drawMeshPart(
                    mesh = coneMesh,
                    tx = headX + fwdX * headRadius * 0.90f + rightX * side * headRadius * 0.24f,
                    ty = headY - headRadius * 0.20f,
                    tz = headZ + fwdZ * headRadius * 0.90f + rightZ * side * headRadius * 0.24f,
                    rotYDeg = yawDeg,
                    rotXDeg = 165f,
                    sx = headRadius * 0.056f, sy = headRadius * 0.20f, sz = headRadius * 0.056f,
                    primary = EYE_CATCHLIGHT_RGB, secondary = EYE_CATCHLIGHT_RGB, belly = EYE_CATCHLIGHT_RGB,
                    metallic = 0.65f, emissive = 0.18f,
                )
            }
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
                primary = when {
                    isHorrorLishu -> LISHU_TOXIC_RGB
                    isAstralZamo -> ZAMO_CYAN_RGB
                    else -> TONGUE_CRIMSON_RGB
                },
                secondary = when {
                    isLavaZaman -> ZAMAN_LAVA_ORANGE_RGB
                    isAstralZamo -> ZAMO_GOLD_RGB
                    else -> TONGUE_TIP_RGB
                },
                belly = if (isAstralZamo) ZAMO_VOID_RGB else TONGUE_CRIMSON_RGB,
                metallic = if (isAstralZamo) 0.45f else 0.15f,
                emissive = if (isAstralZamo) 0.85f else 0.60f,
            )
        }

        // Signature head horns & crests matching exact skin identities
        when (skinId) {
            "zamo" -> {
                // Imperial Astral Dragon: sweeping celestial-gold crown horns + floating astral-cyan orbs & cheek spines
                for (side in EYE_SIDES) {
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * headRadius * 0.22f + rightX * side * headRadius * 0.52f,
                        ty = headY + headRadius * 0.96f,
                        tz = headZ - fwdZ * headRadius * 0.22f + rightZ * side * headRadius * 0.52f,
                        rotYDeg = yawDeg, rotXDeg = -34f, rotZDeg = side * -34f,
                        sx = headRadius * 0.22f, sy = headRadius * 1.18f, sz = headRadius * 0.22f,
                        primary = ZAMO_GOLD_RGB, secondary = ZAMO_VOID_RGB, belly = ZAMO_GOLD_RGB,
                        metallic = 0.95f, emissive = 0.72f,
                    )
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = headX - fwdX * headRadius * 0.34f + rightX * side * headRadius * 0.74f,
                        ty = headY + headRadius * 1.46f + 0.06f * sin(timeSec * 5.0f + side),
                        tz = headZ - fwdZ * headRadius * 0.34f + rightZ * side * headRadius * 0.74f,
                        sx = headRadius * 0.15f, sy = headRadius * 0.15f, sz = headRadius * 0.15f,
                        primary = ZAMO_CYAN_RGB, secondary = ZAMO_GOLD_RGB, belly = ZAMO_CYAN_RGB,
                        metallic = 0.90f, emissive = 1.0f,
                    )
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * headRadius * 0.04f + rightX * side * headRadius * 0.80f,
                        ty = headY + headRadius * 0.24f,
                        tz = headZ - fwdZ * headRadius * 0.04f + rightZ * side * headRadius * 0.80f,
                        rotYDeg = yawDeg, rotXDeg = -20f, rotZDeg = side * -68f,
                        sx = headRadius * 0.12f, sy = headRadius * 0.58f, sz = headRadius * 0.16f,
                        primary = ZAMO_VOID_RGB, secondary = ZAMO_GOLD_RGB, belly = ZAMO_CYAN_RGB,
                        metallic = 0.90f, emissive = 0.74f,
                    )
                }
            }
            "lishu" -> {
                // Dark Horror Snake: crooked black & glowing light-green jagged horror horns & cheek spines
                for (side in EYE_SIDES) {
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * headRadius * 0.22f + rightX * side * headRadius * 0.52f,
                        ty = headY + headRadius * 0.94f,
                        tz = headZ - fwdZ * headRadius * 0.22f + rightZ * side * headRadius * 0.52f,
                        rotYDeg = yawDeg, rotXDeg = -34f, rotZDeg = side * -38f,
                        sx = headRadius * 0.20f, sy = headRadius * 1.18f, sz = headRadius * 0.20f,
                        primary = LISHU_DARK_RGB, secondary = LISHU_TOXIC_RGB, belly = LISHU_TOXIC_RGB,
                        metallic = 0.65f, emissive = 0.78f,
                    )
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * headRadius * 0.10f + rightX * side * headRadius * 0.78f,
                        ty = headY + headRadius * 0.24f,
                        tz = headZ - fwdZ * headRadius * 0.10f + rightZ * side * headRadius * 0.78f,
                        rotYDeg = yawDeg, rotXDeg = -20f, rotZDeg = side * -64f,
                        sx = headRadius * 0.13f, sy = headRadius * 0.66f, sz = headRadius * 0.13f,
                        primary = LISHU_TOXIC_RGB, secondary = LISHU_DARK_RGB, belly = LISHU_TOXIC_RGB,
                        metallic = 0.60f, emissive = 0.90f,
                    )
                }
            }
            "zaman" -> {
                // Lava Demon Snake: sweeping obsidian & molten red demon horns + fiery jaw crests
                for (side in EYE_SIDES) {
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * headRadius * 0.24f + rightX * side * headRadius * 0.54f,
                        ty = headY + headRadius * 0.98f,
                        tz = headZ - fwdZ * headRadius * 0.24f + rightZ * side * headRadius * 0.54f,
                        rotYDeg = yawDeg, rotXDeg = -36f, rotZDeg = side * -34f,
                        sx = headRadius * 0.24f, sy = headRadius * 1.28f, sz = headRadius * 0.24f,
                        primary = ZAMAN_OBSIDIAN_RGB, secondary = ZAMAN_LAVA_RED_RGB, belly = ZAMAN_LAVA_ORANGE_RGB,
                        metallic = 0.88f, emissive = 0.68f,
                    )
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * headRadius * 0.12f + rightX * side * headRadius * 0.82f,
                        ty = headY + headRadius * 0.28f,
                        tz = headZ - fwdZ * headRadius * 0.12f + rightZ * side * headRadius * 0.82f,
                        rotYDeg = yawDeg, rotXDeg = -24f, rotZDeg = side * -68f,
                        sx = headRadius * 0.14f, sy = headRadius * 0.72f, sz = headRadius * 0.14f,
                        primary = ZAMAN_LAVA_RED_RGB, secondary = ZAMAN_LAVA_ORANGE_RGB, belly = ZAMAN_OBSIDIAN_RGB,
                        metallic = 0.86f, emissive = 0.94f,
                    )
                }
            }
            "golden_panda" -> {
                for (side in EYE_SIDES) {
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = headX - fwdX * headRadius * 0.16f + rightX * side * headRadius * 0.58f,
                        ty = headY + headRadius * 0.82f,
                        tz = headZ - fwdZ * headRadius * 0.16f + rightZ * side * headRadius * 0.58f,
                        sx = headRadius * 0.28f, sy = headRadius * 0.28f, sz = headRadius * 0.20f,
                        primary = PANDA_AMBER_RGB, secondary = PANDA_AMBER_RGB, belly = PANDA_AMBER_RGB,
                        metallic = 0.12f, emissive = 0.14f,
                    )
                }
            }
            "arctic_fox" -> {
                for (side in EYE_SIDES) {
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * headRadius * 0.14f + rightX * side * headRadius * 0.50f,
                        ty = headY + headRadius * 0.92f,
                        tz = headZ - fwdZ * headRadius * 0.14f + rightZ * side * headRadius * 0.50f,
                        rotYDeg = yawDeg, rotXDeg = -10f, rotZDeg = side * -18f,
                        sx = headRadius * 0.24f, sy = headRadius * 0.62f, sz = headRadius * 0.22f,
                        primary = EYE_CATCHLIGHT_RGB, secondary = FOX_CRIMSON_RGB, belly = EYE_CATCHLIGHT_RGB,
                        metallic = 0.16f, emissive = 0.16f,
                    )
                }
            }
            "peacock_royal" -> {
                drawMeshPart(
                    mesh = coneMesh,
                    tx = headX - fwdX * headRadius * 0.18f,
                    ty = headY + headRadius * 1.02f,
                    tz = headZ - fwdZ * headRadius * 0.18f,
                    rotYDeg = yawDeg, rotXDeg = -20f,
                    sx = headRadius * 0.18f, sy = headRadius * 0.72f, sz = headRadius * 0.18f,
                    primary = PEACOCK_EMERALD_RGB, secondary = ZAMO_GOLD_RGB, belly = PEACOCK_EMERALD_RGB,
                    metallic = 0.68f, emissive = 0.55f,
                )
                drawMeshPart(
                    mesh = sphereMesh,
                    tx = headX - fwdX * headRadius * 0.24f,
                    ty = headY + headRadius * 1.30f,
                    tz = headZ - fwdZ * headRadius * 0.24f,
                    sx = headRadius * 0.14f, sy = headRadius * 0.14f, sz = headRadius * 0.14f,
                    primary = ZAMO_GOLD_RGB, secondary = PEACOCK_EMERALD_RGB, belly = ZAMO_GOLD_RGB,
                    metallic = 0.85f, emissive = 0.72f,
                )
            }
            "forest_bear" -> {
                for (side in EYE_SIDES) {
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = headX - fwdX * headRadius * 0.16f + rightX * side * headRadius * 0.58f,
                        ty = headY + headRadius * 0.82f,
                        tz = headZ - fwdZ * headRadius * 0.16f + rightZ * side * headRadius * 0.58f,
                        sx = headRadius * 0.27f, sy = headRadius * 0.27f, sz = headRadius * 0.18f,
                        primary = BEAR_BROWN_RGB, secondary = BEAR_TAN_RGB, belly = BEAR_TAN_RGB,
                        metallic = 0.08f, emissive = 0.08f,
                    )
                }
            }
            "mecha_striker" -> {
                for (side in EYE_SIDES) {
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * headRadius * 0.08f + rightX * side * headRadius * 0.44f,
                        ty = headY + headRadius * 0.94f,
                        tz = headZ - fwdZ * headRadius * 0.08f + rightZ * side * headRadius * 0.44f,
                        rotYDeg = yawDeg, rotXDeg = -28f, rotZDeg = side * -38f,
                        sx = headRadius * 0.16f, sy = headRadius * 0.76f, sz = headRadius * 0.16f,
                        primary = MECHA_RED_RGB, secondary = ZAMO_GOLD_RGB, belly = MECHA_BLUE_RGB,
                        metallic = 0.92f, emissive = 0.45f,
                    )
                }
                drawMeshPart(
                    mesh = coneMesh,
                    tx = headX + fwdX * headRadius * 0.28f,
                    ty = headY + headRadius * 0.88f,
                    tz = headZ + fwdZ * headRadius * 0.28f,
                    rotYDeg = yawDeg, rotXDeg = 22f,
                    sx = headRadius * 0.14f, sy = headRadius * 0.58f, sz = headRadius * 0.14f,
                    primary = ZAMO_GOLD_RGB, secondary = MECHA_BLUE_RGB, belly = ZAMO_GOLD_RGB,
                    metallic = 0.94f, emissive = 0.62f,
                )
            }
            "chill_sloth" -> {
                for (side in EYE_SIDES) {
                    drawMeshPart(
                        mesh = sphereMesh,
                        tx = headX - fwdX * headRadius * 0.16f + rightX * side * headRadius * 0.56f,
                        ty = headY + headRadius * 0.76f,
                        tz = headZ - fwdZ * headRadius * 0.16f + rightZ * side * headRadius * 0.56f,
                        sx = headRadius * 0.22f, sy = headRadius * 0.22f, sz = headRadius * 0.16f,
                        primary = SLOTH_COCOA_RGB, secondary = SLOTH_COCOA_RGB, belly = BEAR_TAN_RGB,
                        metallic = 0.06f, emissive = 0.05f,
                    )
                }
            }
            "steam_express" -> {
                // Brass boiler smokestack + glowing golden headlamp
                drawMeshPart(
                    mesh = cylinderMesh,
                    tx = headX - fwdX * headRadius * 0.08f,
                    ty = headY + headRadius * 0.92f,
                    tz = headZ - fwdZ * headRadius * 0.08f,
                    sx = headRadius * 0.24f, sy = headRadius * 0.44f, sz = headRadius * 0.24f,
                    primary = EXPRESS_BRASS_RGB, secondary = MECHA_RED_RGB, belly = EXPRESS_BRASS_RGB,
                    metallic = 0.92f, emissive = 0.30f,
                )
                drawMeshPart(
                    mesh = sphereMesh,
                    tx = headX + fwdX * headRadius * 1.02f,
                    ty = headY + headRadius * 0.30f,
                    tz = headZ + fwdZ * headRadius * 1.02f,
                    sx = headRadius * 0.22f, sy = headRadius * 0.22f, sz = headRadius * 0.16f,
                    primary = GOLD_ORB_C, secondary = EYE_CATCHLIGHT_RGB, belly = GOLD_ORB_A,
                    metallic = 0.55f, emissive = 0.98f,
                )
            }
            "cloud_unicorn" -> {
                // Golden unicorn horn + pastel magenta mane crest
                drawMeshPart(
                    mesh = coneMesh,
                    tx = headX + fwdX * headRadius * 0.36f,
                    ty = headY + headRadius * 0.98f,
                    tz = headZ + fwdZ * headRadius * 0.36f,
                    rotYDeg = yawDeg, rotXDeg = 28f,
                    sx = headRadius * 0.15f, sy = headRadius * 0.86f, sz = headRadius * 0.15f,
                    primary = ZAMO_GOLD_RGB, secondary = EYE_CATCHLIGHT_RGB, belly = ZAMO_GOLD_RGB,
                    metallic = 0.86f, emissive = 0.65f,
                )
                drawMeshPart(
                    mesh = sphereMesh,
                    tx = headX - fwdX * headRadius * 0.18f,
                    ty = headY + headRadius * 0.86f,
                    tz = headZ - fwdZ * headRadius * 0.18f,
                    sx = headRadius * 0.28f, sy = headRadius * 0.24f, sz = headRadius * 0.42f,
                    primary = UNICORN_PINK_RGB, secondary = UNICORN_PINK_RGB, belly = ZAMO_CYAN_RGB,
                    metallic = 0.32f, emissive = 0.48f,
                )
            }
            "midnight_cat" -> {
                for (side in EYE_SIDES) {
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * headRadius * 0.14f + rightX * side * headRadius * 0.50f,
                        ty = headY + headRadius * 0.92f,
                        tz = headZ - fwdZ * headRadius * 0.14f + rightZ * side * headRadius * 0.50f,
                        rotYDeg = yawDeg, rotXDeg = -8f, rotZDeg = side * -16f,
                        sx = headRadius * 0.23f, sy = headRadius * 0.58f, sz = headRadius * 0.20f,
                        primary = PUPIL_BLACK_RGB, secondary = CAT_VIOLET_RGB, belly = CAT_VIOLET_RGB,
                        metallic = 0.35f, emissive = 0.28f,
                    )
                }
            }
            "white_tiger" -> {
                for (side in EYE_SIDES) {
                    drawMeshPart(
                        mesh = coneMesh,
                        tx = headX - fwdX * headRadius * 0.14f + rightX * side * headRadius * 0.52f,
                        ty = headY + headRadius * 0.86f,
                        tz = headZ - fwdZ * headRadius * 0.14f + rightZ * side * headRadius * 0.52f,
                        rotYDeg = yawDeg, rotXDeg = -10f, rotZDeg = side * -22f,
                        sx = headRadius * 0.22f, sy = headRadius * 0.44f, sz = headRadius * 0.18f,
                        primary = EYE_CATCHLIGHT_RGB, secondary = PUPIL_BLACK_RGB, belly = TIGER_ICE_RGB,
                        metallic = 0.20f, emissive = 0.16f,
                    )
                }
            }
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
        alpha: Float = 1f,
    ) {
        if (meshProgram == 0) return
        GLES20.glUniform3fv(mColorPrimaryLoc, 1, primary, 0)
        GLES20.glUniform3fv(mColorSecondaryLoc, 1, secondary, 0)
        GLES20.glUniform3fv(mColorBellyLoc, 1, belly, 0)
        GLES20.glUniform1f(mMetallicLoc, metallic)
        GLES20.glUniform1f(mEmissiveLoc, emissive)
        GLES20.glUniform1i(mPatternTypeLoc, patternType)
        GLES20.glUniform1f(mAlphaLoc, alpha)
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
        if (meshProgram == 0) return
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
        private val NEON_CORE_A = floatArrayOf(0.06f, 0.10f, 0.24f)
        private val NEON_CORE_B = floatArrayOf(0.04f, 0.06f, 0.16f)
        private val BT_OPPONENT_OUTLINE_RGB = floatArrayOf(1.00f, 0.08f, 0.12f)
        private val BOSS_OUTLINE_RGB = floatArrayOf(1.00f, 0.10f, 0.16f)
        private val ZAMO_VOID_RGB = floatArrayOf(0.08f, 0.05f, 0.22f)
        private val ZAMO_GOLD_RGB = floatArrayOf(1.00f, 0.80f, 0.24f)
        private val ZAMO_CYAN_RGB = floatArrayOf(0.14f, 0.88f, 1.00f)
        private val LISHU_DARK_RGB = floatArrayOf(0.05f, 0.07f, 0.05f)
        private val LISHU_TOXIC_RGB = floatArrayOf(0.46f, 1.00f, 0.34f)
        private val ZAMAN_OBSIDIAN_RGB = floatArrayOf(0.07f, 0.04f, 0.04f)
        private val ZAMAN_LAVA_RED_RGB = floatArrayOf(0.98f, 0.14f, 0.05f)
        private val ZAMAN_LAVA_ORANGE_RGB = floatArrayOf(1.00f, 0.50f, 0.08f)
        private val FAT_OUTLINE_RGB = floatArrayOf(1.00f, 0.48f, 0.18f)
        private val SKILL_SHIELD_RGB = floatArrayOf(0.10f, 0.95f, 0.72f)
        private val SKILL_SPEED_RGB = floatArrayOf(0.92f, 0.30f, 1.00f)
        private val SKILL_HEAL_RGB = floatArrayOf(0.28f, 0.92f, 0.50f)
        private val PANDA_AMBER_RGB = floatArrayOf(0.98f, 0.64f, 0.14f)
        private val FOX_CRIMSON_RGB = floatArrayOf(0.92f, 0.18f, 0.26f)
        private val PEACOCK_EMERALD_RGB = floatArrayOf(0.08f, 0.92f, 0.44f)
        private val BEAR_BROWN_RGB = floatArrayOf(0.42f, 0.29f, 0.21f)
        private val BEAR_TAN_RGB = floatArrayOf(0.84f, 0.72f, 0.56f)
        private val MECHA_RED_RGB = floatArrayOf(0.94f, 0.18f, 0.20f)
        private val MECHA_BLUE_RGB = floatArrayOf(0.10f, 0.56f, 0.98f)
        private val SLOTH_COCOA_RGB = floatArrayOf(0.34f, 0.24f, 0.18f)
        private val EXPRESS_BRASS_RGB = floatArrayOf(0.98f, 0.76f, 0.20f)
        private val UNICORN_PINK_RGB = floatArrayOf(0.96f, 0.28f, 0.76f)
        private val CAT_VIOLET_RGB = floatArrayOf(0.84f, 0.24f, 0.74f)
        private val TIGER_ICE_RGB = floatArrayOf(0.46f, 0.80f, 0.96f)
        private val LOOT_GLOW_GOLD_RGB = floatArrayOf(1.00f, 0.84f, 0.22f)
        private val LOOT_GLOW_AMBER_RGB = floatArrayOf(1.00f, 0.62f, 0.08f)
        private val APPLE_GLOSS_RGB = floatArrayOf(1.00f, 0.56f, 0.52f)
        private val STRAWBERRY_TIP_RGB = floatArrayOf(1.00f, 0.34f, 0.42f)
        private val FRIES_TRIM_RGB = floatArrayOf(1.00f, 0.88f, 0.20f)
        private val ROLL_DARK_RGB = floatArrayOf(0.46f, 0.22f, 0.08f)
        private val DRAGON_CORE_RGB = floatArrayOf(1.00f, 0.46f, 0.68f)
        private val CUPCAKE_TOP_RGB = floatArrayOf(1.00f, 0.52f, 0.14f)
        private val APPLE_BLUSH_RGB = floatArrayOf(1.00f, 0.68f, 0.24f)
        private val LEAF_LIME_RGB = floatArrayOf(0.42f, 0.94f, 0.26f)
        private val MANDARIN_GLOW_RGB = floatArrayOf(1.00f, 0.72f, 0.14f)
        private val GRAPE_SHINE_RGB = floatArrayOf(0.76f, 0.36f, 1.00f)
        private val BUN_TOAST_RGB = floatArrayOf(0.76f, 0.42f, 0.14f)
        private val CHEESE_GOLD_RGB = floatArrayOf(1.00f, 0.84f, 0.14f)
        private val DONUT_PINK_RGB = floatArrayOf(1.00f, 0.42f, 0.72f)
        private val WATERMELON_RED_RGB = floatArrayOf(1.00f, 0.18f, 0.30f)
        private val NORI_DARK_RGB = floatArrayOf(0.10f, 0.18f, 0.12f)
        private val SALMON_GLOSS_RGB = floatArrayOf(1.00f, 0.62f, 0.44f)
    }
}
