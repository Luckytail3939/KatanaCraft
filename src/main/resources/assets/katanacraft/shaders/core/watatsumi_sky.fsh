#version 150

// 渦を巻く黒雲・水柱が開けた丸い穴・そこから差す光・雨上がりの虹。色は掛け算済みのアルファで出す（光は a = 0 で足す）
uniform sampler2D Sampler1;   // 画面の奥行き
uniform mat4 Inverse;         // 画面 → カメラから見た位置（向きは世界のまま）
uniform float Time;           // 秒
uniform float Day;            // 空の明るさ 0〜1
uniform vec4 Center;          // 雲の渦の真ん中（カメラから見た位置。y = 雲の高さ）、w = 雲の濃さ
uniform vec4 Hole;            // x = 穴の半径、y = 差す光の強さ、z = 地面の高さ（カメラから）
uniform vec4 Bow;             // 虹の輪の真ん中（カメラから見た位置。世界に固定）、w = 濃さ
uniform vec2 Face;            // 虹の輪の正面の向き（水平の x, z）

in vec2 uv;
out vec4 fragColor;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + 1.0), f.x), f.y);
}

float fbm(vec2 p) {
    return noise(p) * 0.52 + noise(p * 2.1 + 7.3) * 0.28 + noise(p * 4.3 + 3.1) * 0.20;
}

vec3 world(vec2 p, float z) {
    vec4 w = Inverse * vec4(p * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
    return w.xyz / w.w;
}

void main() {
    float z = texture(Sampler1, uv).r;
    bool sky = z > 0.999999;
    float scene = sky ? 1e5 : length(world(uv, z));
    // 視線の向きは、近い点と遠い点の差で求める（1 点だけだと、歩いた時の視点の揺れが何十倍にも広がって、空の物が揺れてしまう）
    vec3 v = normalize(world(uv, 0.9999) - world(uv, 0.5));
    vec4 o = vec4(0.0);

    // 雲の天井: 真ん中へ巻きこむ渦
    float lum = 0.35 + 0.65 * Day;
    if (Center.w > 0.005 && Center.y > 1.0 && v.y > 0.012) {
        float d = Center.y / v.y;
        if (d < scene) {
            vec2 p = v.xz * d - Center.xz;
            float r = length(p), turn = 5.5 * exp(-r / 150.0) + Time * (0.10 + 0.55 * exp(-r / 110.0));
            float c = cos(turn), s = sin(turn);
            vec2 q = mat2(c, -s, s, c) * p;
            float n = fbm(q * 0.020 + 11.0), m = fbm(q * 0.055 + 3.0 + n * 1.5);
            float body = clamp(0.62 + 0.75 * (n - 0.35), 0.0, 1.0) * Center.w * (1.0 - smoothstep(420.0, 1100.0, d));
            float rim = Hole.x > 0.5 ? r + (n - 0.5) * 34.0 + (m - 0.5) * 16.0 - Hole.x : 1e3;
            float solid = Hole.x > 0.5 ? smoothstep(0.0, 14.0, rim) : 1.0;
            vec3 col = mix(vec3(0.012, 0.028, 0.060), vec3(0.120, 0.200, 0.310), smoothstep(0.25, 0.85, m * 0.6 + n * 0.5)) * (0.5 + 0.5 * lum);
            // 穴の縁は、向こうの光を受けて輝く
            col += vec3(0.95, 0.93, 0.82) * exp(-max(rim, 0.0) / 11.0) * Hole.y * 0.95 + vec3(0.16, 0.30, 0.42) * exp(-max(rim, 0.0) / 55.0) * Hole.y * 0.8;
            float a = body * solid;
            o = vec4(col * a, a);
            // 穴の向こうの、澄んだ空
            float open = (1.0 - solid) * Hole.y * Center.w;
            vec3 blue = mix(vec3(0.98, 0.97, 0.90), vec3(0.42, 0.70, 0.98), smoothstep(0.15, 0.95, r / max(Hole.x, 1.0))) * (0.45 + 0.55 * Day);
            o = vec4(o.rgb + blue * open * 0.90, o.a + open * 0.90 * (1.0 - o.a));
        }
    }

    // 穴から地面へ差す、光の柱
    if (Hole.y > 0.005 && Center.y > 1.0) {
        float a2 = max(dot(v.xz, v.xz), 1e-4), t = clamp(dot(Center.xz, v.xz) / a2, 0.0, scene);
        vec3 p = v * t;
        float h = (Center.y - p.y) / max(Center.y - Hole.z, 1.0), rs = min(Hole.x, 78.0) * (0.60 + 0.28 * h);
        vec2 off = p.xz - Center.xz;
        float d = length(off) / max(rs, 1.0), side = dot(off, normalize(vec2(-v.z, v.x) + 1e-5)) / max(rs, 1.0);
        float ray = 0.55 + 0.75 * fbm(vec2(side * 5.0 + 20.0, h * 0.35 + Time * 0.06));
        float in_ = smoothstep(-0.02, 0.10, h) * (1.0 - smoothstep(0.92, 1.12, h));
        o.rgb += vec3(0.72, 0.84, 0.92) * exp(-d * d * 1.7) * ray * in_ * Hole.y * 0.42;
    }

    // 虹: 外が赤、内が紫。その外に、逆さの薄い虹
    if (Bow.w > 0.005) {
        // 輪の立つ面と視線の交わる所。地形がその手前にあれば隠れ、近づけば大きくなり、くぐり抜けられる
        vec3 face = vec3(Face.x, 0.0, Face.y);
        float dn = dot(v, face), cam = dot(Bow.xyz, face), d = cam / (abs(dn) < 1e-4 ? 1e-4 : dn);
        vec3 hit = v * d - Bow.xyz;
        float r = length(hit);
        float far = d > 0.0 ? smoothstep(d * 0.90, d * 1.02, scene) * smoothstep(0.06, 0.30, abs(dn)) * smoothstep(12.0, 60.0, abs(cam)) : 0.0;
        // 足もとは、地面の近くで淡く消える
        far *= smoothstep(20.0, 46.0, hit.y);
        for (int i = 0; i < 2; i++) {
            float x = i == 0 ? (r - 133.0) / 15.0 : (196.0 - r) / 19.0;      // 0 = 紫、1 = 赤
            float band = smoothstep(-0.12, 0.16, x) * (1.0 - smoothstep(0.84, 1.12, x));
            vec3 c = clamp(vec3(1.5 - abs(4.0 * x - 4.0), 1.5 - abs(4.0 * x - 2.35), 1.5 - abs(4.0 * x - 0.95)), 0.0, 1.0);
            c.r += 0.45 * smoothstep(0.30, 0.0, x) * smoothstep(-0.12, 0.05, x);
            float k = band * Bow.w * far * (i == 0 ? 0.50 : 0.17) * (0.30 + 0.70 * Day);
            o.rgb = o.rgb * (1.0 - k * 0.35) + c * k;
            o.a = o.a + (1.0 - o.a) * k * 0.35;
        }
        o.rgb += vec3(0.55, 0.65, 0.75) * smoothstep(133.0, 60.0, r) * Bow.w * far * 0.05 * Day;       // 弧の内側は、少し明るい
    }
    fragColor = o;
}
