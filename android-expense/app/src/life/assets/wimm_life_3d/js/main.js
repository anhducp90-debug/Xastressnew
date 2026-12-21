// WIMM LIFE 3D — khởi động: renderer WebGL2, cảnh, nhân vật, âm thanh, giao diện và cầu nối với app Android.
import * as THREE from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import { G, glowMaterial } from './shaders.js';
import { buildRealWorld } from './realworld.js';
import { Companion, ACTIONS } from './companion.js';
import { AudioEngine } from './audio.js';

const $ = id => document.getElementById(id);
const canvas = $('c');

// ---------------------------------------------------------------- WebGL2
const gl = canvas.getContext('webgl2', { antialias: true, alpha: false });
if (!gl) {
  $('ltext').textContent = 'Thiết bị này chưa hỗ trợ WebGL2 nên chưa xem được cảnh 3D.';
  window.WimmAndroid?.post?.(JSON.stringify({ type: 'unsupported' }));
  throw new Error('WebGL2 unsupported');
}
const weak = (navigator.hardwareConcurrency || 4) <= 4 || Math.min(screen.width, screen.height) < 500;
const quality = weak ? 0.55 : 1;
const renderer = new THREE.WebGLRenderer({ canvas, context: gl, antialias: true });
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, weak ? 1.5 : 2));
renderer.outputColorSpace = THREE.SRGBColorSpace;
renderer.toneMapping = THREE.NeutralToneMapping; // giữ màu da/tóc anime, vẫn có dải sáng HDR
renderer.shadowMap.enabled = true;
renderer.shadowMap.type = THREE.PCFSoftShadowMap;

const scene = new THREE.Scene();
const camera = new THREE.PerspectiveCamera(32, 1, 0.1, 200);
camera.position.set(0.45, 1.3, 4.6);
const controls = new OrbitControls(camera, canvas);
controls.target.set(0, 0.92, 0);
controls.enablePan = false; controls.enableDamping = true; controls.dampingFactor = 0.08;
controls.minDistance = 1.5; controls.maxDistance = 8;
controls.minPolarAngle = 0.9; controls.maxPolarAngle = 1.62;
controls.update();

function resize() {
  const w = window.innerWidth, h = window.innerHeight;
  renderer.setSize(w, h, false);
  camera.aspect = w / h;
  // màn hình dọc (điện thoại): lùi camera để thấy cả người
  camera.fov = w < h ? 40 : 30;
  // màn hình dọc: hạ nhân vật xuống để chừa chỗ cho thanh trên và bong bóng thoại
  controls.target.y = w < h ? 1.08 : 0.92;
  camera.updateProjectionMatrix();
}
addEventListener('resize', resize); resize();

// ---------------------------------------------------------------- Âm thanh, cảnh, nhân vật
const audio = new AudioEngine();
const companion = new Companion(scene, audio);
let world = null;
let state = { scene: 'garden', muted: false };

const SCENE_LABELS = { garden: 'Vườn', sunset: 'Hoàng hôn', night: 'Đêm', room: 'Phòng' };
let sceneToken = 0;
async function setScene(id) {
  if (!SCENE_LABELS[id]) return;
  const token = ++sceneToken;
  document.querySelectorAll('#scenes button').forEach(b => b.setAttribute('aria-busy', b.dataset.id === id));
  const next = await buildRealWorld(scene, renderer, id, { quality });
  if (token !== sceneToken) { next.dispose(); return; }
  world?.dispose();
  world = next;
  window.__wimm.world = next;
  state.scene = id;
  audio.setScene(id);
  document.querySelectorAll('#scenes button').forEach(b => b.setAttribute('aria-pressed', b.dataset.id === id));
  saveState();
}

$('scenes').innerHTML = Object.entries(SCENE_LABELS).map(([id, l]) => `<button data-id="${id}" aria-pressed="false">${l}</button>`).join('');
$('scenes').addEventListener('click', e => { const b = e.target.closest('button'); if (b) { setScene(b.dataset.id); audio.sfx('pop'); } });

const ICON_ON = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M4 9v6h4l5 4V5L8 9H4z"/><path d="M16.5 8.5a5 5 0 010 7M19 6a8.5 8.5 0 010 12"/></svg>';
const ICON_OFF = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M4 9v6h4l5 4V5L8 9H4z"/><path d="M17 9l5 6M22 9l-5 6"/></svg>';
function setMuted(m) {
  state.muted = m; audio.setMuted(m);
  $('snd').innerHTML = m ? ICON_OFF : ICON_ON;
  $('snd').setAttribute('aria-pressed', m);
  saveState();
}
$('snd').addEventListener('click', () => { audio.start(); setMuted(!state.muted); });

