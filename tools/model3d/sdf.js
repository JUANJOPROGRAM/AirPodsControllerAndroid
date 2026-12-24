'use strict';
// Formas como funciones de distancia (negativa dentro). Unidades en milímetros.
// Ejes: +X hacia la derecha, +Y arriba, +Z hacia el frente.

const len = Math.hypot;
const clamp = (v, a, b) => (v < a ? a : v > b ? b : v);
const smin = (a, b, k) => { const h = clamp(0.5 + 0.5 * (b - a) / k, 0, 1); return b + (a - b) * h - k * h * (1 - h); };
const smax = (a, b, k) => -smin(-a, -b, k);
const norm = (v) => { const l = len(v[0], v[1], v[2]); return [v[0] / l, v[1] / l, v[2] / l]; };
const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];

function ellipsoid(x, y, z, rx, ry, rz) {
  const k0 = len(x / rx, y / ry, z / rz);
  const k1 = len(x / (rx * rx), y / (ry * ry), z / (rz * rz));
  return k1 > 1e-9 ? k0 * (k0 - 1) / k1 : -Math.min(rx, ry, rz);
}

// Distancia a un polígono 2D (para el perfil de revolución de la almohadilla).
function polygon(px, py, v) {
  let d = (px - v[0][0]) ** 2 + (py - v[0][1]) ** 2;
  let s = 1;
  for (let i = 0, j = v.length - 1; i < v.length; j = i, i++) {
    const ex = v[j][0] - v[i][0], ey = v[j][1] - v[i][1];
    const wx = px - v[i][0], wy = py - v[i][1];
    const h = clamp((wx * ex + wy * ey) / (ex * ex + ey * ey), 0, 1);
    d = Math.min(d, (wx - ex * h) ** 2 + (wy - ey * h) ** 2);
    const c1 = py >= v[i][1], c2 = py < v[j][1], c3 = ex * wy > ey * wx;
    if ((c1 && c2 && c3) || (!c1 && !c2 && !c3)) s = -s;
  }
  return s * Math.sqrt(d);
}

// ---------------------------------------------------------------- audífono izquierdo
const STEM_A = [-4.75, -1.0, 0.0];
const STEM_B = [-2.9, -23.0, 0.5];
const STEM_LEN = len(STEM_B[0] - STEM_A[0], STEM_B[1] - STEM_A[1], STEM_B[2] - STEM_A[2]);
const STEM_U = norm([STEM_B[0] - STEM_A[0], STEM_B[1] - STEM_A[1], STEM_B[2] - STEM_A[2]]);

const TIP_D = norm([1, -0.08, -0.2]);           // eje de la almohadilla, diagonal hacia dentro
const TIP_V = norm(cross(TIP_D, [0, 1, 0]));    // perpendicular horizontal
const TIP_U = norm(cross(TIP_V, TIP_D));        // perpendicular vertical
const TIP_T0 = 6.55;
// (radio, avance) con la boca hueca incluida
const TIP_PROFILE = [
  [0, -0.6], [2.2, -0.62], [3.9, -0.5], [4.75, 0.0], [5.2, 0.9], [5.32, 2.1], [5.1, 3.6], [4.62, 5.2], [4.08, 6.6],
  [3.68, 7.4], [3.22, 7.82], [2.8, 7.78], [2.55, 7.35], [2.46, 6.4], [2.38, 5.4], [1.9, 4.8], [0, 4.7],
];

// Curva suave (Catmull-Rom) por los puntos del perfil.
function tipProfile(steps) {
  const p = TIP_PROFILE;
  const out = [];
  for (let i = 0; i < p.length - 1; i++) {
    const a = p[Math.max(i - 1, 0)], b = p[i], c = p[i + 1], d = p[Math.min(i + 2, p.length - 1)];
    for (let s = 0; s < steps; s++) {
      const t = s / steps;
      out.push([0, 1].map((k) => 0.5 * (2 * b[k] + (c[k] - a[k]) * t + (2 * a[k] - 5 * b[k] + 4 * c[k] - d[k]) * t * t
        + (3 * b[k] - a[k] - 3 * c[k] + d[k]) * t * t * t)));
    }
  }
  out.push(p[p.length - 1]);
  return out.map(([r, t]) => [Math.max(r, 0) * TIP_WIDTH, t]);
}

