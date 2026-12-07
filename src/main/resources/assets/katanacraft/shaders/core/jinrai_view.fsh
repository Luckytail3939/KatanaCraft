#version 150

// 紫電・迅雷降臨の画面:
//  - 縁ほど外へ引き伸ばされる（中心は等倍、縁は中心寄りの景色が広がって見える）
//  - 縁ほど中心へ向かう流れ（放射状のぼかし）と、わずかな色ずれ
//  - 全体をうっすら緑に、縁へ行くほど深い緑に沈める

uniform sampler2D Sampler0;
uniform float Strength;   // 0〜1（始まりと終わりはなめらかに）
uniform float Dash;       // 瞬いた瞬間 1 → 0
uniform float Aspect;
uniform float Time;

in vec2 texCoord;
out vec4 fragColor;

vec3 sampleStretched(vec2 uv) {
    return texture(Sampler0, clamp(uv, vec2(0.001), vec2(0.999))).rgb;
}

void main() {
    vec2 c = texCoord - 0.5;
    vec2 ca = vec2(c.x * Aspect, c.y);
    float r = length(ca) / length(vec2(0.5 * Aspect, 0.5));   // 中心 0、四隅 1
    float s = Strength;

    // 引き伸ばし: 縁ほど中心寄りの景色を写す（＝縁が外へ伸びる）
    float k = (0.16 + 0.10 * Dash) * s;
    vec2 uv = 0.5 + c * (1.0 - k * r * r);

    // 縁ほど中心へ流れるぼかし（色ずれ付き）
    float blur = (0.025 + 0.05 * Dash) * s * smoothstep(0.25, 1.0, r);
    vec3 col = vec3(0.0);
    const int N = 8;
    for (int i = 0; i < N; i++) {
        float f = float(i) / float(N - 1);
        vec2 o = c * blur * f;
        col.r += sampleStretched(uv - o * 1.15).r;
        col.g += sampleStretched(uv - o).g;
        col.b += sampleStretched(uv - o * 0.85).b;
    }
    col /= float(N);

    // うっすら緑に
    float luma = dot(col, vec3(0.299, 0.587, 0.114));
    vec3 tint = mix(col, vec3(luma * 0.75, luma * 1.12, luma * 0.82), 0.35);
    tint += vec3(0.0, 0.02, 0.008);
    col = mix(col, tint, s);

    // 縁は深緑に沈める（ゆっくり脈打つ）
    float pulse = 0.93 + 0.07 * sin(Time * 6.0);
    float edge = smoothstep(0.35, 1.05, r) * s * pulse;
    vec3 deep = vec3(0.01, 0.10, 0.04) + col * vec3(0.10, 0.32, 0.16);
    col = mix(col, deep, clamp(edge * 0.95, 0.0, 0.92));

    fragColor = vec4(col, 1.0);
}
