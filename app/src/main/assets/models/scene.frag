// Iluminación de estudio. Compartido por la app y la vista previa. Salida con alfa premultiplicada.
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform vec3 uCamera;
uniform float uAlpha;

varying vec3 vWorld;
varying vec3 vNormal;
varying vec3 vObject;
varying float vAo;
varying float vMaterial;

// Panel de luz rectangular visto en un reflejo.
float softbox(vec3 r, vec3 center, vec3 up, vec2 size, float soft) {
    vec3 c = normalize(center);
    vec3 x = normalize(cross(up, c));
    vec3 y = cross(c, x);
    float facing = dot(r, c);
    vec2 p = vec2(dot(r, x), dot(r, y)) / max(facing, 0.25);
    vec2 d = 1.0 - smoothstep(size - soft, size + soft, abs(p));
    return d.x * d.y * step(0.0, facing);
}

// blur: 0 = plástico pulido, 1 = mate
vec3 studio(vec3 r, float blur) {
    float soft = 0.04 + blur * 0.6;
    vec3 base = mix(vec3(0.07, 0.072, 0.08), vec3(0.42, 0.43, 0.46), smoothstep(-0.35, 0.9, r.y));
    float key = softbox(r, vec3(-0.62, 0.55, 0.56), vec3(0.0, 1.0, 0.0), vec2(0.30, 0.22), soft);
    float strip = softbox(r, vec3(0.93, 0.12, 0.34), vec3(0.0, 1.0, 0.0), vec2(0.13, 0.75), soft + 0.1);
    float top = softbox(r, vec3(0.05, 1.0, 0.12), vec3(0.0, 0.0, 1.0), vec2(0.65, 0.35), soft + 0.08);
    float back = softbox(r, vec3(-0.85, 0.15, -0.5), vec3(0.0, 1.0, 0.0), vec2(0.12, 0.6), soft);
    // velo ancho junto a la cámara: da volumen a las caras planas
    float sheen = softbox(r, vec3(0.34, 0.36, 0.87), vec3(-0.45, 1.0, 0.0), vec2(0.10, 0.50), soft + 0.28);
    return base + vec3(1.1) * sheen + vec3(3.2) * key + vec3(0.8) * strip + vec3(0.55) * top + vec3(1.0, 1.04, 1.12) * back;
}

void main() {
    int material = int(vMaterial + 0.5);

    if (material == 6) { // sombra de contacto
        float a = vAo * vAo * (3.0 - 2.0 * vAo) * uAlpha;
        gl_FragColor = vec4(0.0, 0.0, 0.0, a);
        return;
    }

    vec3 n = normalize(vNormal);
    vec3 v = normalize(uCamera - vWorld);
    float nv = clamp(dot(n, v), 0.0, 1.0);

    vec3 albedo = vec3(0.80, 0.805, 0.815);
    float f0 = 0.045;
    float blur = 0.0;
    float gloss = 1.0;
    float ao = mix(0.12, 1.0, vAo);

    if (material == 1) { // silicona mate
        albedo = vec3(0.76, 0.765, 0.775);
        blur = 0.75;
        gloss = 0.35;
    } else if (material == 2) { // rejilla: malla fina
        vec3 cell = fract(vObject * 2.6) - 0.5;
        float hole = smoothstep(0.22, 0.42, length(cell));
        albedo = vec3(0.003 + 0.014 * hole);
        blur = 0.6;
        gloss = 0.18;
        ao = 1.0;
    } else if (material == 3) { // metal
        albedo = vec3(0.22, 0.225, 0.235);
        f0 = 0.80;
        blur = 0.35;
        ao = mix(0.35, 1.0, vAo);
    } else if (material == 5) { // estuche
        albedo = vec3(0.79, 0.795, 0.805);
    }
    if (material == 4) ao = 1.0;

    // Difusa: cielo/suelo, principal envolvente y relleno.
    float sky = 0.5 + 0.5 * n.y;
    // La principal está cerca: las caras planas también tienen degradado.
    vec3 keyDirection = normalize(vec3(-55.0, 70.0, 75.0) - vWorld);
    float key = clamp((dot(n, keyDirection) + 0.35) / 1.35, 0.0, 1.0);
    float fill = max(dot(n, normalize(vec3(0.8, 0.05, 0.6))), 0.0);
    float height = smoothstep(-35.0, 30.0, vWorld.y);
    float light = (mix(0.14, 0.42, sky) + 0.66 * key * key + 0.20 * fill) * mix(0.86, 1.08, height);
    vec3 color = albedo * light * mix(vec3(ao), vec3(ao * ao), 0.25);

    // Reflejos y fresnel.
    float fresnel = f0 + (1.0 - f0) * pow(1.0 - nv, 5.0) * (1.0 - 0.6 * blur);
    vec3 r = reflect(-v, n);
    float specularAo = clamp(vAo * vAo * 1.25, 0.0, 1.0);
    color += studio(r, blur) * fresnel * gloss * specularAo;

    // Luz de borde desde atrás.
    float rim = pow(1.0 - nv, 2.6) * clamp(dot(n, normalize(vec3(0.6, 0.5, -0.62))) + 0.45, 0.0, 1.0);
    color += vec3(0.30, 0.33, 0.40) * rim * ao;

    // Hombro suave: los brillos no se recortan en plano.
    vec3 over = max(color - 0.72, 0.0);
    color = min(color, 0.72) + 0.28 * (1.0 - exp(-over / 0.28));
    color = pow(color, vec3(1.0 / 2.2));

    if (material == 4) { // LED verde emisivo con halo; vAo = cercanía al centro
        float core = smoothstep(0.62, 0.76, vAo);
        float halo = vAo * vAo * 0.85;
        color = mix(color, vec3(0.12, 0.95, 0.32), clamp(halo, 0.0, 1.0));
        color = mix(color, vec3(0.62, 1.0, 0.70), core);
    }

    gl_FragColor = vec4(color * uAlpha, uAlpha);
}
