// Shader GLSL ES 3.0 (WebGL2) viết tay cho WIMM LIFE 3D.
// Phong cách anime: đổ bóng cel 2–3 bậc, viền sáng (rim), viền nét bằng "inverted hull",
// mắt/miệng vẽ bằng SDF trên decal, bầu trời procedural, cỏ instanced lay theo gió, hạt bay trên GPU.
import * as THREE from 'three';

/** Thêm bước chuyển màu tuyến tính → không gian màu đầu ra (sRGB) vào cuối fragment shader. */
export const out = fs => fs.replace(/}\s*$/, '  fragColor = linearToOutputTexel(fragColor);\n}');

/** Uniform dùng chung cho mọi vật liệu (cập nhật một lần mỗi khung hình). */
export const G = {
  uTime: { value: 0 },
  uWind: { value: 0 },
  uLightDir: { value: new THREE.Vector3(0.5, 0.8, 0.45).normalize() },
  uLightColor: { value: new THREE.Color('#fff6e8') },
  uAmbient: { value: new THREE.Color('#c9d8e8') },
  uFogColor: { value: new THREE.Color('#dfeaf2') },
  uFogNear: { value: 12 },
  uFogFar: { value: 60 },
  uPetPos: { value: new THREE.Vector3() },
};

const FOG_PARS = /* glsl */`
uniform vec3 uFogColor; uniform float uFogNear; uniform float uFogFar;
vec3 applyFog(vec3 c, float dist) { return mix(c, uFogColor, smoothstep(uFogNear, uFogFar, dist)); }
`;

const HASH = /* glsl */`
float hash11(float p) { p = fract(p * 0.1031); p *= p + 33.33; p *= p + p; return fract(p); }
float hash21(vec2 p) { vec3 p3 = fract(vec3(p.xyx) * 0.1031); p3 += dot(p3, p3.yzx + 33.33); return fract((p3.x + p3.y) * p3.z); }
float vnoise(vec2 p) {
  vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
  return mix(mix(hash21(i), hash21(i + vec2(1, 0)), f.x), mix(hash21(i + vec2(0, 1)), hash21(i + vec2(1, 1)), f.x), f.y);
}
float fbm(vec2 p) { float a = 0.5, s = 0.0; for (int i = 0; i < 5; i++) { s += a * vnoise(p); p *= 2.03; a *= 0.5; } return s; }
`;

// ------------------------------------------------------------------ Toon (cel shading)

const TOON_VS = /* glsl */`
out vec3 vN; out vec3 vWorld; out vec3 vView;
void main() {
  vec4 wp = modelMatrix * vec4(position, 1.0);
  #ifdef USE_INSTANCING
    wp = modelMatrix * instanceMatrix * vec4(position, 1.0);
    vN = normalize(mat3(modelMatrix) * mat3(instanceMatrix) * normal);
  #else
    vN = normalize(mat3(modelMatrix) * normal);
  #endif
  vWorld = wp.xyz;
  vView = cameraPosition - wp.xyz;
  gl_Position = projectionMatrix * viewMatrix * wp;
}`;

const TOON_FS = /* glsl */`
precision highp float;
uniform vec3 uColor; uniform vec3 uShade; uniform float uRim; uniform float uSpec; uniform vec3 uEmissive; uniform float uOpacity;
uniform vec3 uLightDir; uniform vec3 uLightColor; uniform vec3 uAmbient;
in vec3 vN; in vec3 vWorld; in vec3 vView;
layout(location = 0) out highp vec4 fragColor;
${FOG_PARS}
void main() {
  vec3 N = normalize(vN); vec3 V = normalize(vView); vec3 L = normalize(uLightDir);
  if (!gl_FrontFacing) N = -N;
  float ndl = dot(N, L);
  // 3 bậc sáng: tối → trung → sáng, cạnh hơi mềm
  float b1 = smoothstep(-0.12, -0.02, ndl);
  float b2 = smoothstep(0.32, 0.4, ndl);
  vec3 col = mix(uShade, uColor, b1 * 0.8 + b2 * 0.2);
  col *= mix(uAmbient, uLightColor, 0.55 + 0.45 * b1);
  // viền sáng anime (rim) phía được chiếu
  float rim = smoothstep(0.62, 0.78, 1.0 - max(dot(N, V), 0.0)) * (0.35 + 0.65 * b1);
  col += uRim * rim * uLightColor * 0.55;
  // đốm bóng (mắt, mũi, đồ kim loại)
  vec3 H = normalize(L + V);
  col += uSpec * step(0.985, max(dot(N, H), 0.0)) * vec3(1.0);
  col += uEmissive;
  fragColor = vec4(applyFog(col, length(vView)), uOpacity);
}`;

