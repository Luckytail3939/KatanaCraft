#version 150

// 禍津大蜘蛛: 影の世界。足もとからあふれた影が、地も空も呑みこんでいく。
// 本物の地形は描かれないので、カメラがどこにあっても山や建物に埋まらない。
//  Mode 0: 影が広がっている間（元の世界と、影に呑まれた所を塗り分ける。奥行きも書く）
//  Mode 1: 呑まれきった後の色（奥行きは一番奥）
//  Mode 2: 水面の奥行きだけ（色は書かない。水面に映る姿を描いた後に使う）
uniform sampler2D Sampler0;   // 元の画面
uniform sampler2D Sampler1;   // 元の奥行き
uniform mat4 InvVP;           // 画面 → カメラからの相対位置
uniform mat4 VP;
uniform float Mode;
uniform float Time;           // 秒
uniform float Radius;         // 影が届いた半径（足もとから。ブロック）
uniform float SkyK;           // 空が呑まれた割合
uniform vec3 Feet;            // 足もと（カメラからの相対位置。y = 水面の高さ）
uniform vec3 Base;            // 大蜘蛛が現れる所（同じく）
uniform vec3 Moon;            // 月の向き
uniform float MoonK;          // 月の明るさ
uniform float Stir;           // 大蜘蛛が這い出る時の波立ち

in vec2 texCoord;
out vec4 fragColor;

