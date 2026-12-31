#version 150

// 禍津大蜘蛛の終わり: 大蜘蛛に食われたカメラが壊れて、通信が途切れる。
//  T = カメラが呑まれてからの tick（呑まれる前は負）
//   -30〜0  映像が乱れ始める（横ずれ・色ずれ・砂嵐・四角い崩れ）
//   0/10/18 牙が閉じて噛む。噛まれるたびにレンズが割れる
//           （牙と、厚みのあるガラスの破片は、MagatsuLost が magatsu_glass で立体に描く。ここは、ガラスに映る画と、その奥の画面）
//   20〜34  信号が死ぬ（砂嵐・縦に流れる画・火花）
//   34〜    画面が上下から一瞬でつぶれて光の筋になり、筋の上を鋭い波が何度も駆け抜けて、点になって消える
//  Sampler0: 今の画面、Sampler1: 呑まれる直前にカメラが映していた画
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform float T;
uniform float Aspect;
uniform float Height;   // 画面の高さ（ドット）
uniform float Flash;    // 閃光の強さ（「点滅を抑える」設定なら小さい）
uniform float Dim;      // 画の明るさ（ガラスの奥にある間は暗い）

in vec2 texCoord;
out vec4 fragColor;

const float TAU = 6.2831853;
const float B1 = 0.0, B2 = 10.0, B3 = 18.0;           // 噛む時刻
const float DIE = 34.0, LINE = 38.5, RUN = 47.0, DOT = 50.0, END = 62.0;