/** Vật liệu toon. [shade] mặc định = màu tối hơn ngả lạnh (kiểu anime). */
export function toon(color, { shade = null, rim = 1, spec = 0, emissive = '#000000', opacity = 1, side = THREE.FrontSide } = {}) {
  const c = new THREE.Color(color);
  const s = shade ? new THREE.Color(shade) : c.clone().multiplyScalar(0.68).lerp(new THREE.Color('#5b5f8a'), 0.18);
  return new THREE.ShaderMaterial({
    glslVersion: THREE.GLSL3,
    uniforms: {
      uColor: { value: c }, uShade: { value: s }, uRim: { value: rim }, uSpec: { value: spec },
      uEmissive: { value: new THREE.Color(emissive) }, uOpacity: { value: opacity },
      uLightDir: G.uLightDir, uLightColor: G.uLightColor, uAmbient: G.uAmbient,
      uFogColor: G.uFogColor, uFogNear: G.uFogNear, uFogFar: G.uFogFar,
    },
    vertexShader: TOON_VS, fragmentShader: out(TOON_FS),
    transparent: opacity < 1, side,
  });
}

// ------------------------------------------------------------------ Viền nét (inverted hull)

const OUTLINE_VS = /* glsl */`
uniform float uThickness;
out float vDist;
void main() {
  vec3 p = position + normal * uThickness;
  vec4 wp = modelMatrix * vec4(p, 1.0);
  vDist = length(cameraPosition - wp.xyz);
  gl_Position = projectionMatrix * viewMatrix * wp;
}`;
const OUTLINE_FS = /* glsl */`
precision highp float;
uniform vec3 uColor;
in float vDist;
layout(location = 0) out highp vec4 fragColor;
${FOG_PARS}
void main() { fragColor = vec4(applyFog(uColor, vDist), 1.0); }`;

export function outline(thickness = 0.02, color = '#34443d') {
  return new THREE.ShaderMaterial({
    glslVersion: THREE.GLSL3,
    uniforms: { uThickness: { value: thickness }, uColor: { value: new THREE.Color(color) }, uFogColor: G.uFogColor, uFogNear: G.uFogNear, uFogFar: G.uFogFar },
    vertexShader: OUTLINE_VS, fragmentShader: out(OUTLINE_FS), side: THREE.BackSide,
  });
}

// ------------------------------------------------------------------ Decal 2D (mắt, miệng, má hồng) vẽ bằng SDF

const DECAL_VS = /* glsl */`
out vec2 vUv;
void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }`;

/**
 * Mắt anime. uMode: 0 mở, 1 cười "^", 2 nhắm, 3 lấp lánh (hào hứng), 4 ngạc nhiên, 5 kiêu hãnh "‿", 6 lim dim.
 * uLid: 0..1 mí khép (chớp mắt), uLook: hướng nhìn, uSide: -1 trái / 1 phải.
 */
