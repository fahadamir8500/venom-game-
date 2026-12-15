// Venom Web - 3D WebGL Renderer + Automatic Canvas 2D Fallback

import { COSMETIC_CATALOG, FOOD_TYPES, qualityById, rgbToCss } from './models.js';
import { Math3D, TWO_PI } from './physics.js';

const Mat4 = {
  create() {
    return new Float32Array(16);
  },
  identity(out) {
    out.fill(0);
    out[0] = 1; out[5] = 1; out[10] = 1; out[15] = 1;
    return out;
  },
  multiply(out, a, b) {
    const a00 = a[0], a01 = a[1], a02 = a[2], a03 = a[3];
    const a10 = a[4], a11 = a[5], a12 = a[6], a13 = a[7];
    const a20 = a[8], a21 = a[9], a22 = a[10], a23 = a[11];
    const a30 = a[12], a31 = a[13], a32 = a[14], a33 = a[15];

    for (let c = 0; c < 4; c++) {
      const o = c * 4;
      const b0 = b[o], b1 = b[o + 1], b2 = b[o + 2], b3 = b[o + 3];
      out[o] = a00 * b0 + a10 * b1 + a20 * b2 + a30 * b3;
      out[o + 1] = a01 * b0 + a11 * b1 + a21 * b2 + a31 * b3;
      out[o + 2] = a02 * b0 + a12 * b1 + a22 * b2 + a32 * b3;
      out[o + 3] = a03 * b0 + a13 * b1 + a23 * b2 + a33 * b3;
    }
    return out;
  },
  perspective(out, fovyDeg, aspect, near, far) {
    const f = 1.0 / Math.tan((fovyDeg * Math.PI) / 360.0);
    const nf = 1.0 / (near - far);
    out.fill(0);
    out[0] = f / aspect;
    out[5] = f;
    out[10] = (far + near) * nf;
    out[11] = -1;
    out[14] = 2 * far * near * nf;
    return out;
  },
  lookAt(out, ex, ey, ez, cx, cy, cz, ux, uy, uz) {
    let fx = cx - ex, fy = cy - ey, fz = cz - ez;
    let fl = Math.hypot(fx, fy, fz) || 1;
    fx /= fl; fy /= fl; fz /= fl;

    let sx = fy * uz - fz * uy;
    let sy = fz * ux - fx * uz;
    let sz = fx * uy - fy * ux;
    let sl = Math.hypot(sx, sy, sz) || 1;
    sx /= sl; sy /= sl; sz /= sl;

    const uux = sy * fz - sz * fy;
    const uuy = sz * fx - sx * fz;
    const uuz = sx * fy - sy * fx;

    out[0] = sx; out[1] = uux; out[2] = -fx; out[3] = 0;
    out[4] = sy; out[5] = uuy; out[6] = -fy; out[7] = 0;
    out[8] = sz; out[9] = uuz; out[10] = -fz; out[11] = 0;
    out[12] = -(sx * ex + sy * ey + sz * ez);
    out[13] = -(uux * ex + uuy * ey + uuz * ez);
    out[14] = (fx * ex + fy * ey + fz * ez);
    out[15] = 1;
    return out;
  },
  translate(m, x, y, z) {
    m[12] += m[0] * x + m[4] * y + m[8] * z;
    m[13] += m[1] * x + m[5] * y + m[9] * z;
    m[14] += m[2] * x + m[6] * y + m[10] * z;
    m[15] += m[3] * x + m[7] * y + m[11] * z;
  },
  rotateY(m, deg) {
    const r = (deg * Math.PI) / 180;
    const c = Math.cos(r), s = Math.sin(r);
    const m0 = m[0], m1 = m[1], m2 = m[2], m3 = m[3];
    const m8 = m[8], m9 = m[9], m10 = m[10], m11 = m[11];
    m[0] = m0 * c - m8 * s; m[1] = m1 * c - m9 * s; m[2] = m2 * c - m10 * s; m[3] = m3 * c - m11 * s;
    m[8] = m0 * s + m8 * c; m[9] = m1 * s + m9 * c; m[10] = m2 * s + m10 * c; m[11] = m3 * s + m11 * c;
  },
  rotateX(m, deg) {
    const r = (deg * Math.PI) / 180;
    const c = Math.cos(r), s = Math.sin(r);
    const m4 = m[4], m5 = m[5], m6 = m[6], m7 = m[7];
    const m8 = m[8], m9 = m[9], m10 = m[10], m11 = m[11];
    m[4] = m4 * c + m8 * s; m[5] = m5 * c + m9 * s; m[6] = m6 * c + m10 * s; m[7] = m7 * c + m11 * s;
    m[8] = m8 * c - m4 * s; m[9] = m9 * c - m5 * s; m[10] = m10 * c - m6 * s; m[11] = m11 * c - m7 * s;
  },
  rotateZ(m, deg) {
    const r = (deg * Math.PI) / 180;
    const c = Math.cos(r), s = Math.sin(r);
    const m0 = m[0], m1 = m[1], m2 = m[2], m3 = m[3];
    const m4 = m[4], m5 = m[5], m6 = m[6], m7 = m[7];
    m[0] = m0 * c + m4 * s; m[1] = m1 * c + m5 * s; m[2] = m2 * c + m6 * s; m[3] = m3 * c + m7 * s;
    m[4] = m4 * c - m0 * s; m[5] = m5 * c - m1 * s; m[6] = m6 * c - m2 * s; m[7] = m7 * c - m3 * s;
  },
  scale(m, sx, sy, sz) {
    m[0] *= sx; m[1] *= sx; m[2] *= sx; m[3] *= sx;
    m[4] *= sy; m[5] *= sy; m[6] *= sy; m[7] *= sy;
    m[8] *= sz; m[9] *= sz; m[10] *= sz; m[11] *= sz;
  },
  setModel(out, tx, ty, tz, rotYDeg = 0, rotXDeg = 0, rotZDeg = 0, sx = 1, sy = 1, sz = 1) {
    this.identity(out);
    this.translate(out, tx, ty, tz);
    if (rotYDeg !== 0) this.rotateY(out, rotYDeg);
    if (rotXDeg !== 0) this.rotateX(out, rotXDeg);
    if (rotZDeg !== 0) this.rotateZ(out, rotZDeg);
    if (sx !== 1 || sy !== 1 || sz !== 1) this.scale(out, sx, sy, sz);
  },
  normalMat3(out3, m4) {
    const a00 = m4[0], a01 = m4[1], a02 = m4[2];
    const a10 = m4[4], a11 = m4[5], a12 = m4[6];
    const a20 = m4[8], a21 = m4[9], a22 = m4[10];

    const b01 = a22 * a11 - a12 * a21;
    const b11 = -a22 * a10 + a12 * a20;
    const b21 = a21 * a10 - a11 * a20;

    let det = a00 * b01 + a01 * b11 + a02 * b21;
    if (Math.abs(det) < 1e-8) {
      out3[0] = 1; out3[1] = 0; out3[2] = 0;
      out3[3] = 0; out3[4] = 1; out3[5] = 0;
      out3[6] = 0; out3[7] = 0; out3[8] = 1;
      return;
    }
    det = 1.0 / det;
    out3[0] = b01 * det;
    out3[1] = (-a22 * a01 + a02 * a21) * det;
    out3[2] = (a12 * a01 - a02 * a11) * det;
    out3[3] = b11 * det;
    out3[4] = (a22 * a00 - a02 * a20) * det;
    out3[5] = (-a12 * a00 + a02 * a10) * det;
    out3[6] = b21 * det;
    out3[7] = (-a21 * a00 + a01 * a20) * det;
    out3[8] = (a11 * a00 - a01 * a10) * det;
  },
};