// ---------------------------------------------------------------- Bong bóng thoại + hiệu ứng nổi
let bubbleHide = 0;
function say(text) {
  const b = $('bubble');
  companion.say(text, (shown, done) => {
    b.textContent = shown; b.classList.add('on');
    if (done) bubbleHide = performance.now() + 600;
  });
  bubbleHide = 0;
}
const HEART = '<svg viewBox="0 0 24 24"><path fill="#f06d86" d="M12 21s-7.5-4.6-9.6-9.3C.9 8.4 3 5 6.4 5c2 0 3.3 1.1 4 2.2.7-1.1 2-2.2 4-2.2C17.9 5 20 8.4 18.6 11.7 16.5 16.4 12 21 12 21z"/></svg>';
const STAR = '<svg viewBox="0 0 24 24"><path fill="#f5c64f" d="M12 2l2.6 6.9L22 9.6l-5.6 4.8L18.2 22 12 18l-6.2 4 1.8-7.6L2 9.6l7.4-.7z"/></svg>';
function burst(kind, n = 5) {
  const p = companion.headScreen(camera, innerWidth, innerHeight);
  for (let i = 0; i < n; i++) {
    const d = document.createElement('div');
    d.className = 'fx'; d.innerHTML = kind === 'heart' ? HEART : STAR;
    d.style.left = (p.x + (Math.random() - 0.5) * 60) + 'px';
    d.style.top = (p.y + 20 + Math.random() * 30) + 'px';
    d.style.setProperty('--dx', ((Math.random() - 0.5) * 90) + 'px');
    d.style.animationDelay = (i * 0.08) + 's';
    document.body.appendChild(d);
    setTimeout(() => d.remove(), 1800);
  }
}

// cột sáng khi lên cấp
let pillar = null, pillarT = 0;
function levelUpFx() {
  if (!pillar) {
    pillar = new THREE.Mesh(new THREE.PlaneGeometry(1.4, 3.2), glowMaterial('#ffe7a0', 0.9, 1));
    pillar.position.set(0, 1.5, 0.1);
    scene.add(pillar);
  }
  pillarT = 2.2;
}

// ---------------------------------------------------------------- Động tác & sự kiện tài chính
const ACTS = [['wave', 'Vẫy tay'], ['dance', 'Nhảy'], ['cheer', 'Cổ vũ'], ['clap', 'Vỗ tay'], ['nod', 'Gật đầu'], ['no', 'Lắc đầu'], ['think', 'Suy nghĩ'], ['stretch', 'Vươn vai'], ['bow', 'Cúi chào'], ['sad', 'Buồn']];
$('acts').insertAdjacentHTML('beforeend', ACTS.map(([id, l]) => `<button data-a="${id}">${l}</button>`).join(''));
$('acts').addEventListener('click', e => {
  const b = e.target.closest('button'); if (!b) return;
  audio.start(); companion.play(b.dataset.a);
});

/** Phản ứng với sự kiện tài chính của WIMM (app gọi WIMM.event(...)). */
const EVENTS = {
  saving: { label: 'Tiết kiệm 20%', act: 'cheer', sfx: 'coin', fx: 'star', line: 'Tháng này bạn để dành được 20% thu nhập! Giỏi quá đi!' },
  expense: { label: 'Ghi khoản chi', act: 'nod', sfx: 'pop', line: 'Đã ghi khoản chi 3.000 ₽ mua quần áo. Mình vẫn trong ngân sách nhé!' },
  over: { label: 'Vượt ngân sách', act: 'sad', line: 'Tuần này mình chi hơi quá rồi… Không sao, tuần sau cùng cố gắng nha!' },
  debt: { label: 'Trả xong nợ', act: 'clap', sfx: 'sparkle', fx: 'heart', line: 'Trả xong khoản nợ rồi! Nhẹ cả người luôn!' },
  level: { label: 'Lên cấp', act: 'dance', sfx: 'levelup', fx: 'star', line: 'Lên cấp 5 rồi! Mở khoá bộ trang phục mới đó!' },
};
$('fin').insertAdjacentHTML('beforeend', Object.entries(EVENTS).map(([id, e]) => `<button data-e="${id}">${e.label}</button>`).join(''));
$('fin').addEventListener('click', e => { const b = e.target.closest('button'); if (b) { audio.start(); financeEvent(b.dataset.e); } });

function financeEvent(id, line) {
  const e = EVENTS[id]; if (!e) return;
  companion.play(e.act);
  if (e.sfx) audio.sfx(e.sfx);
  if (e.fx) burst(e.fx, 7);
  if (id === 'level') levelUpFx();
  if (id === 'over') { companion.setMood('sad', 0.5); setTimeout(() => companion.setMood('neutral'), 5000); }
  say(line || e.line);
}

