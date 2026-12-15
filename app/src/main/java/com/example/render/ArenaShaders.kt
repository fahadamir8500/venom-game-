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
uniform int uPatternType; // 0=solid, 1=diamond scales, 2=cobra saddles, 3=neonPulse, 4=molten/cosmic
uniform highp float uTime;
uniform float uSegmentPhase;
uniform float uAlpha;

void main() {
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
        vec2 gv = fract(sc) - 0.5;
        float rowShift = mod(floor(sc.y), 2.0) * 0.5;
        vec2 gv2 = fract(vec2(sc.x + rowShift, sc.y)) - 0.5;
        float diamond = abs(gv2.x) + abs(gv2.y);
        float scaleBody = 1.0 - smoothstep(0.30, 0.52, diamond);
        float scaleEdge = smoothstep(0.28, 0.46, diamond) * (1.0 - smoothstep(0.46, 0.56, diamond));
        baseColor = mix(uColorSecondary, uColorPrimary, scaleBody);
        baseColor *= mix(0.86, 1.10, scaleBody);
        N = normalize(N + vec3(gv2.x * 0.22, gv2.y * 0.16, 0.0));
        localSpecBoost = mix(0.75, 1.38, scaleBody) + scaleEdge * 0.24;

        // Dorsal iridescent spine stripe + lateral racing trim + belly scutes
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
    }

    // 3-point commercial studio illumination: warm key, cool fill, floor bounce, Fresnel rim
    vec3 H = normalize(L + V);
    float diff = max(dot(N, L), 0.0);
    float fillDiff = max(dot(N, fillL), 0.0);
    float hemi = 0.5 + 0.5 * N.y;
    float groundAo = mix(0.62, 1.0, smoothstep(0.0, 0.46, vWorldPos.y));
    float floorBounce = smoothstep(0.0, -0.75, N.y) * 0.16;

    vec3 ambient = uAmbientColor * mix(0.60, 1.22, hemi) * groundAo * baseColor;
    vec3 fillLight = mix(uAmbientColor, uLightColor, 0.35) * fillDiff * 0.30 * baseColor;
    vec3 bounceLight = mix(uAmbientColor, uColorSecondary, 0.40) * floorBounce * baseColor;

    float shininess = mix(30.0, 108.0, uMetallic);
    float specStrength = mix(0.32, 1.12, uMetallic) * localSpecBoost;
    float spec = pow(max(dot(N, H), 0.0), shininess) * specStrength;

    // Crisp Fresnel rim highlight separates snake cleanly from floor at any camera height
    float rim = pow(1.0 - max(dot(N, V), 0.0), 2.6);
    vec3 rimCol = mix(uLightColor, uColorSecondary, 0.52) * rim * (0.38 + uEmissive * 0.55);

    vec3 diffuse = uLightColor * diff * baseColor * 0.92 * mix(0.84, 1.0, groundAo);
    vec3 specular = uLightColor * mix(vec3(1.0), baseColor, uMetallic * 0.58) * spec;
    vec3 emissive = baseColor * (uEmissive + patternGlow * 0.52);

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
uniform int uArenaType; // 0=dark,1=neon,2=jungle,3=golden,4=space

