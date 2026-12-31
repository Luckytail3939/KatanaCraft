#version 150

// 放つ瞬間の一コマ: 漫画のコマのように、網点・集中線・光の輪で画面を描き直す
// 白地に黒 → 黒地に白 → 白地に黒 → 藍地に白 → 色が戻る。順番と長さは、すべてここで決める
uniform sampler2D Sampler0;   // 描き終わった画面
uniform sampler2D Sampler1;   // その奥行き
uniform mat4 Inverse;         // 画面 → カメラから見た世界
uniform vec2 Screen;
uniform vec2 Focus;           // 鎖の先（画面の中の場所 0〜1）
uniform vec3 Tip;             // 鎖の先（カメラから見た場所）
uniform vec3 Axis;            // 放つ向き
uniform vec3 Body;            // 撃つ人の足もと（カメラから見た場所）
uniform float Time;           // 始まってからの時間（tick）
uniform float Mix;            // 効きめ 0〜1
uniform float Edge;           // 1 = 奥行きから輪郭線を引く（奥行きが分からない時は 0）

in vec2 uv;
out vec4 fragColor;

float hash(float p) {
    return fract(sin(p * 127.1) * 43758.5453);
}

// だいたいの距離（ブロック）
float away(vec2 p) {
    return 0.05 / max(1.0 - texture(Sampler1, p).r, 1e-6);
}

// 網点: 45 度に並べた丸い点。tone = 白さ 0〜1（段に分けて、紙に刷ったように見せる）
float dots(vec2 px, float cell, float tone) {
    vec2 g = mat2(0.7071, -0.7071, 0.7071, 0.7071) * px * 6.2831853 / cell;
    float p = 0.5 + 0.25 * (cos(g.x) + cos(g.y));
    tone = floor(tone * 6.0 + 0.5) / 6.0;
    float soft = 1.1 / cell;
    return tone >= 0.99 ? 1.0 : tone <= 0.01 ? 0.0 : smoothstep(-soft, soft, p - (1.0 - tone));
}

// 集中線: 中心へ細くなっていく、くさび形の線。n = 本数、keep = 残す割合、near = 線の始まり
float rays(vec2 d, float n, float seed, float keep, float near) {
    float a = (atan(d.y, d.x) / 6.2831853 + 0.5) * n, i = floor(a), r = length(d);
    float h = hash(i + seed), start = near + 0.42 * hash(i + seed + 51.0) * hash(i + seed + 17.0);
    float wide = (0.16 + 0.34 * hash(i + seed + 83.0)) * smoothstep(start, start + 0.55, r);
    float edge = n / max(6.2831853 * r * Screen.y, 1.0);
    return step(h, keep) * step(start, r) * smoothstep(edge, -edge, abs(fract(a) - 0.5) - wide);
}

