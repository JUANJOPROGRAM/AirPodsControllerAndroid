'use strict';
// Capturas de la vista previa con Edge sin ventana. Uso: node tools/model3d/shots.js <carpeta> [nombre=consulta ...]
const { execFile } = require('child_process');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { serve } = require('./serve');

const EDGE = process.env.EDGE || 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';
const [out, ...rest] = process.argv.slice(2);
const shots = rest.length ? rest : ['cerrado', 'abriendo', 'abierto', 'saliendo', 'cruzando', 'uno_fuera', 'dos_fuera', 'dos_girando'].map((n) => `${n}=s=${n}`);

(async () => {
  fs.mkdirSync(out, { recursive: true });
  const server = await serve(8766);
  const profile = fs.mkdtempSync(path.join(os.tmpdir(), 'edge-shot-'));
  for (const spec of shots) {
    const at = spec.indexOf('=');
    const name = spec.slice(0, at), query = spec.slice(at + 1);
    const params = new URLSearchParams(query);
    const w = Number(params.get('w') || 400), h = Number(params.get('h') || 232) + 12;
    const file = path.resolve(out, name + '.png');
    await new Promise((resolve) => execFile(EDGE, [
      '--headless=new', '--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--hide-scrollbars',
      `--user-data-dir=${profile}`, '--force-device-scale-factor=2', `--window-size=${Math.max(w, 500)},${h}`,
      '--virtual-time-budget=8000', `--screenshot=${file}`, `http://127.0.0.1:8766/tools/model3d/preview.html?${query}`,
    ], { timeout: 90000 }, resolve));
    console.log(file, fs.existsSync(file) ? 'ok' : 'FALLÓ');
  }
  server.close();
  fs.rmSync(profile, { recursive: true, force: true });
})();