void main() {
    highp float dist = length(vWorldPos.xz);
    highp float ang = atan(vWorldPos.z, vWorldPos.x);

    // Rich architectural floor tiles with beveled borders & corner detail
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
    float lineWidth = (uArenaType == 1) ? 0.052 : 0.034;
    float lineMask = 1.0 - smoothstep(0.0, lineWidth, edge);
    float innerBevel = smoothstep(lineWidth, lineWidth + 0.075, edge);
    tileCol *= mix(0.80, 1.06, innerBevel);

    // Corner diamond accent inside tiles for crisp commercial floor texture
    vec2 corner = abs(f - 0.5);
    float cornerMark = smoothstep(0.42, 0.48, max(corner.x, corner.y));

    // Tactical radial arena compass sectors + energy pulse wave
    float spokeWave = abs(sin(ang * 4.0));
    float sectorSpoke = (1.0 - smoothstep(0.0, 0.024, spokeWave)) * smoothstep(8.0, 20.0, dist) * (1.0 - smoothstep(uArenaRadius * 0.94, uArenaRadius, dist));
    float centerMedallion = 1.0 - smoothstep(0.0, 0.40, abs(dist - 11.5));
    float innerEmblem = smoothstep(11.5, 0.0, dist) * (0.12 + 0.08 * sin(dist * 1.4 - uTime * 2.2));
    float midRing = 1.0 - smoothstep(0.0, 0.36, abs(dist - uArenaRadius * 0.56));
    float sweepWave = exp(-pow((fract(dist / 26.0 - uTime * 0.18) - 0.5) * 6.5, 2.0));

    float gridIntensity = (uArenaType == 1 || uArenaType == 4) ? 0.84 : 0.44;
    vec3 col = mix(tileCol, uGridLineColor, lineMask * gridIntensity);

    // Theme-specific floor atmosphere & texture richness
    if (uArenaType == 0) {
        // Classic Dark: subtle cyan circuit corner dots + studio sheen
        col += uGridLineColor * (cornerMark * 0.12 + sectorSpoke * 0.16);
    } else if (uArenaType == 1) {
        // Neon Cyber: dual-tone cyan/magenta pulse waves along grid
        vec3 pulseHue = mix(uGridLineColor, uBorderGlowColor, 0.5 + 0.5 * sin(uTime * 1.4 + dist * 0.08));
        col += pulseHue * (sweepWave * 0.22 + cornerMark * 0.18 + sectorSpoke * 0.24);
    } else if (uArenaType == 2) {
        // Jungle Ruins: sunlit dappled forest canopy patches + warm moss crevices
        float canopy = sin(vWorldPos.x * 0.16 + uTime * 0.25) * cos(vWorldPos.z * 0.14 - uTime * 0.20);
        col += vec3(0.14, 0.20, 0.06) * smoothstep(0.15, 0.85, canopy) * 0.45;
        col = mix(col, vec3(0.08, 0.24, 0.10), lineMask * 0.35);
    } else if (uArenaType == 3) {
        // Golden Palace: brushed gold inlay filigree & center royal emblem glow
        col += uBorderGlowColor * (cornerMark * 0.20 + sectorSpoke * 0.22 + innerEmblem * 0.35);
    } else {
        // Cosmic Void: twinkling starfield flecks embedded inside translucent void tiles
        vec2 starCell = fract(vWorldPos.xz * 0.92);
        vec2 starId = floor(vWorldPos.xz * 0.92);
        float starSeed = fract(sin(dot(starId, vec2(12.9898, 78.233))) * 43758.5453);
        float starDist = length(starCell - 0.5);
        float starGlow = step(0.84, starSeed) * (1.0 - smoothstep(0.03, 0.13, starDist)) * (0.55 + 0.45 * sin(uTime * 3.2 + starSeed * 30.0));
        col += mix(uGridLineColor, vec3(1.0), 0.6) * (starGlow * 0.75 + sweepWave * 0.14);
    }

    col += uGridLineColor * ((centerMedallion + midRing) * 0.26 + innerEmblem * 0.20);

    // Studio floor specular sheen
    vec3 N = vec3(0.0, 1.0, 0.0);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uLightDir);
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), 42.0) * 0.20;
    col += vec3(spec) * (1.0 - lineMask * 0.55);

    // High-contrast warning barrier near boundary wall
    float borderDist = uArenaRadius - dist;
    float dangerGlow = 1.0 - smoothstep(0.0, 6.8, borderDist);
    float pulse = 0.72 + 0.28 * sin(uTime * 4.8);
    col = mix(col, uBorderGlowColor * (1.16 + 0.34 * pulse), dangerGlow * 0.72);

    // Beyond boundary wall atmospheric fade into arena backdrop
    float outMask = smoothstep(uArenaRadius - 0.15, uArenaRadius + 0.9, dist);
    col = mix(col, uBorderGlowColor * 0.11, outMask * 0.88);

    float fog = smoothstep(uArenaRadius * 0.90, uArenaRadius * 1.48, dist);
    col = mix(col, uFloorPrimary * 0.28, fog * 0.74);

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