const TIP_WIDTH = 0.92;

function tipLocal(x, y, z) {
  const t = x * TIP_D[0] + y * TIP_D[1] + z * TIP_D[2] - TIP_T0;
  const u = x * TIP_U[0] + y * TIP_U[1] + z * TIP_U[2];
  const v = x * TIP_V[0] + y * TIP_V[1] + z * TIP_V[2];
  return [len(u / 1.07, v / 0.93), t];
}

function tip(x, y, z) {
  const q = tipLocal(x, y, z);
  return polygon(q[0] / TIP_WIDTH, q[1], TIP_PROFILE);
}

function stem(x, y, z) {
  const px = x - STEM_A[0], py = y - STEM_A[1], pz = z - STEM_A[2];
  const h = px * STEM_U[0] + py * STEM_U[1] + pz * STEM_U[2];
  const hc = clamp(h, 0, STEM_LEN);
  const qx = px - STEM_U[0] * hc, qz = pz - STEM_U[2] * hc, qy = py - STEM_U[1] * hc;
  // sección ovalada: algo más ancha en X que en Z
  const taper = 1 - 0.04 * clamp(h / STEM_LEN, 0, 1);
  const a = 3.1 * taper, c = 2.75 * taper;
  if (h < 0) return (len(qx / a, qy / a, qz / c) - 1) * c;
  const rad = (len(qx / a, qz / c, h > STEM_LEN ? 0 : qy / a) - 1) * c;
  const r = 1.7;
  const ex = rad + r, ey = h - STEM_LEN - 0.3 + r;
  return Math.min(Math.max(ex, ey), 0) + len(Math.max(ex, 0), Math.max(ey, 0)) - r;
}

// Cuerpo de plástico del audífono (cabeza + vástago + boquilla), sin almohadilla.
function budBody(x, y, z) {
  const head = ellipsoid(x + 0.3, y - 0.05, z, 7.55, 7.25, 7.4);
  const front = ellipsoid(x - 1.7, y + 0.25, z + 0.45, 5.1, 5.35, 5.6);
  let d = smin(head, front, 2.2);
  d = smin(d, stem(x, y, z), 5.0);
  // boquilla que entra en la almohadilla, con surco alrededor
  const t = x * TIP_D[0] + y * TIP_D[1] + z * TIP_D[2];
  const u = x * TIP_U[0] + y * TIP_U[1] + z * TIP_U[2];
  const v = x * TIP_V[0] + y * TIP_V[1] + z * TIP_V[2];
  const r = len(u / 1.07, v / 0.93);
  d = smin(d, Math.max(r - 3.7, t - 7.4, 3 - t), 0.9);
  // hendidura del sensor de fuerza en la cara delantera del vástago
  const s = [STEM_A[0] + STEM_U[0] * 15, STEM_A[1] + STEM_U[1] * 15, STEM_A[2] + STEM_U[2] * 15];
  const fx = -0.42, fz = 0.907;
  const px = x - s[0], py = y - s[1], pz = z - s[2];
  const along = px * STEM_U[0] + py * STEM_U[1] + pz * STEM_U[2];
  const side = px * fz - pz * fx;
  const out = px * fx + pz * fz;
  const slot = len(Math.max(Math.abs(along) - 2.8, 0), side, out - 3.95) - 1.45;
  return smax(d, -slot, 0.45);
}

function bud(x, y, z) {
  return Math.min(budBody(x, y, z), tip(x, y, z));
}

// ---------------------------------------------------------------- estuche
const CASE = { hx: 30.6, hy: 23.3, hz: 11.0, seam: 9.8, gap: 0.09 };
const DOCK = [16.1, CASE.seam + 2.3, 0.4];   // centro de la cabeza; X negativo para el izquierdo
const HINGE = [0, CASE.seam, -10.0];