const EYE_FS = /* glsl */`
precision highp float;
uniform vec3 uIris; uniform float uLid; uniform vec2 uLook; uniform int uMode; uniform float uSide; uniform float uTime;
in vec2 vUv;
layout(location = 0) out highp vec4 fragColor;
const vec3 INK = vec3(0.16, 0.15, 0.15);
float sdEllipse(vec2 p, vec2 r) { float k = length(p / r); return (k - 1.0) * min(r.x, r.y); }
float sdArc(vec2 p, vec2 c, float r, float a0, float a1, float w) {
  vec2 d = p - c; float a = atan(d.y, d.x);
  if (a < a0 || a > a1) { vec2 e0 = c + r * vec2(cos(a0), sin(a0)); vec2 e1 = c + r * vec2(cos(a1), sin(a1)); return min(length(p - e0), length(p - e1)) - w; }
  return abs(length(d) - r) - w;
}
void main() {
  vec2 p = vUv - 0.5;
  vec4 col = vec4(0.0);
  float aa = 0.012;
  if (uMode == 1 || uMode == 5) {
    // cười: cung "^" (hoặc "‿" khi kiêu hãnh)
    float d = uMode == 1 ? sdArc(p, vec2(0.0, -0.12), 0.24, 0.35, 2.79, 0.045) : sdArc(p, vec2(0.0, 0.18), 0.24, -2.79, -0.35, 0.045);
    col = vec4(INK, 1.0 - smoothstep(0.0, aa, d));
  } else if (uMode == 2) {
    float d = sdArc(p, vec2(0.0, 0.25), 0.3, -2.4, -0.74, 0.04);
    col = vec4(INK, 1.0 - smoothstep(0.0, aa, d));
  } else {
    float lid = clamp(uLid + (uMode == 6 ? 0.45 : 0.0), 0.0, 1.0);
    float big = uMode == 3 ? 1.12 : (uMode == 4 ? 1.06 : 1.0);
    vec2 r = vec2(0.26, 0.36) * big;
    // mí khép: co theo chiều dọc quanh tâm hơi thấp
    float squash = max(1.0 - lid, 0.06);
    vec2 q = vec2(p.x, (p.y + 0.04) / squash - 0.04);
    float dEye = sdEllipse(q, r);
    if (squash < 0.12) {
      float d = abs(p.y + 0.02) - 0.04;
      d = max(d, abs(p.x) - 0.3);
      col = vec4(INK, 1.0 - smoothstep(0.0, aa, d));
    } else {
      float inside = 1.0 - smoothstep(0.0, aa, dEye);
      vec2 look = uLook * vec2(0.06, 0.05);
      vec2 ip = q - look;
      // mống mắt: chuyển màu tối trên → sáng dưới
      float t = clamp((ip.y + r.y) / (2.0 * r.y), 0.0, 1.0);
      vec3 iris = mix(uIris * 1.35 + 0.08, uIris * 0.42, t);
      float dIris = sdEllipse(ip, r * vec2(0.82, 0.86));
      vec3 c = mix(INK, iris, 1.0 - smoothstep(0.0, aa, dIris));
      // con ngươi (nhỏ lại khi ngạc nhiên)
      float pr = uMode == 4 ? 0.06 : 0.11;
      c = mix(c, INK * 0.6, 1.0 - smoothstep(0.0, aa, sdEllipse(ip - vec2(0.0, 0.02), vec2(pr, pr * 1.25))));
      // vòng sáng dưới mống mắt
      c += 0.18 * smoothstep(0.1, 0.0, abs(sdEllipse(ip - vec2(0.0, -0.06), r * vec2(0.6, 0.45)))) * step(ip.y, -0.08);
      // 2 đốm sáng + lấp lánh
      float tw = 1.0 + 0.08 * sin(uTime * 3.0 + uSide);
      float h1 = 1.0 - smoothstep(0.0, aa, sdEllipse(ip - vec2(-0.08 * uSide - 0.02, 0.13), vec2(0.075, 0.095) * tw));
      float h2 = 1.0 - smoothstep(0.0, aa, length(ip - vec2(0.09, -0.14)) - 0.035);
      c = mix(c, vec3(1.0), max(h1, h2 * 0.9));
      if (uMode == 3) {
        vec2 s = ip - vec2(0.0, -0.02); float st = abs(s.x) * abs(s.y);
        c = mix(c, vec3(1.0), (1.0 - smoothstep(0.0012, 0.0028, st)) * (1.0 - smoothstep(0.05, 0.12, length(s))));
      }
      col = vec4(c, inside);
      // viền mi trên dày + đuôi mi hất ra ngoài
      float lash = sdArc(q, vec2(0.0, -0.02), r.y * 1.02, 0.25, 2.89, 0.035 * squash + 0.012);
      float flick = length((p - vec2(uSide * 0.3, 0.2)) * vec2(1.0, 1.6)) - 0.05;
      float dl = min(lash, flick);
      col = mix(col, vec4(INK, 1.0), 1.0 - smoothstep(0.0, aa, dl));
    }
  }
  if (col.a < 0.01) discard;
  fragColor = col;
}`;

export function eyeMaterial(iris, side) {
  return new THREE.ShaderMaterial({
    glslVersion: THREE.GLSL3,
    uniforms: {
      uIris: { value: new THREE.Color(iris) }, uLid: { value: 0 }, uLook: { value: new THREE.Vector2() },
      uMode: { value: 0 }, uSide: { value: side }, uTime: G.uTime,
    },
    vertexShader: DECAL_VS, fragmentShader: out(EYE_FS), transparent: true, depthWrite: false,
    polygonOffset: true, polygonOffsetFactor: -4,
  });
}

