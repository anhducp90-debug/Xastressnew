// Cảnh nền 3D: bầu trời procedural, mặt đất, cỏ instanced lay gió, cây toon, đồi xa trong sương, hạt bay.
import * as THREE from 'three';
import { G, out, toon, outline, skyMaterial, groundMaterial, grassMaterial, particles, glowMaterial } from './shaders.js';

const PRESETS = {
  garden: {
    sky: { zenith: '#3f8fdc', horizon: '#cfe7f3', ground: '#9cc79a', sunDir: [-0.45, 0.42, -0.78], sunColor: '#fff1cf', sunSize: 0.006, clouds: 0.75, cloudLit: '#ffffff', cloudShade: '#c8d7ea' },
    light: '#fff2dc', lightIntensity: 2.6, lightDir: [0.55, 0.85, 0.75], ambient: '#bcd3ea', hemiGround: '#7da86a', fog: '#d4e6f0', fogNear: 16, fogFar: 70,
    ground: ['#86bf6b', '#71ad5c'], grass: ['#3e8a49', '#aedc7c'], hills: ['#9cc9a3', '#b5d6c6'],
    tree: { leaf: '#f6b9cc', leafShade: '#d886a6', trunk: '#7a5646', blossom: true },
    parts: [{ kind: 0, n: 120, box: [[-8, 0, -8], [16, 7, 12]], color: '#ffd1df', color2: '#ffffff', size: 0.16 }],
  },
  sunset: {
    sky: { zenith: '#4a4b8f', horizon: '#f6a27c', ground: '#6e5a72', sunDir: [0.0, 0.07, -1], sunColor: '#ffb27a', sunSize: 0.012, clouds: 0.55, cloudLit: '#ffd7b8', cloudShade: '#b0728f' },
    light: '#ffc49a', lightIntensity: 2.3, lightDir: [-0.2, 0.45, 0.9], ambient: '#9b86b8', hemiGround: '#6b5470', fog: '#e9a995', fogNear: 14, fogFar: 60,
    ground: ['#9b8b55', '#827344'], grass: ['#5b5a36', '#e0b768'], hills: ['#a8708a', '#c98f95'],
    tree: { leaf: '#d9773f', leafShade: '#a9502e', trunk: '#5e3d33', blossom: false },
    parts: [{ kind: 1, n: 60, box: [[-8, 0, -8], [16, 7, 12]], color: '#ec8a45', color2: '#f2be55', size: 0.2 }],
  },
  night: {
    sky: { zenith: '#06101f', horizon: '#1b3d62', ground: '#0a1820', sunDir: [0.35, 0.5, -0.8], sunColor: '#9fc3ff', sunSize: 0.008, moon: true, clouds: 0.25, cloudLit: '#3d5b80', cloudShade: '#1c2f48', stars: 1, aurora: 0.85 },
    light: '#a9c0ff', lightIntensity: 1.5, lightDir: [0.4, 0.7, 0.8], ambient: '#3d527f', hemiGround: '#10202a', fog: '#10253c', fogNear: 10, fogFar: 50,
    ground: ['#1c3a38', '#16302e'], grass: ['#103631', '#357562'], hills: ['#122b3d', '#18374a'],
    tree: { leaf: '#1f4a45', leafShade: '#13332f', trunk: '#10201f', blossom: false },
    parts: [{ kind: 2, n: 60, box: [[-6, 0.2, -6], [12, 2.6, 9]], color: '#e6ff8a', color2: '#9dffb8', size: 0.28, additive: true }],
  },
  room: {
    light: '#ffe3bd', lightIntensity: 2.4, lightDir: [-0.6, 0.75, 0.7], ambient: '#d7c3b0', hemiGround: '#9a7a5c', fog: '#f1e2cf', fogNear: 20, fogFar: 80,
    parts: [{ kind: 3, n: 70, box: [[-3, 0.2, -2.5], [5, 2.8, 4]], color: '#fff0c8', size: 0.09, additive: true }],
  },
};