const MESH_VERTEX_SRC = `
attribute vec3 aPos;
attribute vec3 aNormal;
attribute vec2 aUv;

uniform mat4 uMVP;
uniform mat4 uModel;
uniform mat3 uNormalMat;

varying vec3 vWorldPos;
varying vec3 vNormal;
varying vec2 vUv;

void main() {
    vec4 world = uModel * vec4(aPos, 1.0);
    vWorldPos = world.xyz;
    vNormal = normalize(uNormalMat * aNormal);
    vUv = aUv;
    gl_Position = uMVP * vec4(aPos, 1.0);
}
`;

const MESH_FRAGMENT_SRC = `
precision highp float;

varying vec3 vWorldPos;
varying vec3 vNormal;
varying vec2 vUv;

uniform vec3 uCamPos;
uniform vec3 uLightDir;
uniform vec3 uLightColor;
uniform vec3 uAmbientColor;

uniform vec3 uColorPrimary;
uniform vec3 uColorSecondary;
uniform vec3 uColorBelly;
uniform float uMetallic;
uniform float uEmissive;
uniform int uPatternType;
uniform float uTime;
uniform float uSegmentPhase;
uniform float uAlpha;

void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uLightDir);
    vec3 H = normalize(L + V);

    vec3 baseColor = uColorPrimary;
    float patternGlow = 0.0;

    if (uPatternType == 1) {
        float sx = sin(vUv.x * 38.0 + uSegmentPhase * 3.0);
        float sy = sin(vUv.y * 20.0);
        float scaleMask = smoothstep(-0.2, 0.45, sx * sy);
        baseColor = mix(uColorSecondary, uColorPrimary, scaleMask);
        float bellyMask = smoothstep(0.15, -0.55, N.y);
        baseColor = mix(baseColor, uColorBelly, bellyMask * 0.65);
    } else if (uPatternType == 2) {
        float band = sin(uSegmentPhase * 2.2 + vUv.y * 10.0);
        baseColor = mix(uColorPrimary, uColorSecondary, smoothstep(-0.1, 0.25, band));
        float bellyMask = smoothstep(0.2, -0.5, N.y);
        baseColor = mix(baseColor, uColorBelly, bellyMask * 0.55);
    } else if (uPatternType == 3) {
        float pulse = 0.5 + 0.5 * sin(uSegmentPhase * 1.4 - uTime * 5.0);
        float ridge = smoothstep(0.55, 0.92, abs(sin(vUv.x * 18.0)));
        baseColor = mix(uColorPrimary, uColorSecondary, pulse * 0.7 + ridge * 0.3);
        patternGlow = 0.35 + 0.45 * pulse;
    } else if (uPatternType == 4) {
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

    float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0);
    vec3 rimCol = mix(uLightColor, uColorSecondary, 0.45) * rim * (0.28 + uEmissive * 0.5);

    vec3 diffuse = uLightColor * diff * baseColor * 0.92;
    vec3 specular = uLightColor * mix(vec3(1.0), baseColor, uMetallic * 0.65) * spec;
    vec3 emissive = baseColor * (uEmissive + patternGlow * 0.45);

    vec3 finalRgb = ambient + diffuse + specular + rimCol + emissive;
    gl_FragColor = vec4(finalRgb, uAlpha);
}
`;

const FLOOR_FRAGMENT_SRC = `
precision highp float;

varying vec3 vWorldPos;
varying vec3 vNormal;
varying vec2 vUv;

uniform vec3 uCamPos;
uniform vec3 uLightDir;
uniform vec3 uFloorPrimary;
uniform vec3 uFloorSecondary;
uniform vec3 uGridLineColor;
uniform vec3 uBorderGlowColor;
uniform float uArenaRadius;
uniform float uTime;
uniform int uArenaType;

void main() {
    float dist = length(vWorldPos.xz);
    float tileSize = 4.5;
    vec2 cell = vWorldPos.xz / tileSize;
    vec2 f = fract(cell);
    vec2 id = floor(cell);

    float checker = mod(id.x + id.y, 2.0);
    vec3 tileCol = mix(uFloorPrimary, uFloorSecondary, checker);

    float edgeX = min(f.x, 1.0 - f.x);
    float edgeY = min(f.y, 1.0 - f.y);
    float edge = min(edgeX, edgeY);
    float lineWidth = (uArenaType == 1) ? 0.055 : 0.038;
    float lineMask = 1.0 - smoothstep(0.0, lineWidth, edge);

    float ringPulse = 1.0 - smoothstep(0.0, 0.25, abs(fract(dist / 16.0) - 0.5));
    vec3 col = mix(tileCol, uGridLineColor, lineMask * ((uArenaType == 1 || uArenaType == 4) ? 0.80 : 0.45));
    col += uGridLineColor * ringPulse * 0.08;

    vec3 N = vec3(0.0, 1.0, 0.0);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 L = normalize(uLightDir);
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(N, H), 0.0), 36.0) * 0.16;
    col += vec3(spec) * (1.0 - lineMask * 0.5);

    float borderDist = uArenaRadius - dist;
    float dangerGlow = 1.0 - smoothstep(0.0, 5.5, borderDist);
    float pulse = 0.72 + 0.28 * sin(uTime * 4.5);
    col = mix(col, uBorderGlowColor * (1.1 + 0.3 * pulse), dangerGlow * 0.65);

    float outMask = smoothstep(uArenaRadius - 0.2, uArenaRadius + 0.8, dist);
    col = mix(col, uBorderGlowColor * 0.12, outMask * 0.85);

    float fog = smoothstep(uArenaRadius * 0.9, uArenaRadius * 1.45, dist);
    col = mix(col, uFloorPrimary * 0.35, fog * 0.65);

    gl_FragColor = vec4(col, 1.0);
}
`;

const SHADOW_FRAGMENT_SRC = `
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
`;

function createMeshBuffer(gl, vertices, indices) {
  const vbo = gl.createBuffer();
  gl.bindBuffer(gl.ARRAY_BUFFER, vbo);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(vertices), gl.STATIC_DRAW);

  const ibo = gl.createBuffer();
  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, ibo);
  gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new Uint16Array(indices), gl.STATIC_DRAW);

  return { vbo, ibo, indexCount: indices.length };
}