// ---------------------------------------------------------------- Chạm vào nhân vật
const ray = new THREE.Raycaster(), ndc = new THREE.Vector2();
let downAt = null;
canvas.addEventListener('pointerdown', e => { downAt = { x: e.clientX, y: e.clientY, t: performance.now() }; });
canvas.addEventListener('pointerup', e => {
  if (!downAt || Math.hypot(e.clientX - downAt.x, e.clientY - downAt.y) > 8 || performance.now() - downAt.t > 450) return;
  audio.start();
  ndc.set(e.clientX / innerWidth * 2 - 1, -(e.clientY / innerHeight) * 2 + 1);
  ray.setFromCamera(ndc, camera);
  const hit = companion.hitTest(ray);
  // nhìn theo chỗ chạm
  companion.look(ray.ray.at(2.2, new THREE.Vector3()));
  if (hit === 'head') {
    companion.play('giggle'); burst('heart', 6); audio.sfx('heart');
    say(['Hihi, nhột quá!', 'Được xoa đầu vui ghê!', 'Cảm ơn bạn nha!'][Math.floor(Math.random() * 3)]);
  } else if (hit === 'body') {
    const r = Math.random();
    if (r < 0.4) { companion.play('wave'); say('Chào bạn! Hôm nay chi tiêu thế nào rồi?'); }
    else if (r < 0.7) { companion.play('surprised'); say('Ối! Làm mình giật cả mình!'); }
    else { companion.play('clap'); say('Cùng giữ ngân sách thật tốt nhé!'); }
  }
  window.WimmAndroid?.post?.(JSON.stringify({ type: 'tap', part: hit }));
});

// ---------------------------------------------------------------- Vòng lặp
const clock = new THREE.Clock();
let t = 0;
function frame() {
  const dt = Math.min(clock.getDelta(), 1 / 20);
  t += dt;
  G.uTime.value = t;
  // gió: sóng chậm + cơn giật
  const gust = Math.max(0, Math.sin(t * 0.23) - 0.6) * 2.5;
  G.uWind.value = Math.max(-1, Math.min(1, Math.sin(t * 0.7) * 0.45 + Math.sin(t * 1.9 + 1) * 0.2 + gust * 0.6));
  controls.update();
  world?.update(t);
  companion.update(dt, t, camera);
  if (pillar) {
    pillarT -= dt;
    pillar.visible = pillarT > 0;
    pillar.material.uniforms.uOpacity.value = Math.max(0, Math.min(1, pillarT)) * 0.9;
    pillar.lookAt(camera.position.x, pillar.position.y, camera.position.z);
  }
  const b = $('bubble');
  if (b.classList.contains('on')) {
    const p = companion.headScreen(camera, innerWidth, innerHeight);
    b.style.left = Math.max(90, Math.min(innerWidth - 90, p.x)) + 'px';
    const minTop = document.querySelector('.top').getBoundingClientRect().bottom + b.offsetHeight + 10;
    b.style.top = Math.max(minTop, p.y) + 'px';
    if (bubbleHide && performance.now() > bubbleHide) { b.classList.remove('on'); bubbleHide = 0; }
  }
  renderer.render(scene, camera);
  requestAnimationFrame(frame);
}

// ---------------------------------------------------------------- Lưu trạng thái giữa các lần tải lại trang
function saveState() { try { window.claude?.hot?.snapshot?.(() => ({ ...state })); } catch (e) {} }

// ---------------------------------------------------------------- Cầu nối với app Android (WebView)
window.__wimm = { companion, ACTIONS };
window.WIMM = {
  setScene, setMuted,
  play: name => companion.play(name),
  say,
  setMood: (m, w) => companion.setMood(m, w),
  event: financeEvent,
};

async function boot(saved = {}) {
  state = { ...state, ...saved };
  setMuted(!!state.muted);
  requestAnimationFrame(frame);
  try {
    $('ltext').textContent = 'Đang tải khung cảnh…';
    await setScene(state.scene);
    $('ltext').textContent = 'Đang tải bạn đồng hành…';
    await companion.load('./models/companion.vrm', (got, total) => {
      $('lbar').style.width = total ? (got / total * 100).toFixed(0) + '%' : '60%';
      $('lbytes').textContent = (got / 1048576).toFixed(1) + (total ? ' / ' + (total / 1048576).toFixed(1) : '') + ' MB';
    });
  } catch (e) {
    $('ltext').textContent = 'Không tải được: ' + e.message;
    console.error(e);
    return;
  }
  try {
    $('ltext').textContent = 'Đang tải chuyển động…';
    await companion.loadMotions(['./motions/motions_xbot.glb', './motions/motions_samba.glb']);
  } catch (e) { console.warn('Không tải được chuyển động Mixamo, dùng chuyển động viết bằng code', e); }
  $('loading').classList.add('hide');
  $('start').classList.remove('hide');
  window.WimmAndroid?.post?.(JSON.stringify({ type: 'ready' }));
}

$('go').addEventListener('click', async () => {
  $('start').classList.add('hide');
  try { await audio.start(); audio.setMuted(state.muted); audio.setScene(state.scene); } catch (e) { console.warn(e); }
  audio.sfx('sparkle');
  companion.play('wave');
  say('Chào bạn! Mình là bạn đồng hành của WIMM. Cùng quản lý chi tiêu nhé!');
});

const hot = window.claude?.hot;
if (hot?.ready) hot.ready(d => boot(d || {})); else boot(hot?.data || {});
