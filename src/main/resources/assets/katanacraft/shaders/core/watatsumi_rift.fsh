#version 150

// 削り取られた空間: 景色が渦にねじれて引きこまれ、その奥に、光の届かない深海が口を開ける
uniform sampler2D Sampler0;
uniform mat4 View;
uniform vec2 Screen;
uniform float Time;
uniform float Light;

in vec3 pos;
in vec3 ends;
in vec2 uv;
in vec3 normal;
out vec4 fragColor;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

// 角度の方向は、n 個でひとまわり（つなぎ目が出ない）
float noise(vec2 p, float n) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = mod(i.x, n), b = mod(i.x + 1.0, n);
    return mix(mix(hash(vec2(a, i.y)), hash(vec2(b, i.y)), f.x), mix(hash(vec2(a, i.y + 1.0)), hash(vec2(b, i.y + 1.0)), f.x), f.y);
}

void main() {
    vec3 n = normalize(normal), v = normalize(pos);
    if (dot(n, v) > 0.0) n = -n;
    float face = -dot(n, v), open = ends.z * smoothstep(0.0, 1.0, ends.x) * smoothstep(0.0, 1.0, ends.y);

    // ねじれながら前へ流れる筋
    float a = uv.x - uv.y * 0.054 + Time * 1.27, s = uv.y - Time * 9.0;
    float w = noise(vec2(a * 5.0, s * 0.16), 5.0) * 0.6 + noise(vec2(a * 14.0, s * 0.35), 14.0) * 0.4;
    float cut = 1.0 - abs(2.0 * noise(vec2(a * 9.0 + 3.0, s * 0.10 + w * 1.6), 9.0) - 1.0);       // 裂け目の線
    float line = pow(cut, 18.0) * smoothstep(0.25, 0.8, w + 0.15);

    // 景色を、渦に沿って引きずる
    vec3 vn = mat3(View) * n;
    vec2 scr = gl_FragCoord.xy / Screen, dir = vec2(-vn.y, vn.x);
    vec2 off = (-vn.xy * 0.10 + dir * 0.09 * (w - 0.3)) * open * (1.0 - face * 0.4);
    vec3 bg = vec3(texture(Sampler0, clamp(scr + off * 1.15, 0.001, 0.999)).r,
                   texture(Sampler0, clamp(scr + off, 0.001, 0.999)).g,
                   texture(Sampler0, clamp(scr + off * 0.85, 0.001, 0.999)).b);

    // 奥の深海。真ん中ほど暗い
    float deep = open * smoothstep(0.10, 0.72, face + (w - 0.5) * 0.55);
    vec3 abyss = mix(vec3(0.0, 0.006, 0.022), vec3(0.0, 0.075, 0.150), w * w);
    float star = step(0.985, hash(floor(vec2(a * 120.0, s * 3.0)))) * smoothstep(0.4, 0.9, face);
    vec3 col = mix(bg * mix(vec3(1.0), vec3(0.45, 0.72, 0.90), open), abyss, deep * 0.94);
    col += (vec3(0.10, 0.62, 0.95) * line + vec3(0.7, 0.9, 1.0) * line * line * 0.8) * open;
    col += vec3(0.45, 0.80, 1.0) * star * open * 0.7;
    // 裂け目の縁
    col += vec3(0.15, 0.55, 0.85) * pow(1.0 - face, 4.0) * open * 0.45;
    fragColor = vec4(col, 1.0);
}