const pnorm = (a, b, p) => Math.pow(Math.pow(a, p) + Math.pow(b, p), 1 / p);

function caseOuter(x, y, z) {
  const R = 15.5;
  const qx = Math.abs(x) - CASE.hx + R, qy = Math.abs(y) - CASE.hy + R;
  const d2 = Math.min(Math.max(qx, qy), 0) + pnorm(Math.max(qx, 0), Math.max(qy, 0), 2.45) - R;
  const re = 10.2;
  const ex = d2 + re, ey = Math.abs(z) - CASE.hz + re;
  return Math.min(Math.max(ex, ey), 0) + pnorm(Math.max(ex, 0), Math.max(ey, 0), 2.25) - re;
}

// muesca fina del frente, centrada en la unión
function notch(x, y, z) {
  return len(Math.max(Math.abs(x) - 12.6, 0), y - (CASE.seam - 0.15), z - CASE.hz - 1.45) - 1.9;
}

function sideBud(x, y, z) {
  // el audífono acoplado del lado de x (el derecho es espejo del izquierdo)
  const lx = x < 0 ? x + DOCK[0] : DOCK[0] - x;
  return [lx, y - DOCK[1], z - DOCK[2]];
}

// hueco del cuerpo: el audífono holgado y barrido hacia arriba para que salga sin atravesar
function well(x, y, z) {
  const q = sideBud(x, y, z);
  const lx = q[0], ly = q[1], lz = q[2];
  const gapx = Math.max(Math.abs(lx - 3) - 14, 0), gapz = Math.max(Math.abs(lz) - 10, 0), gapy = Math.max(-ly - 26, 0);
  const far = len(gapx, gapy, gapz);
  if (far > 1.5) return far;
  let d = 1e9;
  for (let dy = 0; dy <= 24; dy += 0.75) {
    const v = bud(lx, ly - dy, lz);
    if (v < d) d = v;
    if (ly - dy < -28) break;
  }
  return d - 0.55;
}

function caseBody(x, y, z) {
  let d = smax(caseOuter(x, y, z), y - (CASE.seam - CASE.gap), 0.35);
  d = smax(d, -notch(x, y, z), 0.7);
  if (d > 1) return d;
  return smax(d, -well(x, y, z), 0.7);
}

function lidHollow(x, y, z) {
  const ax = Math.abs(x);
  const oval = ellipsoid(ax - 14.4, y - CASE.seam, z + 0.1, 12.4, 11.1, 8.7);
  const inner = ellipsoid(ax - 8.2, y - CASE.seam, z + 1.4, 6.8, 8.4, 7.2);
  const q = sideBud(x, y, z);
  const b = bud(q[0], q[1], q[2]) - 0.5;
  return smin(smin(oval, inner, 4), b, 1.5);
}

function caseLid(x, y, z) {
  let d = smax(caseOuter(x, y, z), (CASE.seam + CASE.gap) - y, 0.35);
  d = smax(d, -notch(x, y, z), 0.7);
  if (d > 1) return d;
  return smax(d, -lidHollow(x, y, z), 0.8);
}

function hinge(x, y, z) {
  const px = Math.max(Math.abs(x) - 11.2, 0);
  return len(px, y - (CASE.seam - 0.45), z - HINGE[2] - 0.75) - 1.15;
}

function grad(f, x, y, z, e = 0.02) {
  return [
    f(x + e, y, z) - f(x - e, y, z),
    f(x, y + e, z) - f(x, y - e, z),
    f(x, y, z + e) - f(x, y, z - e),
  ].map((v) => v / (2 * e));
}

module.exports = {
  len, clamp, smin, norm, cross, dot, grad,
  budBody, bud, tip, tipLocal, tipProfile, TIP_D, TIP_U, TIP_V, TIP_T0, stem, STEM_A, STEM_B, STEM_U, STEM_LEN,
  CASE, DOCK, HINGE, caseOuter, caseBody, caseLid, hinge, well, notch,
};
