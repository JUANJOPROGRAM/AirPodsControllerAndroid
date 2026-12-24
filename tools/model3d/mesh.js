'use strict';
// Surface nets sobre una rejilla dispersa, vértices proyectados a la superficie,
// y simplificación por cuádricas (Garland-Heckbert).
const S = require('./sdf');

function extract(f, min, max, h) {
  const n = [0, 1, 2].map((i) => Math.ceil((max[i] - min[i]) / h) + 1);
  const [nx, ny, nz] = n;
  const vals = new Float32Array(nx * ny * nz).fill(NaN);
  const idx = (i, j, k) => i + nx * (j + ny * k);
  const B = 8;
  for (let bk = 0; bk < nz - 1; bk += B) for (let bj = 0; bj < ny - 1; bj += B) for (let bi = 0; bi < nx - 1; bi += B) {
    const c = f(min[0] + (bi + B / 2) * h, min[1] + (bj + B / 2) * h, min[2] + (bk + B / 2) * h);
    if (Math.abs(c) > B * h * 1.6) continue;
    for (let k = bk; k <= Math.min(bk + B, nz - 1); k++)
      for (let j = bj; j <= Math.min(bj + B, ny - 1); j++)
        for (let i = bi; i <= Math.min(bi + B, nx - 1); i++) {
          const at = idx(i, j, k);
          if (Number.isNaN(vals[at])) vals[at] = f(min[0] + i * h, min[1] + j * h, min[2] + k * h);
        }
  }
  const cellVert = new Map();
  const pos = [];
  const corners = [[0,0,0],[1,0,0],[0,1,0],[1,1,0],[0,0,1],[1,0,1],[0,1,1],[1,1,1]];
  const edges = [[0,1],[2,3],[4,5],[6,7],[0,2],[1,3],[4,6],[5,7],[0,4],[1,5],[2,6],[3,7]];
  for (let k = 0; k < nz - 1; k++) for (let j = 0; j < ny - 1; j++) for (let i = 0; i < nx - 1; i++) {
    const v = corners.map((c) => vals[idx(i + c[0], j + c[1], k + c[2])]);
    if (v.some(Number.isNaN)) continue;
    let neg = 0;
    for (const x of v) if (x < 0) neg++;
    if (neg === 0 || neg === 8) continue;
    let sx = 0, sy = 0, sz = 0, m = 0;
    for (const [a, b] of edges) {
      if ((v[a] < 0) === (v[b] < 0)) continue;
      const t = v[a] / (v[a] - v[b]);
      sx += corners[a][0] + (corners[b][0] - corners[a][0]) * t;
      sy += corners[a][1] + (corners[b][1] - corners[a][1]) * t;
      sz += corners[a][2] + (corners[b][2] - corners[a][2]) * t;
      m++;
    }
    const start = [min[0] + (i + sx / m) * h, min[1] + (j + sy / m) * h, min[2] + (k + sz / m) * h];
    cellVert.set(idx(i, j, k), pos.length);
    pos.push(project(f, start, h));
  }
  const tris = [];
  const quad = (a, b, c, d) => {
    if (a === undefined || b === undefined || c === undefined || d === undefined) return;
    tris.push([a, b, c], [a, c, d]);
  };
  const cv = (i, j, k) => cellVert.get(idx(i, j, k));
  for (let k = 1; k < nz - 1; k++) for (let j = 1; j < ny - 1; j++) for (let i = 1; i < nx - 1; i++) {
    const a = vals[idx(i, j, k)];
    if (Number.isNaN(a)) continue;
    const bx = vals[idx(i + 1, j, k)], by = vals[idx(i, j + 1, k)], bz = vals[idx(i, j, k + 1)];
    if (!Number.isNaN(bx) && (a < 0) !== (bx < 0)) quad(cv(i, j - 1, k - 1), cv(i, j, k - 1), cv(i, j, k), cv(i, j - 1, k));
    if (!Number.isNaN(by) && (a < 0) !== (by < 0)) quad(cv(i - 1, j, k - 1), cv(i - 1, j, k), cv(i, j, k), cv(i, j, k - 1));
    if (!Number.isNaN(bz) && (a < 0) !== (bz < 0)) quad(cv(i - 1, j - 1, k), cv(i, j - 1, k), cv(i, j, k), cv(i - 1, j, k));
  }
  // orientar según el gradiente
  for (const t of tris) {
    const [p, q, r] = t.map((i) => pos[i]);
    const fn = S.cross([q[0]-p[0], q[1]-p[1], q[2]-p[2]], [r[0]-p[0], r[1]-p[1], r[2]-p[2]]);
    const g = S.grad(f, (p[0]+q[0]+r[0])/3, (p[1]+q[1]+r[1])/3, (p[2]+q[2]+r[2])/3);
    if (S.dot(fn, g) < 0) { const s = t[1]; t[1] = t[2]; t[2] = s; }
  }
  return { pos, tris };
}

function project(f, p, h) {
  let [x, y, z] = p;
  for (let it = 0; it < 4; it++) {
    const d = f(x, y, z);
    if (Math.abs(d) < 1e-4) break;
    const g = S.grad(f, x, y, z);
    const g2 = Math.max(S.dot(g, g), 0.25);
    const step = S.clamp(d / g2, -h, h);
    x -= g[0] * step; y -= g[1] * step; z -= g[2] * step;
  }
  if (S.len(x - p[0], y - p[1], z - p[2]) > h * 1.5) return p;
  return [x, y, z];
}

