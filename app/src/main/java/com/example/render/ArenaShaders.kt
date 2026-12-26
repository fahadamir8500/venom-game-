package com.example.render

import android.opengl.GLES20
import android.util.Log

object ShaderCompiler {
    fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        if (vShader == 0 || fShader == 0) {
            if (vShader != 0) GLES20.glDeleteShader(vShader)
            if (fShader != 0) GLES20.glDeleteShader(fShader)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        if (prog == 0) {
            GLES20.glDeleteShader(vShader)
            GLES20.glDeleteShader(fShader)
            return 0
        }
        GLES20.glAttachShader(prog, vShader)
        GLES20.glAttachShader(prog, fShader)
        GLES20.glBindAttribLocation(prog, 0, "aPos")
        GLES20.glBindAttribLocation(prog, 1, "aNormal")
        GLES20.glBindAttribLocation(prog, 2, "aUv")
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vShader)
        GLES20.glDeleteShader(fShader)
        if (linkStatus[0] == 0) {
            Log.e("ArenaGL", "Program link error: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e("ArenaGL", "Shader compile error: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}

object ArenaShaders {
    const val MESH_VERTEX = """
precision highp float;
attribute vec3 aPos;
attribute vec3 aNormal;
attribute vec2 aUv;

uniform mat4 uMVP;
uniform mat4 uModel;

varying highp vec3 vWorldPos;
varying mediump vec3 vNormal;
varying mediump vec2 vUv;

void main() {
    vec4 world = uModel * vec4(aPos, 1.0);
    vWorldPos = world.xyz;
    vec3 worldNormal = (uModel * vec4(aNormal, 0.0)).xyz;
    float nLen = length(worldNormal);
    vNormal = (nLen > 0.0001) ? (worldNormal / nLen) : vec3(0.0, 1.0, 0.0);
    vUv = aUv;
    gl_Position = uMVP * vec4(aPos, 1.0);
}
"""

    const val MESH_FRAGMENT = """
precision mediump float;

varying highp vec3 vWorldPos;
varying mediump vec3 vNormal;
varying mediump vec2 vUv;

uniform highp vec3 uCamPos;
uniform vec3 uLightDir;
uniform vec3 uLightColor;
uniform vec3 uAmbientColor;

uniform vec3 uColorPrimary;
uniform vec3 uColorSecondary;
uniform vec3 uColorBelly;
uniform float uMetallic;
uniform float uEmissive;
uniform int uPatternType; // -1=outline, 0=solid, 1=scales, 2=chevrons, 3=neon, 4=molten, 5=fire, 6=ice, 7=shadow, 8=lightning, 9=toxic, 10=galaxy
uniform highp float uTime;
uniform float uSegmentPhase;
uniform float uAlpha;

void main() {
    if (uPatternType < 0) {
        // Smooth subtle outline silhouette pass (used for Bluetooth human opponents)
        gl_FragColor = vec4(uColorPrimary, uAlpha);
        return;
    }

    vec3 N = normalize(vNormal);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uLightDir);
    vec3 fillL = normalize(vec3(-0.62, 0.36, -0.55));

    vec3 baseColor = uColorPrimary;
    float patternGlow = 0.0;
    float localSpecBoost = 1.0;

    if (uPatternType == 1) {
        // Staggered diamond reptile scales using crisp rhombus SDF + micro-ridge bump
        vec2 sc = vec2(vUv.x * 16.0, vUv.y * 8.0 + uSegmentPhase * 0.45);
        float rowShift = mod(floor(sc.y), 2.0) * 0.5;
        vec2 gv2 = fract(vec2(sc.x + rowShift, sc.y)) - 0.5;
        float diamond = abs(gv2.x) + abs(gv2.y);
        float scaleBody = 1.0 - smoothstep(0.30, 0.52, diamond);
        float scaleEdge = smoothstep(0.28, 0.46, diamond) * (1.0 - smoothstep(0.46, 0.56, diamond));
        baseColor = mix(uColorSecondary, uColorPrimary, scaleBody);
        baseColor *= mix(0.86, 1.10, scaleBody);
        N = normalize(N + vec3(gv2.x * 0.22, gv2.y * 0.16, 0.0));
        localSpecBoost = mix(0.75, 1.38, scaleBody) + scaleEdge * 0.24;

        float dorsalPeak = smoothstep(0.70, 0.96, N.y);
        baseColor = mix(baseColor, mix(uColorPrimary, vec3(1.0), 0.18), dorsalPeak * 0.35);
        float latStripe = exp(-pow((N.y + 0.12) * 7.2, 2.0));
        baseColor = mix(baseColor, uColorBelly * 0.94, latStripe * 0.48);
        float bellyMask = smoothstep(-0.08, -0.50, N.y);
        float scute = 0.86 + 0.14 * sin(vUv.y * 18.0 + uSegmentPhase * 2.4);
        baseColor = mix(baseColor, uColorBelly * scute, bellyMask * 0.84);
    } else if (uPatternType == 2) {
        // Cobra dorsal chevron bands with dark saddle border + ivory ventral scutes
        float chevron = abs(vUv.x - 0.5) * 3.6;
        float band = sin(uSegmentPhase * 2.1 + vUv.y * 10.5 - chevron);
        float bandMask = smoothstep(-0.15, 0.20, band);
        float borderLine = 1.0 - smoothstep(0.0, 0.18, abs(band));
        baseColor = mix(uColorPrimary, uColorSecondary, bandMask);
        baseColor = mix(baseColor, uColorBelly, borderLine * 0.42);
        localSpecBoost = 1.15 - borderLine * 0.20;
        float bellyMask = smoothstep(-0.04, -0.46, N.y);
        float scute = 0.88 + 0.12 * sin(vUv.y * 18.0 + uSegmentPhase * 2.1);
        baseColor = mix(baseColor, uColorBelly * scute, bellyMask * 0.82);
    } else if (uPatternType == 3) {
        // Traveling neon energy wave + armored circuit plates
        float pulse = 0.5 + 0.5 * sin(uSegmentPhase * 1.15 - uTime * 5.8);
        float gridX = abs(sin(vUv.x * 20.0));
        float gridY = abs(sin(vUv.y * 12.0 + uSegmentPhase));
        float seam = smoothstep(0.74, 0.94, max(gridX, gridY));
        float dorsalCore = smoothstep(0.68, 0.94, N.y);
        vec3 darkArmor = mix(uColorBelly, uColorPrimary * 0.28, 0.55);
        vec3 neonHue = mix(uColorPrimary, uColorSecondary, pulse);
        baseColor = mix(darkArmor, neonHue, seam * 0.82 + dorsalCore * 0.45);
        patternGlow = (seam * 0.65 + dorsalCore * 0.45) * (0.45 + 0.55 * pulse);
        localSpecBoost = 1.32;
    } else if (uPatternType == 4) {
        // Molten / Cosmic obsidian armor with glowing magma veins
        float flow = sin(vUv.x * 22.0 + uSegmentPhase * 1.2) * cos(vUv.y * 16.0 - uTime * 1.9);
        float vein = smoothstep(0.16, 0.70, flow);
        float hotCore = smoothstep(0.55, 0.85, flow);
        baseColor = mix(uColorPrimary, uColorSecondary, vein);
        baseColor = mix(baseColor, vec3(1.0, 0.95, 0.78), hotCore * 0.35);
        patternGlow = vein * 0.72 + hotCore * 0.48;
        float bellyMask = smoothstep(-0.14, -0.58, N.y);
        baseColor = mix(baseColor, uColorBelly, bellyMask * 0.48);
    } else if (uPatternType == 5) {
        // Fire (Inferno Blaze): rising flame tongues + hot golden core + ember armor
        float flameWave = sin(vUv.x * 16.0 + sin(uTime * 6.5 + uSegmentPhase) * 1.4)
                        + cos(vUv.y * 12.0 - uTime * 7.2 + uSegmentPhase * 0.9);
        float blaze = smoothstep(-0.25, 0.85, flameWave);
        float whiteHot = smoothstep(0.72, 1.35, flameWave);
        baseColor = mix(uColorBelly, uColorPrimary, blaze);
        baseColor = mix(baseColor, uColorSecondary, whiteHot * 0.85);
        patternGlow = blaze * 0.55 + whiteHot * 0.62;
        localSpecBoost = 1.12;
    } else if (uPatternType == 6) {
        // Ice (Glacier Frost): sharp crystalline facets + frosted highlights
        vec2 ic = vec2(vUv.x * 12.0, vUv.y * 10.0 + uSegmentPhase * 0.5);
        vec2 ig = fract(ic) - 0.5;
        float shard = max(abs(ig.x * 1.2 + ig.y * 0.5), abs(ig.y * 1.1));
        float facet = 1.0 - smoothstep(0.24, 0.48, shard);
        float frostEdge = smoothstep(0.32, 0.49, shard);
        baseColor = mix(uColorBelly, uColorPrimary, facet);
        baseColor = mix(baseColor, uColorSecondary, frostEdge * 0.82);
        N = normalize(N + vec3(ig.x * 0.28, ig.y * 0.22, 0.0));
        patternGlow = frostEdge * 0.42;
        localSpecBoost = 1.75;
    } else if (uPatternType == 7) {
        // Shadow (Shadow Eclipse): stealth obsidian scales + pulsing dark-violet eclipse aura
        float ripple = sin(uSegmentPhase * 1.4 - uTime * 3.2 + abs(vUv.x - 0.5) * 8.0);
        float edgeAura = smoothstep(0.45, 0.95, ripple) * (1.0 - abs(N.y) * 0.6);
        vec2 sc = fract(vec2(vUv.x * 18.0, vUv.y * 9.0 + uSegmentPhase * 0.5)) - 0.5;
        float diamond = abs(sc.x) + abs(sc.y);
        float scaleMask = 1.0 - smoothstep(0.32, 0.50, diamond);
        baseColor = mix(uColorPrimary * 0.65, uColorBelly, scaleMask * 0.55);
        baseColor = mix(baseColor, uColorSecondary, edgeAura * 0.72);
        patternGlow = edgeAura * 0.55;
        localSpecBoost = 1.28;
    } else if (uPatternType == 8) {
        // Lightning (Lightning Volt): crackling electric arcs over storm armor
        float jitter = sin(vUv.y * 28.0 + uTime * 14.0 + uSegmentPhase * 3.0) * 0.14;
        float arcA = 1.0 - smoothstep(0.0, 0.09, abs(fract(vUv.x * 3.0 + jitter) - 0.5));
        float arcB = 1.0 - smoothstep(0.0, 0.07, abs(fract(vUv.x * 5.0 - jitter * 1.4 + uSegmentPhase * 0.2) - 0.5));
        float flash = 0.55 + 0.45 * sin(uTime * 11.0 + uSegmentPhase * 1.7);
        float bolt = max(arcA, arcB) * flash;
        baseColor = mix(uColorBelly, uColorPrimary, 0.65);
        baseColor = mix(baseColor, uColorSecondary, bolt * 0.92);
        baseColor = mix(baseColor, vec3(1.0), smoothstep(0.68, 0.98, bolt) * 0.55);
        patternGlow = bolt * 0.95;
        localSpecBoost = 1.45;
    } else if (uPatternType == 9) {
        // Toxic (Toxic Acid): dark bio-armor + glowing neon acid bubbles & veins
        vec2 tc = vec2(vUv.x * 10.0, vUv.y * 8.0 + uSegmentPhase * 0.6);
        vec2 tid = floor(tc);
        float seed = fract(sin(dot(tid, vec2(12.9898, 78.233))) * 43758.5453);
        float bubbleDist = length(fract(tc) - 0.5);
        float pulseR = 0.24 + 0.08 * sin(uTime * 4.5 + seed * 18.0);
        float droplet = step(0.45, seed) * (1.0 - smoothstep(pulseR * 0.55, pulseR, bubbleDist));
        float dorsalBand = smoothstep(0.55, 0.90, N.y) * (0.6 + 0.4 * sin(uSegmentPhase * 2.0 - uTime * 3.5));
        baseColor = mix(uColorPrimary, uColorBelly, dorsalBand * 0.52);
        baseColor = mix(baseColor, uColorSecondary, droplet * 0.95);
        patternGlow = (droplet * 0.85 + dorsalBand * 0.40);
        localSpecBoost = 1.38;
    } else if (uPatternType == 10) {
        // Galaxy (Astral Galaxy): cosmic nebula gradients + twinkling stardust specks
        float neb = 0.5 + 0.5 * sin(vUv.x * 8.0 + uSegmentPhase * 0.8 - uTime * 1.6) * cos(vUv.y * 10.0 + uTime * 1.1);
        vec3 spaceMix = mix(uColorPrimary, uColorSecondary, neb * 0.85);
        spaceMix = mix(spaceMix, uColorBelly, smoothstep(0.25, 0.88, abs(N.x)) * 0.45);
        vec2 sc = fract(vec2(vUv.x * 16.0, vUv.y * 12.0 + uSegmentPhase));
        vec2 sid = floor(vec2(vUv.x * 16.0, vUv.y * 12.0 + uSegmentPhase));
        float sSeed = fract(sin(dot(sid, vec2(27.13, 91.7))) * 43758.5453);
        float star = step(0.80, sSeed) * (1.0 - smoothstep(0.05, 0.18, length(sc - 0.5)));
        float twinkle = 0.55 + 0.45 * sin(uTime * 6.0 + sSeed * 40.0);
        baseColor = mix(spaceMix, vec3(1.0, 0.98, 1.0), star * twinkle);
        patternGlow = star * twinkle * 0.95 + neb * 0.35;
        localSpecBoost = 1.50;
    } else if (uPatternType == 11) {
        // ZAMO (Imperial Astral Dragon): Royal void indigo-obsidian armor + molten celestial gold runes + astral cyan energy seams
        vec2 hx = vec2(vUv.x * 14.0, vUv.y * 8.5 + uSegmentPhase * 0.48);
        float hShift = mod(floor(hx.y), 2.0) * 0.5;
        vec2 hg = fract(vec2(hx.x + hShift, hx.y)) - 0.5;
        float diamondPlate = abs(hg.x) * 1.12 + abs(hg.y) * 0.92;
        float plate = 1.0 - smoothstep(0.24, 0.46, diamondPlate);
        float goldRim = smoothstep(0.28, 0.45, diamondPlate) * (1.0 - smoothstep(0.45, 0.54, diamondPlate));
        N = normalize(N + vec3(hg.x * 0.28, hg.y * 0.22, 0.0));
        float astralWave = 0.5 + 0.5 * sin(uSegmentPhase * 1.35 - uTime * 3.8 + vUv.x * 4.5);
        float runeSeam = smoothstep(0.62, 0.94, abs(sin(vUv.x * 14.0 - vUv.y * 6.0 + uSegmentPhase * 1.2 + uTime * 1.8)));
        vec3 voidIndigo = vec3(0.06, 0.04, 0.19);
        vec3 royalViolet = vec3(0.32, 0.14, 0.62);
        vec3 celestialGold = vec3(1.00, 0.80, 0.24);
        vec3 astralCyan = vec3(0.14, 0.88, 1.00);
        vec3 armorMix = mix(voidIndigo, royalViolet, plate * (0.45 + 0.35 * astralWave));
        armorMix = mix(armorMix, celestialGold, goldRim * 0.88);
        float dorsalRidge = smoothstep(0.56, 0.92, N.y) * (0.65 + 0.35 * astralWave);
        float cyanPulse = runeSeam * (0.45 + 0.55 * astralWave) * 0.82;
        float bellyMask = smoothstep(-0.14, -0.58, N.y);
        baseColor = mix(armorMix, astralCyan, cyanPulse * 0.65 + dorsalRidge * 0.35);
        baseColor = mix(baseColor, vec3(0.10, 0.52, 0.72), bellyMask * 0.55);
        baseColor = mix(baseColor, celestialGold, dorsalRidge * 0.52);
        float starGlint = pow(max(0.0, sin(vUv.x * 16.0 + uTime * 4.4) * cos(vUv.y * 12.0 - uSegmentPhase * 1.5)), 6.0);
        baseColor = mix(baseColor, vec3(1.00, 0.92, 0.58), starGlint * 0.55);
        patternGlow = goldRim * 0.52 + cyanPulse * 0.78 + dorsalRidge * 0.44 + starGlint * 0.60;
        localSpecBoost = 1.95;
    } else if (uPatternType == 12) {
        // LISHU (Dark Horror Snake): Black obsidian scales + eerie toxic light-green creeping veins & shadow aura
        vec2 sc = vec2(vUv.x * 15.0, vUv.y * 9.0 + uSegmentPhase * 0.5);
        float rowShift = mod(floor(sc.y), 2.0) * 0.5;
        vec2 gv = fract(vec2(sc.x + rowShift, sc.y)) - 0.5;
        float shard = abs(gv.x) * 1.15 + abs(gv.y) * 0.85;
        float plate = 1.0 - smoothstep(0.24, 0.48, shard);
        float crackEdge = smoothstep(0.30, 0.48, shard) * (1.0 - smoothstep(0.48, 0.56, shard));
        N = normalize(N + vec3(gv.x * 0.26, gv.y * 0.22, 0.0));
        float dreadPulse = 0.5 + 0.5 * sin(uSegmentPhase * 1.5 - uTime * 4.6 + vUv.x * 4.0);
        float veinWave = sin(vUv.x * 18.0 + sin(vUv.y * 12.0 + uTime * 2.2) * 1.4 + uSegmentPhase * 1.8);
        float toxicVein = smoothstep(0.48, 0.88, veinWave) * (0.55 + 0.45 * dreadPulse);
        vec3 deepBlack = vec3(0.04, 0.05, 0.04);
        vec3 charcoalMoss = vec3(0.11, 0.18, 0.10);
        vec3 neonToxic = vec3(0.42, 1.00, 0.30);
        baseColor = mix(deepBlack, charcoalMoss, plate * 0.72);
        baseColor = mix(baseColor, neonToxic, crackEdge * 0.55 + toxicVein * 0.92);
        float bellyMask = smoothstep(-0.14, -0.58, N.y);
        baseColor = mix(baseColor, vec3(0.07, 0.14, 0.07), bellyMask * 0.55);
        patternGlow = toxicVein * 0.98 + crackEdge * 0.38;
        localSpecBoost = 1.42;
    } else if (uPatternType == 13) {
        // ZAMAN (Lava Demon Snake): Black volcanic basalt armor + flowing fiery red-orange molten lava cracks
        vec2 sc = vec2(vUv.x * 14.0, vUv.y * 8.0 + uSegmentPhase * 0.45);
        float rShift = mod(floor(sc.y), 2.0) * 0.5;
        vec2 gv = fract(vec2(sc.x + rShift, sc.y)) - 0.5;
        float basalt = max(abs(gv.x), abs(gv.y));
        float plateBody = 1.0 - smoothstep(0.24, 0.45, basalt);
        float fissure = smoothstep(0.30, 0.46, basalt);
        N = normalize(N + vec3(gv.x * 0.30, gv.y * 0.24, 0.0));
        float magmaFlow = sin(vUv.x * 14.0 + cos(vUv.y * 10.0 - uTime * 3.8) * 1.6 + uSegmentPhase * 1.6);
        float river = smoothstep(0.12, 0.78, magmaFlow);
        float heatCore = smoothstep(0.62, 0.96, magmaFlow) * (0.65 + 0.35 * sin(uTime * 6.0 + uSegmentPhase * 2.0));
        vec3 obsidian = vec3(0.05, 0.03, 0.03);
        vec3 emberRed = vec3(0.96, 0.12, 0.04);
        vec3 lavaOrange = vec3(1.00, 0.48, 0.06);
        vec3 whiteHot = vec3(1.00, 0.88, 0.40);
        baseColor = mix(obsidian, vec3(0.14, 0.05, 0.04), plateBody * 0.85);
        baseColor = mix(baseColor, emberRed, fissure * 0.92 + river * 0.78);
        baseColor = mix(baseColor, lavaOrange, heatCore * 0.85);
        baseColor = mix(baseColor, whiteHot, smoothstep(0.84, 0.99, magmaFlow) * 0.45);
        patternGlow = fissure * 0.55 + river * 0.78 + heatCore * 0.85;
        localSpecBoost = 1.68;
    } else if (uPatternType == 14) {
        // Golden Panda: fluffy butter-yellow fur + warm amber-gold bands + cream belly
        float tuft = sin(vUv.x * 26.0 + uSegmentPhase * 1.4) * cos(vUv.y * 16.0 - uSegmentPhase);
        float softBand = smoothstep(0.42, 0.85, sin(uSegmentPhase * 0.75 + vUv.y * 3.0));
        baseColor = mix(uColorPrimary, uColorBelly, smoothstep(0.0, 0.65, tuft) * 0.42);
        baseColor = mix(baseColor, uColorSecondary, softBand * 0.34);
        float bellyMask = smoothstep(-0.08, -0.52, N.y);
        baseColor = mix(baseColor, uColorBelly, bellyMask * 0.82);
        N = normalize(N + vec3(tuft * 0.14, tuft * 0.08, 0.0));
        localSpecBoost = 0.68;
    } else if (uPatternType == 15) {
        // Arctic Fox: silky snow-white fur + crimson dorsal shimmer + charcoal side tips
        float fur = sin(vUv.x * 28.0 + uSegmentPhase * 1.2) * cos(vUv.y * 14.0);
        float edgeTip = smoothstep(0.55, 0.92, abs(N.x)) * smoothstep(0.2, 0.8, sin(uSegmentPhase * 0.9));
        baseColor = mix(uColorPrimary, vec3(1.0), smoothstep(0.0, 0.6, fur) * 0.25);
        baseColor = mix(baseColor, uColorSecondary, edgeTip * 0.32);
        float bellyMask = smoothstep(-0.18, -0.60, N.y);
        baseColor = mix(baseColor, uColorBelly, bellyMask * 0.35);
        N = normalize(N + vec3(fur * 0.12, 0.0, 0.0));
        localSpecBoost = 0.82;
    } else if (uPatternType == 16) {
        // Peacock Royal: electric indigo body + emerald & gold layered eye-feathers
        vec2 fc = vec2(vUv.x * 8.0, vUv.y * 6.0 + uSegmentPhase * 0.42);
        float fShift = mod(floor(fc.y), 2.0) * 0.5;
        vec2 fg = fract(vec2(fc.x + fShift, fc.y)) - 0.5;
        float dist = length(fg * vec2(1.0, 1.35));
        float emeraldRing = smoothstep(0.22, 0.34, dist) * (1.0 - smoothstep(0.36, 0.46, dist));
        float goldEye = 1.0 - smoothstep(0.10, 0.20, dist);
        baseColor = mix(uColorPrimary, uColorSecondary, emeraldRing * 0.95);
        baseColor = mix(baseColor, uColorBelly, goldEye * 0.92);
        patternGlow = (emeraldRing * 0.42 + goldEye * 0.50);
        localSpecBoost = 1.48;
    } else if (uPatternType == 17) {
        // Forest Bear: plush chocolate fur with mocha tufts & light tan belly
        float fur = sin(vUv.x * 24.0 + uSegmentPhase * 1.1) * sin(vUv.y * 18.0 + uSegmentPhase * 0.7);
        baseColor = mix(uColorPrimary, uColorSecondary, smoothstep(-0.2, 0.7, fur) * 0.58);
        float bellyMask = smoothstep(-0.08, -0.50, N.y);
        baseColor = mix(baseColor, uColorBelly, bellyMask * 0.78);
        N = normalize(N + vec3(fur * 0.16, 0.0, 0.0));
        localSpecBoost = 0.62;
    } else if (uPatternType == 18) {
        // Mecha Striker: silver-white armored plates + crimson/blue energy ribs + gold seam
        float segBand = fract(vUv.y * 2.5 + uSegmentPhase * 0.35);
        float panel = smoothstep(0.12, 0.20, segBand) * (1.0 - smoothstep(0.80, 0.88, segBand));
        float wingTrim = smoothstep(0.50, 0.82, abs(N.x));
        float blueSpine = smoothstep(0.70, 0.92, N.y);
        baseColor = mix(vec3(0.95, 0.78, 0.18), uColorPrimary, panel);
        baseColor = mix(baseColor, uColorSecondary, wingTrim * (1.0 - panel * 0.55));
        baseColor = mix(baseColor, uColorBelly, blueSpine * 0.85);
        patternGlow = blueSpine * 0.52 + (1.0 - panel) * 0.22;
        localSpecBoost = 1.80;
    } else if (uPatternType == 19) {
        // Chill Sloth: banded warm taupe fur rings with cocoa accents & soft sand belly
        float band = 0.5 + 0.5 * sin(uSegmentPhase * 1.1 + vUv.y * 7.5);
        float fur = sin(vUv.x * 22.0 + uSegmentPhase) * 0.18;
        baseColor = mix(uColorPrimary, uColorSecondary, smoothstep(0.60, 0.92, band + fur) * 0.68);
        float bellyMask = smoothstep(-0.10, -0.52, N.y);
        baseColor = mix(baseColor, uColorBelly, bellyMask * 0.72);
        localSpecBoost = 0.55;
    } else if (uPatternType == 20) {
        // Steam Express: cobalt locomotive cars + crimson stripe + brass gold boiler bands
        float carPos = fract(uSegmentPhase * 0.24 + vUv.y * 0.45);
        float redStripe = smoothstep(0.32, 0.38, carPos) * (1.0 - smoothstep(0.62, 0.68, carPos));
        float brassRim = (1.0 - smoothstep(0.0, 0.09, abs(carPos - 0.14))) + (1.0 - smoothstep(0.0, 0.09, abs(carPos - 0.86)));
        float windowGlow = step(0.42, abs(N.x)) * (1.0 - step(0.75, abs(N.x))) * smoothstep(0.38, 0.44, carPos) * (1.0 - smoothstep(0.56, 0.62, carPos));
        baseColor = mix(uColorPrimary, uColorSecondary, redStripe * 0.92);
        baseColor = mix(baseColor, uColorBelly, clamp(brassRim, 0.0, 1.0) * 0.96);
        baseColor = mix(baseColor, vec3(1.0, 0.94, 0.64), windowGlow * 0.88);
        patternGlow = windowGlow * 0.72 + clamp(brassRim, 0.0, 1.0) * 0.24;
        localSpecBoost = 1.65;
    } else if (uPatternType == 21) {
        // Cloud Unicorn: pastel lavender pearl spots + rainbow magenta/cyan shimmer
        vec2 uc = vec2(vUv.x * 10.0, vUv.y * 8.0 + uSegmentPhase * 0.42);
        float uShift = mod(floor(uc.y), 2.0) * 0.5;
        vec2 ug = fract(vec2(uc.x + uShift, uc.y)) - 0.5;
        float spot = 1.0 - smoothstep(0.18, 0.32, length(ug));
        float rainbow = 0.5 + 0.5 * sin(uSegmentPhase * 0.55 - uTime * 2.2);
        vec3 pastelAccent = mix(uColorSecondary, vec3(0.38, 0.88, 1.00), rainbow);
        float maneStripe = smoothstep(0.74, 0.94, N.y);
        baseColor = mix(uColorPrimary, vec3(1.0, 0.96, 1.0), spot * 0.42);
        baseColor = mix(baseColor, pastelAccent, maneStripe * 0.85);
        float bellyMask = smoothstep(-0.18, -0.58, N.y);
        baseColor = mix(baseColor, uColorBelly, bellyMask * 0.28);
        patternGlow = maneStripe * 0.48 + spot * 0.16;
        localSpecBoost = 1.18;
    } else if (uPatternType == 22) {
        // Midnight Cat: sleek obsidian charcoal fur + subtle violet rim & velvety sheen
        float sleek = sin(vUv.x * 26.0 + uSegmentPhase * 0.9) * 0.12;
        float velvet = smoothstep(0.35, 0.90, abs(N.x));
        baseColor = mix(uColorPrimary, vec3(0.06, 0.05, 0.08), smoothstep(0.0, 0.12, sleek) * 0.42);
        baseColor = mix(baseColor, uColorSecondary, velvet * 0.22);
        patternGlow = velvet * 0.18;
        localSpecBoost = 1.24;
    } else if (uPatternType == 23) {
        // White Tiger: frost-white fur + sharp charcoal-black tiger stripes + subtle cyan glint
        float wave = sin(vUv.x * 4.5 + uSegmentPhase * 0.3) * 0.28;
        float stripe = sin(uSegmentPhase * 1.65 + vUv.y * 8.5 + wave);
        float blackMask = smoothstep(0.44, 0.62, stripe) * (1.0 - smoothstep(0.45, 0.72, abs(N.x)) * 0.22);
        float bellyMask = smoothstep(-0.12, -0.54, N.y);
        baseColor = mix(uColorPrimary, uColorSecondary, blackMask);
        baseColor = mix(baseColor, vec3(0.98, 0.99, 1.0), bellyMask * 0.65);
        localSpecBoost = mix(0.88, 1.15, 1.0 - blackMask);
    }

    // 3-point commercial studio illumination: warm key, cool fill, floor bounce, clearcoat gloss & Fresnel rim
    vec3 H = normalize(L + V);
    float ndl = max(dot(N, L), 0.0);
    float diff = smoothstep(0.0, 1.0, ndl * 0.92 + 0.08);
    float fillDiff = max(dot(N, fillL), 0.0);
    float hemi = 0.5 + 0.5 * N.y;
    float groundAo = mix(0.56, 1.0, smoothstep(0.0, 0.52, vWorldPos.y));
    float floorBounce = smoothstep(0.0, -0.78, N.y) * 0.20;

    vec3 ambient = uAmbientColor * mix(0.54, 1.24, hemi) * groundAo * baseColor;
    vec3 fillLight = mix(uAmbientColor, uLightColor, 0.32) * fillDiff * 0.34 * baseColor;
    vec3 bounceLight = mix(uAmbientColor, uColorSecondary, 0.42) * floorBounce * baseColor;

    float shininess = mix(36.0, 128.0, uMetallic);
    float specStrength = mix(0.38, 1.22, uMetallic) * localSpecBoost;
    float spec = pow(max(dot(N, H), 0.0), shininess) * specStrength;
    float clearcoat = pow(max(dot(N, H), 0.0), 96.0) * mix(0.18, 0.36, uMetallic);

    // Crisp Fresnel rim highlight separates snakes & glossy foods cleanly from floor at any camera height
    float fresnel = 1.0 - max(dot(N, V), 0.0);
    float rim = pow(fresnel, 2.5);
    vec3 rimCol = mix(uLightColor, uColorSecondary, 0.48) * rim * (0.44 + uEmissive * 0.50);

    vec3 diffuse = uLightColor * diff * baseColor * 0.96 * mix(0.80, 1.0, groundAo);
    vec3 specular = uLightColor * (mix(vec3(1.0), baseColor, uMetallic * 0.52) * spec + vec3(clearcoat));
    vec3 emissive = baseColor * (uEmissive + patternGlow * 0.54);

    vec3 finalRgb = ambient + diffuse + fillLight + bounceLight + specular + rimCol + emissive;
    gl_FragColor = vec4(finalRgb, uAlpha);
}
"""

    const val FLOOR_FRAGMENT = """
precision mediump float;

varying highp vec3 vWorldPos;
varying mediump vec3 vNormal;
varying mediump vec2 vUv;

uniform highp vec3 uCamPos;
uniform vec3 uLightDir;
uniform vec3 uFloorPrimary;
uniform vec3 uFloorSecondary;
uniform vec3 uGridLineColor;
uniform vec3 uBorderGlowColor;
uniform highp float uArenaRadius;
uniform highp float uTime;
uniform int uArenaType; // 0=dark,1=neon,2=jungle,3=golden,4=space,5=arctic

void main() {
    highp float dist = length(vWorldPos.xz);

    // Clean architectural floor tiles with subtle beveled seams
    float tileSize = (uArenaType == 1) ? 4.4 : 4.8;
    highp vec2 cell = vWorldPos.xz / tileSize;
    vec2 f = fract(cell);
    vec2 id = floor(cell);

    float checker = mod(id.x + id.y, 2.0);
    float subTile = sin(id.x * 1.7 + id.y * 2.3) * 0.5 + 0.5;
    vec3 tileCol = mix(uFloorPrimary, uFloorSecondary, checker * 0.85 + subTile * 0.15);

    float edgeX = min(f.x, 1.0 - f.x);
    float edgeY = min(f.y, 1.0 - f.y);
    float edge = min(edgeX, edgeY);
    float lineWidth = (uArenaType == 1 || uArenaType == 5) ? 0.044 : 0.032;
    float lineMask = 1.0 - smoothstep(0.0, lineWidth, edge);
    float innerBevel = smoothstep(lineWidth, lineWidth + 0.075, edge);
    tileCol *= mix(0.84, 1.05, innerBevel);

    // Subtle corner diamond accent inside floor tiles (no rings or spokes)
    vec2 corner = abs(f - 0.5);
    float cornerMark = smoothstep(0.43, 0.48, max(corner.x, corner.y));

    float gridIntensity = (uArenaType == 1 || uArenaType == 4 || uArenaType == 5) ? 0.72 : 0.40;
    vec3 col = mix(tileCol, uGridLineColor, lineMask * gridIntensity);

    // Theme-specific floor atmosphere & texture richness (zero decorative rings/zones)
    if (uArenaType == 0) {
        col += uGridLineColor * (cornerMark * 0.10);
    } else if (uArenaType == 1) {
        col += uGridLineColor * (cornerMark * 0.14);
    } else if (uArenaType == 2) {
        float canopy = sin(vWorldPos.x * 0.16 + uTime * 0.25) * cos(vWorldPos.z * 0.14 - uTime * 0.20);
        col += vec3(0.14, 0.22, 0.06) * smoothstep(0.15, 0.85, canopy) * 0.42;
        col = mix(col, vec3(0.08, 0.26, 0.10), lineMask * 0.34);
    } else if (uArenaType == 3) {
        col += uBorderGlowColor * (cornerMark * 0.14);
    } else if (uArenaType == 4) {
        vec2 starCell = fract(vWorldPos.xz * 0.92);
        vec2 starId = floor(vWorldPos.xz * 0.92);
        float starSeed = fract(sin(dot(starId, vec2(12.9898, 78.233))) * 43758.5453);
        float starDist = length(starCell - 0.5);
        float starGlow = step(0.84, starSeed) * (1.0 - smoothstep(0.03, 0.14, starDist)) * (0.55 + 0.45 * sin(uTime * 3.0 + starSeed * 30.0));
        col += mix(uGridLineColor, vec3(1.0), 0.6) * (starGlow * 0.75);
    } else if (uArenaType == 5) {
        // Frostbite Citadel: crisp glacial crystal sheen & subtle frost facets
        float frostNoise = sin(vWorldPos.x * 0.45 + id.y * 1.1) * cos(vWorldPos.z * 0.45 - id.x * 0.9);
        float glint = smoothstep(0.72, 0.98, frostNoise) * (0.65 + 0.35 * sin(uTime * 1.8 + id.x * 2.1));
        col += vec3(0.62, 0.92, 1.0) * (cornerMark * 0.16 + glint * 0.22);
    }

    // Studio floor specular sheen
    vec3 N = vec3(0.0, 1.0, 0.0);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uLightDir);
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), 42.0) * 0.18;
    col += vec3(spec) * (1.0 - lineMask * 0.55);

    // Simple, clean solid ~5px perimeter border ONLY (no wide halo, no colored zones/rings)
    float borderEdge = 1.0 - smoothstep(0.11, 0.18, abs(uArenaRadius - dist));
    col = mix(col, uBorderGlowColor, borderEdge);

    // Clean outside void beyond the perimeter border
    float outMask = smoothstep(uArenaRadius + 0.14, uArenaRadius + 0.34, dist);
    col = mix(col, uFloorPrimary * 0.22, outMask * 0.94);

    float fog = smoothstep(uArenaRadius * 1.08, uArenaRadius * 1.55, dist);
    col = mix(col, uFloorPrimary * 0.16, fog * 0.80);

    gl_FragColor = vec4(col, 1.0);
}
"""

    const val SHADOW_FRAGMENT = """
precision mediump float;

varying vec2 vUv;
uniform float uAlpha;

void main() {
    vec2 centered = vUv * 2.0 - 1.0;
    float r = dot(centered, centered);
    float alpha = (1.0 - smoothstep(0.1, 1.0, r)) * uAlpha;
    if (alpha < 0.01) discard;
    gl_FragColor = vec4(0.0, 0.0, 0.0, alpha);
}
"""
}