/** Miệng. uMode: 0 "ω" mỉm cười, 1 cười mở, 2 "o", 3 thẳng, 4 ngáp. */
const MOUTH_FS = /* glsl */`
precision highp float;
uniform int uMode; uniform float uOpen;
in vec2 vUv;
layout(location = 0) out highp vec4 fragColor;
const vec3 INK = vec3(0.16, 0.15, 0.15);
float sdArc(vec2 p, vec2 c, float r, float a0, float a1, float w) {
  vec2 d = p - c; float a = atan(d.y, d.x);
  if (a < a0 || a > a1) { vec2 e0 = c + r * vec2(cos(a0), sin(a0)); vec2 e1 = c + r * vec2(cos(a1), sin(a1)); return min(length(p - e0), length(p - e1)) - w; }
  return abs(length(d) - r) - w;
}
void main() {
  vec2 p = vUv - 0.5; float aa = 0.015; vec4 col = vec4(0.0);
  if (uMode == 0) {
    float d = min(sdArc(p, vec2(-0.12, 0.08), 0.12, -2.9, -0.2, 0.035), sdArc(p, vec2(0.12, 0.08), 0.12, -2.94, -0.24, 0.035));
    col = vec4(INK, 1.0 - smoothstep(0.0, aa, d));
  } else if (uMode == 1 || uMode == 4) {
    float h = uMode == 4 ? 0.2 + 0.12 * uOpen : 0.2;
    vec2 q = p - vec2(0.0, 0.05);
    float shape = uMode == 1 ? max(length(q * vec2(1.0, 1.4)) - 0.26, q.y) : length(q * vec2(1.3, 0.25 / h)) - 0.22;
    vec3 c = vec3(0.55, 0.2, 0.22);
    c = mix(c, vec3(0.92, 0.5, 0.5), smoothstep(0.08, 0.0, length(q - vec2(0.0, -0.17)) - 0.06));
    col = vec4(c, 1.0 - smoothstep(0.0, aa, shape));
    col = mix(col, vec4(INK, 1.0), (1.0 - smoothstep(0.0, aa, abs(shape) - 0.025)) * col.a);
  } else if (uMode == 2) {
    float d = abs(length(p * vec2(1.0, 0.85)) - 0.1) - 0.035;
    col = vec4(INK, 1.0 - smoothstep(0.0, aa, d));
  } else {
    float d = max(abs(p.y) - 0.03, abs(p.x) - 0.14);
    col = vec4(INK, 1.0 - smoothstep(0.0, aa, d));
  }
  if (col.a < 0.01) discard;
  fragColor = col;
}`;

export function mouthMaterial() {
  return new THREE.ShaderMaterial({
    glslVersion: THREE.GLSL3,
    uniforms: { uMode: { value: 0 }, uOpen: { value: 0 } },
    vertexShader: DECAL_VS, fragmentShader: out(MOUTH_FS), transparent: true, depthWrite: false,
    polygonOffset: true, polygonOffsetFactor: -4,
  });
}

/** Má hồng mềm + vạch chéo kiểu anime khi ngại ngùng. */
const BLUSH_FS = /* glsl */`
precision highp float;
uniform float uAmount; uniform float uHatch;
in vec2 vUv;
layout(location = 0) out highp vec4 fragColor;
void main() {
  vec2 p = vUv - 0.5;
  float a = smoothstep(0.5, 0.0, length(p * vec2(1.0, 1.7))) * uAmount;
  vec3 c = vec3(0.95, 0.55, 0.58);
  float stripe = step(0.62, fract((p.x + p.y * 0.6) * 9.0)) * step(abs(p.y), 0.16) * step(abs(p.x), 0.3) * uHatch;
  c = mix(c, vec3(0.82, 0.32, 0.38), stripe);
  a = max(a, stripe * 0.9);
  if (a < 0.01) discard;
  fragColor = vec4(c, a);
}`;

export function blushMaterial() {
  return new THREE.ShaderMaterial({
    glslVersion: THREE.GLSL3,
    uniforms: { uAmount: { value: 0.45 }, uHatch: { value: 0 } },
    vertexShader: DECAL_VS, fragmentShader: out(BLUSH_FS), transparent: true, depthWrite: false,
    polygonOffset: true, polygonOffsetFactor: -3,
  });
}

// ------------------------------------------------------------------ Bầu trời procedural

