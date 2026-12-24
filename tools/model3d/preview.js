'use strict';
(async () => {
  const query = new URLSearchParams(location.search);
  const name = query.get('s') || 'dos_fuera';
  const canvas = document.getElementById('view');
  const W = Number(query.get('w') || 400), H = Number(query.get('h') || 232);
  document.getElementById('sheet').style.width = canvas.style.width = W + 'px';
  document.getElementById('sheet').style.height = canvas.style.height = H + 'px';
  const ratio = 2;
  canvas.width = W * ratio; canvas.height = H * ratio;
  const gl = canvas.getContext('webgl', { antialias: true, premultipliedAlpha: true, preserveDrawingBuffer: true });
  const assets = '../../app/src/main/assets/models/';
  const text = async (u) => (await fetch(u)).text();

  const compile = (type, source) => {
    const s = gl.createShader(type);
    gl.shaderSource(s, source);
    gl.compileShader(s);
    if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s));
    return s;
  };
  const program = gl.createProgram();
  gl.attachShader(program, compile(gl.VERTEX_SHADER, await text(assets + 'scene.vert')));
  gl.attachShader(program, compile(gl.FRAGMENT_SHADER, await text(assets + 'scene.frag')));
  ['aPosition', 'aMatAo', 'aNormal'].forEach((n, i) => gl.bindAttribLocation(program, i, n));
  gl.linkProgram(program);
  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(program));
  gl.useProgram(program);
  const uniform = (n) => gl.getUniformLocation(program, n);

  const meshes = {};
  for (const id of ['case_body', 'case_lid', 'bud', 'shadow']) {
    const data = await (await fetch(assets + id + '.mesh')).arrayBuffer();
    const head = new DataView(data);
    const nv = head.getUint32(4, true), ni = head.getUint32(8, true);
    const vbo = gl.createBuffer(), ibo = gl.createBuffer();
    gl.bindBuffer(gl.ARRAY_BUFFER, vbo);
    gl.bufferData(gl.ARRAY_BUFFER, new Uint8Array(data, 16, nv * 12), gl.STATIC_DRAW);
    gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, ibo);
    gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new Uint16Array(data, 16 + nv * 12, ni), gl.STATIC_DRAW);
    meshes[id] = { vbo, ibo, count: ni, scale: head.getFloat32(12, true) };
  }

  const all = await (await fetch('../../app/build/scene/frames.json')).json();
  let frame = all[name];
  if (name === 'detalle') frame = closeUp(Number(query.get('yaw') || 0), Number(query.get('pitch') || 0.15), query.get('m') || 'bud', Number(query.get('zoom') || 1), W / H);
  document.getElementById('nav').innerHTML = Object.keys(all).concat('detalle').map((k) => `<a href="?s=${k}">${k}</a>`).join('');

  gl.viewport(0, 0, canvas.width, canvas.height);
  gl.enable(gl.DEPTH_TEST);
  gl.enable(gl.BLEND);
  gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
  gl.clearColor(0, 0, 0, 0);
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
  gl.uniformMatrix4fv(uniform('uViewProjection'), false, frame.viewProjection);
  gl.uniform3fv(uniform('uCamera'), frame.camera);
  for (const item of frame.items) {
    const m = meshes[item.mesh];
    gl.depthMask(item.mesh !== 'shadow');
    gl.uniformMatrix4fv(uniform('uModel'), false, item.model);
    gl.uniform1f(uniform('uScale'), m.scale);
    gl.uniform1f(uniform('uAlpha'), item.alpha * frame.fade);
    gl.bindBuffer(gl.ARRAY_BUFFER, m.vbo);
    gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, m.ibo);
    [0, 1, 2].forEach((i) => gl.enableVertexAttribArray(i));
    gl.vertexAttribPointer(0, 3, gl.SHORT, false, 12, 0);
    gl.vertexAttribPointer(1, 2, gl.UNSIGNED_BYTE, false, 12, 6);
    gl.vertexAttribPointer(2, 3, gl.BYTE, true, 12, 8);
    gl.drawElements(gl.TRIANGLES, m.count, gl.UNSIGNED_SHORT, 0);
  }
  document.title = 'listo';

  // primer plano de una sola pieza, para revisar la forma
  function closeUp(yaw, pitch, mesh, zoom, aspect) {
    const f = 1 / Math.tan(0.12 / zoom / 2 * (mesh === 'bud' ? 1 : 1.9));
    const D = 320;
    const proj = [f / aspect, 0, 0, 0, 0, f, 0, 0, 0, 0, -(D + 90 + D - 90) / 180, -1, 0, 0, -2 * (D + 90) * (D - 90) / 180, 0];
    const mul = (a, b) => a.map((_, i) => { const r = i % 4, c = i - r; return a[r] * b[c] + a[r + 4] * b[c + 1] + a[r + 8] * b[c + 2] + a[r + 12] * b[c + 3]; });
    const T = (x, y, z) => [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, x, y, z, 1];
    const RX = (a) => [1, 0, 0, 0, 0, Math.cos(a), Math.sin(a), 0, 0, -Math.sin(a), Math.cos(a), 0, 0, 0, 0, 1];
    const RY = (a) => [Math.cos(a), 0, -Math.sin(a), 0, 0, 1, 0, 0, Math.sin(a), 0, Math.cos(a), 0, 0, 0, 0, 1];
    const center = mesh === 'bud' ? T(-2.5, 8, 0) : T(0, mesh === 'case_lid' ? -17 : 4, 0);
    return {
      viewProjection: mul(proj, mul(T(0, 0, -D), RX(pitch))),
      camera: [0, Math.sin(pitch) * D, Math.cos(pitch) * D],
      fade: 1,
      items: [{ mesh, alpha: 1, model: mul(RY(yaw), center) }],
    };
  }
})().catch((e) => { document.body.append(String(e.stack || e)); document.title = 'error'; });