const MeshBuilder = {
  createSphere(gl, stacks = 14, slices = 20) {
    const verts = [];
    const inds = [];
    for (let i = 0; i <= stacks; i++) {
      const v = i / stacks;
      const phi = v * Math.PI;
      const sinPhi = Math.sin(phi);
      const cosPhi = Math.cos(phi);
      for (let j = 0; j <= slices; j++) {
        const u = j / slices;
        const theta = u * TWO_PI;
        const x = Math.cos(theta) * sinPhi;
        const y = cosPhi;
        const z = Math.sin(theta) * sinPhi;
        verts.push(x, y, z, x, y, z, u, v);
      }
    }
    const stride = slices + 1;
    for (let i = 0; i < stacks; i++) {
      for (let j = 0; j < slices; j++) {
        const a = i * stride + j;
        const b = (i + 1) * stride + j;
        const c = (i + 1) * stride + j + 1;
        const d = i * stride + j + 1;
        inds.push(a, b, d, b, c, d);
      }
    }
    return createMeshBuffer(gl, verts, inds);
  },

  createCylinder(gl, segments = 20, topRadius = 1, bottomRadius = 1) {
    const verts = [];
    const inds = [];
    const halfH = 0.5;
    for (let i = 0; i <= 1; i++) {
      const y = i === 0 ? -halfH : halfH;
      const r = i === 0 ? bottomRadius : topRadius;
      for (let j = 0; j <= segments; j++) {
        const u = j / segments;
        const ang = u * TWO_PI;
        const nx = Math.cos(ang);
        const nz = Math.sin(ang);
        verts.push(nx * r, y, nz * r, nx, 0, nz, u, i);
      }
    }
    const rowStride = segments + 1;
    for (let j = 0; j < segments; j++) {
      const a = j;
      const b = rowStride + j;
      const c = rowStride + j + 1;
      const d = j + 1;
      inds.push(a, b, d, b, c, d);
    }

    const topCenterIdx = verts.length / 8;
    verts.push(0, halfH, 0, 0, 1, 0, 0.5, 0.5);
    const topRingStart = verts.length / 8;
    for (let j = 0; j <= segments; j++) {
      const ang = (j / segments) * TWO_PI;
      verts.push(Math.cos(ang) * topRadius, halfH, Math.sin(ang) * topRadius, 0, 1, 0, 0.5 + 0.5 * Math.cos(ang), 0.5 + 0.5 * Math.sin(ang));
    }
    for (let j = 0; j < segments; j++) {
      inds.push(topCenterIdx, topRingStart + j + 1, topRingStart + j);
    }

    const botCenterIdx = verts.length / 8;
    verts.push(0, -halfH, 0, 0, -1, 0, 0.5, 0.5);
    const botRingStart = verts.length / 8;
    for (let j = 0; j <= segments; j++) {
      const ang = (j / segments) * TWO_PI;
      verts.push(Math.cos(ang) * bottomRadius, -halfH, Math.sin(ang) * bottomRadius, 0, -1, 0, 0.5 + 0.5 * Math.cos(ang), 0.5 + 0.5 * Math.sin(ang));
    }
    for (let j = 0; j < segments; j++) {
      inds.push(botCenterIdx, botRingStart + j, botRingStart + j + 1);
    }
    return createMeshBuffer(gl, verts, inds);
  },

  createTorus(gl, majorSegments = 24, minorSegments = 10, majorR = 1, minorR = 0.16) {
    const verts = [];
    const inds = [];
    for (let i = 0; i <= majorSegments; i++) {
      const u = i / majorSegments;
      const theta = u * TWO_PI;
      const cosT = Math.cos(theta);
      const sinT = Math.sin(theta);
      for (let j = 0; j <= minorSegments; j++) {
        const v = j / minorSegments;
        const phi = v * TWO_PI;
        const cosP = Math.cos(phi);
        const sinP = Math.sin(phi);
        verts.push(
          (majorR + minorR * cosP) * cosT,
          minorR * sinP,
          (majorR + minorR * cosP) * sinT,
          cosP * cosT, sinP, cosP * sinT,
          u, v
        );
      }
    }
    const stride = minorSegments + 1;
    for (let i = 0; i < majorSegments; i++) {
      for (let j = 0; j < minorSegments; j++) {
        const a = i * stride + j;
        const b = (i + 1) * stride + j;
        const c = (i + 1) * stride + j + 1;
        const d = i * stride + j + 1;
        inds.push(a, b, d, b, c, d);
      }
    }
    return createMeshBuffer(gl, verts, inds);
  },

  createBanana(gl) {
    const arcSegs = 14;
    const ringSegs = 10;
    const verts = [];
    const inds = [];
    for (let i = 0; i <= arcSegs; i++) {
      const t = i / arcSegs;
      const ang = (t - 0.5) * 1.45;
      const cx = Math.sin(ang) * 0.9;
      const cy = (1 - Math.cos(ang)) * 0.8 - 0.15;
      const taper = Math.max(0.15, Math.sin(t * Math.PI));
      const rad = 0.28 * taper;
      for (let j = 0; j <= ringSegs; j++) {
        const v = j / ringSegs;
        const phi = v * TWO_PI;
        const nx = Math.cos(phi) * -Math.sin(ang) * 0.25 + Math.sin(phi) * 0.1;
        const ny = Math.cos(phi);
        const nz = Math.sin(phi);
        verts.push(
          cx + Math.cos(phi) * rad * 0.35,
          cy + Math.cos(phi) * rad,
          Math.sin(phi) * rad,
          nx, ny, nz,
          t, v
        );
      }
    }
    const stride = ringSegs + 1;
    for (let i = 0; i < arcSegs; i++) {
      for (let j = 0; j < ringSegs; j++) {
        const a = i * stride + j;
        const b = (i + 1) * stride + j;
        const c = (i + 1) * stride + j + 1;
        const d = i * stride + j + 1;
        inds.push(a, b, d, b, c, d);
      }
    }
    return createMeshBuffer(gl, verts, inds);
  },

  createFloorQuad(gl, radius) {
    const verts = [
      -radius, 0, -radius, 0, 1, 0, -radius, -radius,
      radius, 0, -radius, 0, 1, 0, radius, -radius,
      radius, 0, radius, 0, 1, 0, radius, radius,
      -radius, 0, radius, 0, 1, 0, -radius, radius,
    ];
    return createMeshBuffer(gl, verts, [0, 2, 1, 0, 3, 2]);
  },

  createShadowQuad(gl) {
    const verts = [
      -1, 0, -1, 0, 1, 0, 0, 0,
      1, 0, -1, 0, 1, 0, 1, 0,
      1, 0, 1, 0, 1, 0, 1, 1,
      -1, 0, 1, 0, 1, 0, 0, 1,
    ];
    return createMeshBuffer(gl, verts, [0, 2, 1, 0, 3, 2]);
  },
};

const EYE_SIDES = [-1, 1];
const GRAPE_OFFSETS = [-0.28, 0.28, 0];
const STEM_BROWN = [0.42, 0.24, 0.10];
const PEDESTAL_BASE_RGB = [0.11, 0.16, 0.24];
const PEDESTAL_BELLY_RGB = [0.08, 0.11, 0.17];
const JUNGLE_STONE_A = [0.42, 0.36, 0.28];
const JUNGLE_STONE_B = [0.28, 0.24, 0.18];
const JUNGLE_STONE_C = [0.2, 0.2, 0.2];
const JUNGLE_LEAF_A = [0.14, 0.56, 0.22];
const JUNGLE_LEAF_B = [0.08, 0.38, 0.14];
const JUNGLE_LEAF_C = [0.1, 0.4, 0.15];
const SPACE_CRYS_A = [0.45, 0.22, 0.95];
const SPACE_CRYS_B = [0.10, 0.85, 1.0];
const SPACE_CRYS_C = [0.2, 0.1, 0.5];
const GOLD_PIL_A = [0.95, 0.76, 0.22];
const GOLD_PIL_B = [0.65, 0.45, 0.12];
const GOLD_PIL_C = [0.8, 0.6, 0.2];
const GOLD_ORB_A = [1.0, 0.88, 0.35];
const GOLD_ORB_B = [1.0, 0.75, 0.15];
const GOLD_ORB_C = [1, 0.9, 0.4];
const PYLON_BASE_A = [0.14, 0.18, 0.28];
const PYLON_BASE_B = [0.1, 0.1, 0.2];
const CLASSIC_THEME_LIGHT = [1.0, 0.98, 0.95];
const CLASSIC_THEME_AMBIENT = [0.34, 0.38, 0.46];

function compileShader(gl, type, src) {
  const s = gl.createShader(type);
  gl.shaderSource(s, src);
  gl.compileShader(s);
  if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) {
    throw new Error(gl.getShaderInfoLog(s) || 'Shader compile error');
  }
  return s;
}

function buildProgram(gl, vSrc, fSrc) {
  const vs = compileShader(gl, gl.VERTEX_SHADER, vSrc);
  const fs = compileShader(gl, gl.FRAGMENT_SHADER, fSrc);
  const prog = gl.createProgram();
  gl.attachShader(prog, vs);
  gl.attachShader(prog, fs);
  gl.linkProgram(prog);
  if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) {
    throw new Error(gl.getProgramInfoLog(prog) || 'Program link error');
  }
  gl.deleteShader(vs);
  gl.deleteShader(fs);
  return prog;
}