const SKY_VS = /* glsl */`
out vec3 vDir;
void main() {
  vDir = normalize(position);
  vec4 p = projectionMatrix * mat4(mat3(viewMatrix)) * vec4(position, 1.0);
  gl_Position = p.xyww;
}`;
const SKY_FS = /* glsl */`
precision highp float;
uniform vec3 uZenith; uniform vec3 uHorizon; uniform vec3 uGround;
uniform vec3 uSunDir; uniform vec3 uSunColor; uniform float uSunSize; uniform float uMoon;
uniform float uClouds; uniform vec3 uCloudLit; uniform vec3 uCloudShade;
uniform float uStars; uniform float uAurora; uniform float uTime;
in vec3 vDir;
layout(location = 0) out highp vec4 fragColor;
${HASH}
void main() {
  vec3 d = normalize(vDir);
  float h = d.y;
  vec3 col = h > 0.0 ? mix(uHorizon, uZenith, pow(smoothstep(0.0, 0.7, h), 0.8)) : mix(uHorizon, uGround, smoothstep(0.0, -0.2, h));
  // mặt trời / mặt trăng + quầng sáng
  float sd = max(dot(d, normalize(uSunDir)), 0.0);
  col += uSunColor * (pow(sd, 8.0) * 0.35 + pow(sd, 64.0) * 0.6);
  float disc = smoothstep(1.0 - uSunSize, 1.0 - uSunSize * 0.85, sd);
  vec3 discCol = mix(vec3(1.0, 0.97, 0.9), vec3(0.96, 0.95, 0.88), uMoon);
  col = mix(col, discCol, disc);
  if (uMoon > 0.5) col = mix(col, vec3(0.82, 0.8, 0.72), disc * smoothstep(0.4, 0.6, vnoise(d.xz * 90.0)) * 0.35);
  // sao lấp lánh
  if (uStars > 0.0 && h > 0.02) {
    vec2 g = vec2(atan(d.z, d.x) * 60.0, h * 120.0);
    vec2 cell = floor(g); vec2 f = fract(g) - 0.5;
    float r = hash21(cell);
    float star = step(0.93, r) * smoothstep(0.14, 0.0, length(f + (vec2(hash21(cell + 3.1), hash21(cell + 7.7)) - 0.5) * 0.6));
    float tw = 0.5 + 0.5 * sin(uTime * (1.0 + r * 4.0) + r * 40.0);
    col += vec3(1.0, 0.97, 0.85) * star * tw * uStars * smoothstep(0.02, 0.25, h);
  }
  // cực quang
  if (uAurora > 0.0 && h > 0.05) {
    float x = atan(d.z, d.x);
    float band = sin(x * 3.0 + uTime * 0.15 + fbm(vec2(x * 2.0, uTime * 0.05)) * 3.0) * 0.08 + 0.32;
    float a = smoothstep(0.12, 0.0, abs(h - band)) * fbm(vec2(x * 8.0, h * 6.0 - uTime * 0.2));
    col += mix(vec3(0.2, 0.95, 0.65), vec3(0.45, 0.4, 1.0), smoothstep(0.25, 0.45, h)) * a * uAurora * 0.9;
  }
  // mây anime: fbm cắt ngưỡng, đáy tối, rìa sáng, trôi theo thời gian
  if (uClouds > 0.0 && h > -0.02) {
    vec2 uv = d.xz / (h + 0.18) * 1.4 + vec2(uTime * 0.012, uTime * 0.004);
    float n = fbm(uv * 1.3);
    float cover = smoothstep(0.62 - uClouds * 0.18, 0.7 - uClouds * 0.18, n);
    float shade = smoothstep(0.55, 0.85, fbm(uv * 1.3 + vec2(0.06, 0.09)));
    vec3 cc = mix(uCloudLit, uCloudShade, shade * 0.75);
    cc += uSunColor * pow(sd, 6.0) * 0.4 * (1.0 - shade);
    col = mix(col, cc, cover * smoothstep(-0.02, 0.12, h));
  }
  fragColor = vec4(col, 1.0);
}`;

export function skyMaterial(p) {
  return new THREE.ShaderMaterial({
    glslVersion: THREE.GLSL3,
    uniforms: {
      uZenith: { value: new THREE.Color(p.zenith) }, uHorizon: { value: new THREE.Color(p.horizon) }, uGround: { value: new THREE.Color(p.ground) },
      uSunDir: { value: new THREE.Vector3(...p.sunDir).normalize() }, uSunColor: { value: new THREE.Color(p.sunColor) },
      uSunSize: { value: p.sunSize ?? 0.004 }, uMoon: { value: p.moon ? 1 : 0 },
      uClouds: { value: p.clouds ?? 0 }, uCloudLit: { value: new THREE.Color(p.cloudLit ?? '#ffffff') }, uCloudShade: { value: new THREE.Color(p.cloudShade ?? '#c9d6e6') },
      uStars: { value: p.stars ?? 0 }, uAurora: { value: p.aurora ?? 0 }, uTime: G.uTime,
    },
    vertexShader: SKY_VS, fragmentShader: out(SKY_FS), side: THREE.BackSide, depthWrite: false,
  });
}

// ------------------------------------------------------------------ Mặt đất toon có vân

