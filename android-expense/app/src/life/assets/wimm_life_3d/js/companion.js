// Nhân vật đồng hành 3D (VRM): nạp mô hình, tư thế + chuyển động viết bằng code trên khung xương chuẩn hoá,
// biểu cảm mượt, chớp mắt, ánh nhìn theo ngón tay, khẩu hình khi nói. Tóc/quần áo tự đung đưa (spring bone của VRM).
import * as THREE from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { VRMLoaderPlugin, VRMUtils } from '@pixiv/three-vrm';

const FINGERS = ['Index', 'Middle', 'Ring', 'Little'].flatMap(f => ['Proximal', 'Intermediate', 'Distal'].flatMap(j => ['left' + f + j, 'right' + f + j]));
const BONES = ['hips', 'spine', 'chest', 'upperChest', 'neck', 'head', 'leftShoulder', 'rightShoulder',
  'leftUpperArm', 'rightUpperArm', 'leftLowerArm', 'rightLowerArm', 'leftHand', 'rightHand',
  'leftUpperLeg', 'rightUpperLeg', 'leftLowerLeg', 'rightLowerLeg', ...FINGERS, 'leftThumbProximal', 'rightThumbProximal'];

// Khớp Mixamo → khớp chuẩn VRM (theo ví dụ chuyển đổi Mixamo của three-vrm, MIT)
const MIXAMO = {
  Hips: 'hips', Spine: 'spine', Spine1: 'chest', Spine2: 'upperChest', Neck: 'neck', Head: 'head',
  LeftShoulder: 'leftShoulder', LeftArm: 'leftUpperArm', LeftForeArm: 'leftLowerArm', LeftHand: 'leftHand',
  RightShoulder: 'rightShoulder', RightArm: 'rightUpperArm', RightForeArm: 'rightLowerArm', RightHand: 'rightHand',
  LeftUpLeg: 'leftUpperLeg', LeftLeg: 'leftLowerLeg', LeftFoot: 'leftFoot', LeftToeBase: 'leftToes',
  RightUpLeg: 'rightUpperLeg', RightLeg: 'rightLowerLeg', RightFoot: 'rightFoot', RightToeBase: 'rightToes',
};
for (const side of ['Left', 'Right']) {
  const s = side.toLowerCase();
  MIXAMO[side + 'HandThumb1'] = s + 'ThumbMetacarpal'; MIXAMO[side + 'HandThumb2'] = s + 'ThumbProximal'; MIXAMO[side + 'HandThumb3'] = s + 'ThumbDistal';
  for (const [m, v] of [['Index', 'Index'], ['Middle', 'Middle'], ['Ring', 'Ring'], ['Pinky', 'Little']]) {
    MIXAMO[side + 'Hand' + m + '1'] = s + v + 'Proximal'; MIXAMO[side + 'Hand' + m + '2'] = s + v + 'Intermediate'; MIXAMO[side + 'Hand' + m + '3'] = s + v + 'Distal';
  }
}

