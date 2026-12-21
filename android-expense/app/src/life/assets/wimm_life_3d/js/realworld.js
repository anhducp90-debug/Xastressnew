// Cảnh chân thực: ảnh HDRI chụp thật (Poly Haven, CC0) chiếu lên mặt đất ảo (GroundedSkybox),
// ánh sáng môi trường từ HDR, mặt trời tự dò từ điểm sáng nhất của ảnh, bóng đổ mềm xuống mặt đất.
import * as THREE from 'three';
import { HDRLoader } from 'three/addons/loaders/HDRLoader.js';
import { GroundedSkybox } from 'three/addons/objects/GroundedSkybox.js';
import { G, particles } from './shaders.js';

// height: độ cao máy ảnh khi chụp HDRI (m) — quyết định tỉ lệ mặt đất so với nhân vật.
export const REAL_SCENES = {
  garden: { file: 'meadow_2', height: 1.7, exposure: 1.0, sunBoost: 1.0, credit: 'Meadow 2 — Sergej Majboroda',
    parts: [{ kind: 3, n: 40, box: [[-4, 0.3, -4], [8, 2.5, 6]], color: '#fff6d8', size: 0.06, additive: true }] },
  sunset: { file: 'grasslands_sunset', height: 1.6, exposure: 1.05, sunBoost: 1.1, credit: 'Grasslands Sunset — Poly Haven',
    parts: [{ kind: 3, n: 40, box: [[-4, 0.3, -4], [8, 2.5, 6]], color: '#ffd6a0', size: 0.07, additive: true }] },
  night: { file: 'moonlit_golf', height: 1.7, exposure: 1.25, sunBoost: 0.8, credit: 'Moonlit Golf — Poly Haven',
    parts: [{ kind: 2, n: 45, box: [[-5, 0.2, -5], [10, 2.2, 7]], color: '#e6ff8a', color2: '#9dffb8', size: 0.2, additive: true }] },
  room: { file: 'photo_studio_loft_hall', height: 1.45, exposure: 1.0, sunBoost: 0.7, credit: 'Photo Studio Loft Hall — Poly Haven',
    parts: [{ kind: 3, n: 50, box: [[-2.5, 0.3, -2.5], [5, 2.4, 4]], color: '#fff0c8', size: 0.06, additive: true }] },
};

const cache = new Map();

/** Phân tích ảnh HDR: hướng + màu điểm sáng nhất (mặt trời/trăng/cửa sổ), màu trời và màu đất trung bình. */
function analyze(hdr) {
  const { data, width: W, height: H } = hdr.image;
  const ch = data.length / (W * H);
  let best = -1, bi = 0;
  const sky = [0, 0, 0], ground = [0, 0, 0]; let ns = 0, ng = 0;
  for (let y = 0; y < H; y++) {
    for (let x = 0; x < W; x += 2) {
      const i = (y * W + x) * ch;
      const r = data[i], g = data[i + 1], b = data[i + 2];
      const l = 0.2126 * r + 0.7152 * g + 0.0722 * b;
      if (l > best) { best = l; bi = y * W + x; }
      if (y < H * 0.4) { sky[0] += r; sky[1] += g; sky[2] += b; ns++; }
      else if (y > H * 0.6) { ground[0] += r; ground[1] += g; ground[2] += b; ng++; }
    }
  }
  const px = bi % W, py = Math.floor(bi / W);
  // toạ độ ảnh equirect → hướng (cùng quy ước với three.js)
  const u = (px + 0.5) / W, v = 1 - (py + 0.5) / H;
  const phi = (u - 0.5) * 2 * Math.PI, lat = (v - 0.5) * Math.PI;
  const dir = new THREE.Vector3(Math.cos(lat) * Math.cos(phi), Math.sin(lat), Math.cos(lat) * Math.sin(phi)).normalize();
  const i = bi * ch;
  const sun = new THREE.Color(data[i], data[i + 1], data[i + 2]);
  const m = Math.max(sun.r, sun.g, sun.b) || 1;
  sun.multiplyScalar(1 / m);
  return {
    dir, sunColor: sun, sunPower: Math.min(best, 60),
    sky: new THREE.Color(sky[0] / ns, sky[1] / ns, sky[2] / ns),
    ground: new THREE.Color(ground[0] / ng, ground[1] / ng, ground[2] / ng),
  };
}

async function loadScene(renderer, base, id) {
  if (cache.has(id)) return cache.get(id);
  const p = REAL_SCENES[id];
  const hdrLoader = new HDRLoader().setDataType(THREE.FloatType);
  const [hdr, bg] = await Promise.all([
    hdrLoader.loadAsync(`${base}env/${p.file}_1k.hdr`),
    new THREE.TextureLoader().loadAsync(`${base}env/${p.file}.jpg`),
  ]);
  hdr.mapping = THREE.EquirectangularReflectionMapping;
  bg.mapping = THREE.EquirectangularReflectionMapping;
  bg.colorSpace = THREE.SRGBColorSpace;
  bg.anisotropy = Math.min(8, renderer.capabilities.getMaxAnisotropy());
  const info = analyze(hdr);
  const pmrem = new THREE.PMREMGenerator(renderer);
  const env = pmrem.fromEquirectangular(hdr).texture;
  pmrem.dispose();
  const r = { hdr, bg, env, info };
  cache.set(id, r);
  return r;
}