const GROUND_FS = /* glsl */`
precision highp float;
uniform vec3 uColor; uniform vec3 uColor2; uniform vec3 uLightColor; uniform vec3 uAmbient; uniform float uScale;
in vec3 vN; in vec3 vWorld; in vec3 vView;
layout(location = 0) out highp vec4 fragColor;
${FOG_PARS}
${HASH}
void main() {
  float n = fbm(vWorld.xz * uScale);
  vec3 col = mix(uColor, uColor2, smoothstep(0.45, 0.6, n));
  col *= mix(uAmbient, uLightColor, 0.75);
  fragColor = vec4(applyFog(col, length(vView)), 1.0);
}`;

export function groundMaterial(c1, c2, scale = 0.35) {
  return new THREE.ShaderMaterial({
    glslVersion: THREE.GLSL3,
    uniforms: {
      uColor: { value: new THREE.Color(c1) }, uColor2: { value: new THREE.Color(c2) }, uScale: { value: scale },
      uLightColor: G.uLightColor, uAmbient: G.uAmbient, uFogColor: G.uFogColor, uFogNear: G.uFogNear, uFogFar: G.uFogFar,
    },
    vertexShader: TOON_VS, fragmentShader: out(GROUND_FS),
  });
}

// ------------------------------------------------------------------ Cỏ instanced: lay theo gió, rạp quanh chân thú

const GRASS_VS = /* glsl */`
uniform float uTime; uniform float uWind; uniform vec3 uPetPos;
out float vH; out vec3 vView; out float vRand;
${HASH}
void main() {
  vec4 base = instanceMatrix * vec4(0.0, 0.0, 0.0, 1.0);
  float r = hash11(float(gl_InstanceID) * 1.37 + 0.5);
  vRand = r;
  vec3 p = position;
  float h = p.y;
  vH = h;
  // gió: sóng lớn chạy ngang cánh đồng + rung nhỏ riêng từng ngọn
  float wave = sin(uTime * 1.3 + base.x * 0.35 + base.z * 0.2) * 0.5 + 0.5;
  float bend = (uWind * 0.55 + wave * 0.35 * (0.4 + abs(uWind)) + sin(uTime * 3.0 + r * 30.0) * 0.06) * h * h;
  vec4 wp = modelMatrix * instanceMatrix * vec4(p, 1.0);
  wp.x += bend * 0.9;
  wp.z += bend * 0.3;
  // rạp ra khi thú đứng gần
  vec2 away = wp.xz - uPetPos.xz;
  float dist = length(away);
  wp.xz += normalize(away + 1e-4) * smoothstep(0.9, 0.2, dist) * h * h * 0.45;
  wp.y -= smoothstep(0.9, 0.2, dist) * h * 0.12;
  vView = cameraPosition - wp.xyz;
  gl_Position = projectionMatrix * viewMatrix * wp;
}`;
const GRASS_FS = /* glsl */`
precision highp float;
uniform vec3 uRoot; uniform vec3 uTip; uniform vec3 uLightColor; uniform vec3 uAmbient;
in float vH; in vec3 vView; in float vRand;
layout(location = 0) out highp vec4 fragColor;
${FOG_PARS}
void main() {
  vec3 col = mix(uRoot, uTip, smoothstep(0.0, 1.0, vH)) * (0.85 + vRand * 0.3);
  col *= mix(uAmbient, uLightColor, 0.4 + 0.6 * vH);
  fragColor = vec4(applyFog(col, length(vView)), 1.0);
}`;

export function grassMaterial(root, tip) {
  return new THREE.ShaderMaterial({
    glslVersion: THREE.GLSL3,
    uniforms: {
      uRoot: { value: new THREE.Color(root) }, uTip: { value: new THREE.Color(tip) },
      uTime: G.uTime, uWind: G.uWind, uPetPos: G.uPetPos, uLightColor: G.uLightColor, uAmbient: G.uAmbient,
      uFogColor: G.uFogColor, uFogNear: G.uFogNear, uFogFar: G.uFogFar,
    },
    vertexShader: GRASS_VS, fragmentShader: out(GRASS_FS), side: THREE.DoubleSide,
  });
}

// ------------------------------------------------------------------ Hạt bay tính hoàn toàn trên GPU

/**
 * uKind: 0 cánh hoa, 1 lá thu, 2 đom đóm, 3 bụi sáng, 4 đèn lồng, 5 hoa giấy (confetti), 6 lấp lánh.
 * aSeed: 4 số ngẫu nhiên mỗi hạt; vị trí = hàm của (seed, thời gian) → không cần cập nhật từ CPU.
 */