void main() {
    vec3 col = texture(Sampler0, uv).rgb;
    vec2 px = 1.6 / Screen, d = (uv - Focus) * vec2(Screen.x / Screen.y, 1.0);
    vec3 c = col * 0.4 + 0.15 * (texture(Sampler0, uv + vec2(px.x, 0.0)).rgb + texture(Sampler0, uv - vec2(px.x, 0.0)).rgb + texture(Sampler0, uv + vec2(0.0, px.y)).rgb + texture(Sampler0, uv - vec2(0.0, px.y)).rgb);
    float lum = dot(c, vec3(0.25, 0.45, 0.30)), r = length(d);
    bool dark = !(Time < 1.7 || Time >= 3.3 && Time < 4.6);
    float seed = floor(Time / 0.8) * 13.0;                  // 線は 0.8 tick ごとに引き直す（描き直したように震える）
    float cell = max(Screen.y / 150.0, 3.0);

    // 光の芯のまわりは、中心へ向かって点が大きくなっていく（光がにじんで見える）
    float glow = exp(-r / 0.13) * (0.75 + 0.5 * hash(floor(atan(d.y, d.x) * 40.0) + seed));
    // 地面・空・人は網点、水は白のかたまり（影だけ粗い網点）。昼でも夜でも同じくらいの濃さに
    float water = max(min(c.g, c.b) - c.r, (lum - 0.66) * 1.5);
    float ground = 0.16 + 0.42 * smoothstep(0.04, 0.72, lum);
    float ink = dots(uv * Screen, cell, ground * smoothstep(0.10, 0.75, r + 0.25) + glow);
    ink = max(ink, dots(uv * Screen, cell, smoothstep(0.08, 0.24, water)) * step(0.12, water));

    // 集中線: 太い線と細い線を重ねる。中心のまわりは、水と光を見せるために空けておく
    float line = max(rays(d, 64.0, seed + 3.0, 0.50, 0.34), rays(d, 210.0, seed + 29.0, 0.46, 0.30));
    line = max(line, rays(d, 560.0, seed + 47.0, 0.42, 0.20));
    float solid = smoothstep(0.17, 0.25, water);
    ink = max(ink, line * (1.0 - 0.8 * solid * smoothstep(1.0, 0.5, r)));
    ink = min(ink, 1.0 - max(rays(d, 90.0, seed + 71.0, 0.18, 0.48), rays(d, 430.0, seed + 91.0, 0.24, 0.26)));          // 反対の色の線も混ぜて、締める

    vec4 q = Inverse * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    if (Edge > 0.5) {
        // 撃つ人は、網点を使わずに白抜きにする
        vec4 g = Inverse * vec4(vec3(uv, texture(Sampler1, uv).r) * 2.0 - 1.0, 1.0);
        vec3 at = g.xyz / g.w - Body;
        if (length(at.xz) < 1.3 && at.y > 0.04 && at.y < 2.5 && solid < 0.5) ink = 0.0;
        // 手前にある物の輪郭を、太い線で縁取る（撃つ人が、地面の網点に溶けないように）
        vec2 e = vec2(Screen.y / 260.0) / Screen;
        float here = away(uv), nearest = here, farthest = here;
        for (int k = 0; k < 8; k++) {
            float t = float(k) * 0.7853982, z = away(uv + vec2(cos(t), sin(t)) * e);
            nearest = min(nearest, z);
            farthest = max(farthest, z);
        }
        float step0 = 0.30 + nearest * 0.06;
        if (nearest < 24.0 && here - nearest > step0) ink = solid > 0.5 ? 0.0 : 1.0;
        else if (here < 24.0 && farthest - here > step0) ink = 0.0;
    }

    // 光の輪: 放つ向きに垂直な面の上を、鎖の先から広がっていく
    vec3 ray = normalize(q.xyz / q.w);
    float into = dot(ray, Axis), s = dot(Tip, Axis) / (abs(into) < 1e-4 ? 1e-4 : into);
    if (s > 0.0) {
        float w = length(ray * s - Tip), big = 1.8 + 0.50 * Time, fat = 0.10 + 0.016 * Time;
        // きれいな輪ではなく、筆で払ったような弧のつらなり。太さが変わり、ところどころ途切れて、外へ細かい目が立つ
        vec3 up = normalize(cross(Axis, vec3(0.31, 0.95, 0.07))), side = cross(Axis, up), on = ray * s - Tip;
        float turn = atan(dot(on, side), dot(on, up)), fine = hash(floor(turn * 90.0) + seed + 7.0);
        for (int k = 0; k < 3; k++) {
            float o = float(k) * 2.1 + seed, press = 0.5 + 0.30 * sin(turn * 2.0 + o) + 0.24 * sin(turn * 5.0 - o * 1.7) + 0.12 * sin(turn * 11.0 + o * 2.3);
            float rad = big * (k == 0 ? 1.0 : k == 1 ? 0.80 : 1.22) * (1.0 + 0.030 * sin(turn * 3.0 + o)), f = fat * (k == 0 ? 1.0 : 0.38) * clamp((press - 0.30) * 1.9, 0.0, 1.0);
            if (f < 0.012) continue;
            float x = w - rad, tick = f + fat * 2.6 * fine * fine * press;
            if (x > -f - 0.05 && x < f + 0.05) ink = 0.0;
            if (abs(x) < f && !(abs(x + f * 0.35) < f * 0.10 && fine > 0.35)) ink = 1.0;
            if (k == 0 && x >= f && x < tick && fract(turn * 90.0) < 0.55 * (1.0 - (x - f) / (tick - f))) ink = 1.0;
        }
    }

    // 光の芯: 小さな玉から、長さも太さもちがう針のような光を、三重に出す
    float soft = 1.2 / Screen.y, grow = 0.80 + 0.35 * smoothstep(0.0, 2.0, Time), star = 1e3;
    for (int k = 0; k < 3; k++) {
        float count = k == 0 ? 18.0 : k == 1 ? 58.0 : 150.0, b = (atan(d.y, d.x) / 6.2831853 + 0.5) * count, n = mod(floor(b), count);
        float h = hash(n + seed + float(k) * 31.0), off = abs(fract(b) - 0.35 - 0.3 * hash(n + seed + 5.0)) * 6.2831853 / count * r;     // 針の中心線からの距離
        float len = (k == 0 ? 0.10 + 0.17 * h * h : k == 1 ? 0.07 + 0.15 * h : 0.045 + 0.075 * h) * grow, base = k == 0 ? 0.0075 : k == 1 ? 0.0034 : 0.0016;
        star = min(star, max(off - base * max(1.0 - r / len, 0.0), (r - len) * 0.5));
    }
    float ball = r - 0.030 * grow;
    ink *= smoothstep(-soft, soft, min(star, ball) - 0.0030);                // 反対の色で縁取る
    ink = max(ink, smoothstep(soft, -soft, min(star, ball)));
    // 玉を囲む細い輪と、飛び散る小さな点
    float orbit = abs(r - 0.052 * grow), orbit2 = abs(r - 0.082 * grow);
    ink = max(ink, smoothstep(soft, -soft, orbit - 0.0016) * step(0.25, hash(floor(atan(d.y, d.x) * 9.0) + seed)));
    ink = max(ink, smoothstep(soft, -soft, orbit2 - 0.0009) * step(0.45, hash(floor(atan(d.y, d.x) * 14.0) + seed + 3.0)));
    vec2 cellAt = vec2((atan(d.y, d.x) / 6.2831853 + 0.5) * 84.0, log(r + 1e-3) * 13.0 - Time * 1.1), id = floor(cellAt), e = fract(cellAt) - 0.5;
    float pick = hash(mod(id.x, 84.0) * 1.7 + id.y * 57.3), dotR = (0.10 + 0.22 * hash(pick * 91.0)) * smoothstep(0.62, 0.10, r);
    if (pick > 0.80 && r > 0.07) {
        float far = length(e * vec2(1.0, 0.95));
        if (far < dotR * 1.5) ink = 0.0;
        if (far < dotR) ink = 1.0;
    }

    ink = clamp(ink, 0.0, 1.0);
    vec3 paper = vec3(dark ? ink : 1.0 - ink);
    if (Time >= 4.6) paper = mix(vec3(0.02, 0.06, 0.24), vec3(0.93, 0.98, 1.0), ink);     // 最後のコマだけ、藍と白で刷って色へつなぐ
    fragColor = vec4(mix(col, paper, Mix), 1.0);
}
