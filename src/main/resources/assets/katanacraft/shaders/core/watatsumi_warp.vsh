#version 150

// 神格「海神穿ち」: 渦のまわりの空間のゆがみ（画面いっぱいの四角）
in vec3 Position;
in vec2 UV0;

out vec2 uv;

void main() {
    gl_Position = vec4(Position.xy, 0.0, 1.0);
    uv = UV0;
}
