#version 150

// 水蛟ノ匣: 小さな立方体（ピクセル）の集まり。MizuchiBody が位置を計算して渡す
in vec3 Position;    // カメラから見た位置（向きは世界のまま）
in vec4 Color;       // rgb = 立方体の中での場所 0〜1、a = 光り方
in vec2 UV0;         // 面の中の場所 0〜1
in ivec2 UV1;        // x = ばらけ具合 0〜255、y = 濃さ 0〜255（一人称で覆われている時は薄い）
in ivec2 UV2;
in vec3 Normal;

uniform mat4 View;
uniform mat4 ProjMat;

out vec3 pos;
out vec3 local;
out float glow;
out vec2 uv;
out float loose;
out float body;
out vec3 normal;

void main() {
    vec4 v = View * vec4(Position, 1.0);
    gl_Position = ProjMat * v;
    pos = Position;
    local = Color.rgb;
    glow = Color.a;
    uv = UV0;
    loose = float(UV1.x) / 255.0;
    body = float(UV1.y) / 255.0;
    normal = Normal;
}