const PART_VS = /* glsl */`
uniform float uTime; uniform float uWind; uniform int uKind; uniform vec3 uBoxMin; uniform vec3 uBoxSize; uniform float uSize; uniform float uPixelRatio;
in vec4 aSeed;
out float vAlpha; out float vRot; out vec3 vTint; out float vSeed;
void main() {
  vec3 p = uBoxMin + aSeed.xyz * uBoxSize;
  float t = uTime;
  float alpha = 1.0;
  vRot = aSeed.w * 6.28 + t * (0.8 + aSeed.x);
  if (uKind == 0 || uKind == 1 || uKind == 5) {
    float speed = uKind == 5 ? 1.6 : 0.35 + aSeed.w * 0.25;
    float y = mod(aSeed.y * uBoxSize.y - t * speed, uBoxSize.y);
    p.y = uBoxMin.y + y;
    p.x += sin(t * 0.9 + aSeed.w * 20.0) * 0.6 + (uBoxSize.y - y) * uWind * 0.35;
    p.x = uBoxMin.x + mod(p.x - uBoxMin.x, uBoxSize.x);
    p.z += cos(t * 0.7 + aSeed.x * 20.0) * 0.4;
    alpha = smoothstep(0.0, 0.8, y) * smoothstep(uBoxSize.y, uBoxSize.y - 1.0, y);
  } else if (uKind == 2) {
    p += vec3(sin(t * 0.5 + aSeed.w * 30.0), sin(t * 0.7 + aSeed.x * 20.0) * 0.5, cos(t * 0.4 + aSeed.y * 30.0)) * 0.8;
    alpha = pow(0.5 + 0.5 * sin(t * (1.5 + aSeed.w * 2.0) + aSeed.x * 40.0), 2.0);
  } else if (uKind == 3 || uKind == 6) {
    p += vec3(sin(t * 0.2 + aSeed.w * 30.0), sin(t * 0.3 + aSeed.x * 20.0), cos(t * 0.25 + aSeed.y * 30.0)) * 0.4;
    alpha = 0.35 + 0.65 * pow(0.5 + 0.5 * sin(t * 2.0 + aSeed.w * 50.0), 3.0);
  } else if (uKind == 4) {
    float y = mod(aSeed.y * uBoxSize.y + t * (0.15 + aSeed.w * 0.1), uBoxSize.y);
    p.y = uBoxMin.y + y;
    p.x += sin(t * 0.4 + aSeed.w * 10.0) * 0.4;
    alpha = smoothstep(0.0, 1.5, y) * smoothstep(uBoxSize.y, uBoxSize.y - 3.0, y);
  }
  vAlpha = alpha;
  vSeed = aSeed.w;
  vec4 mv = modelViewMatrix * vec4(p, 1.0);
  float s = uSize * (0.7 + aSeed.x * 0.6);
  if (uKind == 4) s *= 2.2;
  gl_PointSize = s * uPixelRatio * (300.0 / -mv.z);
  gl_Position = projectionMatrix * mv;
}`;
const PART_FS = /* glsl */`
precision highp float;
uniform int uKind; uniform vec3 uColor; uniform vec3 uColor2;
in float vAlpha; in float vRot; in float vSeed;
layout(location = 0) out highp vec4 fragColor;
void main() {
  vec2 p = gl_PointCoord - 0.5;
  float c = cos(vRot), s = sin(vRot);
  vec2 q = mat2(c, -s, s, c) * p;
  vec3 col = mix(uColor, uColor2, vSeed);
  float a = 0.0;
  if (uKind == 0) {          // cánh hoa anh đào: elip có khía
    q.x *= 1.0 + 0.6 * abs(sin(vRot * 1.7));   // lật cánh (giả 3D)
    a = smoothstep(0.02, 0.0, length(q * vec2(2.2, 1.3)) - 0.38);
    a *= smoothstep(0.0, 0.05, length(q - vec2(0.0, 0.36)) - 0.08);
  } else if (uKind == 1) {   // lá
    q.x *= 1.0 + 0.5 * abs(sin(vRot * 1.3));
    a = smoothstep(0.02, 0.0, length(q * vec2(2.6, 1.1)) - 0.42);
    col *= 0.85 + 0.3 * step(abs(q.x), 0.02);
  } else if (uKind == 2 || uKind == 3 || uKind == 6) { // đốm sáng mềm
    float d = length(p);
    a = smoothstep(0.5, 0.0, d) * 0.6 + smoothstep(0.12, 0.0, d);
    if (uKind == 6) { a += smoothstep(0.04, 0.0, abs(q.x) * abs(q.y) * 8.0) * smoothstep(0.5, 0.1, length(q)); }
  } else if (uKind == 4) {   // đèn lồng: thân cam + quầng sáng
    float body = smoothstep(0.02, 0.0, max(abs(p.x) - 0.16, abs(p.y + 0.02) - 0.22) - 0.04);
    float glow = smoothstep(0.5, 0.0, length(p)) * 0.55;
    col = mix(vec3(1.0, 0.75, 0.4), col, body);
    a = max(body, glow);
  } else {                   // hoa giấy
    a = step(abs(q.x), 0.3) * step(abs(q.y), 0.16);
  }
  a *= vAlpha;
  if (a < 0.01) discard;
  fragColor = vec4(col, a);
}`;