float h2(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float vn(vec2 p) {
    vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
    return mix(mix(h2(i), h2(i + vec2(1, 0)), f.x), mix(h2(i + vec2(0, 1)), h2(i + vec2(1, 1)), f.x), f.y);
}
float fbm(vec2 p) { float s = 0.0, a = 0.5; for (int i = 0; i < 5; i++) { s += a * vn(p); p = mat2(1.6, 1.2, -1.2, 1.6) * p + 3.1; a *= 0.5; } return s; }
float ss(float a, float b, float x) { x = clamp((x - a) / (b - a), 0.0, 1.0); return x * x * (3.0 - 2.0 * x); }

// 空: 地平に赤紫の残照、上へいくほど闇。墨のような雲が流れる
vec3 sky(vec3 d) {
    float e = max(d.y, 0.0);
    vec3 c = mix(vec3(0.47, 0.14, 0.40), vec3(0.19, 0.06, 0.30), ss(0.0, 0.28, e));
    c = mix(c, vec3(0.045, 0.012, 0.085), ss(0.16, 0.80, e));
    vec2 u = d.xz / (e + 0.22);
    float ink = fbm(u * 1.5 + vec2(Time * 0.035, -Time * 0.02) + 1.6 * fbm(u * 0.8 - Time * 0.015));
    c *= 1.0 - 0.72 * ss(0.44, 0.74, ink) * ss(0.02, 0.22, e);
    c += vec3(0.30, 0.10, 0.34) * ss(0.50, 0.36, ink) * 0.22 * ss(0.05, 0.3, e);
    // 大きな月（大蜘蛛の背負う光）
    float m = acos(clamp(dot(d, Moon), -1.0, 1.0)), R = 0.46;
    vec3 rt = normalize(cross(Moon, vec3(0, 1, 0))), up = cross(rt, Moon);
    vec2 q = vec2(dot(d, rt), dot(d, up)) / sin(R);
    float disc = ss(R, R - 0.008, m), mare = fbm(q * 2.2 + 5.0) * 0.7 + fbm(q * 6.0) * 0.3;
    vec3 mc = mix(vec3(0.98, 0.84, 0.98), vec3(0.66, 0.36, 0.72), ss(0.34, 0.66, mare)) * (0.72 + 0.28 * sqrt(max(0.0, 1.0 - dot(q, q) * 0.92)));
    mc = mix(mc, vec3(0.86, 0.22, 0.36), 0.45 * ss(0.35, -0.95, q.y));
    mc *= 1.0 - 0.35 * ss(0.50, 0.78, ink);
    c = mix(c, mc * 0.92, disc * MoonK);
    c += vec3(0.62, 0.26, 0.72) * MoonK * (0.42 * exp(-max(m - R, 0.0) * 9.0) + 0.16 * exp(-max(m - R, 0.0) * 2.6)) * (1.0 - disc);
    return c;
}

// 水面: 空を映す、静かな黒紫の水。大蜘蛛のまわりから波紋が広がる
vec3 water(vec3 P, vec3 d, float s) {
    vec2 w = P.xz - Base.xz, f = P.xz - Feet.xz; float lod = exp(-s * 0.006), near = exp(-s * 0.05);
    vec2 g = vec2(vn(w * 0.9 + Time * 0.35) - 0.5, vn(w * 0.9 + 17.0 - Time * 0.30) - 0.5) * 0.030 * near
           + vec2(vn(w * 0.16 + Time * 0.10) - 0.5, vn(w * 0.16 + 9.0 - Time * 0.09) - 0.5) * 0.050 * lod;
    float r = length(w), rf = length(f);
    float ring = sin(r * 0.42 - Time * 4.2) * exp(-r * 0.010) * Stir * 0.16 * ss(4.0, 30.0, r);
    ring += sin(r * 1.5 - Time * 3.4) * exp(-r * 0.03) * 0.022;
    float rs = sin(rf * 2.6 - Time * 5.0) * exp(-rf * 0.16) * 0.045;
    vec2 n = g + ring * w / max(r, 0.1) * (0.35 + 0.65 * lod) + rs * f / max(rf, 0.1);
    vec3 N = normalize(vec3(n.x, 1.0, n.y)), R = reflect(d, N); R.y = abs(R.y) + 0.004;
    float fr = 0.30 + 0.70 * pow(1.0 - max(dot(-d, N), 0.0), 3.0);
    vec3 body = vec3(0.155, 0.065, 0.215) * (0.75 + 0.5 * fbm(w * 0.035 + Time * 0.02));
    vec3 c = mix(body, sky(normalize(R)) * 0.92, fr);
    return mix(vec3(0.47, 0.14, 0.40), c, 0.25 + 0.75 * exp(-s * 0.0016));      // 遠くは残照に溶ける
}

float depthOf(vec3 P) { vec4 c = VP * vec4(P, 1.0); return clamp(c.z / c.w * 0.5 + 0.5, 0.0, 0.9999995); }

void main() {
    vec2 ndc = texCoord * 2.0 - 1.0;
    vec4 a = InvVP * vec4(ndc, -1.0, 1.0), b = InvVP * vec4(ndc, 1.0, 1.0);
    vec3 o = a.xyz / a.w, d = normalize(b.xyz / b.w - o);
    float s = d.y < -1e-5 ? (Feet.y - o.y) / d.y : -1.0;
    vec3 P = o + d * s;
    if (Mode > 1.5) { gl_FragDepth = s > 0.0 ? depthOf(P) : 1.0; fragColor = vec4(0.0); return; }

    vec3 v = s > 0.0 ? water(P, d, s) : sky(vec3(d.x, max(d.y, 0.0), d.z));
    if (Mode > 0.5) { gl_FragDepth = 1.0; fragColor = vec4(v, 1.0); return; }

    // ---- 影が広がっている間
    float z = texture(Sampler1, texCoord).r; vec3 src = texture(Sampler0, texCoord).rgb;
    float m, edge;
    if (z >= 0.999999) { m = SkyK; edge = 0.0; }
    else {
        vec4 wp = InvVP * vec4(ndc, z * 2.0 - 1.0, 1.0); vec3 W = wp.xyz / wp.w - Feet;
        float r = length(W.xz), an = atan(W.z, W.x);
        // 影の縁は、墨がにじむようにでこぼこ。高い物は、根元から遅れて呑まれる
        float R = Radius * (0.86 + 0.28 * vn(vec2(an * 3.0 + 9.0, 2.0)) + 0.16 * (vn(W.xz * 0.9) - 0.5)) - max(W.y, 0.0) * 0.55;
        m = ss(0.0, 0.10 + 0.10 * Radius, R - r);
        edge = ss(-0.35 - 0.10 * Radius, 0.0, R - r) * (1.0 - m);
        if (r < 1.9 && W.y > 0.04 && W.y < 3.6) { m = 0.0; edge *= 0.0; }          // 撃った本人は呑まれない
        m = max(m, ss(0.75, 1.0, SkyK) * (r < 1.9 && W.y > 0.04 && W.y < 3.6 ? 0.0 : 1.0));
    }
    // 縁は真っ黒な影、その内側から影の世界がのぞく
    vec3 c = mix(src, vec3(0.010, 0.002, 0.016), clamp(edge * 1.3, 0.0, 1.0));
    c = mix(c, mix(vec3(0.010, 0.002, 0.016), v, ss(0.45, 1.0, m)), ss(0.0, 0.35, m));
    fragColor = vec4(c, 1.0);
    gl_FragDepth = m > 0.5 ? (s > 0.0 ? depthOf(P) : 1.0) : z;
}