function simplify(mesh, target) {
  const pos = mesh.pos.map((p) => p.slice());
  const tris = mesh.tris.map((t) => t.slice());
  const alive = new Uint8Array(tris.length).fill(1);
  const vt = pos.map(() => new Set());
  const Q = pos.map(() => new Float64Array(10));
  const normalOf = (a, b, c) => S.cross([b[0]-a[0], b[1]-a[1], b[2]-a[2]], [c[0]-a[0], c[1]-a[1], c[2]-a[2]]);
  tris.forEach((t, ti) => {
    const n = normalOf(pos[t[0]], pos[t[1]], pos[t[2]]);
    const l = S.len(n[0], n[1], n[2]);
    for (const v of t) vt[v].add(ti);
    if (l < 1e-12) return;
    const a = n[0]/l, b = n[1]/l, c = n[2]/l, d = -(a*pos[t[0]][0] + b*pos[t[0]][1] + c*pos[t[0]][2]);
    const w = l / 2;
    const q = [a*a, a*b, a*c, a*d, b*b, b*c, b*d, c*c, c*d, d*d];
    for (const v of t) for (let i = 0; i < 10; i++) Q[v][i] += q[i] * w;
  });
  const err = (q, p) => {
    const [x, y, z] = p;
    return q[0]*x*x + 2*q[1]*x*y + 2*q[2]*x*z + 2*q[3]*x + q[4]*y*y + 2*q[5]*y*z + 2*q[6]*y + q[7]*z*z + 2*q[8]*z + q[9];
  };
  const stamp = new Uint32Array(pos.length);
  const heap = [];
  const push = (e) => {
    heap.push(e);
    let i = heap.length - 1;
    while (i > 0) { const p = (i - 1) >> 1; if (heap[p].c <= e.c) break; heap[i] = heap[p]; i = p; }
    heap[i] = e;
  };
  const pop = () => {
    const top = heap[0], last = heap.pop();
    if (heap.length) {
      let i = 0;
      for (;;) {
        let c = 2 * i + 1;
        if (c >= heap.length) break;
        if (c + 1 < heap.length && heap[c + 1].c < heap[c].c) c++;
        if (heap[c].c >= last.c) break;
        heap[i] = heap[c]; i = c;
      }
      heap[i] = last;
    }
    return top;
  };
  const consider = (a, b) => {
    const q = Q[a].map((v, i) => v + Q[b][i]);
    const mid = [0, 1, 2].map((i) => (pos[a][i] + pos[b][i]) / 2);
    let best = mid, bc = err(q, mid);
    for (const p of [pos[a], pos[b]]) { const c = err(q, p); if (c < bc) { bc = c; best = p; } }
    const l2 = (pos[a][0]-pos[b][0])**2 + (pos[a][1]-pos[b][1])**2 + (pos[a][2]-pos[b][2])**2;
    // el término de longitud reparte los triángulos en zonas planas
    push({ c: bc + 0.0006 * l2 * l2, a, b, p: best.slice(), sa: stamp[a], sb: stamp[b] });
  };
  const seen = new Set();
  for (const t of tris) for (let i = 0; i < 3; i++) {
    const a = t[i], b = t[(i + 1) % 3];
    const key = a < b ? a * 1e7 + b : b * 1e7 + a;
    if (!seen.has(key)) { seen.add(key); consider(a, b); }
  }
  let count = tris.length;
  while (count > target && heap.length) {
    const { a, b, p, sa, sb } = pop();
    if (stamp[a] !== sa || stamp[b] !== sb) continue;
    // condición de enlace para no crear aristas no variedad
    const na = new Set(), nb = new Set();
    for (const t of vt[a]) for (const v of tris[t]) na.add(v);
    for (const t of vt[b]) for (const v of tris[t]) nb.add(v);
    let common = 0;
    for (const v of na) if (v !== a && v !== b && nb.has(v)) common++;
    if (common !== 2) continue;
    let flip = false;
    for (const [v, other] of [[a, b], [b, a]]) {
      for (const ti of vt[v]) {
        const t = tris[ti];
        if (t.includes(other)) continue;
        const before = normalOf(pos[t[0]], pos[t[1]], pos[t[2]]);
        const after = normalOf(...t.map((i) => (i === v ? p : pos[i])));
        const lb = S.len(...before), la = S.len(...after);
        if (la < 1e-9 || S.dot(before, after) < 0.35 * lb * la) { flip = true; break; }
      }
      if (flip) break;
    }
    if (flip) continue;
    pos[a] = p;
    for (let i = 0; i < 10; i++) Q[a][i] += Q[b][i];
    for (const ti of [...vt[b]]) {
      const t = tris[ti];
      if (t.includes(a)) {
        alive[ti] = 0; count--;
        for (const v of t) vt[v].delete(ti);
      } else {
        t[t.indexOf(b)] = a;
        vt[a].add(ti); vt[b].delete(ti);
      }
    }
    stamp[a]++; stamp[b]++;
    const around = new Set();
    for (const t of vt[a]) for (const v of tris[t]) if (v !== a) around.add(v);
    for (const v of around) consider(a, v);
  }
  const map = new Int32Array(pos.length).fill(-1);
  const out = { pos: [], tris: [] };
  tris.forEach((t, ti) => {
    if (!alive[ti]) return;
    out.tris.push(t.map((v) => {
      if (map[v] < 0) { map[v] = out.pos.length; out.pos.push(pos[v]); }
      return map[v];
    }));
  });
  return out;
}

module.exports = { extract, simplify, project };