/** Chuyển clip Mixamo (trên khung [asset]) sang khung xương chuẩn hoá của VRM. */
export function retargetMixamo(asset, clip, vrm) {
  const tracks = [];
  const restInv = new THREE.Quaternion(), parentRest = new THREE.Quaternion(), q = new THREE.Quaternion(), v = new THREE.Vector3();
  asset.updateMatrixWorld(true);
  const find = n => asset.getObjectByName(n) || asset.getObjectByName(n.replace('mixamorig', 'mixamorig:'));
  // độ cao hông của chuyển động: vị trí nghỉ, hoặc khung hình đầu của clip nếu vị trí nghỉ bằng 0
  const hipsTrack = clip.tracks.find(t => /Hips\.position$/.test(t.name));
  const motionHips = Math.abs(find('mixamorigHips').position.y) > 1e-3 ? Math.abs(find('mixamorigHips').position.y) : Math.abs(hipsTrack?.values[1] || 1);
  const vrmHipsY = vrm.humanoid.getNormalizedBoneNode('hips').getWorldPosition(v).y;
  const vrmRootY = vrm.scene.getWorldPosition(new THREE.Vector3()).y;
  const scale = Math.abs(vrmHipsY - vrmRootY) / motionHips;
  const v0 = vrm.meta?.metaVersion === '0';
  for (const track of clip.tracks) {
    const [rig, prop] = track.name.split('.');
    const key = rig.replace(/^mixamorig:?/, '');
    const bone = MIXAMO[key];
    const node = bone && vrm.humanoid.getNormalizedBoneNode(bone);
    const src = find(rig.replace(':', ''));
    if (!node || !src) continue;
    src.getWorldQuaternion(restInv).invert();
    src.parent.getWorldQuaternion(parentRest);
    if (track instanceof THREE.QuaternionKeyframeTrack) {
      const vals = track.values.slice();
      for (let i = 0; i < vals.length; i += 4) {
        q.fromArray(vals, i).premultiply(parentRest).multiply(restInv).toArray(vals, i);
      }
      tracks.push(new THREE.QuaternionKeyframeTrack(node.name + '.quaternion', track.times, vals.map((x, i) => (v0 && i % 2 === 0 ? -x : x))));
    } else if (prop === 'position' && bone === 'hips') {
      tracks.push(new THREE.VectorKeyframeTrack(node.name + '.position', track.times, track.values.map((x, i) => (v0 && i % 3 !== 1 ? -x : x) * scale)));
    }
  }
  return new THREE.AnimationClip(clip.name, clip.duration, tracks);
}

/** Động tác chạy bằng chuyển động Mixamo thật: tên clip, thời lượng, biểu cảm. */
const MOCAP = {
  nod: { clip: 'agree', dur: 1.8, expr: { happy: 0.5 } },
  no: { clip: 'headShake', dur: 2.6, expr: { relaxed: 0.3 } },
  sad: { clip: 'sad_pose', dur: 3.2, loop: true, expr: { sad: 0.85 }, sound: 'sad' },
  dance: { clip: 'dance', dur: 9.0, loop: true, expr: { happy: 1.0 }, sound: 'sparkle' },
};

const ease = x => (1 - Math.cos(Math.PI * Math.min(Math.max(x, 0), 1))) / 2;
const bump = (t, a, b) => (t <= a || t >= b) ? 0 : Math.sin(Math.PI * (t - a) / (b - a)); // 0→1→0 trong [a, b]

