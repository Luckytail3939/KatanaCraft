#version 150

// 止まった時: 画面の中心から半径 Radius の内側を白黒にする（Invert=1 なら外側）
uniform sampler2D Sampler0;
uniform float Radius;
uniform float Invert;
uniform float Aspect;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec3 c = texture(Sampler0, texCoord).rgb;
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    vec3 mono = vec3(l) * vec3(0.95, 0.97, 1.06);      // ほんの少し青みのある白黒
    mono = clamp((mono - 0.5) * 1.2 + 0.5, 0.0, 1.0);  // コントラストを少し上げる

    vec2 p = texCoord - 0.5;
    p.x *= Aspect;
    float d = length(p) / (0.5 * Aspect);               // 画面の端（横）で 1

    float inside = 1.0 - smoothstep(Radius - 0.02, Radius, d);
    if (Invert > 0.5) inside = 1.0 - inside;

    vec3 col = mix(c, mono, inside);
    // 白黒の中は周りを少し暗く
    col *= mix(1.0, 1.0 - 0.35 * smoothstep(0.45, 1.2, d), inside);
    // 境目の光
    if (Radius > 0.001 && Radius < 1.25) {
        float e = (d - Radius) * 60.0;
        float edge = exp(-e * e);
        col += vec3(0.75, 0.55, 1.0) * edge * 0.8;
    }
    fragColor = vec4(col, 1.0);
}
