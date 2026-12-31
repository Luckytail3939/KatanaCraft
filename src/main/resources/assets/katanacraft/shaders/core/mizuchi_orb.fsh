#version 150

// 画面左端のゲージ: ガラスの球の中に、水蛟ノ匣の水がたまっている
uniform float Level;    // 残り 0〜1
uniform float Ghost;    // 少し前の残り（減った分が、泡立ちながら追いかけて減る）
uniform float Time;     // 秒
uniform float Tilt;     // 水面の傾き（視点を振ると揺れる）
uniform float Slosh;    // 波の荒さ 0〜1
uniform float Flash;    // 使った瞬間の光 0〜1
uniform float Guard;    // 護りの間 0〜1
uniform float Fade;     // 出てくる・消える 0〜1

in vec2 texCoord;       // -1.3〜1.3（上が +）
out vec4 fragColor;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}

float surface(float x, float level, float ph) {
    float amp = (0.020 + 0.075 * Slosh) * sqrt(max(0.0, 1.0 - level * level * 0.8));
    return level + Tilt * x + amp * (sin(x * 5.5 + Time * 2.6 + ph) * 0.65 + sin(x * 11.0 - Time * 3.7 + ph * 2.3) * 0.35);
}

vec4 over(vec4 a, vec4 b) {     // b を a の上に重ねる（色は乗算済み）
    return b + a * (1.0 - b.a);
}