/** Dựng cảnh thật [id]. Trả về { update, dispose }. */
export async function buildRealWorld(scene, renderer, id, { base = './', quality = 1 } = {}) {
  const p = REAL_SCENES[id] || REAL_SCENES.garden;
  const { bg, env, info } = await loadScene(renderer, base, id);
  const root = new THREE.Group(); root.name = 'world';

  // nền ảnh chụp chiếu lên mặt đất: nhân vật đứng "trong" bức ảnh
  const sky = new GroundedSkybox(bg, p.height, 60, quality < 1 ? 64 : 128);
  sky.position.y = p.height - 0.01;
  sky.material.toneMapped = false; // giữ đúng màu ảnh chụp
  root.add(sky);
  scene.environment = env;
  scene.environmentIntensity = 0.8;
  scene.background = null;
  renderer.toneMappingExposure = p.exposure;

  // mặt trời theo ảnh HDR (không để quá thấp để bóng không quá dài)
  const dir = info.dir.clone();
  dir.y = Math.max(dir.y, 0.35); dir.normalize();
  // độ sáng quanh nhân vật theo mặt đất trong ảnh (đêm tối hơn ngày ~5 lần)
  const lum = c => 0.2126 * c.r + 0.7152 * c.g + 0.0722 * c.b;
  const k = Math.min(1.1, Math.max(0.22, lum(info.ground) / 0.1));
  // màu nắng: pha trắng để da/tóc không bị nhuộm đỏ quá mức lúc hoàng hôn
  const sunCol = info.sunColor.clone().lerp(new THREE.Color(1, 1, 1), 0.55);
  const sun = new THREE.DirectionalLight(sunCol, 2.4 * k * p.sunBoost);
  sun.position.copy(dir).multiplyScalar(8);
  sun.castShadow = true;
  sun.shadow.mapSize.set(quality < 1 ? 1024 : 2048, quality < 1 ? 1024 : 2048);
  Object.assign(sun.shadow.camera, { left: -2, right: 2, top: 2.5, bottom: -0.5, near: 0.5, far: 20 });
  sun.shadow.bias = -0.0005; sun.shadow.normalBias = 0.02; sun.shadow.radius = 4;
  root.add(sun, sun.target);
  // ánh sáng môi trường cho nhân vật (MToon dùng đèn của three.js): màu trời / đất lấy từ ảnh
  const skyCol = info.sky.clone(), groundCol = info.ground.clone();
  const norm = c => { const m = Math.max(c.r, c.g, c.b) || 1; return c.multiplyScalar(1 / m); };
  root.add(new THREE.HemisphereLight(norm(skyCol).lerp(new THREE.Color(1, 1, 1), 0.3), norm(groundCol), 1.25 * Math.max(k, 0.3)));

  // bóng đổ mềm của nhân vật xuống mặt đất ảnh
  const shadow = new THREE.Mesh(new THREE.CircleGeometry(3, 48), new THREE.ShadowMaterial({ opacity: id === 'night' ? 0.25 : 0.38 }));
  shadow.rotation.x = -Math.PI / 2; shadow.position.y = 0.002; shadow.receiveShadow = true;
  root.add(shadow);
  // bóng tiếp xúc dưới chân (ambient occlusion giả)
  const ao = new THREE.Mesh(new THREE.CircleGeometry(0.42, 32), new THREE.MeshBasicMaterial({
    transparent: true, depthWrite: false, opacity: 0.45,
    map: (() => { const c = document.createElement('canvas'); c.width = c.height = 64; const x = c.getContext('2d');
      const g = x.createRadialGradient(32, 32, 2, 32, 32, 32); g.addColorStop(0, 'rgba(0,0,0,0.7)'); g.addColorStop(1, 'rgba(0,0,0,0)');
      x.fillStyle = g; x.fillRect(0, 0, 64, 64); return new THREE.CanvasTexture(c); })(),
  }));
  ao.rotation.x = -Math.PI / 2; ao.position.y = 0.003; ao.scale.set(1, 0.7, 1);
  root.add(ao);

  // các uniform chung cho hạt bay (sương nhẹ theo màu trời)
  G.uFogColor.value.copy(norm(info.sky.clone())); G.uFogNear.value = 30; G.uFogFar.value = 120;
  for (const q of p.parts) root.add(particles(q.kind, Math.round(q.n * Math.max(0.5, quality)), q.box[0], q.box[1], { color: q.color, color2: q.color2, size: q.size, additive: q.additive }));

  scene.add(root);
  return {
    root, id, credit: p.credit, info,
    update() {},
    dispose() { scene.remove(root); shadow.geometry.dispose(); },
  };
}