export class ArenaWebRenderer {
  constructor(canvas, simulation) {
    this.canvas = canvas;
    this.simulation = simulation;
    this.sceneMode = 'ARENA'; // 'ARENA' | 'SHOP_PREVIEW'
    this.quality = qualityById('high');

    this.previewSkinId = 'emerald_viper';
    this.previewEyeId = 'classic_reptile';
    this.previewAccessoryId = 'none';
    this.previewTrailId = 'standard_spark';
    this.previewYawDeg = 28;
    this.previewPitchDeg = 18;
    this.previewTime = 0;

    this.snapCameraNextFrame = true;
    this.camX = 0;
    this.camY = 38;
    this.camZ = 24;
    this.lookX = 0;
    this.lookZ = 0;
    this.boostZoomOffset = 0;
    this.viewportAspect = 1;
    this.cullCenterX = 0;
    this.cullCenterZ = 0;
    this.cullRadiusSq = 3600;

    this.viewMatrix = Mat4.create();
    this.projMatrix = Mat4.create();
    this.vpMatrix = Mat4.create();
    this.modelMatrix = Mat4.create();
    this.mvpMatrix = Mat4.create();
    this.normalMatrix = new Float32Array(9);

    this.gl = null;
    this.ctx2d = null;
    this.isWebGL = false;
    this.boundMesh = null;
    this.activeAttribs = { pos: -1, norm: -1, uv: -1 };

    this.initContext();
  }

  initContext() {
    try {
      const gl = this.canvas.getContext('webgl', {
        alpha: false,
        antialias: true,
        powerPreference: 'high-performance',
      }) || this.canvas.getContext('experimental-webgl');

      if (gl) {
        this.gl = gl;
        this.isWebGL = true;
        this.setupWebGL();
        this.canvas.addEventListener('webglcontextlost', (e) => {
          e.preventDefault();
        });
        this.canvas.addEventListener('webglcontextrestored', () => {
          this.setupWebGL();
        });
        return;
      }
    } catch {
      // Fallback to 2D canvas below
    }
    this.isWebGL = false;
    this.ctx2d = this.canvas.getContext('2d');
  }

  setupWebGL() {
    const gl = this.gl;
    gl.enable(gl.DEPTH_TEST);
    gl.enable(gl.CULL_FACE);
    gl.cullFace(gl.BACK);

    this.meshProg = buildProgram(gl, MESH_VERTEX_SRC, MESH_FRAGMENT_SRC);
    this.floorProg = buildProgram(gl, MESH_VERTEX_SRC, FLOOR_FRAGMENT_SRC);
    this.shadowProg = buildProgram(gl, MESH_VERTEX_SRC, SHADOW_FRAGMENT_SRC);

    this.mLoc = this.getUniformMap(gl, this.meshProg, [
      'uMVP', 'uModel', 'uNormalMat', 'uCamPos', 'uLightDir', 'uLightColor', 'uAmbientColor',
      'uColorPrimary', 'uColorSecondary', 'uColorBelly', 'uMetallic', 'uEmissive',
      'uPatternType', 'uTime', 'uSegmentPhase', 'uAlpha',
    ]);
    this.mAttr = {
      pos: gl.getAttribLocation(this.meshProg, 'aPos'),
      norm: gl.getAttribLocation(this.meshProg, 'aNormal'),
      uv: gl.getAttribLocation(this.meshProg, 'aUv'),
    };

    this.fLoc = this.getUniformMap(gl, this.floorProg, [
      'uMVP', 'uModel', 'uNormalMat', 'uCamPos', 'uLightDir', 'uFloorPrimary', 'uFloorSecondary',
      'uGridLineColor', 'uBorderGlowColor', 'uArenaRadius', 'uTime', 'uArenaType',
    ]);
    this.fAttr = {
      pos: gl.getAttribLocation(this.floorProg, 'aPos'),
      norm: gl.getAttribLocation(this.floorProg, 'aNormal'),
      uv: gl.getAttribLocation(this.floorProg, 'aUv'),
    };

    this.sLoc = this.getUniformMap(gl, this.shadowProg, ['uMVP', 'uModel', 'uNormalMat', 'uAlpha']);
    this.sAttr = {
      pos: gl.getAttribLocation(this.shadowProg, 'aPos'),
      norm: gl.getAttribLocation(this.shadowProg, 'aNormal'),
      uv: gl.getAttribLocation(this.shadowProg, 'aUv'),
    };

    this.rebuildQualityMeshes();
    this.cylinderMesh = MeshBuilder.createCylinder(gl, 20, 1, 1);
    this.coneMesh = MeshBuilder.createCylinder(gl, 14, 0.08, 1);
    this.torusMesh = MeshBuilder.createTorus(gl, 24, 10, 1, 0.16);
    this.bananaMesh = MeshBuilder.createBanana(gl);
    this.floorMesh = MeshBuilder.createFloorQuad(gl, this.simulation.arenaRadius + 38);
    this.shadowMesh = MeshBuilder.createShadowQuad(gl);
    this.boundMesh = null;
  }

  rebuildQualityMeshes() {
    if (!this.gl) return;
    const stacks = this.quality.sphereStacks;
    this.sphereMesh = MeshBuilder.createSphere(this.gl, stacks, stacks + 6);
    this.boundMesh = null;
  }

  setQuality(q) {
    const changed = this.quality.id !== q.id;
    this.quality = q;
    if (changed && this.isWebGL) {
      this.rebuildQualityMeshes();
    }
  }

  getUniformMap(gl, prog, names) {
    const map = {};
    for (const n of names) {
      map[n] = gl.getUniformLocation(prog, n);
    }
    return map;
  }

  requestCameraSnap() {
    this.snapCameraNextFrame = true;
  }

  resize(cssWidth, cssHeight) {
    const dpr = Math.min(window.devicePixelRatio || 1, this.quality.id === 'low' ? 1.25 : 2);
    const w = Math.max(1, Math.floor(cssWidth * dpr));
    const h = Math.max(1, Math.floor(cssHeight * dpr));
    if (this.canvas.width !== w || this.canvas.height !== h) {
      this.canvas.width = w;
      this.canvas.height = h;
    }
    this.viewportAspect = w / Math.max(1, h);
    if (this.isWebGL && this.gl) {
      this.gl.viewport(0, 0, w, h);
      Mat4.perspective(this.projMatrix, 54, this.viewportAspect, 0.5, 280);
    }
  }

  render(dt) {
    this.previewTime += dt;
    if (!this.isWebGL || !this.gl) {
      this.renderCanvas2D(dt);
      return;
    }

    this.boundMesh = null;
    if (this.sceneMode === 'SHOP_PREVIEW') {
      this.renderShopPreview();
    } else {
      this.renderArena(dt);
    }
  }

  isVisible(x, z, extraRadius = 2) {
    const dx = x - this.cullCenterX;
    const dz = z - this.cullCenterZ;
    const rSq = this.cullRadiusSq + extraRadius * extraRadius + 2 * extraRadius * 36;
    return dx * dx + dz * dz <= rSq;
  }

  renderArena(dt) {
    const gl = this.gl;
    const theme = this.simulation.arenaTheme;
    gl.clearColor(theme.bgClearRgb[0], theme.bgClearRgb[1], theme.bgClearRgb[2], 1);
    gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);

    const camTarget = this.simulation.getCameraTarget();
    const aspectFactor = this.viewportAspect < 1 ? Math3D.clamp(1 / this.viewportAspect, 1, 1.28) : 1;

