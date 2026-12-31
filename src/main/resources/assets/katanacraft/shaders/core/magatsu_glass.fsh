#version 150

// 禍津大蜘蛛の終わり: 噛み砕かれるレンズ（厚みのあるガラスの破片）と、噛む牙。
// 形と動きは MagatsuLost が立体で作る。ここは質感: 映っている画・部屋の映りこみ・切り口・濡れた牙
//  Sampler0: 破片の後ろの画面、Sampler1: ガラスに映っている画、Sampler2〜4: 一噛みごとの細かいひび（R）と、ひびが届く早さ（A）
//  info.r: 何の面か（0 表 / 0.2 裏 / 0.4 切り口 / 0.6 面取り / 0.8 ガラスの粉 / 1 牙）、g: 破片ごとの乱数、b: 面ごとの目盛り、a: 外れて飛んでいる度合い
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform sampler2D Sampler4;
uniform mat4 ProjMat;
uniform float T;
uniform float Aspect;
uniform float Flash;

in vec3 pos;
in vec4 info;
in vec2 uv;
in vec3 normal;

out vec4 fragColor;

const float B1 = 0.0, B2 = 10.0, B3 = 18.0;

float h1(float p) { p = fract(p * 0.1031); p *= p + 33.33; p *= p + p; return fract(p); }
float h2(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
float vn(vec2 p) {
    vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
    return mix(mix(h2(i), h2(i + vec2(1, 0)), f.x), mix(h2(i + vec2(0, 1)), h2(i + vec2(1, 1)), f.x), f.y);
}
float ss(float a, float b, float x) { x = clamp((x - a) / (b - a), 0.0, 1.0); return x * x * (3.0 - 2.0 * x); }
float hit(float t0, float k) { return T < t0 ? 0.0 : exp(-(T - t0) * k); }

// まわりの景色（映りこみ用）: 左上の大きな白い光、右の細い紫の光、正面の奥は赤黒い喉
vec3 env(vec3 r, float blur) {
    vec3 c = mix(vec3(0.010, 0.004, 0.018), vec3(0.090, 0.050, 0.140), ss(-0.8, 1.0, r.y));
    float a = r.x * 0.50 - r.y * 0.86;                                         // 斜めの帯
    c += vec3(0.92, 0.94, 1.00) * ss(0.13 + blur, 0.05, abs(a + 0.40)) * ss(-0.2, 0.2, r.z) * 1.15;
    c += vec3(0.92, 0.94, 1.00) * ss(0.035 + blur * 0.6, 0.010, abs(a + 0.62)) * ss(-0.2, 0.2, r.z) * 0.8;
    c += vec3(0.55, 0.26, 1.00) * ss(0.10 + blur, 0.02, abs(r.x * 0.9 + r.y * 0.25 - 0.55)) * 0.85;
    c += vec3(0.62, 0.07, 0.16) * pow(max(-r.z, 0.0), 3.0) * 0.4;
    c += vec3(0.30, 0.05, 0.12) * ss(-0.35, -0.9, r.y);
    return c;
}
float hair(sampler2D s, float t0) {
    vec4 g = texture(s, clamp(uv, 0.0, 1.0));
    return T < t0 ? 0.0 : g.r * ss(0.0, 0.05, (T - t0) * 1.25 - (1.0 - g.a) * 2.1);
}
vec3 behind(vec2 off) {
    vec4 c = ProjMat * vec4(pos, 1.0);
    return texture(Sampler0, clamp(c.xy / c.w * 0.5 + 0.5 + off * vec2(1.0 / Aspect, 1.0), 0.002, 0.998)).rgb;
}

void main() {
    vec3 N = normalize(normal), V = normalize(-pos);
    float kind = floor(info.r * 5.0 + 0.5), rnd = info.g, fly = info.a;
    vec3 key = normalize(vec3(-0.42, 0.70, 0.58)), side = normalize(vec3(0.85, 0.10, 0.35));
    vec3 col;
    if (kind > 4.5) {
        // ---------------------------------------------------- 牙: 濡れて光る黒い牙。根もとは赤黒い歯ぐき
        float u = info.b, flesh = step(0.95, rnd);
        float grain = vn(vec2(uv.x * 22.0, uv.y * 3.0)) * 0.6 + vn(vec2(uv.x * 60.0, uv.y * 14.0)) * 0.4;
        N = normalize(N + (vec3(grain, vn(uv * 31.0 + 7.0), 0.5) - 0.5) * mix(0.10, 0.50, flesh));
        vec3 bone = mix(vec3(0.075, 0.018, 0.034), vec3(0.150, 0.118, 0.140), ss(0.10, 0.75, u)) * (0.70 + 0.5 * grain);
        vec3 base = mix(bone, vec3(0.085, 0.012, 0.026) * (0.5 + grain), flesh);
        float d1 = max(dot(N, key), 0.0), d2 = max(dot(N, side), 0.0), ao = mix(0.22, 1.0, ss(0.0, 0.45, u)) * (1.0 - 0.55 * flesh);
        vec3 R = reflect(-V, N);
        float fr = 0.05 + 0.95 * pow(1.0 - max(dot(N, V), 0.0), 4.0);
        col = base * (0.22 + 1.75 * d1 + vec3(0.55, 0.25, 0.95) * 0.7 * d2) * ao;
        col += env(R, 0.10) * (0.10 + 0.55 * fr) * ao;
        col += vec3(1.0, 0.95, 1.0) * pow(max(dot(R, key), 0.0), 60.0) * 0.75 * ao;
        col += vec3(0.60, 0.05, 0.12) * pow(1.0 - max(dot(N, V), 0.0), 2.5) * 0.32 * ao;      // 奥の喉からの赤い縁の光
        fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
        return;
    }
    if (dot(N, V) < 0.0) N = -N;
    if (kind > 3.5) {
        // ---------------------------------------------------- ガラスの粉: 光を拾った瞬間だけ強くまたたく
        vec3 R = reflect(-V, N);
        float g = pow(max(dot(R, key), 0.0), 10.0) + 0.7 * pow(max(dot(R, side), 0.0), 14.0);
        col = behind(N.xy * 0.03) * 0.5 + vec3(0.10, 0.09, 0.14) + vec3(0.95, 0.96, 1.0) * g * 1.6;
        fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
        return;
    }
    // ガラスは真っ平らではない: 一枚の中でも、わずかに反っている
    vec2 wav = vec2(vn(uv * 5.0 + rnd * 37.0), vn(uv * 5.0 + rnd * 37.0 + 19.0)) - 0.5;
    if (kind < 1.5) N = normalize(N + vec3(wav * 0.10, 0.0));
    vec3 R = reflect(-V, N);
    float nv = max(dot(N, V), 0.0), fr = 0.045 + 0.955 * pow(1.0 - nv, 5.0);
    float spec = pow(max(dot(R, key), 0.0), 90.0);
    if (kind < 0.5) {
        // ---------------------------------------------------- 表: 映っている画。傾きに応じて、映る所がずれる
        vec2 off = N.xy * 0.045 * vec2(1.0 / Aspect, 1.0);
        float ca = 0.0025 + 0.005 * length(N.xy);
        vec3 img = vec3(texture(Sampler1, clamp(uv + off + vec2(ca, 0), 0.002, 0.998)).r, texture(Sampler1, clamp(uv + off, 0.002, 0.998)).g, texture(Sampler1, clamp(uv + off - vec2(ca, 0), 0.002, 0.998)).b);
        // 映らなくなった破片（噛まれるたびに増える）
        float dead = 0.12 * step(B1, T) + 0.14 * step(B2, T) + 0.16 * step(B3, T);
        if (h1(rnd * 251.0 + 3.0) < dead) img *= 0.10;
        // 向きで明るさが変わる（画は斜めから見ると暗い）
        img *= (0.62 + 0.38 * nv) * (0.72 + 0.55 * max(dot(N, key), 0.0));
        vec3 thru = behind(N.xy * 0.07) * vec3(0.82, 0.84, 0.95);
        col = mix(img, thru, 0.50 * fly);                                       // 外れた破片は、向こうが透ける
        col = mix(col, env(R, 0.02), clamp(fr * 1.6 + 0.10, 0.0, 0.85));
        col += env(R, 0.0) * 0.16 + vec3(1.0) * spec * 1.1;
        float ln = max(hair(Sampler2, B1), max(hair(Sampler3, B2), hair(Sampler4, B3)));
        col += ln * vec3(0.80, 0.82, 0.95) * (0.16 + 0.55 * max(dot(R, key), 0.0));
    } else if (kind < 1.5) {
        // ---------------------------------------------------- 裏: 黒い裏地と、向こうの透け
        col = mix(behind(N.xy * 0.07) * 0.55, vec3(0.020, 0.012, 0.030), 0.30);
        col = mix(col, env(R, 0.03), clamp(fr * 1.6 + 0.14, 0.0, 0.85)) + vec3(1.0) * spec;
    } else if (kind < 2.5) {
        // ---------------------------------------------------- 切り口: 厚みの中で光がたまる。貝殻のような割れ跡の筋
        float d = info.b, rib = sin(d * 9.0 + vn(uv * 60.0 + rnd * 9.0) * 4.0) * 0.5 + 0.5;
        N = normalize(N + vec3(0.0, 0.0, (rib - 0.5) * 0.28));
        R = reflect(-V, N);
        vec3 pipe = mix(vec3(0.30, 0.36, 0.52), vec3(0.075, 0.060, 0.150), ss(0.0, 1.0, d));      // 表に近いほど明るい
        vec3 lit = texture(Sampler1, clamp(uv, 0.002, 0.998)).rgb;                                // 画の色が、厚みの中へにじむ
        col = pipe * (0.30 + 0.85 * max(dot(N, key), 0.0) + 0.35 * max(dot(N, side), 0.0)) + lit * 0.30 * (1.0 - d) + rib * rib * 0.03;
        col = mix(col, behind(N.xy * 0.12) * vec3(0.72, 0.80, 1.0), 0.42);                          // 向こうの景色が、曲がって透ける
        col += env(R, 0.08) * (0.22 + 0.6 * fr) + vec3(0.95, 0.97, 1.0) * pow(max(dot(R, key), 0.0), 24.0) * 0.8;
        col += vec3(0.75, 0.80, 0.95) * ss(0.10, 0.0, d) * 0.16;
    } else {
        // ---------------------------------------------------- 面取り: 割れ目の角。光の向きの角だけが、白く細く光る
        float g = max(dot(N, key), 0.0), g2 = max(dot(N, side), 0.0);
        col = texture(Sampler1, clamp(uv + N.xy * 0.03, 0.002, 0.998)).rgb * 0.45 * (1.0 - 0.5 * fly);
        col += env(R, 0.12) * 0.40 + vec3(0.92, 0.94, 1.0) * pow(g, 5.0) * 0.85 + vec3(0.50, 0.28, 0.95) * pow(g2, 6.0) * 0.55;
    }
    // 噛み砕かれた瞬間の閃光が、向きの合う面にだけ走る
    vec3 fl = normalize(vec3(-0.03, 0.02, -0.75) - pos);
    col += vec3(0.80, 0.66, 1.0) * Flash * (0.35 * hit(B2, 0.9) + 0.75 * hit(B3 + 0.6, 0.55)) * (0.15 + 0.85 * pow(max(dot(N, fl), 0.0), 3.0)) * (kind > 1.5 ? 1.0 : 0.45);
    // 遠い破片は闇へ沈み、手前の破片ほどはっきり見える
    col *= mix(0.35, 1.0, ss(-2.6, -1.05, pos.z));
    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
