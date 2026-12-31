#version 150

// 半透明の水: 後ろの景色を曲げて透かし、中に流れる筋（コースティクス）と、縁の光を足す
uniform sampler2D Sampler0;   // 描く前の画面
uniform mat4 View;
uniform vec2 Screen;          // 画面の大きさ
uniform float Time;           // 秒
uniform float Yaw;            // 立方体の向き
uniform float Light;          // まわりの明るさ 0〜1

in vec3 pos;
in vec3 local;
in float glow;
in vec2 uv;
in float loose;
in float body;
in vec3 normal;
out vec4 fragColor;

float hash(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

float noise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

// 流れる筋: 二つの雑音の境目が、糸のように光る
float strand(vec3 p) {
    vec3 w = vec3(noise(p * 1.3 + vec3(0.0, Time * 0.35, 7.0)), noise(p * 1.3 + vec3(3.0, -Time * 0.28, 1.0)), noise(p * 1.3 + vec3(9.0, 4.0, Time * 0.31)));
    float n = noise(p * 2.1 + w * 2.4 + vec3(0.0, -Time * 0.45, 0.0));
    return pow(1.0 - abs(n * 2.0 - 1.0), 14.0);
}

void main() {
    vec3 n = normalize(normal), v = normalize(pos);
    float dist = length(pos);
    if (dot(n, v) > 0.0) n = -n;
    float solid = 1.0 - smoothstep(0.03, 0.35, loose);

    // 水面のゆらぎ
    vec3 q = local * 5.0;
    vec3 wave = vec3(noise(q + vec3(0.0, Time * 0.9, 0.0)), noise(q + vec3(5.2, -Time * 0.8, 1.3)), noise(q + vec3(1.7, 9.2, Time * 0.85))) - 0.5;
    vec3 nn = normalize(n + wave * mix(0.55, 0.30, solid));

    // 立方体の中を、視線に沿って進む（中の流れが奥行きを持って見える）
    float c = cos(Yaw), s = sin(Yaw);
    vec3 r = refract(v, nn, 0.75);
    vec3 lr = vec3(r.x * c + r.z * s, r.y, -r.x * s + r.z * c);
    vec3 lp = local;
    // 面から出るまでの長さ
    vec3 inv = 1.0 / (abs(lr) + 1e-4);
    vec3 far = mix(lp, 1.0 - lp, step(0.0, lr)) * inv;
    float len = clamp(min(far.x, min(far.y, far.z)), 0.0, 1.75);
    len = mix(0.22, len, solid);
    float threads = 0.0;
    const int STEPS = 9;
    float jit = hash(vec3(floor(gl_FragCoord.xy * 0.5), 1.0)) * 0.35;
    for (int i = 0; i < STEPS; i++) {
        float t = (float(i) + jit * 0.6) / float(STEPS) * len;
        vec3 p = lp + lr * t;
        threads += strand(p * 2.2) * (1.0 - 0.6 * t / 1.75);
    }
    threads /= float(STEPS);

    // 後ろの景色（曲がって、色が少しずれる）
    vec3 vn = mat3(View) * nn;
    vec2 scr = gl_FragCoord.xy / Screen;
    float bend = mix(0.030, 0.085, solid) / max(dist * 0.45, 0.6) * body;
    vec2 off = -vn.xy * bend;
    vec3 bg = vec3(texture(Sampler0, clamp(scr + off * 1.10, 0.001, 0.999)).r,
                   texture(Sampler0, clamp(scr + off, 0.001, 0.999)).g,
                   texture(Sampler0, clamp(scr + off * 0.88, 0.001, 0.999)).b);

    // 水の色: 厚いほど、赤と緑が吸われて青紫に沈む
    vec3 absorb = vec3(0.95, 0.52, 0.16) * (0.35 + len * 0.75) * body;
    vec3 col = bg * exp(-absorb);
    float lit = mix(0.30, 1.0, Light);
    vec3 tint = mix(vec3(0.16, 0.42, 0.72), vec3(0.42, 0.30, 0.86), smoothstep(0.1, 0.95, local.y * 0.6 + wave.x * 0.8 + 0.2));
    col += tint * (0.055 + 0.10 * len) * lit * body;
    col += vec3(0.55, 0.85, 1.0) * threads * mix(0.35, 1.15, solid) * (0.35 + 0.65 * lit) * body;

    // 縁の光（フレネル）と、上からの照り返し
    float fr = pow(1.0 - clamp(-dot(v, nn), 0.0, 1.0), 3.0);
    col += vec3(0.62, 0.80, 1.0) * fr * 0.55 * lit * mix(0.35, 1.0, body);
    vec3 h = normalize(normalize(vec3(0.35, 0.85, -0.40)) - v);
    col += vec3(1.0) * pow(max(dot(nn, h), 0.0), 90.0) * 0.85 * lit * body;

    // 立方体の辺が光って、くっきりした形に見える
    vec3 e = min(local, 1.0 - local);
    float a = max(e.x, max(e.y, e.z)), b = min(e.x, min(e.y, e.z)), mid = e.x + e.y + e.z - a - b;
    float edge = 1.0 - smoothstep(0.0, 0.018 + dist * 0.0012, mid);
    col += vec3(0.60, 0.85, 1.0) * edge * 0.55 * solid * (0.4 + 0.6 * lit);

    // ピクセルの目: ばらけた時は 1 個ずつの縁が見える。まとまっている時は、ごく薄い格子
    vec2 g = min(uv, 1.0 - uv);
    float px = 1.0 - smoothstep(0.03, 0.10 + dist * 0.004, min(g.x, g.y));
    float grid = mix(0.30, 0.035, solid) * mix(0.45, 1.0, body);
    col += mix(vec3(0.45, 0.72, 1.0), vec3(0.70, 0.55, 1.0), glow) * px * grid * (0.4 + 0.6 * lit) / (1.0 + dist * 0.05);

    // 力がこもった所は、青紫に光る
    col += mix(vec3(0.20, 0.50, 1.0), vec3(0.62, 0.38, 1.0), local.y) * glow * glow * 0.60 * mix(0.6, 1.0, body);
    fragColor = vec4(col, 1.0);
}