    if (this.simulation.isShowcaseMode) {
      const orbitAng = this.simulation.timeSec * 0.14;
      const desiredLookX = camTarget.x * 0.5;
      const desiredLookZ = camTarget.z * 0.5;
      const orbitR = 28 * aspectFactor;
      const desiredCamX = this.lookX + Math.cos(orbitAng) * orbitR;
      const desiredCamZ = this.lookZ + Math.sin(orbitAng) * orbitR;
      const desiredCamY = 27 * aspectFactor;
      if (this.snapCameraNextFrame) {
        this.snapCameraNextFrame = false;
        this.boostZoomOffset = 0;
        this.lookX = desiredLookX;
        this.lookZ = desiredLookZ;
        this.camX = this.lookX + Math.cos(orbitAng) * orbitR;
        this.camY = desiredCamY;
        this.camZ = this.lookZ + Math.sin(orbitAng) * orbitR;
      } else {
        const lookAlpha = 1 - Math.exp(-3.0 * dt);
        const camAlpha = 1 - Math.exp(-3.5 * dt);
        this.lookX = Math3D.lerp(this.lookX, desiredLookX, lookAlpha);
        this.lookZ = Math3D.lerp(this.lookZ, desiredLookZ, lookAlpha);
        this.camX = Math3D.lerp(this.camX, desiredCamX, camAlpha);
        this.camY = Math3D.lerp(this.camY, desiredCamY, camAlpha);
        this.camZ = Math3D.lerp(this.camZ, desiredCamZ, camAlpha);
      }
      this.cullRadiusSq = 58 * 58;
    } else {
      const boostAlpha = 1 - Math.exp(-4.5 * dt);
      this.boostZoomOffset = Math3D.lerp(this.boostZoomOffset, camTarget.boosting ? 4.2 : 0, boostAlpha);
      const baseZoom = Math3D.clamp(34 + camTarget.mass * 0.22, 34, 54);
      const zoom = (baseZoom + this.boostZoomOffset) * aspectFactor;
      if (this.snapCameraNextFrame) {
        this.snapCameraNextFrame = false;
        this.boostZoomOffset = 0;
        const snapZoom = baseZoom * aspectFactor;
        this.lookX = camTarget.x;
        this.lookZ = camTarget.z;
        this.camX = camTarget.x;
        this.camY = snapZoom;
        this.camZ = camTarget.z + snapZoom * 0.64;
      } else {
        const lookAlpha = 1 - Math.exp(-8.5 * dt);
        const camAlpha = 1 - Math.exp(-7.5 * dt);
        const zoomAlpha = 1 - Math.exp(-4.0 * dt);
        this.lookX = Math3D.lerp(this.lookX, camTarget.x, lookAlpha);
        this.lookZ = Math3D.lerp(this.lookZ, camTarget.z, lookAlpha);
        this.camX = Math3D.lerp(this.camX, this.lookX, camAlpha);
        this.camY = Math3D.lerp(this.camY, zoom, zoomAlpha);
        this.camZ = Math3D.lerp(this.camZ, this.lookZ + zoom * 0.64, camAlpha);
      }
      const visR = zoom * 1.75 + 16;
      this.cullRadiusSq = visR * visR;
    }

    this.cullCenterX = this.lookX;
    this.cullCenterZ = this.lookZ;

    Mat4.lookAt(this.viewMatrix, this.camX, this.camY, this.camZ, this.lookX, 0.4, this.lookZ, 0, 1, 0);
    Mat4.multiply(this.vpMatrix, this.projMatrix, this.viewMatrix);

