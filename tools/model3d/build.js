'use strict';
// Genera app/src/main/assets/models/*.mesh. Uso: node tools/model3d/build.js
const fs = require('fs');
const path = require('path');
const S = require('./sdf');
const { extract, simplify, project } = require('./mesh');

const OUT = path.resolve(__dirname, '../../app/src/main/assets/models');
// Materiales (deben coincidir con scene.frag)
const M = { PLASTIC: 0, SILICONE: 1, GRILLE: 2, METAL: 3, LED: 4, CASE: 5, SHADOW: 6 };
const POS_SCALE = 1 / 400;

function occlusion(f, p, n) {
  let occ = 0, w = 1, total = 0;
  for (const h of [0.35, 0.9, 1.8, 3.2, 5.2]) {
    const d = f(p[0] + n[0] * h, p[1] + n[1] * h, p[2] + n[2] * h);
    occ += w * S.clamp((h - d) / h, 0, 1);
    total += w;
    w *= 0.85;
  }
  return S.clamp(1 - occ / total * 1.05, 0, 1);
}

class Part {
  constructor() { this.v = []; this.i = []; }
  vertex(p, n, mat, ao) { this.v.push({ p, n, mat, ao }); return this.v.length - 1; }

  solid(f, bmin, bmax, voxel, triangles, matFn, aoFn) {
    const raw = extract(f, bmin, bmax, voxel);
    const mesh = simplify(raw, triangles);
    const base = this.v.length;
    for (const q of mesh.pos) {
      const p = project(f, q, voxel);
      const n = S.norm(S.grad(f, p[0], p[1], p[2], 0.06));
      const mat = matFn(p);
      let ao = occlusion(f, p, n);
      if (aoFn) ao = aoFn(p, ao);
      this.vertex(p, n, mat, ao);
    }
    for (const t of mesh.tris) this.i.push(base + t[0], base + t[1], base + t[2]);
    console.log(`  ${raw.tris.length} -> ${mesh.tris.length} triángulos`);
  }

  // Almohadilla: perfil de revolución ovalado, liso sin depender de la rejilla.
  revolve(profile, seg, mat) {
    const rows = profile.length;
    const base = this.v.length;
    for (let j = 0; j < rows; j++) {
      const [r, t] = profile[j];
      const prev = profile[Math.max(j - 1, 0)], next = profile[Math.min(j + 1, rows - 1)];
      let nr = next[1] - prev[1], nt = -(next[0] - prev[0]);
      if (j === 0 || j === rows - 1) { nr = 0; nt = j === 0 ? -1 : 1; }
      for (let s = 0; s < seg; s++) {
        const a = (s / seg) * Math.PI * 2, cos = Math.cos(a), sin = Math.sin(a);
        const axis = t + S.TIP_T0;
        const u = r * cos * 1.07, v = r * sin * 0.93;
        const p = [0, 1, 2].map((k) => S.TIP_D[k] * axis + S.TIP_U[k] * u + S.TIP_V[k] * v);
        const n = S.norm([0, 1, 2].map((k) => S.TIP_D[k] * nt + S.TIP_U[k] * nr * cos / 1.07 + S.TIP_V[k] * nr * sin / 0.93));
        let ao = occlusion(S.bud, p, n);
        // la boca se oscurece hacia el fondo
        if (r < 2.76 && t > 4.0) ao *= 1 - 0.94 * S.clamp((7.9 - t) / 1.7, 0, 1) * S.clamp((2.76 - r) / 0.45, 0, 1);
        else ao = Math.max(ao, S.clamp(0.4 + t * 0.35, 0.4, 0.8));
        this.vertex(p, n, mat, ao);
      }
    }
    for (let j = 0; j < rows - 1; j++) for (let s = 0; s < seg; s++) {
      const a = base + j * seg + s, b = base + j * seg + (s + 1) % seg;
      this.i.push(a, b, b + seg, a, b + seg, a + seg);
    }
  }

  // Calcomanía elíptica proyectada sobre la superficie de f: borde nítido sin depender de la rejilla.
  // aoOf(radio 0..1) da la oclusión del vértice.
  decal(f, center, dir, major, a, b, mat, lift, aoOf, rings = 5, seg = 40) {
    const n0 = S.norm(dir);
    const d = S.dot(major, n0);
    const t1 = S.norm([major[0] - n0[0] * d, major[1] - n0[1] * d, major[2] - n0[2] * d]);
    const t2 = S.cross(n0, t1);
    const put = (r, ang) => {
      const u = Math.cos(ang) * a * r, v = Math.sin(ang) * b * r;
      // desde fuera hacia dentro hasta tocar la superficie
      let p = [0, 1, 2].map((k) => center[k] + n0[k] * 14 + t1[k] * u + t2[k] * v);
      for (let s = 0; s < 200; s++) {
        const dist = f(p[0], p[1], p[2]);
        if (dist < 0.002) break;
        const step = Math.min(dist * 0.6, 1);
        p = [p[0] - n0[0] * step, p[1] - n0[1] * step, p[2] - n0[2] * step];
      }
      p = project(f, p, 0.5);
      const n = S.norm(S.grad(f, p[0], p[1], p[2], 0.05));
      return this.vertex([p[0] + n[0] * lift, p[1] + n[1] * lift, p[2] + n[2] * lift], n, mat, aoOf(r));
    };
    const c = put(0, 0);
    let prev = null;
    for (let ring = 1; ring <= rings; ring++) {
      const cur = [];
      for (let s = 0; s < seg; s++) cur.push(put(ring / rings, (s / seg) * Math.PI * 2));
      for (let s = 0; s < seg; s++) {
        const s2 = (s + 1) % seg;
        if (!prev) this.i.push(c, cur[s], cur[s2]);
        else this.i.push(prev[s], cur[s], cur[s2], prev[s], cur[s2], prev[s2]);
      }
      prev = cur;
    }
  }

