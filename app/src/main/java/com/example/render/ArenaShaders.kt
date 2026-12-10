package com.example.render

import android.opengl.GLES30
import android.util.Log

object ShaderCompiler {
    fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vShader = compileShader(GLES30.GL_VERTEX_SHADER, vertexSrc)
        val fShader = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vShader)
        GLES30.glAttachShader(prog, fShader)
        GLES30.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            Log.e("ArenaGL", "Program link error: ${GLES30.glGetProgramInfoLog(prog)}")
        }
        GLES30.glDeleteShader(vShader)
        GLES30.glDeleteShader(fShader)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e("ArenaGL", "Shader compile error: ${GLES30.glGetShaderInfoLog(shader)}")
        }
        return shader
    }
}

object ArenaShaders {
    const val MESH_VERTEX = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;

uniform mat4 uMVP;
uniform mat4 uModel;

out vec3 vWorldPos;
out vec3 vNormal;
out vec2 vUv;

void main() {
    vec4 world = uModel * vec4(aPos, 1.0);
    vWorldPos = world.xyz;
    vNormal = normalize(mat3(uModel) * aNormal);
    vUv = aUv;
    gl_Position = uMVP * vec4(aPos, 1.0);
}
"""

    const val MESH_FRAGMENT = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec2 vUv;

uniform vec3 uCamPos;
uniform vec3 uLightDir;
uniform vec3 uLightColor;
uniform vec3 uAmbientColor;

uniform vec3 uColorPrimary;
uniform vec3 uColorSecondary;
uniform vec3 uColorBelly;
uniform float uMetallic;
uniform float uEmissive;
uniform int uPatternType; // 0=solid, 1=scales, 2=stripes, 3=neonPulse, 4=cosmic
uniform float uTime;
uniform float uSegmentPhase;
uniform float uAlpha;

out vec4 fragColor;

void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uLightDir);
    vec3 H = normalize(L + V);

    vec3 baseColor = uColorPrimary;
    float patternGlow = 0.0;

    if (uPatternType == 1) {
        // Diamond reptile scales
        float sx = sin(vUv.x * 38.0 + uSegmentPhase * 3.0);
        float sy = sin(vUv.y * 20.0);
        float scaleMask = smoothstep(-0.2, 0.45, sx * sy);
        baseColor = mix(uColorSecondary, uColorPrimary, scaleMask);
        float bellyMask = smoothstep(0.15, -0.55, N.y);
        baseColor = mix(baseColor, uColorBelly, bellyMask * 0.65);
    } else if (uPatternType == 2) {
        // Racing / Cobra bands
        float band = sin(uSegmentPhase * 2.2 + vUv.y * 10.0);
        baseColor = mix(uColorPrimary, uColorSecondary, smoothstep(-0.1, 0.25, band));
        float bellyMask = smoothstep(0.2, -0.5, N.y);
        baseColor = mix(baseColor, uColorBelly, bellyMask * 0.55);
    } else if (uPatternType == 3) {
        // Neon Cyberpulse
        float pulse = 0.5 + 0.5 * sin(uSegmentPhase * 1.4 - uTime * 5.0);
        float ridge = smoothstep(0.55, 0.92, abs(sin(vUv.x * 18.0)));
        baseColor = mix(uColorPrimary, uColorSecondary, pulse * 0.7 + ridge * 0.3);
        patternGlow = 0.35 + 0.45 * pulse;
    } else if (uPatternType == 4) {
        // Molten / Cosmic veins
        float vein = sin(vUv.x * 24.0 + uSegmentPhase) * cos(vUv.y * 18.0 - uTime * 1.5);
        float glowMask = smoothstep(0.2, 0.75, vein);
        baseColor = mix(uColorPrimary, uColorSecondary, glowMask);
        patternGlow = glowMask * 0.75;
    }

    float diff = max(dot(N, L), 0.0);
    float hemi = 0.5 + 0.5 * N.y;
    vec3 ambient = uAmbientColor * mix(0.65, 1.15, hemi) * baseColor;

    float shininess = mix(24.0, 96.0, uMetallic);
    float specStrength = mix(0.28, 0.95, uMetallic);
    float spec = pow(max(dot(N, H), 0.0), shininess) * specStrength;

    // Fresnel rim highlight for commercial 3D pop
    float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0);
    vec3 rimCol = mix(uLightColor, uColorSecondary, 0.45) * rim * (0.28 + uEmissive * 0.5);

    vec3 diffuse = uLightColor * diff * baseColor * 0.92;
    vec3 specular = uLightColor * mix(vec3(1.0), baseColor, uMetallic * 0.65) * spec;
    vec3 emissive = baseColor * (uEmissive + patternGlow * 0.45);

    vec3 finalRgb = ambient + diffuse + specular + rimCol + emissive;
    fragColor = vec4(finalRgb, uAlpha);
}
"""

