#version 150

// 門のまわりの空間のゆがみ（画面の座標で渡された四角）
in vec3 Position;
in vec4 Color;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;
out vec2 texCoord;

void main() {
    gl_Position = vec4(Position.xy, 0.0, 1.0); // 画面の座標（-1〜1）で渡す
    vertexColor = Color;
    texCoord = UV0;
}