float h1(float p) { p = fract(p * 0.1031); p *= p + 33.33; p *= p + p; return fract(p); }
float h2(vec2 p) { vec3 q = fract(vec3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }
vec2 h22(vec2 p) { return vec2(h2(p), h2(p + 71.7)); }
float vn(vec2 p) {
    vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
    return mix(mix(h2(i), h2(i + vec2(1, 0)), f.x), mix(h2(i + vec2(0, 1)), h2(i + vec2(1, 1)), f.x), f.y);
}
// a > b でも使える smoothstep（組み込みの物は、a > b の時の結果が決まっていない）
float ss(float a, float b, float x) { x = clamp((x - a) / (b - a), 0.0, 1.0); return x * x * (3.0 - 2.0 * x); }
float after(float t0) { return T < t0 ? 0.0 : 1.0; }
float hit(float t0, float k) { return T < t0 ? 0.0 : exp(-(T - t0) * k); }

// ---------------------------------------------------------------- 映像の乱れ
vec2 tear(vec2 uv, float amt, float q) {
    // 横ずれの帯（太いもの・細いもの）
    float b = floor(uv.y * 9.0 + h1(q) * 9.0), f = floor(uv.y * 46.0 + h1(q + 3.0) * 7.0);
    if (h2(vec2(b, q)) < amt * 0.55) uv.x += (h2(vec2(b, q + 9.0)) - 0.5) * 0.34 * amt;
    if (h2(vec2(f, q + 5.0)) < amt * 0.35) uv.x += (h2(vec2(f, q + 7.0)) - 0.5) * 0.16 * amt;
    // 四角い崩れ（圧縮が壊れた映像）
    vec2 g = vec2(15.0 * Aspect, 15.0) * (h1(q * 1.7) < 0.5 ? 1.0 : 0.5), c = floor(uv * g);
    float qq = floor(q * 0.5);
    if (h2(c + qq * 13.0) < amt * 0.42) uv = (c + 0.5 + (h22(c + qq) - 0.5) * 9.0 * amt) / g + fract(uv * g) / g * 0.35;
    uv.x += sin(uv.y * 7.0 + q) * 0.004 * amt;
    return uv;
}
vec3 pick(sampler2D s, vec2 uv, float ca) {
    return vec3(texture(s, clamp(uv + vec2(ca, 0), 0.001, 0.999)).r, texture(s, clamp(uv, 0.001, 0.999)).g, texture(s, clamp(uv - vec2(ca, 0), 0.001, 0.999)).b);
}
vec3 snow(vec2 uv, float q) {
    vec2 px = floor(uv * vec2(Aspect, 1.0) * 300.0);
    float n = h2(px + q * 37.0), row = h2(vec2(floor(uv.y * 150.0), q));
    float st = ss(0.72, 1.0, vn(vec2(uv.x * 9.0 + q * 5.3, floor(uv.y * 150.0) + q * 11.0)));
    float v = n * n * (0.45 + 0.55 * row) + st * 0.5;
    return v * vec3(0.86, 0.80, 1.0);
}
void main() {
    vec2 uv = texCoord;
    float q = floor(T * 1.35);                              // 乱れが切り替わる刻み（1秒に27回）
    float q2 = floor(T * 0.6);
    vec2 px = floor(uv * Height);

    // ============================================================ 呑まれる前: 映像が乱れ始める
    if (T < 0.0) {
        float u = clamp((T + 30.0) / 30.0, 0.0, 1.0);
        float burst = h1(q2 + 40.0) < 0.25 + 0.5 * u ? 1.0 : 0.25;      // 途切れ途切れに
        float amt = u * u * burst;
        vec2 s = tear(uv, amt, q);
        vec3 col = pick(Sampler0, s, 0.002 * u + 0.018 * amt);
        float ln = 0.5 + 0.5 * sin(uv.y * Height * 1.05);
        col *= 1.0 - 0.16 * u * ln;
        vec3 sn = snow(uv, q);
        float band = ss(0.10, 0.0, abs(fract(uv.y + T * 0.045) - 0.5));   // 流れるノイズの帯
        col = mix(col, sn, clamp(amt * 0.22 + band * 0.55 * u, 0.0, 0.8));
        if (h2(vec2(floor(uv.y * 60.0), q + 21.0)) < amt * 0.07) col = mix(col, vec3(0.95, 0.88, 1.0), 0.75);
        fragColor = vec4(col, 1.0);
        return;
    }

    // ============================================================ 呑まれた後
    // つぶれていく画面: 縦の開き v、横の長さ hx
    float cl = ss(DIE, LINE, T), v = pow(1.0 - cl, 1.7);
    float hx = 1.0 - ss(RUN - 0.5, DOT, T);
    vec2 sq = vec2(0.5 + (uv.x - 0.5) / max(0.02, mix(1.0, 0.92, cl)), 0.5 + (uv.y - 0.5) / max(v, 1e-4));
    float inside = step(abs(sq.y - 0.5), 0.5);

    // 噛まれた衝撃: 画面ごと跳ねる
    float jolt = hit(B1, 0.42) + 1.2 * hit(B2, 0.42) + 1.7 * hit(B3, 0.30);
    vec2 sh = (vec2(h1(q + 1.0), h1(q + 2.0)) - 0.5) * 0.030 * jolt;
    vec2 s = sq + sh;
    vec2 p = (s - 0.5) * vec2(Aspect, 1.0);

    // 壊れ具合
    float dead = 0.16 * after(B1) + 0.16 * after(B2) + 0.40 * after(B3) + 0.18 * ss(B3, DIE, T);
    float amt = clamp(0.30 + 0.5 * dead + 0.6 * jolt, 0.0, 1.0);
    vec2 fuv = s;
    // 縦に流れる画（同期が外れる）
    float roll = after(B3 + 3.0) * (T - B3 - 3.0);
    fuv.y = roll > 0.0 ? fract(fuv.y + roll * 0.055 + 0.25 * floor(roll * 0.35)) : fuv.y;
    fuv = tear(fuv, amt * mix(0.35, 0.8, after(B3)), q);
    // 映っているのは、呑まれる直前の画（凍った映像。じわじわ寄る）
    vec2 zoom = 0.5 + (fuv - 0.5) * (0.96 - 0.004 * T);
    vec3 col = pick(Sampler1, zoom, 0.003 + 0.010 * amt);
    col = pow(col, vec3(0.78)) * vec3(1.25, 1.02, 1.35);
    vec3 sn = snow(s, q);
    // 信号が死ぬ: 砂嵐に呑まれていく（途切れ途切れに、最後の画が浮かぶ）
    float die = ss(B3 + 1.0, DIE - 2.0, T);
    float glimpse = h1(q2 + 13.0);
    float wsnow = clamp(0.10 + 0.95 * die - (glimpse < 0.30 ? 0.55 : 0.0), 0.0, 0.94);
    float band = ss(0.16, 0.0, abs(fract(s.y - T * 0.06) - 0.5));
    col = mix(col, sn * (0.85 + 0.5 * band), wsnow);
    // 噛み砕かれた瞬間の閃光
    col += vec3(0.80, 0.62, 1.0) * Flash * (0.22 * hit(B2, 1.6) + 0.55 * hit(B3, 1.1)) * (1.0 - 0.6 * length(p));
    // 火花
    for (int i = 0; i < 26; i++) {
        float fi = float(i), t0 = fi < 7.0 ? B2 : B3 + h1(fi * 3.0) * 5.0, a = T - t0, life = 7.0 + 9.0 * h1(fi + 60.0);
        if (a < 0.0 || a > life) continue;
        vec2 o = fi < 7.0 ? vec2(0.46, -0.16) : vec2(-0.02, 0.03) + (h22(vec2(fi, 8.0)) - 0.5) * 0.5;
        float an = h1(fi + 11.0) * TAU; vec2 vel = vec2(cos(an), sin(an) + 0.35) * (0.05 + 0.09 * h1(fi + 23.0));
        vec2 sp = o + vel * a * exp(-a * 0.05) - vec2(0.0, 0.0042 * a * a), dir = normalize(vel - vec2(0.0, 0.0084 * a));
        vec2 e = p - sp; float along = clamp(dot(e, -dir), 0.0, 0.055 * exp(-a * 0.1)), dd = length(e + dir * along);
        float k = 1.0 - a / life;
        col += (vec3(1.0, 0.86, 1.0) * ss(0.0045, 0.0008, dd) + vec3(0.55, 0.22, 0.95) * 0.45 * exp(-dd * 55.0)) * k * (0.6 + 0.4 * h2(vec2(fi, q)));
    }
    // ブラウン管の走査線・周辺の暗さ
    col *= 1.0 - 0.20 * (0.5 + 0.5 * sin(sq.y * Height * 1.05));
    col *= 1.0 - 0.45 * dot(p, p) * 0.6;
    col = max(col, 0.0) * Dim;

    // ============================================================ つぶれて線になり、点になって消える
    if (T > DIE) {
        float hot = pow(cl, 1.6);
        col = mix(col, vec3(1.0, 0.95, 1.0), hot * 0.92) * inside * (1.0 - ss(LINE - 1.0, LINE + 0.6, T));
        vec2 c = (uv - 0.5) * vec2(Aspect, 1.0);
        float w = 0.5 * Aspect * hx, xx = c.x / max(w, 1e-3);
        // 筋の上を、鋭い波が左から右へ駆け抜ける（1 回 2 tick ほど。通った跡は、短く尾を引いて光る）
        float x0 = c.x / Aspect + 0.5, pulse = 0.0, runner = 0.0;
        for (int i = 0; i < 4; i++) {
            float fi = float(i), a = (T - LINE + 0.8 - fi * 2.05) / 2.3;
            if (a < 0.0 || a > 1.6) continue;
            float head = a * 1.25 - 0.10, d = (x0 - head) * 34.0, g = 1.0 - 0.16 * fi;
            pulse += (exp(-d * d) - 0.62 * exp(-(d + 1.9) * (d + 1.9)) + 0.34 * exp(-(d + 3.7) * (d + 3.7)) - 0.16 * exp(-(d + 5.6) * (d + 5.6))) * g;
            float back = head - x0;
            runner += (back > 0.0 ? exp(-back * 7.0) : exp(back * 60.0)) * g;
        }
        float pk = ss(LINE - 1.5, LINE, T) * (1.0 - ss(RUN, RUN + 1.5, T));
        float jag = (h2(vec2(floor(x0 * 220.0), q)) - 0.5) * (0.006 + 0.022 * min(runner, 1.0)) * pk;
        float y = c.y - pulse * 0.20 * pk - jag;
        float bright = ss(DIE + 0.5, LINE - 0.8, T) * (1.0 - ss(DOT, DOT + 3.5, T));
        float th = 0.0016 + 0.5 * v;
        float d = max(abs(y) - th * 0.0, 0.0), ends = ss(1.0, 0.94, abs(xx));
        float dotk = ss(RUN, DOT, T);
        float line = (exp(-d * 420.0) + 0.42 * exp(-d * 60.0) + 0.14 * exp(-d * 14.0)) * (0.55 + 1.1 * min(runner, 1.3) * pk + 0.45 * (1.0 - pk));
        float r = length(c);
        float pt = exp(-r * 260.0) * 1.6 + 0.65 * exp(-r * 42.0) + 0.16 * exp(-r * 9.0);
        // 点の十字の光
        pt += dotk * 0.5 * (exp(-abs(c.y) * 420.0) * exp(-abs(c.x) * 9.0) + exp(-abs(c.x) * 420.0) * exp(-abs(c.y) * 22.0));
        vec3 lc = mix(vec3(1.0, 0.95, 1.0), vec3(0.72, 0.46, 1.0), clamp(d * 26.0, 0.0, 1.0));
        vec3 pc = mix(vec3(1.0, 0.96, 1.0), vec3(0.66, 0.36, 1.0), clamp(r * 11.0, 0.0, 1.0));
        float fl = 0.90 + 0.10 * h1(q + 5.0);
        col += (lc * line * ends * (1.0 - dotk) * ss(0.35, 0.0, v) + pc * pt * ss(RUN - 1.0, DOT, T)) * bright * fl;
        // 焼き付き: 消えた画面に、八つの眼だけが残る（闇に浮かぶ、光の球）
        float burn = ss(RUN, DOT + 2.0, T) * (1.0 - ss(END - 4.0, END + 1.0, T));
        for (int i = 0; i < 8; i++) {
            float fi = floor(float(i) * 0.5), sd = (i % 2 == 0) ? 1.0 : -1.0;
            vec2 e = fi < 1.0 ? vec2(0.080, -0.010) : fi < 2.0 ? vec2(0.196, 0.022) : fi < 3.0 ? vec2(0.128, 0.098) : vec2(0.262, 0.094);
            float rad = fi < 1.0 ? 0.036 : fi < 2.0 ? 0.025 : 0.021, g = length(c - vec2(e.x * sd, e.y + 0.02)) / rad;
            float on = burn * (0.92 + 0.08 * sin(T * 1.7 + float(i)));
            float ball = sqrt(max(0.0, 1.0 - g * g));                          // 球のふくらみ
            col += on * (vec3(1.0, 0.92, 1.0) * pow(ball, 3.0) * 0.95 + vec3(0.72, 0.30, 1.0) * ball * 0.75
                       + vec3(0.48, 0.14, 0.85) * (0.55 * exp(-max(g - 0.8, 0.0) * 1.5) * ss(0.6, 1.0, g) + 0.16 * exp(-g * 0.42)));
        }
    }
    col += (h2(px + q * 17.0) - 0.5) * 0.02 * (1.0 - ss(DOT, END, T));
    fragColor = vec4(clamp(col * (1.0 - ss(END, END + 2.0, T)), 0.0, 1.0), 1.0);
}
