#version 150

// 鎖の先の閃光: 小さな光の芯・髪の毛ほどの細い筋の束・光の糸・虹色ににじむ輪・舞う光の粒。まわりの地面や体も照らす
// 明るい所は、白く塗りつぶれないように、なだらかに抑える（だから足し算ではなく、画面ごと描き直す）
uniform sampler2D Sampler0;   // 描き終わった画面
uniform sampler2D Sampler1;   // その奥行き
uniform mat4 ViewProj;
uniform mat4 Inverse;
uniform vec2 Screen;
uniform vec4 Tip;             // 鎖の先（カメラから見た位置）、w = 強さ 0〜1
uniform float Time;

in vec2 uv;
out vec4 fragColor;

float hash(float p) {
    return fract(sin(p * 91.7) * 43758.5453);
}

float hash2(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash2(i), hash2(i + vec2(1.0, 0.0)), f.x), mix(hash2(i + vec2(0.0, 1.0)), hash2(i + 1.0), f.x), f.y);
}

// 放射する細い筋: n 本でひとまわり。1 本ごとに太さ・長さ・明るさがちがい、筋の途中にも濃淡がある
float rays(float a, float r, float n, float seed, float reach, float thin, float pixel) {
    float x = (a / 6.2831853 + 0.5) * n, i = mod(floor(x), n), f = fract(x);
    float h = hash(i + seed), g = hash(i + seed + 37.0), m = 0.3 + 0.4 * hash(i + seed + 71.0);
    float wide = max(thin * (0.35 + g), pixel * n / (6.2831853 * r + 1e-4) * 0.7);        // 1 ドットより細くはしない（ちらつき防止）
    float away = (f - m) / wide, body = exp(-away * away) * min(1.0, thin * (0.35 + g) / wide);
    float grain = 0.45 + 0.75 * noise(vec2(r * 26.0 - Time * 30.0, i * 7.3 + seed));      // 光が外へ流れていくような濃淡
    return body * grain * (0.15 + h * h) * exp(-r / (reach * (0.18 + 1.1 * h * g)));
}

// 光の糸: 芯のまわりで、ゆらゆらと枝分かれする、ごく細い線
float thread(vec2 p, float r, float seed) {
    vec2 q = p * 5.0 + seed;
    float w = noise(q + Time * 1.7) + 0.5 * noise(q * 2.3 - Time * 2.3) + 0.25 * noise(q * 5.1);
    float a = atan(p.y, p.x) + (w - 0.85) * 1.5 * smoothstep(0.02, 0.35, r);
    float x = a * 13.0 / 6.2831853 + 13.0, f = abs(fract(x) - 0.5), wide = 0.010 + 0.0015 / (r + 0.02);
    return wide * wide / (f * f + wide * wide) * step(0.35, hash(mod(floor(x), 13.0) + seed));
}

// 舞う光の粒: 外へ飛んでいく小さな点。ところどころ十字にきらめく
float motes(vec2 p, float cells, float seed, float speed) {
    float r = length(p), a = atan(p.y, p.x) / 6.2831853 + 0.5, ring = log(r + 1e-3) * cells / 6.2831853 - Time * speed;
    vec2 g = vec2(a * cells, ring), i = floor(g), f = fract(g) - 0.5;
    i.x = mod(i.x, cells);
    float h = hash2(i + seed);
    if (h < 0.62) return 0.0;
    vec2 o = (vec2(hash2(i + seed + 5.0), hash2(i + seed + 9.0)) - 0.5) * 0.6;
    vec2 e = abs(f - o);
    float size = 0.03 + 0.06 * hash2(i + seed + 13.0);
    float glint = exp(-dot(e, e) / (size * size)) + 0.55 * step(0.9, h) * (exp(-e.x / 0.015 - e.y / 0.13) + exp(-e.y / 0.015 - e.x / 0.13));
    return glint * (0.4 + 0.6 * sin(Time * 60.0 + h * 90.0));
}

// 波長ごとに少しずつずれた輪（虹色ににじむ）
vec3 halo(float r, float at, float wide) {
    vec3 d = (vec3(r) - at * vec3(1.025, 1.0, 0.978)) / wide;
    return exp(-d * d);
}