export const SCENES = Object.keys(PRESETS);

function withOutline(mesh, thickness = 0.02) {
  const o = new THREE.Mesh(mesh.geometry, outline(thickness));
  o.position.copy(mesh.position); o.rotation.copy(mesh.rotation); o.scale.copy(mesh.scale);
  const g = new THREE.Group(); g.add(mesh, o);
  return g;
}

/** Ngọn cỏ: dải tam giác nhọn cao 1 đơn vị (y = 0..1). */
function bladeGeometry() {
  const segs = 4, w = 0.05, pos = [], idx = [];
  for (let i = 0; i <= segs; i++) {
    const y = i / segs, half = w * (1 - y) * 0.5 + 0.002;
    pos.push(-half, y, 0, half, y, 0);
  }
  for (let i = 0; i < segs; i++) { const a = i * 2; idx.push(a, a + 1, a + 2, a + 1, a + 3, a + 2); }
  const g = new THREE.BufferGeometry();
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3));
  g.setAttribute('normal', new THREE.Float32BufferAttribute(new Array(pos.length).fill(0).map((_, i) => (i % 3 === 2 ? 1 : 0)), 3));
  g.setIndex(idx);
  return g;
}

function grassField(colors, count) {
  const mesh = new THREE.InstancedMesh(bladeGeometry(), grassMaterial(colors[0], colors[1]), count);
  const m = new THREE.Matrix4(), q = new THREE.Quaternion(), s = new THREE.Vector3(), p = new THREE.Vector3(), up = new THREE.Vector3(0, 1, 0);
  for (let i = 0; i < count; i++) {
    // dày ở gần nhân vật, thưa dần ra xa; tránh sát camera (ngọn cỏ ở gần trông quá to)
    let r, a;
    do {
      r = 0.3 + Math.pow(Math.random(), 1.4) * 14;
      a = Math.random() * Math.PI * 2;
      p.set(Math.cos(a) * r, 0, Math.sin(a) * r - 1.5);
    } while (p.z > 1.2 && Math.abs(p.x) < 2.2);
    q.setFromAxisAngle(up, Math.random() * Math.PI);
    const near = Math.min(1, Math.hypot(p.x, p.z) / 3);
    const h = (0.06 + Math.random() * 0.12) * (0.75 + near * 0.6);
    s.set(0.7 + Math.random() * 0.6, h, 1);
    m.compose(p, q, s);
    mesh.setMatrixAt(i, m);
  }
  mesh.frustumCulled = false;
  return mesh;
}

function makeTree(x, z, scale, t) {
  const g = new THREE.Group();
  g.position.set(x, 0, z); g.scale.setScalar(scale);
  const trunk = new THREE.Mesh(new THREE.CylinderGeometry(0.12, 0.2, 1.6, 10), toon(t.trunk));
  trunk.position.y = 0.8;
  g.add(withOutline(trunk, 0.025));
  const crown = new THREE.Group(); crown.position.y = 1.8; g.add(crown);
  const blobs = [[0, 0.1, 0, 0.75], [-0.55, -0.15, 0.1, 0.55], [0.55, -0.1, -0.05, 0.58], [0.05, 0.55, -0.1, 0.55], [0.1, -0.2, 0.45, 0.5]];
  const mat = toon(t.leaf, { shade: t.leafShade, rim: 1.2 });
  for (const [bx, by, bz, r] of blobs) {
    const m = new THREE.Mesh(new THREE.IcosahedronGeometry(r, 2), mat);
    m.position.set(bx, by, bz);
    crown.add(withOutline(m, 0.03));
  }
  if (t.blossom) {
    const fm = toon('#ffffff', { rim: 0.5 });
    for (let i = 0; i < 26; i++) {
      const f = new THREE.Mesh(new THREE.SphereGeometry(0.05, 6, 4), fm);
      const v = new THREE.Vector3().randomDirection().multiplyScalar(0.75);
      f.position.copy(v).add(new THREE.Vector3(0, 0.15, 0));
      crown.add(f);
    }
  }
  g.userData.crown = crown;
  g.userData.phase = Math.random() * 10;
  return g;
}

