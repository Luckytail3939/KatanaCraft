#version 150

// 渦の芯: 削り取られた空間（筒）
in vec3 Position;
in vec4 Color;       // r = 付け根からの現れ具合、g = 先からの現れ具合、a = 開き具合
in vec2 UV0;         // x = 角度 0〜1、y = 付け根からの長さ（ブロック）
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 View;
uniform mat4 ProjMat;

out vec3 pos;
out vec3 ends;
out vec2 uv;
out vec3 normal;

void main() {
    gl_Position = ProjMat * View * vec4(Position, 1.0);
    pos = Position;
    ends = vec3(Color.r, Color.g, Color.a);
    uv = UV0;
    normal = Normal;
}