export function particles(kind, count, boxMin, boxSize, { color = '#ffffff', color2 = null, size = 0.25, additive = false } = {}) {
  const geo = new THREE.BufferGeometry();
  const seeds = new Float32Array(count * 4);
  for (let i = 0; i < seeds.length; i++) seeds[i] = Math.random();
  geo.setAttribute('aSeed', new THREE.BufferAttribute(seeds, 4));
  geo.setAttribute('position', new THREE.BufferAttribute(new Float32Array(count * 3), 3));
  geo.boundingSphere = new THREE.Sphere(new THREE.Vector3(...boxMin).add(new THREE.Vector3(...boxSize).multiplyScalar(0.5)), 100);
  const mat = new THREE.ShaderMaterial({
    glslVersion: THREE.GLSL3,
    uniforms: {
      uKind: { value: kind }, uTime: G.uTime, uWind: G.uWind, uBoxMin: { value: new THREE.Vector3(...boxMin) }, uBoxSize: { value: new THREE.Vector3(...boxSize) },
      uSize: { value: size }, uPixelRatio: { value: Math.min(window.devicePixelRatio || 1, 2) },
      uColor: { value: new THREE.Color(color) }, uColor2: { value: new THREE.Color(color2 ?? color) },
    },
    vertexShader: PART_VS, fragmentShader: out(PART_FS), transparent: true, depthWrite: false,
    blending: additive ? THREE.AdditiveBlending : THREE.NormalBlending,
  });
  const pts = new THREE.Points(geo, mat);
  pts.frustumCulled = false;
  return pts;
}

// ------------------------------------------------------------------ Tia sáng, bóng mềm, quầng sáng

const GLOW_FS = /* glsl */`
precision highp float;
uniform vec3 uColor; uniform float uOpacity; uniform float uTime; uniform int uShape;
in vec2 vUv;
layout(location = 0) out highp vec4 fragColor;
void main() {
  vec2 p = vUv - 0.5;
  float a;
  if (uShape == 0) a = smoothstep(0.5, 0.0, length(p));                         // quầng tròn
  else if (uShape == 1) a = smoothstep(0.5, 0.15, abs(p.x)) * smoothstep(-0.5, 0.4, p.y) * (1.0 - smoothstep(0.35, 0.5, p.y)) // tia sáng
       * (0.75 + 0.25 * sin(uTime * 0.7 + vUv.x * 9.0));
  else a = smoothstep(0.5, 0.2, length(p)) * 0.9;                                // bóng dưới chân
  fragColor = vec4(uColor, a * uOpacity);
}`;

export function glowMaterial(color, opacity = 1, shape = 0, additive = true) {
  return new THREE.ShaderMaterial({
    glslVersion: THREE.GLSL3,
    uniforms: { uColor: { value: new THREE.Color(color) }, uOpacity: { value: opacity }, uTime: G.uTime, uShape: { value: shape } },
    vertexShader: DECAL_VS, fragmentShader: out(GLOW_FS), transparent: true, depthWrite: false,
    blending: additive ? THREE.AdditiveBlending : THREE.NormalBlending, side: THREE.DoubleSide,
  });
}

/** Mặt nước ao: gợn sóng toon. */
const WATER_FS = /* glsl */`
precision highp float;
uniform float uTime; uniform vec3 uColor;
in vec2 vUv;
layout(location = 0) out highp vec4 fragColor;
void main() {
  vec2 p = vUv - 0.5; float r = length(p);
  float ring = smoothstep(0.03, 0.0, abs(fract(r * 6.0 - uTime * 0.4) - 0.5) - 0.44) * smoothstep(0.5, 0.2, r);
  vec3 c = mix(uColor, vec3(1.0), ring * 0.5 + smoothstep(0.08, 0.0, length(p - vec2(-0.15, 0.12)) - 0.04) * 0.6);
  fragColor = vec4(c, smoothstep(0.5, 0.47, r));
}`;
export function waterMaterial(color) {
  return new THREE.ShaderMaterial({
    glslVersion: THREE.GLSL3, uniforms: { uTime: G.uTime, uColor: { value: new THREE.Color(color) } },
    vertexShader: DECAL_VS, fragmentShader: out(WATER_FS), transparent: true,
  });
}