/** Các động tác. Mỗi động tác ghi đè một phần tư thế; [dur] giây; [expr] biểu cảm kèm theo. */
const ACTIONS = {
  wave: {
    dur: 2.6, expr: { happy: 0.75 },
    pose(P, t) {
      const w = ease(t / 0.35) * (1 - ease((t - 2.2) / 0.4));
      P.rightUpperArm.z += (0.1 - P.rightUpperArm.z) * w;     // tay phải giơ ngang
      P.rightUpperArm.y += -0.35 * w;
      P.rightLowerArm.z += (-1.55 + Math.sin(t * 11) * 0.38 - P.rightLowerArm.z) * w; // cẳng tay dựng đứng, vẫy
      P.rightHand.x += -0.2 * w;
      P.head.z += 0.12 * w; P.spine.z += -0.05 * w;
    },
  },
  cheer: {
    dur: 2.2, expr: { happy: 1.0 }, sound: 'jump',
    pose(P, t) {
      const w = ease(t / 0.25) * (1 - ease((t - 1.9) / 0.3));
      P.leftUpperArm.z += (1.25 - P.leftUpperArm.z) * w; P.rightUpperArm.z += (-1.25 - P.rightUpperArm.z) * w;
      P.leftLowerArm.z += 0.35 * w; P.rightLowerArm.z += -0.35 * w;
      P.leftUpperArm.y += Math.sin(t * 9) * 0.15 * w; P.rightUpperArm.y += -Math.sin(t * 9) * 0.15 * w;
      P.hipsY += (bump(t, 0.25, 0.65) + bump(t, 0.85, 1.25) * 0.7) * 0.16;
      P.spine.x += -0.08 * w; P.head.x += -0.12 * w;
    },
  },
  nod: {
    dur: 1.4, expr: { happy: 0.45 },
    pose(P, t) { P.head.x += Math.sin(Math.min(t, 1.2) / 1.2 * Math.PI * 2) * 0.22; P.neck.x += bump(t, 0, 1.2) * 0.08; },
  },
  think: {
    dur: 3.4, expr: { relaxed: 0.25 }, sound: 'think',
    pose(P, t) {
      const w = ease(t / 0.45) * (1 - ease((t - 3.0) / 0.4));
      // tay phải đưa lên cằm
      P.rightUpperArm.z += (1.1 - P.rightUpperArm.z) * w; P.rightUpperArm.y += (1.12 - P.rightUpperArm.y) * w;
      P.rightLowerArm.z += (-0.5 - P.rightLowerArm.z) * w; P.rightLowerArm.y += (2.5 - P.rightLowerArm.y) * w;
      P.rightHand.z += 0.3 * w;
      // tay trái khoanh dưới
      P.leftUpperArm.y += -0.45 * w; P.leftLowerArm.y += -1.4 * w;
      P.head.z += 0.16 * w; P.head.x += -0.08 * w; P.neck.y += 0.12 * w;
      P.lookUp = 0.6 * w;
    },
  },
  stretch: {
    dur: 3.0, expr: { aa: 0.55, relaxed: 0.6 },
    pose(P, t) {
      const w = ease(t / 0.6) * (1 - ease((t - 2.4) / 0.6));
      P.leftUpperArm.z += (1.5 - P.leftUpperArm.z) * w; P.rightUpperArm.z += (-1.5 - P.rightUpperArm.z) * w;
      P.leftLowerArm.z += 0.15 * w; P.rightLowerArm.z += -0.15 * w;
      P.spine.x += -0.14 * w; P.chest.x += -0.1 * w; P.head.x += -0.25 * w;
      P.spine.z += Math.sin(t * 1.4) * 0.06 * w;
      P.hipsY += 0.025 * w;
    },
  },
  bow: {
    dur: 2.4, expr: { happy: 0.6 },
    pose(P, t) {
      const w = ease(t / 0.5) * (1 - ease((t - 1.7) / 0.6));
      P.spine.x += 0.32 * w; P.chest.x += 0.12 * w; P.head.x += 0.1 * w;
      P.leftUpperArm.y += -0.25 * w; P.rightUpperArm.y += 0.25 * w;
      P.leftLowerArm.y += -0.5 * w; P.rightLowerArm.y += 0.5 * w;
    },
  },
  sad: {
    dur: 3.2, expr: { sad: 0.85 }, sound: 'sad',
    pose(P, t) {
      const w = ease(t / 0.6) * (1 - ease((t - 2.6) / 0.6));
      P.head.x += 0.28 * w; P.neck.x += 0.08 * w; P.spine.x += 0.08 * w;
      P.leftShoulder.z += -0.12 * w; P.rightShoulder.z += 0.12 * w;
      P.leftUpperArm.z += -0.12 * w; P.rightUpperArm.z += 0.12 * w;
      P.leftUpperArm.y += -0.2 * w; P.rightUpperArm.y += 0.2 * w;
      P.leftLowerArm.y += -0.9 * w; P.rightLowerArm.y += 0.9 * w;
    },
  },
  clap: {
    dur: 2.4, expr: { happy: 1.0 }, sound: 'sparkle',
    pose(P, t) {
      const w = ease(t / 0.3) * (1 - ease((t - 2.0) / 0.4));
      const c = Math.max(0, Math.sin(t * 13)) * 0.18;
      P.leftUpperArm.z += (0.85 - P.leftUpperArm.z) * w * 0.5; P.rightUpperArm.z += (-0.85 - P.rightUpperArm.z) * w * 0.5;
      P.leftUpperArm.y += (-0.95 + c) * w; P.rightUpperArm.y += (0.95 - c) * w;
      P.leftLowerArm.y += -0.9 * w; P.rightLowerArm.y += 0.9 * w;
      P.hipsY += Math.abs(Math.sin(t * 6.5)) * 0.025 * w;
    },
  },
  surprised: {
    dur: 1.6, expr: { surprised: 1.0 }, sound: 'pop',
    pose(P, t) {
      const w = ease(t / 0.12) * (1 - ease((t - 1.2) / 0.4));
      P.hipsY += bump(t, 0, 0.35) * 0.09;
      P.spine.x += -0.1 * w; P.head.x += -0.06 * w;
      P.leftUpperArm.z += 0.45 * w; P.rightUpperArm.z += -0.45 * w;
      P.leftLowerArm.z += 0.5 * w; P.rightLowerArm.z += -0.5 * w;
    },
  },
  giggle: {
    dur: 1.8, expr: { happy: 1.0 }, sound: 'heart',
    pose(P, t) {
      const w = ease(t / 0.2) * (1 - ease((t - 1.4) / 0.4));
      P.spine.z += Math.sin(t * 10) * 0.05 * w; P.head.z += Math.sin(t * 10 + 1) * 0.08 * w;
      P.leftUpperArm.y += -0.5 * w; P.rightUpperArm.y += 0.5 * w;
      P.leftLowerArm.y += -1.7 * w; P.rightLowerArm.y += 1.7 * w;
      P.hipsY += Math.abs(Math.sin(t * 10)) * 0.012 * w;
    },
  },
};
export const ACTION_NAMES = [...new Set([...Object.keys(ACTIONS), ...Object.keys(MOCAP)])];
export { ACTIONS };

