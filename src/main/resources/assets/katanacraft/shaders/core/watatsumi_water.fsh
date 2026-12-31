#version 150

// 水のピクセル: 後ろの景色を曲げて透かし、深い海の色をのせる。数が多いので、mizuchi_fluid より軽くしてある
uniform sampler2D Sampler0;   // 描く前の画面
uniform mat4 View;
uniform vec2 Screen;
uniform float Time;           // 秒
uniform float Light;          // まわりの明るさ 0〜1

in vec3 pos;
in vec3 rnd;
in float glow;
in vec2 uv;
in float foam;
in vec3 normal;
out vec4 fragColor;

void main() {
    vec3 n = normalize(normal), v = normalize(pos);
    float dist = length(pos);
    float eye = smoothstep(1.4, 1.8, glow), g = min(glow, 1.0);

    // 面の中のゆらぎ（粒ごとにずらす）
    vec2 q = uv - 0.5;
    float ph = dot(rnd, vec3(17.0, 31.0, 47.0));
    vec3 nn = normalize(n + 0.30 * vec3(sin(q.y * 7.0 + Time * 5.0 + ph), sin(q.x * 6.0 - Time * 4.0 + ph * 1.7), sin((q.x + q.y) * 6.0 + Time * 4.4)) * 0.5);

    // 後ろの景色（曲がって、色が少しずれる）
    vec3 vn = mat3(View) * nn;
    vec2 scr = gl_FragCoord.xy / Screen;
    vec2 off = -vn.xy * 0.055 / max(dist * 0.35, 0.8);
    vec3 bg = vec3(texture(Sampler0, clamp(scr + off * 1.12, 0.001, 0.999)).r,
                   texture(Sampler0, clamp(scr + off, 0.001, 0.999)).g,
                   texture(Sampler0, clamp(scr + off * 0.88, 0.001, 0.999)).b);

    float lit = mix(0.38, 1.0, Light), top = 0.5 + 0.5 * n.y;
    // 深い海の色に沈める
    vec3 col = bg * mix(vec3(0.10, 0.34, 0.52), vec3(0.24, 0.56, 0.72), rnd.x);
    col += mix(vec3(0.005, 0.07, 0.17), vec3(0.03, 0.20, 0.34), rnd.y) * (0.45 + 0.55 * top) * (0.55 + 0.45 * lit);

    // しぶきの白
    vec3 white = vec3(0.70, 0.88, 0.96) * (0.45 + 0.55 * top) * lit;
    col = mix(col, white, foam * foam * 0.75);

    // 縁の光と、照り返し
    float fr = pow(1.0 - clamp(abs(dot(v, nn)), 0.0, 1.0), 3.0);
    col += vec3(0.35, 0.70, 0.92) * fr * 0.55 * lit;
    vec3 h = normalize(normalize(vec3(0.35, 0.85, -0.40)) - v);
    col += vec3(0.9, 1.0, 1.0) * pow(max(dot(nn, h), 0.0), 60.0) * 0.7 * lit;

    // ピクセルの縁: 1 個ずつの形が見える
    vec2 e = min(uv, 1.0 - uv);
    float edge = 1.0 - smoothstep(0.04, 0.13 + dist * 0.002, min(e.x, e.y));
    col += vec3(0.20, 0.58, 0.80) * edge * (0.20 + 0.55 * g) * (0.35 + 0.65 * lit) / (1.0 + dist * 0.03);

    // 力のこもった水は、自ら青白く光る
    col += vec3(0.05, 0.42, 0.78) * g * 0.75 + vec3(0.45, 0.62, 0.55) * g * g * g * 0.75;

    // 眼: 体と同じ水の色で、澄んだ明るい光
    vec3 ec = mix(vec3(0.16, 0.62, 0.95), vec3(0.72, 0.96, 1.0), 1.0 - smoothstep(0.10, 0.50, length(q)));
    col = mix(col, ec, eye);
    // 稲妻（眼と同じ光り方で、白さが最大のもの）: 白く灼けた芯と、青白い縁
    col = mix(col, mix(vec3(0.42, 0.72, 1.0), vec3(0.96, 0.99, 1.0), 1.0 - smoothstep(0.22, 0.50, abs(q.x))), eye * step(0.9, foam));
    // 砕けた刀の破片: 濡れた鋼。向きが変わるたびに、ぎらりと光る
    float steel = step(1.1, glow) * step(glow, 1.35);
    vec3 refl = reflect(v, n);
    vec3 metal = mix(vec3(0.10, 0.11, 0.15), vec3(0.62, 0.70, 0.80), smoothstep(-0.4, 0.9, refl.y)) * (0.45 + 0.55 * lit) + vec3(0.9, 0.97, 1.0) * pow(max(dot(refl, normalize(vec3(0.35, 0.85, -0.40))), 0.0), 18.0) * 1.1;
    metal += vec3(0.25, 0.45, 0.60) * edge * 0.35;
    col = mix(col, metal, steel);
    fragColor = vec4(col, 1.0);
}
