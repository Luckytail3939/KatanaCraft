#version 150

// 位置は、もうカメラから見た座標（目が原点、-z が奥）。MagatsuLost が破片・牙の動きを計算して渡す
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ProjMat;

out vec3 pos;
out vec4 info;
out vec2 uv;
out vec3 normal;

void main() {
    gl_Position = ProjMat * vec4(Position, 1.0);
    pos = Position;
    info = Color;
    uv = UV0;
    normal = Normal;
}