const VISEME = { a: 'aa', á: 'aa', à: 'aa', ả: 'aa', ã: 'aa', ạ: 'aa', ă: 'aa', â: 'aa', e: 'ee', ê: 'ee', é: 'ee', è: 'ee', ế: 'ee', ề: 'ee', i: 'ih', í: 'ih', ì: 'ih', y: 'ih', o: 'oh', ô: 'oh', ơ: 'oh', ó: 'oh', ò: 'oh', ố: 'oh', ồ: 'oh', ờ: 'oh', ớ: 'oh', u: 'ou', ư: 'ou', ú: 'ou', ù: 'ou', ứ: 'ou', ừ: 'ou' };

export class Companion {
  constructor(scene, audio) {
    this.scene = scene;
    this.audio = audio;
    this.vrm = null;
    this.cur = null;          // tư thế hiện tại (đã làm mượt)
    this.action = null;
    this.actionT = 0;
    this.mood = {};           // biểu cảm nền (neutral, sad…)
    this.exprNow = {};
    this.lookTarget = new THREE.Object3D();
    this.blinkNext = 1.5; this.blinkT = -1;
    this.speech = null;
    this.headWorld = new THREE.Vector3();
    this.idleNext = 7;
    this.wProc = 1; // 1 = tư thế viết bằng code, 0 = chuyển động Mixamo
  }