void main() {
    vec2 p = texCoord;
    float r = length(p), aa = fwidth(r) * 1.2;
    float inside = 1.0 - smoothstep(0.90 - aa, 0.90, r);
    vec4 o = vec4(0.0);

    // 球の奥: 暗いガラス
    float z = sqrt(max(0.0, 1.0 - r * r / 0.81));
    vec3 back = mix(vec3(0.02, 0.03, 0.08), vec3(0.07, 0.10, 0.20), 0.5 + 0.5 * p.y);
    o = vec4(back, 1.0) * 0.62 * inside;

    // 水（奥の波 → 手前の波）。球の丸みに沿って、中の流れが曲がって見える
    float lv = mix(-0.92, 0.90, Level), gh = mix(-0.92, 0.90, max(Ghost, Level));
    vec2 w = p / (0.45 + 0.55 * z);
    float back1 = surface(p.x, lv, 2.1) + 0.045 * z;
    float front = surface(p.x, lv, 0.0) - 0.045 * z;
    float lost = surface(p.x, gh, 1.0);
    float sa = fwidth(p.y) * 1.2;
    float inBack = (1.0 - smoothstep(back1 - sa, back1 + sa, p.y)) * inside;
    float inFront = (1.0 - smoothstep(front - sa, front + sa, p.y)) * inside;
    float inLost = (1.0 - smoothstep(lost - sa, lost + sa, p.y)) * inside;

    // 減ったばかりの分: 泡になって消えていく
    float foam = smoothstep(0.35, 0.85, noise(p * 9.0 + vec2(0.0, -Time * 3.0)));
    vec3 lostCol = vec3(0.80, 0.68, 1.0) * (0.45 + 0.55 * foam);
    o = over(o, vec4(lostCol, 1.0) * inLost * (1.0 - inBack) * 0.55);

    float low = smoothstep(0.30, 0.08, Level);
    vec3 deep = mix(vec3(0.05, 0.10, 0.42), vec3(0.32, 0.03, 0.20), low), bright = mix(vec3(0.20, 0.62, 0.98), vec3(0.85, 0.22, 0.55), low);
    float depth = clamp((front - p.y) / 1.3, 0.0, 1.0);
    vec3 water = mix(bright, deep, pow(depth, 0.7));
    // 流れる筋
    vec2 q = w * 2.6 + vec2(noise(w * 2.0 + Time * 0.35), noise(w * 2.0 - Time * 0.30 + 7.0)) * 1.6;
    float th = pow(1.0 - abs(noise(q + vec2(0.0, -Time * 0.35)) * 2.0 - 1.0), 9.0);
    water += mix(vec3(0.40, 0.78, 1.0), vec3(0.70, 0.45, 1.0), 0.5 + 0.5 * sin(w.x * 2.0 + Time * 0.4)) * th * 0.55;
    water *= 0.72 + 0.45 * z;
    // 上る泡
    for (int i = 0; i < 6; i++) {
        float fi = float(i), sp = 0.16 + 0.09 * hash(vec2(fi, 3.0)), k = fract(Time * sp + hash(vec2(fi, 1.0)));
        vec2 c = vec2((hash(vec2(fi, 7.0)) - 0.5) * 1.1 + 0.05 * sin(Time * 3.0 + fi * 2.0), mix(-0.85, front, k));
        float d = length(p - c), br = 0.022 + 0.026 * hash(vec2(fi, 9.0));
        water += vec3(0.75, 0.92, 1.0) * (smoothstep(br, br * 0.6, d) - 0.7 * smoothstep(br * 0.75, br * 0.35, d)) * (1.0 - k * k) * 0.9;
    }
    // ピクセルの粒: 水面の近くが、立方体と同じ小さな四角にほどける
    vec2 cell = floor(p * 11.0);
    float bit = step(0.62, hash(cell + floor(Time * 5.0 + hash(cell) * 5.0) * 0.13)) * smoothstep(0.24, 0.0, abs(front - (cell.y + 0.5) / 11.0));
    water += vec3(0.35, 0.60, 1.0) * bit * (0.10 + 0.55 * Flash);

    o = over(o, vec4(mix(deep, bright, 0.55) * 1.05, 1.0) * inBack * 0.75);
    o = over(o, vec4(water, 1.0) * inFront * 0.94);
    // 水面の縁
    float line = exp(-abs(p.y - front) * 34.0) + 0.6 * exp(-abs(p.y - back1) * 42.0);
    o.rgb += mix(vec3(0.65, 0.92, 1.0), vec3(1.0, 0.65, 0.85), low) * line * inside * 0.75 * step(0.001, Level);

    // ガラス: 縁の映り込みと、左上の照り
    float rim = smoothstep(0.55, 0.90, r) * inside;
    o = over(o, vec4(vec3(0.62, 0.78, 1.0), 1.0) * rim * rim * 0.30);
    float gl = smoothstep(0.13, 0.0, abs(length(p - vec2(0.10, -0.10)) - 0.83)) * smoothstep(0.35, 1.0, dot(normalize(p + 1e-4), normalize(vec2(-0.7, 0.75))));
    float spot = smoothstep(0.16, 0.0, length((p - vec2(-0.42, 0.50)) * mat2(0.8, 0.6, -0.6, 0.8) * vec2(1.0, 2.1)));
    o = over(o, vec4(1.0) * clamp(gl * 0.45 + spot * 0.75, 0.0, 1.0) * inside);

    // 枠: 鱗のように刻みの入った輪
    float a = atan(p.y, p.x), ring = smoothstep(0.885 - aa, 0.885, r) * (1.0 - smoothstep(1.0, 1.0 + aa, r));
    float scale = abs(fract(a / 6.28318 * 28.0 + (r - 0.94) * 3.0) - 0.5) * 2.0;
    vec3 metal = mix(vec3(0.13, 0.14, 0.20), vec3(0.42, 0.45, 0.58), smoothstep(0.2, 0.9, scale) * (0.55 + 0.45 * sin(a + 2.2)));
    metal += mix(vec3(0.25, 0.55, 1.0), vec3(0.65, 0.40, 1.0), 0.5 + 0.5 * sin(a * 2.0 + Time)) * (0.14 + 0.9 * Guard * (0.7 + 0.3 * sin(Time * 6.0 - a * 3.0)) + 0.8 * Flash);
    o = over(o, vec4(metal, 1.0) * ring);
    // 外へにじむ光
    float halo = exp(-max(0.0, r - 1.0) * 13.0) * step(1.0, r) * (0.22 + 0.55 * Guard + 0.9 * Flash + low * (0.35 + 0.35 * sin(Time * 9.0)));
    vec3 hc = mix(vec3(0.30, 0.45, 1.0), vec3(1.0, 0.25, 0.45), low);
    o = over(vec4(hc, 1.0) * halo * smoothstep(1.3, 1.1, r), o);
    o.rgb += vec3(0.55, 0.62, 1.0) * Flash * inside * 0.30;
    fragColor = vec4(o.rgb / max(o.a, 1e-3), o.a) * vec4(1.0, 1.0, 1.0, Fade);
}
