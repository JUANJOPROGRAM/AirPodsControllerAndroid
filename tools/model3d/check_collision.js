'use strict';
// Comprueba que durante las animaciones los audífonos no atraviesan el estuche, la tapa ni entre sí.
// Antes hay que ejecutar las pruebas (dejan app/build/scene/path.json). Uso: node tools/model3d/check_collision.js
const fs = require('fs');
const path = require('path');
const S = require('./sdf');

const root = path.resolve(__dirname, '../..');
const frames = JSON.parse(fs.readFileSync(path.join(root, 'app/build/scene/path.json'), 'utf8'));
const mesh = fs.readFileSync(path.join(root, 'app/src/main/assets/models/bud.mesh'));
const scale = mesh.readFloatLE(12);
const points = [];
for (let i = 0; i < mesh.readUInt32LE(4); i += 7) points.push([0, 1, 2].map((k) => mesh.readInt16LE(16 + i * 12 + k * 2) * scale));

const apply = (m, p) => [0, 1, 2].map((i) => m[i] * p[0] + m[i + 4] * p[1] + m[i + 8] * p[2] + m[i + 12]);
// inversa de giro/reflejo con escala uniforme y traslación
const unapply = (m, p) => {
  const s2 = m[0] * m[0] + m[1] * m[1] + m[2] * m[2];
  const d = [p[0] - m[12], p[1] - m[13], p[2] - m[14]];
  return [0, 4, 8].map((c) => (m[c] * d[0] + m[c + 1] * d[1] + m[c + 2] * d[2]) / s2);
};

const worst = { cuerpo: [0, -1], tapa: [0, -1], entre: [0, -1] };
const note = (key, depth, frame) => { if (depth > worst[key][0]) worst[key] = [depth, frame]; };
for (let f = 0; f < frames.length; f++) {
  const items = frames[f].items;
  const body = items.find((i) => i.mesh === 'case_body').model;
  const lid = items.find((i) => i.mesh === 'case_lid').model;
  const buds = items.filter((i) => i.mesh === 'bud').map((i) => i.model);
  buds.forEach((bud, index) => {
    const other = buds[1 - index];
    for (const p of points) {
      const world = apply(bud, p);
      const b = unapply(body, world);
      if (S.caseOuter(...b) < -0.2 && b[1] < S.CASE.seam) note('cuerpo', -S.caseBody(...b), f);
      const l = unapply(lid, world);
      if (S.caseOuter(...l) < -0.2 && l[1] > S.CASE.seam) note('tapa', -S.caseLid(...l), f);
      const o = unapply(other, world);
      if (index === 0 && Math.abs(o[0]) < 20 && Math.abs(o[1] + 8) < 22 && Math.abs(o[2]) < 12) note('entre', -S.bud(...o), f);
    }
  });
}
let failed = false;
for (const [key, [depth, frame]] of Object.entries(worst)) {
  console.log(`${key}: penetración máxima ${depth.toFixed(2)} mm (fotograma ${frame} de ${frames.length})`);
  if (depth > 0.3) failed = true;
}
process.exit(failed ? 1 : 0);
