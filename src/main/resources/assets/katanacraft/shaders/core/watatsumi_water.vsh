#version 150

// 神格「海神穿ち」の水のピクセル。WatatsumiWater が位置を計算して渡す
in vec3 Position;    // カメラから見た位置（向きは世界のまま）
in vec4 Color;       // rgb = 粒ごとの乱数、a = 光り方の半分（0〜0.5 = 水、1 = 眼）
in vec2 UV0;         // 面の中の場所 0〜1
in ivec2 UV1;        // x = 白さ（しぶき）0〜255
in ivec2 UV2;
in vec3 Normal;

uniform mat4 View;
uniform mat4 ProjMat;

out vec3 pos;
out vec3 rnd;
out float glow;
out vec2 uv;
out float foam;
out vec3 normal;

void main() {
    gl_Position = ProjMat * View * vec4(Position, 1.0);
    pos = Position;
    rnd = Color.rgb;
    glow = Color.a * 2.0;
    uv = UV0;
    foam = float(UV1.x) / 255.0;
    normal = Normal;
}
