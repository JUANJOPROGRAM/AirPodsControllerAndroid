// Traducción de app/src/main/assets/models/scene.vert y scene.frag. Salida con alfa premultiplicada.
cbuffer Scene : register(b0)
{
    float4x4 uViewProjection;
    float4x4 uModel;
    float3 uCamera;
    float uScale;
    float uAlpha;
    float3 unused;
};

struct VertexIn
{
    int4 position : POSITION;   // int16; w se solapa con material/oclusión y no se usa
    uint2 matAo : MATERIAL;
    float4 normal : NORMAL;
};

struct Varyings
{
    float4 position : SV_Position;
    float3 world : TEXCOORD0;
    float3 normal : TEXCOORD1;
    float3 object : TEXCOORD2;
    float ao : TEXCOORD3;
    float material : TEXCOORD4;
};

Varyings VertexMain(VertexIn input)
{
    Varyings o;
    float3 position = float3(input.position.xyz) * uScale;
    float4 world = mul(uModel, float4(position, 1.0));
    o.world = world.xyz;
    o.object = position;
    // uModel solo gira, refleja y escala uniforme: sirve también para normales.
    o.normal = mul((float3x3)uModel, input.normal.xyz);
    o.material = input.matAo.x;
    o.ao = input.matAo.y / 255.0;
    o.position = mul(uViewProjection, world);
    // Las matrices son de OpenGL (z en -w..w); Direct3D recorta en 0..w.
    o.position.z = (o.position.z + o.position.w) * 0.5;
    return o;
}

// Panel de luz rectangular visto en un reflejo.
float softbox(float3 r, float3 center, float3 up, float2 size, float soft)
{
    float3 c = normalize(center);
    float3 x = normalize(cross(up, c));
    float3 y = cross(c, x);
    float facing = dot(r, c);
    float2 p = float2(dot(r, x), dot(r, y)) / max(facing, 0.25);
    float2 d = 1.0 - smoothstep(size - soft, size + soft, abs(p));
    return d.x * d.y * step(0.0, facing);
}

// blur: 0 = plástico pulido, 1 = mate
float3 studio(float3 r, float blur)
{
    float soft = 0.04 + blur * 0.6;
    float3 base = lerp(float3(0.07, 0.072, 0.08), float3(0.42, 0.43, 0.46), smoothstep(-0.35, 0.9, r.y));
    float key = softbox(r, float3(-0.62, 0.55, 0.56), float3(0.0, 1.0, 0.0), float2(0.30, 0.22), soft);
    float strip = softbox(r, float3(0.93, 0.12, 0.34), float3(0.0, 1.0, 0.0), float2(0.13, 0.75), soft + 0.1);
    float top = softbox(r, float3(0.05, 1.0, 0.12), float3(0.0, 0.0, 1.0), float2(0.65, 0.35), soft + 0.08);
    float back = softbox(r, float3(-0.85, 0.15, -0.5), float3(0.0, 1.0, 0.0), float2(0.12, 0.6), soft);
    // velo ancho junto a la cámara: da volumen a las caras planas
    float sheen = softbox(r, float3(0.34, 0.36, 0.87), float3(-0.45, 1.0, 0.0), float2(0.10, 0.50), soft + 0.28);
    return base + 1.1 * sheen + 3.2 * key + 0.8 * strip + 0.55 * top + float3(1.0, 1.04, 1.12) * back;
}

float4 PixelMain(Varyings input) : SV_Target
{
    int material = int(input.material + 0.5);

    if (material == 6) // sombra de contacto
    {
        float a = input.ao * input.ao * (3.0 - 2.0 * input.ao) * uAlpha;
        return float4(0.0, 0.0, 0.0, a);
    }

    float3 n = normalize(input.normal);
    float3 v = normalize(uCamera - input.world);
    float nv = clamp(dot(n, v), 0.0, 1.0);

    float3 albedo = float3(0.88, 0.885, 0.895);
    float f0 = 0.045;
    float blur = 0.0;
    float gloss = 1.0;
    float ao = lerp(0.12, 1.0, input.ao);

    if (material == 1) // silicona mate
    {
        albedo = float3(0.76, 0.765, 0.775);
        blur = 0.75;
        gloss = 0.35;
    }
    else if (material == 2) // rejilla: malla fina
    {
        float3 cell = frac(input.object * 2.6) - 0.5;
        float hole = smoothstep(0.22, 0.42, length(cell));
        albedo = (float3)(0.003 + 0.014 * hole);
        blur = 0.6;
        gloss = 0.18;
        ao = 1.0;
    }
    else if (material == 3) // metal
    {
        albedo = float3(0.22, 0.225, 0.235);
        f0 = 0.80;
        blur = 0.35;
        ao = lerp(0.35, 1.0, input.ao);
    }
    else if (material == 5) // estuche
    {
        albedo = float3(0.92, 0.925, 0.935);
    }
    if (material == 4) ao = 1.0;

    // Difusa: cielo/suelo, principal envolvente y relleno.
    float sky = 0.5 + 0.5 * n.y;
    // La principal está cerca: las caras planas también tienen degradado.
    float3 keyDirection = normalize(float3(-55.0, 70.0, 75.0) - input.world);
    float key = clamp((dot(n, keyDirection) + 0.35) / 1.35, 0.0, 1.0);
    float fill = max(dot(n, normalize(float3(0.8, 0.05, 0.6))), 0.0);
    float height = smoothstep(-35.0, 30.0, input.world.y);
    float light = (lerp(0.14, 0.42, sky) + 0.66 * key * key + 0.30 * fill) * lerp(0.86, 1.08, height);
    float3 color = albedo * light * lerp(ao, ao * ao, 0.25);

    // Reflejos y fresnel.
    float fresnel = f0 + (1.0 - f0) * pow(1.0 - nv, 5.0) * (1.0 - 0.6 * blur);
    float3 r = reflect(-v, n);
    float specularAo = clamp(input.ao * input.ao * 1.25, 0.0, 1.0);
    color += studio(r, blur) * fresnel * gloss * specularAo;

    // Luz de borde desde atrás.
    float rim = pow(1.0 - nv, 2.6) * clamp(dot(n, normalize(float3(0.6, 0.5, -0.62))) + 0.45, 0.0, 1.0);
    color += float3(0.30, 0.33, 0.40) * rim * ao;

    // Hombro suave: los brillos no se recortan en plano.
    float3 over = max(color - 0.72, 0.0);
    color = min(color, 0.72) + 0.28 * (1.0 - exp(-over / 0.28));
    color = pow(abs(color), 1.0 / 2.2);

    if (material == 4) // LED verde emisivo con halo; ao = cercanía al centro
    {
        float core = smoothstep(0.62, 0.76, input.ao);
        float halo = input.ao * input.ao * 0.85;
        color = lerp(color, float3(0.12, 0.95, 0.32), clamp(halo, 0.0, 1.0));
        color = lerp(color, float3(0.62, 1.0, 0.70), core);
    }

    return float4(color * uAlpha, uAlpha);
}