    const val FLOOR_FRAGMENT = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec2 vUv;

uniform vec3 uCamPos;
uniform vec3 uLightDir;
uniform vec3 uFloorPrimary;
uniform vec3 uFloorSecondary;
uniform vec3 uGridLineColor;
uniform vec3 uBorderGlowColor;
uniform float uArenaRadius;
uniform float uTime;
uniform int uArenaType; // 0=dark,1=neon,2=jungle,3=golden,4=space

out vec4 fragColor;

void main() {
    float dist = length(vWorldPos.xz);

    // Tiled coordinate grid
    float tileSize = 4.5;
    vec2 cell = vWorldPos.xz / tileSize;
    vec2 f = fract(cell);
    vec2 id = floor(cell);

    float checker = mod(id.x + id.y, 2.0);
    vec3 tileCol = mix(uFloorPrimary, uFloorSecondary, checker);

    // Crisp bevel / mortar seam
    float edgeX = min(f.x, 1.0 - f.x);
    float edgeY = min(f.y, 1.0 - f.y);
    float edge = min(edgeX, edgeY);
    float lineWidth = (uArenaType == 1) ? 0.055 : 0.038;
    float lineMask = 1.0 - smoothstep(0.0, lineWidth, edge);

    // Subtle radial concentric ring accents
    float ringPulse = 1.0 - smoothstep(0.0, 0.25, abs(fract(dist / 16.0) - 0.5));
    vec3 col = mix(tileCol, uGridLineColor, lineMask * ((uArenaType == 1 || uArenaType == 4) ? 0.80 : 0.45));
    col += uGridLineColor * ringPulse * 0.08;

    // Subtle specular reflection across tiled floor
    vec3 N = vec3(0.0, 1.0, 0.0);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uLightDir);
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), 36.0) * 0.16;
    col += vec3(spec) * (1.0 - lineMask * 0.5);

    // Danger zone near boundary wall
    float borderDist = uArenaRadius - dist;
    float dangerGlow = 1.0 - smoothstep(0.0, 5.5, borderDist);
    float pulse = 0.72 + 0.28 * sin(uTime * 4.5);
    col = mix(col, uBorderGlowColor * (1.1 + 0.3 * pulse), dangerGlow * 0.65);

    // Beyond boundary wall darken/fade
    float outMask = smoothstep(uArenaRadius - 0.2, uArenaRadius + 0.8, dist);
    col = mix(col, uBorderGlowColor * 0.12, outMask * 0.85);

    // Distance atmospheric vignette
    float fog = smoothstep(uArenaRadius * 0.9, uArenaRadius * 1.45, dist);
    col = mix(col, uFloorPrimary * 0.35, fog * 0.65);

    fragColor = vec4(col, 1.0);
}
"""

    const val SHADOW_FRAGMENT = """#version 300 es
precision mediump float;

in vec2 vUv;
uniform float uAlpha;
out vec4 fragColor;

void main() {
    vec2 centered = vUv * 2.0 - 1.0;
    float r = dot(centered, centered);
    float alpha = (1.0 - smoothstep(0.1, 1.0, r)) * uAlpha;
    if (alpha < 0.01) discard;
    fragColor = vec4(0.0, 0.0, 0.0, alpha);
}
"""
}