function hills(colors) {
  const g = new THREE.Group();
  for (let i = 0; i < 9; i++) {
    const a = -Math.PI * 0.95 + i * 0.24 + Math.random() * 0.1;
    const d = 30 + Math.random() * 14;
    const m = new THREE.Mesh(new THREE.SphereGeometry(1, 24, 12, 0, Math.PI * 2, 0, Math.PI / 2), toon(colors[i % 2], { rim: 0.2 }));
    m.position.set(Math.cos(a) * d, -0.2, Math.sin(a) * d - 4);
    m.scale.set(8 + Math.random() * 8, 3 + Math.random() * 5, 6 + Math.random() * 4);
    g.add(m);
  }
  return g;
}

/** Phòng ấm: sàn gỗ, tường, cửa sổ có nắng chiếu xiên, kệ sách, cây cảnh, đèn. */
function cozyRoom() {
  const g = new THREE.Group();
  const floor = new THREE.Mesh(new THREE.PlaneGeometry(9, 8), groundMaterial('#c99a6b', '#b8875a', 1.4));
  floor.rotation.x = -Math.PI / 2; floor.position.z = -1; g.add(floor);
  // vân ván sàn
  for (let i = -4; i <= 4; i++) {
    const l = new THREE.Mesh(new THREE.PlaneGeometry(0.02, 8), toon('#9c7048', { rim: 0 }));
    l.rotation.x = -Math.PI / 2; l.position.set(i * 0.55, 0.002, -1); g.add(l);
  }
  const wallMat = toon('#f3e6d2', { shade: '#d7c1a8', rim: 0 });
  const back = new THREE.Mesh(new THREE.PlaneGeometry(9, 4.5), wallMat); back.position.set(0, 2.25, -4.2); g.add(back);
  const left = new THREE.Mesh(new THREE.PlaneGeometry(8, 4.5), wallMat); left.position.set(-4.2, 2.25, -0.5); left.rotation.y = Math.PI / 2; g.add(left);
  const base = new THREE.Mesh(new THREE.BoxGeometry(9, 0.18, 0.06), toon('#e3d3bd')); base.position.set(0, 0.09, -4.17); g.add(base);
  // cửa sổ: trời xanh + khung gỗ
  const win = new THREE.Mesh(new THREE.PlaneGeometry(2.1, 1.6), new THREE.ShaderMaterial({
    glslVersion: THREE.GLSL3, uniforms: { uTime: G.uTime },
    vertexShader: 'out vec2 vUv; void main(){ vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position,1.0); }',
    fragmentShader: out(`precision highp float; uniform float uTime; in vec2 vUv; layout(location=0) out highp vec4 fragColor;
      float h(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);} float n(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h(i),h(i+vec2(1,0)),f.x),mix(h(i+vec2(0,1)),h(i+vec2(1,1)),f.x),f.y);}
      void main(){ vec3 c=mix(vec3(0.83,0.92,0.97),vec3(0.36,0.62,0.9),vUv.y);
        float cl=smoothstep(0.55,0.62,n(vUv*vec2(3.,2.)+vec2(uTime*0.03,0.))*0.6+n(vUv*7.+uTime*0.05)*0.4); c=mix(c,vec3(1.),cl*smoothstep(0.3,0.6,vUv.y));
        c=mix(c,vec3(0.6,0.8,0.62),smoothstep(0.24,0.2,vUv.y+0.04*sin(vUv.x*8.)) ); fragColor=vec4(pow(c,vec3(2.2)),1.); }`),
  }));
  win.position.set(-1.6, 2.1, -4.18); g.add(win);
  const frameMat = toon('#c7a47c');
  [[0, 0.82, 2.3, 0.08], [0, -0.82, 2.3, 0.08], [-1.1, 0, 0.08, 1.72], [1.1, 0, 0.08, 1.72], [0, 0, 0.05, 1.6], [0, 0, 2.1, 0.05]].forEach(([x, y, w, h]) => {
    const b = new THREE.Mesh(new THREE.BoxGeometry(w, h, 0.08), frameMat); b.position.set(-1.6 + x, 2.1 + y, -4.13); g.add(b);
  });
  // rèm
  const curtain = new THREE.Mesh(new THREE.PlaneGeometry(0.7, 2.1, 6, 12), toon('#f0b7a6', { side: THREE.DoubleSide }));
  curtain.position.set(-0.25, 2.0, -4.05); g.add(curtain); g.userData.curtain = curtain;
  // tia nắng xiên từ cửa sổ
  for (let i = 0; i < 3; i++) {
    const r = new THREE.Mesh(new THREE.PlaneGeometry(1.0, 4.6), glowMaterial('#fff0c4', 0.22, 1));
    r.position.set(-1.0 + i * 0.35, 1.5, -2.3); r.rotation.set(-0.9, 0.25, 0.65);
    g.add(r);
  }
  // thảm tròn
  const rug = new THREE.Mesh(new THREE.CircleGeometry(1.3, 48), toon('#e9b7a0', { rim: 0 }));
  rug.rotation.x = -Math.PI / 2; rug.position.set(0, 0.005, -0.3); g.add(rug);
  const rug2 = new THREE.Mesh(new THREE.RingGeometry(0.95, 1.05, 48), toon('#f6dccb', { rim: 0 }));
  rug2.rotation.x = -Math.PI / 2; rug2.position.set(0, 0.008, -0.3); g.add(rug2);
  // kệ sách
  const shelf = new THREE.Group(); shelf.position.set(2.4, 0, -3.8);
  const sm = toon('#a87a52');
  [0.05, 0.75, 1.45, 2.1].forEach(y => { const b = new THREE.Mesh(new THREE.BoxGeometry(1.6, 0.06, 0.5), sm); b.position.y = y; shelf.add(withOutline(b, 0.012)); });
  [-0.78, 0.78].forEach(x => { const b = new THREE.Mesh(new THREE.BoxGeometry(0.06, 2.1, 0.5), sm); b.position.set(x, 1.07, 0); shelf.add(b); });
  const bookCols = ['#3f7f6a', '#d9a84e', '#c85a4e', '#5b6fa8', '#e8c9a0', '#7a5aa0'];
  [0.08, 0.78, 1.48].forEach((y, row) => {
    let x = -0.7;
    while (x < 0.6) {
      const w = 0.08 + Math.random() * 0.06, h = 0.42 + Math.random() * 0.2;
      const b = new THREE.Mesh(new THREE.BoxGeometry(w, h, 0.32), toon(bookCols[Math.floor(Math.random() * bookCols.length)]));
      b.position.set(x + w / 2, y + 0.03 + h / 2, 0); b.rotation.z = Math.random() < 0.15 ? 0.2 : 0;
      shelf.add(b); x += w + 0.01;
    }
  });
  g.add(shelf);
  // cây cảnh
  const plant = new THREE.Group(); plant.position.set(-2.6, 0, -2.6);
  const pot = new THREE.Mesh(new THREE.CylinderGeometry(0.28, 0.22, 0.5, 16), toon('#c8775b')); pot.position.y = 0.25; plant.add(withOutline(pot, 0.015));
  const leafMat = toon('#5e9c6e', { shade: '#3e7354' });
  for (let i = 0; i < 7; i++) {
    const l = new THREE.Mesh(new THREE.ConeGeometry(0.1, 0.9, 6), leafMat);
    const a = i / 7 * Math.PI * 2;
    l.position.set(Math.cos(a) * 0.12, 0.85, Math.sin(a) * 0.12);
    l.rotation.set(Math.sin(a) * 0.5, 0, -Math.cos(a) * 0.5);
    plant.add(l);
  }
  g.add(plant); g.userData.plant = plant;
  // đèn cây
  const lamp = new THREE.Group(); lamp.position.set(1.9, 0, -1.9);
  const pole = new THREE.Mesh(new THREE.CylinderGeometry(0.025, 0.025, 1.7, 8), toon('#4a4440')); pole.position.y = 0.85; lamp.add(pole);
  const shade = new THREE.Mesh(new THREE.CylinderGeometry(0.18, 0.32, 0.35, 20, 1, true), toon('#f6dfa8', { emissive: '#5a4520', side: THREE.DoubleSide })); shade.position.y = 1.75; lamp.add(shade);
  const glow = new THREE.Mesh(new THREE.PlaneGeometry(1.6, 1.6), glowMaterial('#ffd890', 0.55, 0)); glow.position.y = 1.7; lamp.add(glow); lamp.userData.glow = glow;
  g.add(lamp);
  return g;
}