void main() {
    float k = Tip.w;
    vec3 col = texture(Sampler0, uv).rgb, sum = vec3(0.0);
    // 照らされる景色
    float z = texture(Sampler1, uv).r;
    if (z < 0.999999) {
        vec4 w = Inverse * vec4(uv * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
        float d = length(w.xyz / w.w - Tip.xyz);
        sum += col * vec3(0.75, 1.05, 1.9) * k * 1.15 / (1.0 + d * d * 0.040) + vec3(0.03, 0.10, 0.34) * k * 0.45 / (1.0 + d * d * 0.10);
    }
    vec4 c = ViewProj * vec4(Tip.xyz, 1.0);
    if (c.w > 0.05) {
        vec2 p = (uv - (c.xy / c.w * 0.5 + 0.5)) * vec2(Screen.x / Screen.y, 1.0);
        // 近いほど大きい（遠くからでも、見えなくはならない）
        float size = clamp(6.0 / length(Tip.xyz), 0.10, 1.6), r = length(p) / size, a = atan(p.y, p.x), pixel = 1.0 / (Screen.y * size);
        vec3 deep = vec3(0.16, 0.34, 1.0), blue = vec3(0.26, 0.56, 1.0), white = vec3(0.86, 0.95, 1.0);
        float grow = 0.35 + 0.65 * k, k2 = min(1.0, k * 1.5);
        // 芯: 小さく、強く。ふちは青くにじむ
        sum += white * 3.2 * k2 * exp(-r * r / (0.0016 * grow * grow));
        sum += mix(blue, white, 0.35) * 0.80 * k2 * exp(-r / (0.040 * grow));
        sum += blue * 0.20 * k * exp(-r / (0.22 * grow)) + deep * 0.24 * k * exp(-r / (0.62 * grow));
        sum += vec3(0.60, 0.84, 1.0) * 0.85 * k * k * exp(-r / 0.13);       // 頂点の一瞬だけ、大きくあふれる
        // 筋: 太い束・細い束・髪の毛ほどの線を重ねる。外へ行くほど青く
        float far = 1.0 - exp(-r / 0.30);
        float bold = rays(a, r, 34.0, 3.0, 0.62 * grow, 0.13, pixel), fine = rays(a, r, 150.0, 17.0, 0.50 * grow, 0.17, pixel), hair = rays(a, r, 430.0, 29.0, 0.36 * grow, 0.22, pixel);
        sum += (mix(white, vec3(0.30, 0.66, 1.0), far) * bold * 3.0 + mix(white, vec3(0.42, 0.80, 1.0), far) * fine * 3.0 + mix(white, deep, far * 0.7) * hair * 2.8) * k2 * smoothstep(0.012, 0.07, r);
        // 光の糸
        float web = thread(p / size, r, 4.0) + 0.7 * thread(p / size, r, 21.0);
        sum += mix(white, blue, 0.45) * web * 1.3 * k2 * smoothstep(0.03, 0.09, r) * exp(-r / (0.17 * grow));
        // 虹色ににじむ輪と、そこにかかる細かい目
        float comb = 0.65 + 0.35 * sin(a * 220.0 + 8.0 * noise(vec2(a * 9.0, 3.0)));
        sum += (halo(r, 0.30 * grow, 0.012) * 0.22 + halo(r, 0.335 * grow, 0.004) * 0.20 + halo(r, 0.62 * grow, 0.026) * 0.05) * comb * vec3(0.55, 0.85, 1.0) * k;
        // 光の粒
        sum += white * (motes(p / size, 46.0, 1.0, 9.0) + 0.8 * motes(p / size, 90.0, 41.0, 13.0)) * 1.1 * k2 * smoothstep(0.06, 0.14, r) * exp(-r / (0.55 * grow));
        // 横一文字: 何本もの細い線の束。短い縦と斜めの光も
        float bar = 0.0;
        for (int i = 0; i < 5; i++) {
            float q = float(i) - 2.0, y = abs(p.y - q * 0.0052 * size * (0.7 + hash(q + 9.0)));
            bar += exp(-y / (max(0.0012 * size, 0.7 / Screen.y))) * exp(-abs(p.x) / ((0.95 - 0.30 * abs(q)) * grow)) * (q == 0.0 ? 1.0 : 0.42);
        }
        sum += mix(blue, white, exp(-abs(p.x) * 3.0)) * (bar * 1.15 + 0.28 * exp(-abs(p.y) / (0.016 * size)) * exp(-abs(p.x) / (0.55 * grow))) * k * (0.7 + 0.5 * noise(vec2(p.x * 40.0, Time * 20.0)));
        sum += mix(blue, white, 0.5) * 0.9 * k * exp(-abs(p.x) / max(0.0022 * size * grow, 0.7 / Screen.y)) * exp(-abs(p.y) / (0.30 * size * grow));
        vec2 x = abs(vec2(p.x + p.y, p.x - p.y)) * 0.7071;
        sum += mix(blue, white, 0.4) * 0.6 * k * (exp(-x.x / max(0.0016 * size, 0.7 / Screen.y) - x.y / (0.15 * size * grow)) + exp(-x.y / max(0.0016 * size, 0.7 / Screen.y) - x.x / (0.15 * size * grow)));
        // 画面全体を、うっすら染める
        sum += vec3(0.02, 0.06, 0.15) * k * k * 0.6;
    }
    // 光を重ねる: 白へ近づくほど増え方を抑えて、細かい筋や水の形を残す
    fragColor = vec4(1.0 - (1.0 - min(col, 1.0)) * exp(-sum * 1.35), 1.0);
}