  async load(url, onProgress) {
    const res = await fetch(url);
    if (!res.ok) throw new Error('Không tải được nhân vật (' + res.status + ')');
    const total = +res.headers.get('Content-Length') || 0;
    const reader = res.body.getReader();
    const chunks = []; let got = 0;
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      chunks.push(value); got += value.length;
      onProgress?.(got, total);
    }
    const buf = new Uint8Array(got); let off = 0;
    for (const c of chunks) { buf.set(c, off); off += c.length; }
    const loader = new GLTFLoader();
    loader.register(p => new VRMLoaderPlugin(p));
    const gltf = await loader.parseAsync(buf.buffer, '');
    const vrm = gltf.userData.vrm;
    VRMUtils.removeUnnecessaryVertices(gltf.scene);
    VRMUtils.combineSkeletons(gltf.scene);
    VRMUtils.rotateVRM0(vrm);
    vrm.scene.traverse(o => { o.frustumCulled = false; });
    this.scene.add(vrm.scene);
    this.vrm = vrm;
    vrm.lookAt.target = this.lookTarget;
    this.lookTarget.position.set(0, 1.4, 3);
    this.cur = this.restPose();
    vrm.scene.traverse(o => { if (o.isMesh) { o.castShadow = true; } });
    return vrm;
  }

  /** Nạp các file chuyển động Mixamo (chỉ khung xương + clip) và chuyển sang khung VRM. */
  async loadMotions(urls) {
    const loader = new GLTFLoader();
    const assets = await Promise.all(urls.map(u => loader.loadAsync(u)));
    // chỉ gắn bộ trộn khi mọi clip đã chuyển đổi xong (tránh khung hình dở dang)
    const mixer = new THREE.AnimationMixer(this.vrm.scene);
    const clips = {};
    for (const g of assets) {
      for (const c of g.animations) {
        if (c.name === 'Take 001' || (c.duration < 0.05 && c.name !== 'sad_pose')) continue;
        clips[c.name] = mixer.clipAction(retargetMixamo(g.scene, c, this.vrm));
      }
    }
    this.clips = clips;
    this.base = clips.idle;
    this.base?.play();
    this.mixer = mixer;
  }

  restPose() {
    const P = {};
    for (const b of BONES) P[b] = { x: 0, y: 0, z: 0 };
    P.hipsY = 0; P.hipsX = 0; P.lookUp = 0;
    return P;
  }

  /** Tư thế nghỉ + thở + dồn trọng tâm + tay buông tự nhiên. */
  idlePose(t) {
    const P = this.restPose();
    const breath = Math.sin(t * 1.7);
    const sway = Math.sin(t * 0.45);
    P.leftUpperArm.z = -1.22 - breath * 0.015; P.rightUpperArm.z = 1.22 + breath * 0.015;
    P.leftUpperArm.y = -0.12; P.rightUpperArm.y = 0.12;
    P.leftLowerArm.y = -0.22; P.rightLowerArm.y = 0.22;
    P.leftHand.z = -0.1; P.rightHand.z = 0.1;
    P.chest.x = breath * 0.018; P.spine.x = 0.02;
    P.leftShoulder.z = breath * 0.012; P.rightShoulder.z = -breath * 0.012;
    P.hipsX = sway * 0.018; P.hips.z = sway * 0.025; P.spine.z = -sway * 0.03; P.chest.z = -sway * 0.012;
    P.leftUpperLeg.z = -sway * 0.02; P.rightUpperLeg.z = -sway * 0.02;
    P.head.z = Math.sin(t * 0.6) * 0.03; P.head.x = Math.sin(t * 0.37) * 0.02;
    P.hipsY = breath * 0.003;
    // ngón tay cong nhẹ tự nhiên (mô hình gốc ở tư thế chữ T, ngón duỗi thẳng)
    for (const f of FINGERS) P[f].z = (f.startsWith('left') ? -1 : 1) * (f.endsWith('Proximal') ? 0.35 : 0.45);
    P.leftThumbProximal.y = -0.35; P.rightThumbProximal.y = 0.35;
    return P;
  }

  play(name) {
    const m = MOCAP[name];
    if (m && this.clips?.[m.clip]) {
      const act = this.clips[m.clip];
      this.mocap?.fadeOut(0.35);
      act.reset().setLoop(m.loop ? THREE.LoopRepeat : THREE.LoopOnce, Infinity);
      act.clampWhenFinished = true;
      act.fadeIn(0.35).play();
      this.base?.fadeOut(0.35);
      this.mocap = act; this.mocapDef = m; this.mocapT = 0;
      this.action = null;
      if (m.sound) this.audio?.sfx(m.sound);
      return;
    }
    const a = ACTIONS[name];
    if (!a) return;
    this.endMocap();
    this.action = a; this.actionT = 0;
    if (a.sound) this.audio?.sfx(a.sound);
    if (name === 'wave') this.audio?.sfx('wave');
  }

  endMocap() {
    if (!this.mocap) return;
    this.mocap.fadeOut(0.4);
    this.base?.reset().fadeIn(0.4).play();
    this.mocap = null; this.mocapDef = null;
  }

  /** Biểu cảm nền (giữ đến khi đổi): neutral, happy, sad, relaxed, surprised, angry. */
  setMood(name, weight = 1) { this.mood = name === 'neutral' ? {} : { [name]: weight }; }

  /** Nói một câu: khẩu hình theo nguyên âm + giọng bập bẹ. onChar(text đã hiện) để vẽ bong bóng. */
  say(text, onChar) {
    this.speech = { text, i: 0, acc: 0, onChar, shown: '' };
  }

  look(worldPoint) {
    if (worldPoint) this.lookTarget.position.copy(worldPoint);
    this.lookHold = 2.5;
  }

  update(dt, t, camera) {
    const vrm = this.vrm;
    if (!vrm) return;
    // ---- tư thế
    const P = this.idlePose(t);
    const exprTarget = { ...this.mood };
    if (this.mocap) {
      this.mocapT += dt;
      for (const [k, v] of Object.entries(this.mocapDef.expr || {})) exprTarget[k] = Math.max(exprTarget[k] || 0, v);
      if (this.mocapT >= this.mocapDef.dur) this.endMocap();
    } else if (this.action) {
      this.actionT += dt;
      this.action.pose(P, this.actionT);
      for (const [k, v] of Object.entries(this.action.expr || {})) exprTarget[k] = Math.max(exprTarget[k] || 0, v * Math.min(1, this.actionT / 0.2) * Math.min(1, (this.action.dur - this.actionT) / 0.3));
      if (this.actionT >= this.action.dur) this.action = null;
    } else if ((this.idleNext -= dt) <= 0) {
      // việc nhỏ khi rảnh: gật gù, nghiêng đầu, vươn vai nhẹ
      this.idleNext = 7 + Math.random() * 6;
      this.play(['nod', 'giggle', 'stretch', 'think', 'no'][Math.floor(Math.random() * 5)]);
    }
    // ánh nhìn: theo camera, hoặc theo chỗ vừa chạm
    this.lookHold = (this.lookHold || 0) - dt;
    if (this.lookHold <= 0) this.lookTarget.position.lerp(camera.position.clone().add(new THREE.Vector3(Math.sin(t * 0.3) * 0.4, -0.1 + P.lookUp, 0)), 0.04);
    else if (P.lookUp) this.lookTarget.position.y += P.lookUp * 0.02;
    const hm = vrm.humanoid.getNormalizedBoneNode('head');
    hm.getWorldPosition(this.headWorld);
    const to = this.lookTarget.position.clone().sub(this.headWorld);
    const yaw = Math.max(-0.7, Math.min(0.7, Math.atan2(to.x, to.z)));
    const pitch = Math.max(-0.35, Math.min(0.35, -Math.atan2(to.y, Math.hypot(to.x, to.z))));
    P.neck.y += yaw * 0.35; P.head.y += yaw * 0.4; P.neck.x += pitch * 0.3; P.head.x += pitch * 0.35;
    P.chest.y += yaw * 0.12;

    // làm mượt về tư thế đích (tự nhiên như có quán tính)
    const k = 1 - Math.exp(-dt * 12);
    const C = this.cur;
    const hips = vrm.humanoid.getNormalizedBoneNode('hips');
    if (!this.hipsRest) this.hipsRest = hips.position.clone();
    // chuyển động Mixamo chạy trước, rồi hoà với tư thế viết bằng code theo trọng số wProc
    const useMocap = !!this.mixer && !this.action;
    this.wProc = this.mixer ? this.wProc + ((useMocap ? 0 : 1) - this.wProc) * (1 - Math.exp(-dt * 8)) : 1;
    this.mixer?.update(dt);
    const qp = this._q || (this._q = new THREE.Quaternion()), e = this._e || (this._e = new THREE.Euler());
    for (const b of BONES) {
      const c = C[b], p = P[b];
      c.x += (p.x - c.x) * k; c.y += (p.y - c.y) * k; c.z += (p.z - c.z) * k;
      const node = vrm.humanoid.getNormalizedBoneNode(b);
      if (!node) continue;
      qp.setFromEuler(e.set(c.x, c.y, c.z));
      if (this.wProc >= 0.999) node.quaternion.copy(qp);
      else node.quaternion.slerp(qp, this.wProc);
    }
    // ánh nhìn: quay cổ/đầu thêm về phía mục tiêu (chồng lên cả chuyển động Mixamo)
    if (this.wProc < 0.999) {
      const look = (1 - this.wProc);
      vrm.humanoid.getNormalizedBoneNode('neck')?.quaternion.multiply(qp.setFromEuler(e.set(pitch * 0.3 * look, yaw * 0.35 * look, 0)));
      hm.quaternion.multiply(qp.setFromEuler(e.set(pitch * 0.35 * look, yaw * 0.4 * look, 0)));
    }
    C.hipsY += (P.hipsY - C.hipsY) * Math.min(1, k * 1.6);
    C.hipsX += (P.hipsX - C.hipsX) * k;
    const hx = this.hipsRest.x + C.hipsX, hy = this.hipsRest.y + C.hipsY, hz = this.hipsRest.z;
    if (this.wProc >= 0.999 || !this.mixer) hips.position.set(hx, hy, hz);
    else hips.position.lerp(new THREE.Vector3(hx, hy, hz), this.wProc);

    // ---- chớp mắt tự nhiên (thỉnh thoảng chớp đôi)
    this.blinkNext -= dt;
    if (this.blinkNext <= 0 && this.blinkT < 0) { this.blinkT = 0; this.blinkNext = 2 + Math.random() * 3.5; this.doubleBlink = Math.random() < 0.2; }
    let blink = 0;
    if (this.blinkT >= 0) {
      this.blinkT += dt;
      const bt = this.blinkT;
      blink = bump(bt, 0, 0.16) + (this.doubleBlink ? bump(bt, 0.24, 0.4) : 0);
      if (bt > (this.doubleBlink ? 0.42 : 0.18)) this.blinkT = -1;
    }
    const happyish = (exprTarget.happy || 0) + (exprTarget.relaxed || 0);
    exprTarget.blink = Math.max(exprTarget.blink || 0, blink * (1 - Math.min(1, happyish)));

    // ---- nói: khẩu hình theo nguyên âm + giọng bập bẹ
    if (this.speech) {
      const s = this.speech;
      s.acc += dt;
      while (s.acc > 0.055 && s.i < s.text.length) {
        s.acc -= 0.055;
        const ch = s.text[s.i++];
        s.shown += ch;
        s.onChar?.(s.shown, false);
        const v = VISEME[ch.toLowerCase()];
        s.vis = v || null; s.visT = 0.09;
        if (v || /[a-zđ]/i.test(ch)) { if (s.i % 2 === 0) this.audio?.blip(ch, 1.25); }
      }
      s.visT -= dt;
      if (s.vis && s.visT > 0) exprTarget[s.vis] = Math.max(exprTarget[s.vis] || 0, 0.75);
      if (s.i >= s.text.length && s.acc > 2.2) { s.onChar?.(s.shown, true); this.speech = null; }
    }

    // ---- biểu cảm mượt
    const em = vrm.expressionManager;
    const names = new Set([...Object.keys(this.exprNow), ...Object.keys(exprTarget)]);
    for (const n of names) {
      const target = exprTarget[n] || 0;
      const rate = n === 'blink' ? 40 : (['aa', 'ih', 'ou', 'ee', 'oh'].includes(n) ? 22 : 8);
      const v = (this.exprNow[n] || 0) + (target - (this.exprNow[n] || 0)) * (1 - Math.exp(-dt * rate));
      this.exprNow[n] = v;
      em?.setValue(n, v);
    }
    vrm.update(dt); // spring bone (tóc, áo), ánh nhìn, ràng buộc
  }

  /** Toạ độ màn hình phía trên đầu (để đặt bong bóng thoại). */
  headScreen(camera, w, h) {
    const p = this.headWorld.clone().add(new THREE.Vector3(0, 0.32, 0)).project(camera);
    return { x: (p.x + 1) / 2 * w, y: (1 - p.y) / 2 * h };
  }

  /** Chạm trúng nhân vật? Trả về 'head' | 'body' | null. */
  hitTest(raycaster) {
    if (!this.vrm) return null;
    const hits = raycaster.intersectObject(this.vrm.scene, true);
    if (!hits.length) return null;
    return hits[0].point.y > this.headWorld.y - 0.12 ? 'head' : 'body';
  }
}