/** Dựng cảnh [id]; trả về đối tượng có update(t). */
export function buildWorld(scene, id, { quality = 1 } = {}) {
  const p = PRESETS[id] || PRESETS.garden;
  const root = new THREE.Group();
  root.name = 'world';
  scene.add(root);

  // ánh sáng cho nhân vật VRM (MToon dùng đèn của three.js) + uniform dùng chung cho shader toon
  const sun = new THREE.DirectionalLight(p.light, p.lightIntensity);
  sun.position.set(...p.lightDir).multiplyScalar(10);
  const hemi = new THREE.HemisphereLight(p.ambient, p.hemiGround, 1.3);
  root.add(sun, hemi);
  G.uLightDir.value.set(...p.lightDir).normalize();
  G.uLightColor.value.set(p.light);
  G.uAmbient.value.set(p.ambient);
  G.uFogColor.value.set(p.fog); G.uFogNear.value = p.fogNear; G.uFogFar.value = p.fogFar;
  scene.background = new THREE.Color(p.fog);

  const sways = [];
  if (p.sky) {
    const sky = new THREE.Mesh(new THREE.SphereGeometry(90, 48, 24), skyMaterial(p.sky));
    sky.renderOrder = -10; sky.frustumCulled = false;
    root.add(sky);
    const ground = new THREE.Mesh(new THREE.CircleGeometry(70, 64), groundMaterial(p.ground[0], p.ground[1]));
    ground.rotation.x = -Math.PI / 2;
    root.add(ground);
    root.add(grassField(p.grass, Math.round(5200 * quality)));
    root.add(hills(p.hills));
    const trees = [[-3.4, -8, 1.3], [4.6, -11, 1.55], [-9, -15, 1.9], [11, -17, 2.1], [1.6, -19, 1.7]];
    trees.forEach(([x, z, s]) => { const t = makeTree(x, z, s, p.tree); root.add(t); sways.push(t); });
  } else {
    const room = cozyRoom();
    root.add(room);
    sways.push(room);
  }
  for (const q of p.parts) {
    const n = Math.round(q.n * Math.max(0.5, quality));
    root.add(particles(q.kind, n, q.box[0], q.box[1], { color: q.color, color2: q.color2, size: q.size, additive: q.additive }));
  }

  return {
    root, id,
    update(t) {
      for (const s of sways) {
        if (s.userData.crown) s.userData.crown.rotation.z = Math.sin(t * 0.8 + s.userData.phase) * 0.03 + G.uWind.value * 0.05;
        if (s.userData.curtain) s.userData.curtain.rotation.x = Math.sin(t * 0.9) * 0.04 + 0.03;
        if (s.userData.plant) s.userData.plant.rotation.z = Math.sin(t * 0.7) * 0.02;
      }
    },
    dispose() {
      scene.remove(root);
      root.traverse(o => { o.geometry?.dispose?.(); if (o.material && !Array.isArray(o.material)) o.material.dispose(); });
    },
  };
}