  write(name) {
    const nv = this.v.length, ni = this.i.length;
    if (nv > 65535) throw new Error(`${name}: demasiados vértices (${nv})`);
    const buf = Buffer.alloc(16 + nv * 12 + ni * 2 + (ni % 2) * 2);
    buf.write('APM1', 0, 'ascii');
    buf.writeUInt32LE(nv, 4);
    buf.writeUInt32LE(ni, 8);
    buf.writeFloatLE(POS_SCALE, 12);
    let o = 16;
    for (const v of this.v) {
      for (let k = 0; k < 3; k++) buf.writeInt16LE(Math.round(v.p[k] / POS_SCALE), o + k * 2);
      buf.writeUInt8(v.mat, o + 6);
      buf.writeUInt8(Math.round(S.clamp(v.ao, 0, 1) * 255), o + 7);
      for (let k = 0; k < 3; k++) buf.writeInt8(Math.round(S.clamp(v.n[k], -1, 1) * 127), o + 8 + k);
      o += 12;
    }
    for (const i of this.i) { buf.writeUInt16LE(i, o); o += 2; }
    fs.mkdirSync(OUT, { recursive: true });
    fs.writeFileSync(path.join(OUT, name), buf);
    console.log(`${name}: ${nv} vértices, ${ni / 3} triángulos, ${(buf.length / 1024).toFixed(0)} KB`);
  }
}

function buildBud() {
  const part = new Part();
  part.solid(S.budBody, [-11, -27, -11], [13, 10, 11], 0.27, 19000, () => M.PLASTIC,
    // el surco bajo la almohadilla queda en sombra
    (p, ao) => ao * S.clamp(0.45 + S.tip(...p) * 0.75, 0.45, 1));
  part.revolve(S.tipProfile(8), 72, M.SILICONE);
  const f = S.budBody;
  const flat = () => 1;
  // rejilla superior delantera
  part.decal(f, [0, 0, 0], [0.12, 0.70, 0.70], [1, -0.55, 0.3], 2.55, 1.35, M.GRILLE, 0.07, flat);
  // rejilla grande superior externa
  part.decal(f, [-0.6, 0, 0], [-0.62, 0.66, -0.42], [0.55, 0.75, 0], 3.7, 1.7, M.GRILLE, 0.07, flat, 6, 48);
  // rejilla interior
  part.decal(f, [0.6, -0.3, 0], [0.34, -0.50, 0.80], [1, 0.5, 0], 1.45, 0.75, M.GRILLE, 0.07, flat, 3, 28);
  // contacto metálico en la punta del vástago
  const tipPoint = [0, 1, 2].map((k) => S.STEM_A[k] + S.STEM_U[k] * (S.STEM_LEN - 1.55));
  part.decal(f, tipPoint, [0.05, -0.80, 0.60], [1, 0, 0], 2.05, 1.25, M.METAL, 0.07, flat, 4, 32);
  part.write('bud.mesh');
}

function buildCaseBody() {
  const part = new Part();
  const c = S.CASE;
  part.solid(S.caseBody, [-32, -25, -13], [32, c.seam + 1.5, 13], 0.36, 36000, () => M.CASE);
  part.solid(S.hinge, [-14, c.seam - 3, -12], [14, c.seam + 2, -6], 0.22, 1400, () => M.METAL);
  // LED con halo (la oclusión guarda la cercanía al centro)
  part.decal(S.caseOuter, [0, c.seam - 6.6, 0], [0, 0, 1], [1, 0, 0], 2.7, 2.7, M.LED, 0.05, (r) => 1 - r, 9, 40);
  part.write('case_body.mesh');
}

function buildCaseLid() {
  const part = new Part();
  const c = S.CASE;
  part.solid(S.caseLid, [-32, c.seam - 1.5, -13], [32, 25, 13], 0.36, 26000, () => M.CASE);
  // placa metálica de la bisagra, visible en el borde trasero de la tapa
  part.solid((x, y, z) => S.len(Math.max(Math.abs(x) - 10.8, 0), Math.max(Math.abs(y - (c.seam + 0.45)) - 0.25, 0), Math.max(Math.abs(z - (S.HINGE[2] + 0.85)) - 0.55, 0)) - 0.4,
    [-13, c.seam - 1, -11.5], [13, c.seam + 2, -7], 0.2, 700, () => M.METAL);
  part.write('case_lid.mesh');
}

function buildShadow() {
  // disco unitario en el plano XZ; la oclusión guarda la cercanía al centro
  const part = new Part();
  const seg = 40, rings = 8;
  const c = part.vertex([0, 0, 0], [0, 1, 0], M.SHADOW, 1);
  let prev = null;
  for (let ring = 1; ring <= rings; ring++) {
    const r = ring / rings, cur = [];
    for (let s = 0; s < seg; s++) {
      const a = (s / seg) * Math.PI * 2;
      cur.push(part.vertex([Math.cos(a) * r, 0, Math.sin(a) * r], [0, 1, 0], M.SHADOW, 1 - r));
    }
    for (let s = 0; s < seg; s++) {
      const s2 = (s + 1) % seg;
      if (!prev) part.i.push(c, cur[s2], cur[s]);
      else part.i.push(prev[s], cur[s2], cur[s], prev[s], prev[s2], cur[s2]);
    }
    prev = cur;
  }
  part.write('shadow.mesh');
}

const only = process.argv[2];
for (const [name, fn] of Object.entries({ shadow: buildShadow, bud: buildBud, body: buildCaseBody, lid: buildCaseLid })) {
  if (only && only !== name) continue;
  console.time(name);
  fn();
  console.timeEnd(name);
}