    this.drawFloor(theme, this.simulation.arenaRadius, this.simulation.timeSec);
    if (this.quality.shadowsEnabled) {
      this.drawShadows();
    }
    this.useMeshProgram(theme, this.simulation.timeSec);
    this.drawArenaEnvironmentProps(theme, this.simulation.arenaRadius, this.simulation.timeSec);
    this.drawFoods(this.simulation.timeSec);
    this.drawSnakes(this.simulation.timeSec);
    this.drawParticles();
  }

  renderShopPreview() {
    const gl = this.gl;
    gl.clearColor(0.03, 0.05, 0.09, 1);
    gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);

    const yawRad = (this.previewYawDeg * Math.PI) / 180;
    const pitchRad = (Math3D.clamp(this.previewPitchDeg, 8, 65) * Math.PI) / 180;
    const dist = 9.5;
    this.camX = Math.cos(pitchRad) * Math.sin(yawRad) * dist;
    this.camY = Math.sin(pitchRad) * dist + 1.2;
    this.camZ = Math.cos(pitchRad) * Math.cos(yawRad) * dist;

    Mat4.lookAt(this.viewMatrix, this.camX, this.camY, this.camZ, 0, 0.7, 0, 0, 1, 0);
    Mat4.multiply(this.vpMatrix, this.projMatrix, this.viewMatrix);

    this.useMeshProgram({ lightRgb: CLASSIC_THEME_LIGHT, ambientRgb: CLASSIC_THEME_AMBIENT }, this.previewTime);
    const skin = COSMETIC_CATALOG.skinById(this.previewSkinId);
    this.drawMeshPart(this.cylinderMesh, 0, -0.35, 0, 0, 0, 0, 4.2, 0.45, 4.2, PEDESTAL_BASE_RGB, skin.primaryRgb, PEDESTAL_BELLY_RGB, 0.7, 0.08, 0, 0);
    this.drawMeshPart(this.torusMesh, 0, -0.10, 0, 0, 0, 0, 4.25, 0.25, 4.25, skin.primaryRgb, skin.secondaryRgb, skin.bellyRgb, 0.6, 0.55, 0, 0);

    const count = 18;
    const eye = COSMETIC_CATALOG.eyeById(this.previewEyeId);
    const acc = COSMETIC_CATALOG.accessoryById(this.previewAccessoryId);
    const trail = COSMETIC_CATALOG.trailById(this.previewTrailId);

    let headX = 0, headZ = 0, headAng = 0;
    for (let i = count - 1; i >= 0; i--) {
      const t = i / count;
      const phase = this.previewTime * 2.4 - i * 0.34;
      const x = Math.sin(phase) * (1.25 + t * 0.9);
      const z = -1.6 + i * 0.28 - Math.cos(phase * 0.5) * 0.35;
      const taper = t > 0.72 ? 1 - ((t - 0.72) / 0.28) * 0.6 : 1;
      const rad = i === 0 ? 0.78 : 0.64 * taper;
      const y = rad * 0.85 + Math.sin(this.previewTime * 3 - i * 0.4) * 0.05;
      if (i === 0) {
        headX = x; headZ = z; headAng = -Math.PI * 0.5 + Math.cos(phase) * 0.45;
      }
      this.drawMeshPart(
        this.sphereMesh, x, y, z, Math3D.angleRadToYawDeg(headAng), 0, 0,
        rad, rad * 0.90, rad * 1.12,
        skin.primaryRgb, skin.secondaryRgb, skin.bellyRgb,
        skin.metallic, skin.emissive, skin.patternType + 1, i * 0.55
      );
    }

    this.drawSnakeHeadDetails(headX, 0.78 * 0.85, headZ, headAng, 0.78, eye, acc);

    const tailPhase = this.previewTime * 2.4 - (count - 1) * 0.34;
    const tx = Math.sin(tailPhase) * 2.15;
    const tz = -1.6 + (count - 1) * 0.28;
    for (let k = 0; k < 4; k++) {
      const drift = (this.previewTime * 1.8 + k * 0.25) % 1;
      const s = 0.22 * (1 - drift);
      this.drawMeshPart(
        this.sphereMesh,
        tx + Math.sin(k * 2 + this.previewTime * 3) * 0.3,
        0.35 + drift * 0.6,
        tz + drift * 1.4,
        0, 0, 0, s, s, s,
        trail.rgb, trail.rgb, trail.rgb, 0.2, 0.9, 0, 0
      );
    }
  }

  bindMesh(mesh, attr) {
    const gl = this.gl;
    if (this.boundMesh !== mesh) {
      gl.bindBuffer(gl.ARRAY_BUFFER, mesh.vbo);
      gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, mesh.ibo);
      this.boundMesh = mesh;
      this.activeAttribs = { pos: -1, norm: -1, uv: -1 };
    }
    const stride = 8 * 4;
    if (this.activeAttribs.pos !== attr.pos && attr.pos >= 0) {
      gl.enableVertexAttribArray(attr.pos);
      gl.vertexAttribPointer(attr.pos, 3, gl.FLOAT, false, stride, 0);
      this.activeAttribs.pos = attr.pos;
    }
    if (this.activeAttribs.norm !== attr.norm && attr.norm >= 0) {
      gl.enableVertexAttribArray(attr.norm);
      gl.vertexAttribPointer(attr.norm, 3, gl.FLOAT, false, stride, 3 * 4);
      this.activeAttribs.norm = attr.norm;
    }
    if (this.activeAttribs.uv !== attr.uv && attr.uv >= 0) {
      gl.enableVertexAttribArray(attr.uv);
      gl.vertexAttribPointer(attr.uv, 2, gl.FLOAT, false, stride, 6 * 4);
      this.activeAttribs.uv = attr.uv;
    }
  }

  drawFloor(theme, radius, timeSec) {
    const gl = this.gl;
    gl.useProgram(this.floorProg);
    Mat4.setModel(this.modelMatrix, 0, 0, 0);
    Mat4.multiply(this.mvpMatrix, this.vpMatrix, this.modelMatrix);
    Mat4.normalMat3(this.normalMatrix, this.modelMatrix);

    gl.uniformMatrix4fv(this.fLoc.uMVP, false, this.mvpMatrix);
    gl.uniformMatrix4fv(this.fLoc.uModel, false, this.modelMatrix);
    gl.uniformMatrix3fv(this.fLoc.uNormalMat, false, this.normalMatrix);
    gl.uniform3f(this.fLoc.uCamPos, this.camX, this.camY, this.camZ);
    gl.uniform3f(this.fLoc.uLightDir, 0.45, 0.85, 0.35);
    gl.uniform3fv(this.fLoc.uFloorPrimary, theme.floorPrimaryRgb);
    gl.uniform3fv(this.fLoc.uFloorSecondary, theme.floorSecondaryRgb);
    gl.uniform3fv(this.fLoc.uGridLineColor, theme.gridLineRgb);
    gl.uniform3fv(this.fLoc.uBorderGlowColor, theme.borderGlowRgb);
    gl.uniform1f(this.fLoc.uArenaRadius, radius);
    gl.uniform1f(this.fLoc.uTime, timeSec);
    gl.uniform1i(this.fLoc.uArenaType, theme.ordinal);

    this.bindMesh(this.floorMesh, this.fAttr);
    gl.drawElements(gl.TRIANGLES, this.floorMesh.indexCount, gl.UNSIGNED_SHORT, 0);
  }

  drawShadows() {
    const gl = this.gl;
    gl.enable(gl.BLEND);
    gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
    gl.depthMask(false);
    gl.useProgram(this.shadowProg);
    this.bindMesh(this.shadowMesh, this.sAttr);

    gl.uniform1f(this.sLoc.uAlpha, 0.34);
    for (const snake of this.simulation.snakes) {
      if (!snake.alive || !this.isVisible(snake.boundsCenterX, snake.boundsCenterZ, snake.boundsRadius)) continue;
      const step = snake.segments.length > 40 ? 2 : 1;
      for (let i = 0; i < snake.segments.length; i += step) {
        const seg = snake.segments[i];
        const s = seg.radius * 1.18;
        Mat4.setModel(this.modelMatrix, seg.x + 0.18, 0.03, seg.z + 0.18, 0, 0, 0, s, 1, s);
        Mat4.multiply(this.mvpMatrix, this.vpMatrix, this.modelMatrix);
        Mat4.normalMat3(this.normalMatrix, this.modelMatrix);
        gl.uniformMatrix4fv(this.sLoc.uMVP, false, this.mvpMatrix);
        gl.uniformMatrix4fv(this.sLoc.uModel, false, this.modelMatrix);
        gl.uniformMatrix3fv(this.sLoc.uNormalMat, false, this.normalMatrix);
        gl.drawElements(gl.TRIANGLES, this.shadowMesh.indexCount, gl.UNSIGNED_SHORT, 0);
      }
    }

    gl.uniform1f(this.sLoc.uAlpha, 0.28);
    for (const food of this.simulation.foods) {
      if (!this.isVisible(food.x, food.z, 1.5)) continue;
      const s = food.type.radius * 1.15;
      Mat4.setModel(this.modelMatrix, food.x + 0.12, 0.025, food.z + 0.12, 0, 0, 0, s, 1, s);
      Mat4.multiply(this.mvpMatrix, this.vpMatrix, this.modelMatrix);
      Mat4.normalMat3(this.normalMatrix, this.modelMatrix);
      gl.uniformMatrix4fv(this.sLoc.uMVP, false, this.mvpMatrix);
      gl.uniformMatrix4fv(this.sLoc.uModel, false, this.modelMatrix);
      gl.uniformMatrix3fv(this.sLoc.uNormalMat, false, this.normalMatrix);
      gl.drawElements(gl.TRIANGLES, this.shadowMesh.indexCount, gl.UNSIGNED_SHORT, 0);
    }

    gl.depthMask(true);
    gl.disable(gl.BLEND);
  }

  useMeshProgram(theme, timeSec) {
    const gl = this.gl;
    gl.useProgram(this.meshProg);
    gl.uniform3f(this.mLoc.uCamPos, this.camX, this.camY, this.camZ);
    gl.uniform3f(this.mLoc.uLightDir, 0.45, 0.85, 0.35);
    gl.uniform3fv(this.mLoc.uLightColor, theme.lightRgb);
    gl.uniform3fv(this.mLoc.uAmbientColor, theme.ambientRgb);
    gl.uniform1f(this.mLoc.uTime, timeSec);
  }

  drawMeshPart(mesh, tx, ty, tz, rotY, rotX, rotZ, sx, sy, sz, primary, secondary, belly, metallic, emissive, patternType = 0, segPhase = 0) {
    const gl = this.gl;
    Mat4.setModel(this.modelMatrix, tx, ty, tz, rotY, rotX, rotZ, sx, sy, sz);
    Mat4.multiply(this.mvpMatrix, this.vpMatrix, this.modelMatrix);
    Mat4.normalMat3(this.normalMatrix, this.modelMatrix);

    gl.uniformMatrix4fv(this.mLoc.uMVP, false, this.mvpMatrix);
    gl.uniformMatrix4fv(this.mLoc.uModel, false, this.modelMatrix);
    gl.uniformMatrix3fv(this.mLoc.uNormalMat, false, this.normalMatrix);
    gl.uniform3fv(this.mLoc.uColorPrimary, primary);
    gl.uniform3fv(this.mLoc.uColorSecondary, secondary);
    gl.uniform3fv(this.mLoc.uColorBelly, belly);
    gl.uniform1f(this.mLoc.uMetallic, metallic);
    gl.uniform1f(this.mLoc.uEmissive, emissive);
    gl.uniform1i(this.mLoc.uPatternType, patternType);
    gl.uniform1f(this.mLoc.uSegmentPhase, segPhase);
    gl.uniform1f(this.mLoc.uAlpha, 1.0);

    this.bindMesh(mesh, this.mAttr);
    gl.drawElements(gl.TRIANGLES, mesh.indexCount, gl.UNSIGNED_SHORT, 0);
  }

  drawArenaEnvironmentProps(theme, radius, timeSec) {
    this.drawMeshPart(this.torusMesh, 0, 0.55, 0, 0, 0, 0, radius, 2.6, radius, theme.borderGlowRgb, theme.gridLineRgb, theme.borderGlowRgb, 0.5, 0.65);

    const propCount = 16;
    for (let i = 0; i < propCount; i++) {
      const ang = (i / propCount) * TWO_PI;
      const px = Math.cos(ang) * (radius + 2.4);
      const pz = Math.sin(ang) * (radius + 2.4);
      if (!this.isVisible(px, pz, 5)) continue;

      if (theme.id === 'jungle') {
        this.drawMeshPart(this.cylinderMesh, px, 1.6, pz, 0, 0, 0, 1.1, 3.2, 1.1, JUNGLE_STONE_A, JUNGLE_STONE_B, JUNGLE_STONE_C, 0.1, 0.02);
        this.drawMeshPart(this.sphereMesh, px, 3.7, pz, 0, 0, 0, 2.1, 1.6, 2.1, JUNGLE_LEAF_A, JUNGLE_LEAF_B, JUNGLE_LEAF_C, 0.05, 0.05, 1);
      } else if (theme.id === 'space') {
        const hoverY = 2.2 + Math.sin(timeSec * 1.8 + i) * 0.65;
        this.drawMeshPart(this.coneMesh, px, hoverY, pz, timeSec * 25 + i * 20, 0, 0, 1.2, 3.2, 1.2, SPACE_CRYS_A, SPACE_CRYS_B, SPACE_CRYS_C, 0.7, 0.55, 4);
      } else if (theme.id === 'golden') {
        this.drawMeshPart(this.cylinderMesh, px, 2.4, pz, 0, 0, 0, 1.0, 4.8, 1.0, GOLD_PIL_A, GOLD_PIL_B, GOLD_PIL_C, 0.92, 0.15);
        this.drawMeshPart(this.sphereMesh, px, 5.2, pz, 0, 0, 0, 0.9, 0.9, 0.9, GOLD_ORB_A, GOLD_ORB_B, GOLD_ORB_C, 0.95, 0.40);
      } else {
        this.drawMeshPart(this.cylinderMesh, px, 2.0, pz, 0, 0, 0, 0.75, 4.0, 0.75, PYLON_BASE_A, theme.borderGlowRgb, PYLON_BASE_B, 0.75, 0.12);
        this.drawMeshPart(this.sphereMesh, px, 4.3, pz, 0, 0, 0, 0.65, 0.65, 0.65, theme.borderGlowRgb, theme.gridLineRgb, theme.borderGlowRgb, 0.4, 0.85);
      }
    }
  }

  drawFoods(timeSec) {
    for (const food of this.simulation.foods) {
      if (!this.isVisible(food.x, food.z, 2)) continue;
      const scaleFactor = food.eatenBySnakeId >= 0 ? Math.max(0.1, 1 - food.eatProgress) : 1;
      const r = food.type.radius * scaleFactor;
      const bob = Math.sin(timeSec * 3.2 + food.bobPhase) * 0.14;
      const y = r + 0.25 + bob;
      const spinDeg = (timeSec * 90 + food.bobPhase * 57) % 360;
      const col1 = food.customRgb || food.type.primaryRgb;
      const col2 = food.type.secondaryRgb;

      switch (food.type.id) {
        case 'APPLE':
          this.drawMeshPart(this.sphereMesh, food.x, y, food.z, spinDeg, 0, 0, r, r * 0.92, r, col1, col1, col1, 0.35, 0.12);
          this.drawMeshPart(this.cylinderMesh, food.x, y + r * 0.95, food.z, 0, 0, 0, r * 0.14, r * 0.45, r * 0.14, STEM_BROWN, col2, col2, 0.1, 0);
          this.drawMeshPart(this.sphereMesh, food.x + r * 0.24, y + r * 0.95, food.z, 0, 0, 0, r * 0.26, r * 0.10, r * 0.15, col2, col2, col2, 0.1, 0.08);
          break;
        case 'BANANA':
          this.drawMeshPart(this.bananaMesh, food.x, y + 0.05, food.z, spinDeg, 0, 0, r * 1.15, r * 1.15, r * 1.15, col1, col2, col1, 0.22, 0.12);
          break;
        case 'STRAWBERRY':
          this.drawMeshPart(this.coneMesh, food.x, y, food.z, spinDeg, 180, 0, r * 0.85, r * 1.35, r * 0.85, col1, col1, col1, 0.25, 0.14);
          this.drawMeshPart(this.sphereMesh, food.x, y + r * 0.65, food.z, 0, 0, 0, r * 0.45, r * 0.15, r * 0.45, col2, col2, col2, 0.1, 0.08);
          break;
        case 'ORANGE':
          this.drawMeshPart(this.sphereMesh, food.x, y, food.z, spinDeg, 0, 0, r, r * 0.96, r, col1, col1, col1, 0.2, 0.12);
          this.drawMeshPart(this.sphereMesh, food.x + r * 0.18, y + r * 0.92, food.z, 0, 0, 0, r * 0.22, r * 0.10, r * 0.14, col2, col2, col2, 0.1, 0.06);
          break;
        case 'GRAPES':
          for (let idx = 0; idx < 3; idx++) {
            this.drawMeshPart(this.sphereMesh, food.x + GRAPE_OFFSETS[idx] * r, y + (idx === 2 ? 0.25 : -0.05) * r, food.z + (idx - 1) * 0.2 * r, 0, 0, 0, r * 0.56, r * 0.56, r * 0.56, col1, col1, col1, 0.35, 0.14);
          }
          this.drawMeshPart(this.cylinderMesh, food.x, y + r * 0.72, food.z, 0, 0, 0, r * 0.12, r * 0.35, r * 0.12, col2, col2, col2, 0.1, 0.06);
          break;
        case 'GOLDEN_FRUIT':
          this.drawMeshPart(this.sphereMesh, food.x, y + 0.15, food.z, spinDeg, 0, 0, r * 1.05, r * 1.05, r * 1.05, col1, col2, col1, 0.96, 0.45);
          this.drawMeshPart(this.torusMesh, food.x, y + 0.15, food.z, spinDeg * 1.4, 55, 0, r * 1.35, r * 1.35, r * 1.35, col2, col1, col2, 0.9, 0.65);
          break;
        case 'GOLD_COIN':
          this.drawMeshPart(this.cylinderMesh, food.x, y + 0.12, food.z, spinDeg * 1.5, 90, 0, r * 1.05, r * 0.30, r * 1.05, col1, col2, col1, 0.96, 0.38);
          break;
        default: {
          const pulse = 1 + 0.12 * Math.sin(timeSec * 6 + food.bobPhase);
          this.drawMeshPart(this.sphereMesh, food.x, y, food.z, 0, 0, 0, r * pulse, r * pulse, r * pulse, col1, col2, col1, 0.45, 0.78);
        }
      }
    }
  }

  drawSnakes(timeSec) {
    for (const snake of this.simulation.snakes) {
      if (!snake.alive || !this.isVisible(snake.boundsCenterX, snake.boundsCenterZ, snake.boundsRadius)) continue;
      const skin = COSMETIC_CATALOG.skinById(snake.skinId);
      const eye = COSMETIC_CATALOG.eyeById(snake.eyeId);
      const acc = COSMETIC_CATALOG.accessoryById(snake.accessoryId);
      const boostGlow = snake.boosting ? 0.35 : 0;
      const invulnBlink = (snake.invulnTimer > 0 && Math.floor(timeSec * 12) % 2 === 0) ? 0.35 : 0;

      const segs = snake.segments;
      for (let i = segs.length - 1; i >= 0; i--) {
        const seg = segs[i];
        if (!this.isVisible(seg.x, seg.z, seg.radius * 2)) continue;
        const isHead = i === 0;
        const growScale = i <= 2 ? 1 + snake.growPulse * 0.12 : 1;
        const r = seg.radius * (isHead ? 1.18 : 1) * growScale;
        const y = r * 0.85;
        this.drawMeshPart(
          this.sphereMesh, seg.x, y, seg.z, Math3D.angleRadToYawDeg(seg.angle), 0, 0,
          r, r * 0.88, r * (isHead ? 1.24 : 1.08),
          skin.primaryRgb, skin.secondaryRgb, skin.bellyRgb,
          skin.metallic, skin.emissive + boostGlow + invulnBlink, skin.patternType + 1, i * 0.55
        );
      }

      if (segs.length > 0) {
        const head = segs[0];
        if (this.isVisible(head.x, head.z, 3)) {
          const hr = head.radius * 1.18;
          this.drawSnakeHeadDetails(head.x, hr * 0.85, head.z, snake.angle, hr, eye, acc);
        }
      }
    }
  }

  drawSnakeHeadDetails(headX, headY, headZ, headAngle, headRadius, eye, acc) {
    const fwdX = Math.cos(headAngle);
    const fwdZ = Math.sin(headAngle);
    const rightX = -fwdZ;
    const rightZ = fwdX;
    const yawDeg = Math3D.angleRadToYawDeg(headAngle);

    for (const side of EYE_SIDES) {
      const ex = headX + fwdX * headRadius * 0.42 + rightX * side * headRadius * 0.56;
      const ez = headZ + fwdZ * headRadius * 0.42 + rightZ * side * headRadius * 0.56;
      const ey = headY + headRadius * 0.48;
      const er = headRadius * 0.28;
      this.drawMeshPart(this.sphereMesh, ex, ey, ez, 0, 0, 0, er, er, er, eye.scleraRgb, eye.scleraRgb, eye.scleraRgb, 0.2, 0.22);

      const px = ex + fwdX * er * 0.58;
      const pz = ez + fwdZ * er * 0.58;
      const pr = er * 0.56;
      this.drawMeshPart(this.sphereMesh, px, ey + er * 0.08, pz, 0, 0, 0, pr, pr, pr, eye.irisRgb, eye.irisRgb, eye.irisRgb, 0.1, eye.glowStrength);
    }

    if (acc.id === 'royal_crown') {
      const cy = headY + headRadius * 0.96;
      this.drawMeshPart(this.cylinderMesh, headX, cy, headZ, yawDeg, 0, 0, headRadius * 0.55, headRadius * 0.35, headRadius * 0.55, acc.rgb, acc.rgb, acc.rgb, 0.95, 0.30);
      for (let k = 0; k < 4; k++) {
        const a = headAngle + k * (Math.PI * 0.5);
        this.drawMeshPart(this.coneMesh, headX + Math.cos(a) * headRadius * 0.38, cy + headRadius * 0.32, headZ + Math.sin(a) * headRadius * 0.38, 0, 0, 0, headRadius * 0.14, headRadius * 0.36, headRadius * 0.14, acc.rgb, acc.rgb, acc.rgb, 0.95, 0.38);
      }
    } else if (acc.id === 'cyber_horns') {
      for (const side of EYE_SIDES) {
        this.drawMeshPart(this.coneMesh, headX - fwdX * headRadius * 0.15 + rightX * side * headRadius * 0.50, headY + headRadius * 0.92, headZ - fwdZ * headRadius * 0.15 + rightZ * side * headRadius * 0.50, yawDeg, 0, side * -28, headRadius * 0.18, headRadius * 0.85, headRadius * 0.18, acc.rgb, acc.rgb, acc.rgb, 0.8, 0.65);
      }
    } else if (acc.id === 'halo_ring') {
      this.drawMeshPart(this.torusMesh, headX, headY + headRadius * 1.45, headZ, 0, 0, 0, headRadius * 0.68, headRadius * 0.68, headRadius * 0.68, acc.rgb, acc.rgb, acc.rgb, 0.85, 0.80);
    } else if (acc.id === 'battle_crest') {
      for (let k = 0; k < 3; k++) {
        this.drawMeshPart(this.coneMesh, headX - fwdX * (k * headRadius * 0.36), headY + headRadius * (0.98 - k * 0.08), headZ - fwdZ * (k * headRadius * 0.36), yawDeg, -25, 0, headRadius * 0.14, headRadius * 0.58, headRadius * 0.24, acc.rgb, acc.rgb, acc.rgb, 0.65, 0.45);
      }
    }
  }

  drawParticles() {
    const parts = this.simulation.particles;
    if (parts.length === 0) return;
    const maxP = this.quality.maxParticles;
    let drawn = 0;
    for (let i = 0; i < parts.length && drawn < maxP; i++) {
      const p = parts[i];
      if (!this.isVisible(p.x, p.z, 1.5)) continue;
      const frac = Math3D.clamp(p.life / p.maxLife, 0, 1);
      const s = p.size * frac;
      const col = [p.r, p.g, p.b];
      this.drawMeshPart(this.sphereMesh, p.x, p.y, p.z, 0, 0, 0, s, s, s, col, col, col, 0.1, 0.95);
      drawn++;
    }
  }

  // Fallback 2D renderer for devices with WebGL disabled
  renderCanvas2D() {
    const ctx = this.ctx2d;
    if (!ctx) return;
    const w = this.canvas.width;
    const h = this.canvas.height;
    const theme = this.simulation.arenaTheme;

    ctx.fillStyle = rgbToCss(theme.bgClearRgb);
    ctx.fillRect(0, 0, w, h);

    if (this.sceneMode === 'SHOP_PREVIEW') {
      const skin = COSMETIC_CATALOG.skinById(this.previewSkinId);
      ctx.save();
      ctx.translate(w * 0.5, h * 0.52);
      const scale = Math.min(w, h) * 0.09;
      for (let i = 15; i >= 0; i--) {
        const phase = this.previewTime * 2.4 - i * 0.36;
        const x = Math.sin(phase) * scale * 1.4;
        const y = (i - 7) * scale * 0.35;
        const r = scale * (i === 0 ? 0.85 : 0.68);
        ctx.fillStyle = i % 2 === 0 ? rgbToCss(skin.primaryRgb) : rgbToCss(skin.secondaryRgb);
        ctx.beginPath();
        ctx.arc(x, y, r, 0, TWO_PI);
        ctx.fill();
      }
      ctx.restore();
      return;
    }

    const cam = this.simulation.getCameraTarget();
    const scale = Math.min(w, h) / 46;
    ctx.save();
    ctx.translate(w * 0.5 - cam.x * scale, h * 0.5 - cam.z * scale);

    // Arena boundary circle
    ctx.fillStyle = rgbToCss(theme.floorPrimaryRgb);
    ctx.beginPath();
    ctx.arc(0, 0, this.simulation.arenaRadius * scale, 0, TWO_PI);
    ctx.fill();
    ctx.strokeStyle = theme.accentHex;
    ctx.lineWidth = 4;
    ctx.stroke();

    // Foods
    for (const f of this.simulation.foods) {
      ctx.fillStyle = rgbToCss(f.customRgb || f.type.primaryRgb);
      ctx.beginPath();
      ctx.arc(f.x * scale, f.z * scale, f.type.radius * scale, 0, TWO_PI);
      ctx.fill();
    }

    // Snakes
    for (const s of this.simulation.snakes) {
      if (!s.alive) continue;
      const skin = COSMETIC_CATALOG.skinById(s.skinId);
      for (let i = s.segments.length - 1; i >= 0; i--) {
        const seg = s.segments[i];
        ctx.fillStyle = i % 3 === 0 ? rgbToCss(skin.secondaryRgb) : rgbToCss(skin.primaryRgb);
        ctx.beginPath();
        ctx.arc(seg.x * scale, seg.z * scale, seg.radius * scale, 0, TWO_PI);
        ctx.fill();
      }
    }
    ctx.restore();
  }
}
