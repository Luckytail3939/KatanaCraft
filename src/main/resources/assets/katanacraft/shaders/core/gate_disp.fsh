#version 150

// 門のまわりの空間を波打たせる「ずらし量」を書く（赤 = 横、緑 = 縦。0.5 がずらさない）
//  中心から外へ広がる波紋と、縁のあたりで空間が引き込まれるようなゆがみ。外へ行くほど弱く
uniform float Time;

in vec4 vertexColor;   // r = 波の位相, a = 強さ
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 q = texCoord * 2.0 - 1.0;
    float r = length(q);
    if (r > 1.0) discard;
    vec2 dir = q / max(r, 1e-4);
    float fall = pow(1.0 - r, 1.3);
    float wave = sin(r * 22.0 - Time * 9.0 + vertexColor.r * 6.2832);
    float pull = -smoothstep(0.25, 0.45, r) * (1.0 - smoothstep(0.45, 0.8, r)) * 0.8; // 縁のあたりで引き込む
    vec2 d = dir * (wave * 0.6 + pull) * fall * vertexColor.a;
    fragColor = vec4(0.5 + d * 0.5, 0.0, 1.0);
}
